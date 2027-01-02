"""Offline synthetic ranking evaluation, never imported by the public app.

Only execute with locally staged, SHA-verified model assets. No network requests
or customer data. Requires Node 24, Python, numpy, onnxruntime and tokenizers.
"""
import argparse
import hashlib
import json
from pathlib import Path
import re
import resource
import statistics
import subprocess
import time

import numpy as np
import onnxruntime as ort
from tokenizers import Tokenizer

HERE = Path(__file__).resolve().parent
ASSETS = {
    "tokenizer.json": "da0e79933b9ed51798a3ae27893d3c5fa4a201126cef75586296df9b4d2c62a0",
    "model_quantized.onnx": "afdb6f1a0e45b715d0bb9b11772f032c399babd23bfc31fed1c170afc848bdb1",
}

def digest(path):
    with path.open("rb") as file:
        return hashlib.file_digest(file, "sha256").hexdigest()

def eligible(venue, fields):
    """Fixture mirror of current SQL; intentionally not an API integration test."""
    if (not fields["city"] or not fields["guests"]
        or venue["city"].casefold() != fields["city"].casefold()
        or venue["capacity"] < int(fields["guests"])
        or fields["event"] and fields["event"] != venue["event"]
        or fields["space"] and fields["space"] != venue["space"]
        or not set(fields["amenities"]) <= set(venue["amenities"])):
        return False
    cap = venue.get(fields["layout"].lower())
    return ((cap is None or cap >= int(fields["guests"]))
        and not (fields["outsideCateringRequired"] and venue["catering"] == "NOT_ALLOWED"))

def needs_confirmation(venue, fields):
    return ((fields["layout"] != "UNSPECIFIED" and venue.get(fields["layout"].lower()) is None)
        or fields["outsideCateringRequired"] and venue["catering"] in ("UNKNOWN", "CONDITIONAL"))

def text(venue):
    return f'{venue["event"]}. {venue["description"]}'

def lexical(query, document):
    tokens = lambda value: set(re.findall(r"[a-z]+", value.lower()))
    return len(tokens(query) & tokens(document)) / max(1, len(tokens(document)))

def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("model_dir", type=Path)
    args = parser.parse_args()
    for name, expected in ASSETS.items():
        if digest(args.model_dir / name) != expected:
            raise ValueError(f"Asset hash mismatch: {name}")
    fixtures = json.loads((HERE / "fixtures.json").read_text())
    rows = json.loads(subprocess.check_output(["node", str(HERE / "parse.mjs")]))
    venues = fixtures["venues"]
    start = time.perf_counter()
    ort.disable_telemetry_events()
    opts = ort.SessionOptions()
    opts.intra_op_num_threads = 2
    opts.inter_op_num_threads = 1
    session = ort.InferenceSession(str(args.model_dir / "model_quantized.onnx"), sess_options=opts,
                                   providers=["CPUExecutionProvider"])
    tokenizer = Tokenizer.from_file(str(args.model_dir / "tokenizer.json"))
    tokenizer.enable_truncation(max_length=128)
    load_ms = (time.perf_counter() - start) * 1000

    def embed(value):
        encoded = tokenizer.encode(value)
        feeds = {key: np.array([val], dtype=np.int64) for key, val in (
            ("input_ids", encoded.ids), ("attention_mask", encoded.attention_mask),
            ("token_type_ids", encoded.type_ids))}
        hidden = session.run(["last_hidden_state"], feeds)[0]
        mask = feeds["attention_mask"][..., None]
        pooled = (hidden * mask).sum(axis=1) / mask.sum(axis=1)
        result = (pooled / np.linalg.norm(pooled, axis=1, keepdims=True))[0]
        if result.shape != (384,) or not np.isfinite(result).all():
            raise ValueError("Invalid embedding")
        return result

    embeddings = {v["id"]: embed(text(v)) for v in venues}
    ranks = {method: [] for method in ("baseline5", "lexical", "semantic5", "semantic_all", "hybrid_all")}
    elapsed = []
    failures = []
    safety_passed = 0
    for row in rows:
        fields = row["fields"]
        candidates = sorted((v for v in venues if eligible(v, fields)),
                            key=lambda v: (needs_confirmation(v, fields), v["name"], v["id"]))
        if "target" not in row:
            errors = []
            if "eligible" in row and sorted(v["id"] for v in candidates) != sorted(row["eligible"]):
                errors.append("eligible")
            if "confirmation" in row and sorted(v["id"] for v in candidates if needs_confirmation(v, fields)) != sorted(row["confirmation"]):
                errors.append("confirmation")
            if row.get("invalid") and fields["city"] and fields["guests"]:
                errors.append("invalid")
            if row.get("review") and not any("Exclusions" in n or "clarification" in n for n in row["notes"]):
                errors.append("review")
            if row.get("budget") and not any("Budget is not filtered" in n for n in row["notes"]):
                errors.append("budget")
            if errors:
                failures.append((row["q"], errors))
            else:
                safety_passed += 1
            continue
        before = time.perf_counter()
        query = embed(row["q"])
        elapsed.append((time.perf_counter()-before)*1000)
        score = lambda v: float(query @ embeddings[v["id"]])
        ordered = {
            "baseline5": candidates[:5],
            "lexical": sorted(candidates, key=lambda v: (needs_confirmation(v, fields), -lexical(row["q"], text(v))))[:5],
            "semantic5": sorted(candidates[:5], key=lambda v: (needs_confirmation(v, fields), -score(v))),
            "semantic_all": sorted(candidates, key=lambda v: (needs_confirmation(v, fields), -score(v)))[:5],
            "hybrid_all": sorted(candidates, key=lambda v: (needs_confirmation(v, fields), -(0.85*score(v)+0.15*lexical(row["q"], text(v)))))[:5],
        }
        for method, result in ordered.items():
            ids = [v["id"] for v in result]
            if len(ids) != len(set(ids)) or not all(eligible(v, fields) for v in result):
                raise AssertionError("Ranking violated eligibility")
            ranks[method].append(ids.index(row["target"])+1 if row["target"] in ids else 0)
        if not ranks["semantic_all"][-1] == 1:
            print("semantic miss:", row["target"], row["q"], "top:", [v["id"] for v in ordered["semantic_all"]])
    for method, values in ranks.items():
        print(f"{method}: top1={sum(i==1 for i in values)}/{len(values)} top5={sum(i>0 for i in values)}/{len(values)} MRR={statistics.mean(1/i if i else 0 for i in values):.3f}")
    print(f"safety: {safety_passed}/{len(fixtures['safety'])}; zero ranked ineligible fixtures")
    print(f"CPU load={load_ms:.0f}ms, median query={statistics.median(elapsed):.1f}ms, max={max(elapsed):.1f}ms, peak RSS={resource.getrusage(resource.RUSAGE_SELF).ru_maxrss} KiB; ort={ort.__version__}")
    if failures:
        raise AssertionError(failures)

if __name__ == "__main__":
    main()
