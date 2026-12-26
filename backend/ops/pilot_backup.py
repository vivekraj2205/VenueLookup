#!/usr/bin/env python3
"""Offline, encrypted logical backup and quarantine staging for the local-image pilot."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import stat
import subprocess
import tarfile
import tempfile
from datetime import datetime, timezone

IMAGE = re.compile(r"[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}\.(?:jpg|png)")
HEX = re.compile(r"[0-9a-f]{64}")
RECIPIENT = re.compile(r"age1[023456789acdefghjklmnpqrstuvwxyz]{58}")
MANIFEST = "manifest.json"
DUMP = "database.dump"


def digest(path):
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def private_dir(path):
    if path.is_symlink() or not path.is_dir() or path.stat().st_mode & 0o077:
        raise ValueError("Use an existing private (0700), nonsymlink directory")
    return path.resolve()


def allowed(name):
    return name == DUMP or (name.startswith("images/") and IMAGE.fullmatch(name[7:]))


def regular(path):
    if not stat.S_ISREG(path.lstat().st_mode):
        raise ValueError("Only regular, nonsymlink files are allowed")
    return path


def run(*args, **kwargs):
    return subprocess.run(args, check=True, **kwargs)


def age(*args):
    run("age", *args, stdin=subprocess.DEVNULL)


def backup(args):
    if os.environ.get("PGSSLMODE") != "verify-full" or not os.environ.get("PGSSLROOTCERT"):
        raise ValueError("Set PGSSLMODE=verify-full and PGSSLROOTCERT to the trusted CA")
    if os.environ.get("PGSERVICE") or os.environ.get("PGHOSTADDR") or \
            not re.fullmatch(r"[A-Za-z0-9.-]+", os.environ.get("PGHOST", "")) or \
            not re.fullmatch(r"[A-Za-z0-9_-]+", os.environ.get("PGDATABASE", "")) or \
            not os.environ.get("PGUSER"):
        raise ValueError("Set explicit PGHOST, PGDATABASE and PGUSER; no service, URI or hostaddr")
    # A GSS-encrypted connection is not the verified TLS connection required here.
    os.environ["PGGSSENCMODE"] = "disable"
    if not RECIPIENT.fullmatch(args.recipient):
        raise ValueError("Use the independently verified full age X25519 public recipient")
    images = private_dir(args.images)
    out = private_dir(args.output.parent) / args.output.name
    work = private_dir(args.work)
    if out.exists() or out.is_symlink():
        raise ValueError("Backup output already exists")
    if work == images or images in work.parents or images in out.parents:
        raise ValueError("Keep backup and temporary files outside the image volume")
    with tempfile.TemporaryDirectory(dir=work) as temp:
        root = Path(temp)
        payload = root / "payload"
        payload.mkdir(mode=0o700)
        (payload / "images").mkdir(mode=0o700)
        # Use explicit libpq environment/password-file configuration; no secrets in argv.
        run("pg_dump", "--no-password", "--format=custom", "--no-owner",
            "--no-privileges", "--file", str(payload / DUMP))
        keys = run("psql", "-X", "-w", "-A", "-t", "-v", "ON_ERROR_STOP=1", "-c",
                   "SELECT DISTINCT storage_key FROM venue_images WHERE storage_key IS NOT NULL",
                   capture_output=True, text=True).stdout.splitlines()
        for key in keys:
            if not IMAGE.fullmatch(key):
                raise ValueError("Invalid stored image key")
            shutil.copyfile(regular(images / key), payload / "images" / key)
        files = [payload / DUMP, *sorted((payload / "images").iterdir())]
        manifest = {"format": 1, "createdUtc": datetime.now(timezone.utc).isoformat(),
                    "files": {str(p.relative_to(payload)): digest(p) for p in files}}
        (payload / MANIFEST).write_text(json.dumps(manifest, sort_keys=True) + "\n")
        archive = root / "backup.tar"
        with tarfile.open(archive, "w") as tar:
            for path in [payload / MANIFEST, *files]:
                tar.add(path, arcname=str(path.relative_to(payload)), recursive=False)
        # Publish only a completed encrypted artifact, never overwrite an older backup.
        with tempfile.TemporaryDirectory(dir=out.parent) as encrypted_work:
            cipher = Path(encrypted_work) / "backup.age"
            age("--encrypt", "--recipient", args.recipient, "--output", str(cipher), str(archive))
            cipher.chmod(0o600)
            with cipher.open("rb") as stream:
                os.fsync(stream.fileno())
            checksum = digest(cipher)
            os.link(cipher, out)
        print(f"Encrypted backup SHA256: {checksum}")


def stage(args):
    parent = private_dir(args.destination.parent)
    source = regular(args.backup)
    identity = regular(args.identity)
    if identity.stat().st_mode & 0o077:
        raise ValueError("Restore identity file must be private (0600)")
    if not HEX.fullmatch(args.sha256):
        raise ValueError("Invalid trusted SHA256")
    # Decryption and verification finish before any staged file can be used.
    # No pg_restore or production connection is performed by this command.
    with tempfile.TemporaryDirectory(dir=parent) as temp:
        root = Path(temp)
        cipher = root / "backup.age"
        shutil.copyfile(source, cipher)
        if digest(cipher) != args.sha256:
            raise ValueError("Encrypted artifact checksum mismatch")
        archive = root / "backup.tar"
        age("--decrypt", "--identity", str(identity), "--output", str(archive), str(cipher))
        payload = root / "payload"
        payload.mkdir(mode=0o700)
        (payload / "images").mkdir(mode=0o700)
        names = set()
        with tarfile.open(archive, "r:") as tar:
            for member in tar:
                name = member.name
                if name in names or not member.isfile() or not (name == MANIFEST or allowed(name)):
                    raise ValueError("Invalid or duplicated archive member")
                names.add(name)
                stream = tar.extractfile(member)
                with (payload / name).open("xb") as target:
                    shutil.copyfileobj(stream, target)
                (payload / name).chmod(0o600)
        m = json.loads((payload / MANIFEST).read_text())
        files = m["files"]
        if m["format"] != 1 or not isinstance(files, dict) or DUMP not in files or \
                set(files) | {MANIFEST} != names or any(
                    not allowed(n) or not isinstance(h, str) or not HEX.fullmatch(h) or digest(payload / n) != h
                    for n, h in files.items()):
            raise ValueError("Backup manifest or payload mismatch")
        # Reserve destination exclusively. On copy failure leave no partially
        # usable stage; the temporary decrypted payload is always removed.
        dest = parent / args.destination.name
        dest.mkdir(mode=0o700)
        try:
            shutil.copytree(payload, dest, dirs_exist_ok=True)
        except BaseException:
            shutil.rmtree(dest)
            raise
    print("Verified quarantine files; restore only into an isolated empty database.")


def main():
    os.umask(0o077)
    parser = argparse.ArgumentParser(description=__doc__)
    sub = parser.add_subparsers(dest="command", required=True)
    b = sub.add_parser("backup")
    b.add_argument("--images", required=True, type=Path)
    b.add_argument("--work", required=True, type=Path)
    b.add_argument("--output", required=True, type=Path)
    b.add_argument("--recipient", required=True)
    b.add_argument("--writers-stopped", required=True, action="store_true",
                   help="Confirm all API workers, schedulers and operator writers are stopped")
    s = sub.add_parser("stage")
    s.add_argument("--backup", required=True, type=Path)
    s.add_argument("--identity", required=True, type=Path)
    s.add_argument("--sha256", required=True)
    s.add_argument("--destination", required=True, type=Path)
    args = parser.parse_args()
    try:
        (backup if args.command == "backup" else stage)(args)
    except (OSError, ValueError, KeyError, TypeError, subprocess.CalledProcessError, tarfile.TarError) as exc:
        parser.exit(1, f"Backup operation failed ({type(exc).__name__}); do not release staged data.\n")


if __name__ == "__main__":
    main()
