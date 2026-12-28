#!/usr/bin/env python3
"""Offline bounded public catalogue embedding cache. No inference network calls.

Run against an independently authorized PostgreSQL database using TLS verify-full.
The default is read-only; --apply publishes only still-current approved text.
Never pass passwords on command lines or put exports/model assets in Git.
"""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import uuid

MODEL_KEY = "minilm-l6-v2-q8-128-i8-v1"
ASSETS = {
    "tokenizer.json": "da0e79933b9ed51798a3ae27893d3c5fa4a201126cef75586296df9b4d2c62a0",
    "model_quantized.onnx": "afdb6f1a0e45b715d0bb9b11772f032c399babd23bfc31fed1c170afc848bdb1",
}

def digest(text):
    return hashlib.sha256(text.encode("utf-8")).hexdigest()

def valid_vector(raw):
    return len(raw) == 384 and 128 not in raw and any(x in (127, 129) for x in raw)

def quantize(vector):
    import numpy as np
    array = np.asarray(vector, dtype=np.float64)
    if array.shape != (384,) or not np.isfinite(array).all():
        raise ValueError("Invalid embedding shape/values")
    peak = np.max(np.abs(array))
    if peak <= 0:
        raise ValueError("Zero vector")
    result = np.rint(array / peak * 127).astype(np.int8).tobytes()
    if not valid_vector(result):
        raise ValueError("Invalid quantized vector")
    return result

def make_embedder(directory):
    import numpy as np
    import onnxruntime as ort
    from tokenizers import Tokenizer
    for filename, expected in ASSETS.items():
        with (directory / filename).open("rb") as stream:
            if hashlib.file_digest(stream, "sha256").hexdigest() != expected:
                raise ValueError("Pinned model asset integrity mismatch: " + filename)
    tokenizer = Tokenizer.from_file(str(directory / "tokenizer.json"))
    tokenizer.enable_truncation(max_length=128)
    ort.disable_telemetry_events()
    options = ort.SessionOptions()
    options.intra_op_num_threads = 2
    options.inter_op_num_threads = 1
    session = ort.InferenceSession(str(directory / "model_quantized.onnx"), sess_options=options,
                                   providers=["CPUExecutionProvider"])
    def embed(text):
        enc = tokenizer.encode(text)
        inputs = {key: np.array([value], dtype=np.int64) for key, value in
                  (("input_ids", enc.ids), ("attention_mask", enc.attention_mask), ("token_type_ids", enc.type_ids))}
        hidden = session.run(["last_hidden_state"], inputs)[0]
        mask = inputs["attention_mask"][..., None]
        return ((hidden * mask).sum(axis=1) / mask.sum(axis=1))[0]
    return embed

def checked_environment():
    if (os.environ.get("PGSSLMODE") != "verify-full" or not os.environ.get("PGHOST")
            or any(value in os.environ.get("PGHOST", "") for value in ("/", ",", " "))
            or not os.environ.get("PGUSER") or not re.fullmatch(r"[A-Za-z0-9_-]{1,63}", os.environ.get("PGDATABASE", ""))
            or not Path(os.environ.get("PGSSLROOTCERT", "/nonexistent")).is_file()
            or os.environ.get("PGSERVICE") or os.environ.get("PGSERVICEFILE")):
        raise ValueError("Explicit PGHOST, PGUSER, PGDATABASE and PGSSLMODE=verify-full/PGSSLROOTCERT required")

def psql(sql):
    checked_environment()
    result = subprocess.run(["psql", "-X", "-qAt", "-v", "ON_ERROR_STOP=1"],
                            input=sql, text=True, capture_output=True, check=False)
    if result.returncode:
        raise RuntimeError("PostgreSQL command failed; inspect the authorized database separately (no records or credentials printed)")
    return result.stdout

def rows(after, limit):
    # The only text read is already exposed by approved public listing details.
    after = str(uuid.UUID(str(after)))
    return [json.loads(line) for line in psql(f"""
SELECT json_build_object('id', v.id, 'text', v.venue_type || '. ' || LEFT(v.description,1000),
    'model', e.model_key, 'sha', e.text_sha256, 'vector', encode(e.vector_i8,'hex'))
FROM venues v LEFT JOIN venue_search_embeddings e ON e.venue_id=v.id
WHERE v.status='APPROVED' AND v.id > '{after}'::uuid
ORDER BY v.id LIMIT {int(limit)};
""").splitlines() if line]

def is_current(row):
    try:
        return row["model"] == MODEL_KEY and row["sha"] == digest(row["text"]) and valid_vector(bytes.fromhex(row["vector"]))
    except (KeyError, ValueError, TypeError):
        return False

def publish(prepared):
    # Strict hex/UUID fields only in COPY; exact current listing text matched inside
    # the same transaction while locked, so changes concurrent with computation fail closed.
    parts = []
    for row, vector in prepared:
        if not valid_vector(vector):
            raise ValueError("Invalid cache input")
        parts.append(",".join([str(uuid.UUID(row["id"])), digest(row["text"]),
                              row["text"].encode("utf-8").hex(), vector.hex()]))
    if not parts:
        return 0
    result = psql("""BEGIN;
CREATE TEMP TABLE incoming(id uuid PRIMARY KEY, sha char(64), texthex text, vectorhex text) ON COMMIT DROP;
COPY incoming FROM STDIN WITH (FORMAT csv);
""" + "\n".join(parts) + "\n\\.\n" + f"""
WITH matching AS MATERIALIZED (
  SELECT v.id, i.sha, decode(i.vectorhex,'hex') AS vector
  FROM incoming i JOIN venues v ON v.id=i.id
  WHERE v.status='APPROVED'
    AND convert_to(v.venue_type || '. ' || LEFT(v.description,1000),'UTF8')=decode(i.texthex,'hex')
  ORDER BY v.id FOR UPDATE OF v
), changed AS (
  INSERT INTO venue_search_embeddings(venue_id,model_key,text_sha256,vector_i8)
  SELECT id,'{MODEL_KEY}',sha,vector FROM matching
  ON CONFLICT(venue_id) DO UPDATE SET model_key=EXCLUDED.model_key,
      text_sha256=EXCLUDED.text_sha256,vector_i8=EXCLUDED.vector_i8,computed_at=now()
  RETURNING venue_id
)
SELECT count(*) FROM changed;
COMMIT;
""")
    return int(result.strip())

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("model_dir", type=Path)
    parser.add_argument("--after", type=uuid.UUID, default=uuid.UUID(int=0))
    parser.add_argument("--limit", type=int, default=100)
    parser.add_argument("--apply", action="store_true", help="Explicitly publish current vectors; otherwise dry run")
    args = parser.parse_args()
    if not 1 <= args.limit <= 200:
        parser.error("--limit must be 1–200")
    batch = rows(args.after, args.limit)
    missing = [row for row in batch if not is_current(row)]
    embed = make_embedder(args.model_dir) if missing else None
    prepared = [(row, quantize(embed(row["text"]))) for row in missing]
    written = publish(prepared) if args.apply else 0
    print(json.dumps({"approved_rows":len(batch),"already_current":len(batch)-len(missing),
                      "prepared":len(prepared),"written":written,"apply":args.apply,
                      "next_after":batch[-1]["id"] if len(batch)==args.limit else None}))
if __name__ == "__main__":
    main()
