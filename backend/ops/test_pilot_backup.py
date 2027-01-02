import argparse
import hashlib
import io
import json
import os
from pathlib import Path
import shutil
import tarfile
import tempfile
import unittest
from unittest.mock import patch

import pilot_backup as backup


class StageTests(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.root = Path(self.tmp.name)
        self.source = self.root / "cipher"
        self.dest = self.root / "quarantine"
        self.identity = self.root / "identity"
        self.identity.write_text("synthetic identity")
        self.identity.chmod(0o600)
        self.data = b"synthetic dump"
        self.image = "images/01234567-89ab-cdef-0123-456789abcdef.png"

    def archive(self, files, manifest=None):
        manifest = manifest if manifest is not None else {
            "format": 1, "files": {n: hashlib.sha256(v).hexdigest() for n, v in files}
        }
        with tarfile.open(self.source, "w") as tar:
            for name, data in [(backup.MANIFEST, json.dumps(manifest).encode()), *files]:
                member = tarfile.TarInfo(name)
                member.size = len(data)
                tar.addfile(member, io.BytesIO(data))

    def stage(self, checksum=None):
        # Unit-test archive validation independently of age; real encryption is
        # rehearsed with a temporary key and PostgreSQL in the operator guide.
        with patch.object(backup, "age", side_effect=lambda *args: shutil.copyfile(
                args[5], args[4])):
            backup.stage(argparse.Namespace(destination=self.dest, backup=self.source, identity=self.identity,
                                           sha256=checksum or backup.digest(self.source)))

    def test_valid_archive(self):
        self.archive([(backup.DUMP, self.data), (self.image, b"image")])
        self.stage()
        self.assertEqual((self.dest / backup.DUMP).read_bytes(), self.data)
        self.assertEqual((self.dest / self.image).read_bytes(), b"image")
        self.assertEqual(os.stat(self.dest).st_mode & 0o777, 0o700)

    def test_checksum_mismatch(self):
        self.archive([(backup.DUMP, self.data)])
        with self.assertRaises(ValueError):
            self.stage("0" * 64)
        self.assertFalse(self.dest.exists())

    def test_payload_mismatch(self):
        self.archive([(backup.DUMP, self.data)], {"format": 1, "files": {backup.DUMP: "0" * 64}})
        with self.assertRaises(ValueError):
            self.stage()
        self.assertFalse(self.dest.exists())

    def test_traversal(self):
        self.archive([(backup.DUMP, self.data), ("../escape", b"bad")])
        with self.assertRaises(ValueError):
            self.stage()
        self.assertFalse(self.dest.exists())
        self.assertFalse((self.root / "escape").exists())

    def test_duplicate_member(self):
        self.archive([(backup.DUMP, self.data), (backup.DUMP, b"bad")])
        with self.assertRaises(ValueError):
            self.stage()
        self.assertFalse(self.dest.exists())

    def test_symlink_member(self):
        self.archive([(backup.DUMP, self.data)])
        with tarfile.open(self.source, "a") as tar:
            link = tarfile.TarInfo(self.image)
            link.type = tarfile.SYMTYPE
            link.linkname = "../database.dump"
            tar.addfile(link)
        with self.assertRaises(ValueError):
            self.stage()
        self.assertFalse(self.dest.exists())

    def test_no_overwrite(self):
        self.archive([(backup.DUMP, self.data)])
        self.dest.mkdir()
        (self.dest / "sentinel").write_text("keep")
        with self.assertRaises(FileExistsError):
            self.stage()
        self.assertEqual((self.dest / "sentinel").read_text(), "keep")


if __name__ == "__main__":
    unittest.main()
