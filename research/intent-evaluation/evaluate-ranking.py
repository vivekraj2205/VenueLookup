#!/usr/bin/env python3
"""Offline diagnostic of current exact JS ranking and pinned model, no venue data or API calls."""
import importlib.util
import json
from pathlib import Path
import subprocess
import sys

import numpy as np

sys.dont_write_bytecode = True
root = Path(__file__).resolve().parents[2]
spec = importlib.util.spec_from_file_location("cache", root / "backend/ops/precompute_search_embeddings.py")
cache = importlib.util.module_from_spec(spec)
spec.loader.exec_module(cache)
data = json.loads(Path(__file__).with_name("ranking-holdout.json").read_text())
embed = cache.make_embedder(Path(sys.argv[1]))

def normalized(vector):
    return vector / np.linalg.norm(vector)

# Production cached-venue path quantizes candidate vectors, not the query.
venues = {c["id"]: normalized(np.frombuffer(cache.quantize(embed(c["text"])), dtype=np.int8).astype(float))
          for c in data["candidates"]}
cases = []
for brief in data["briefs"]:
    q = normalized(np.asarray(embed(brief["text"]), dtype=float))
    candidates = [{"match": {"venueId": c["id"], "needsConfirmation": c["id"] in brief["unknown"]},
                   "relevanceText": c["text"]} for c in data["candidates"]]
    scores = [float(np.clip(q @ venues[c["id"]], -1, 1)) for c in data["candidates"]]
    cases.append({"id":brief["id"],"query":brief["text"],"candidates":candidates,"scores":scores})
code = """
import fs from 'node:fs';
import { rankCatalogueCandidates as rank } from './src/business/catalogue-rank.ts';
const rows = JSON.parse(fs.readFileSync(0,'utf8'));
console.log(JSON.stringify(rows.map(r=>({
  id:r.id, lexical:rank(r.query,r.candidates).map(x=>x.venueId),
  hybrid:rank(r.query,r.candidates,r.scores).map(x=>x.venueId)
}))));
"""
ranks = json.loads(subprocess.run(["node", "--input-type=module", "-e", code], cwd=root,
                                 input=json.dumps(cases), text=True, capture_output=True, check=True).stdout)
totals = {mode: {"top1Useful": 0, "top5Useful": 0, "reciprocalRankSum": 0.0, "unknownBeforeConfirmed": 0, "unknownUsefulTop5": 0}
          for mode in ("lexical", "hybrid")}
results = []
for brief, rank in zip(data["briefs"], ranks, strict=True):
    assert brief["id"] == rank["id"]
    for mode, total in totals.items():
        ordered = rank[mode]
        # Unknown fit cannot be "actionable useful" merely because the description matches.
        useful = set(brief["useful"]) - set(brief["unknown"])
        first = next((idx + 1 for idx, value in enumerate(ordered) if value in useful), None)
        total["top1Useful"] += int(first == 1)
        total["top5Useful"] += int(first is not None)
        total["unknownUsefulTop5"] += int(bool(set(brief["useful"]) & set(brief["unknown"]) & set(ordered)))
        total["reciprocalRankSum"] += 1/first if first else 0
        seen_unknown = False
        for value in ordered:
            if value in brief["unknown"]:
                seen_unknown = True
            elif seen_unknown:
                total["unknownBeforeConfirmed"] += 1
    results.append({"id":brief["id"],"usefulConfirmed":sorted(set(brief["useful"])-set(brief["unknown"])),
                    "unknown":brief["unknown"],"lexical":rank["lexical"],"hybrid":rank["hybrid"]})
for total in totals.values():
    total["meanReciprocalRank"] = round(total.pop("reciprocalRankSum") / len(results),4)
print(json.dumps({"queries":len(results),"queriesWithConfirmedUseful":sum(bool(r["usefulConfirmed"]) for r in results),"candidatesPerQuery":len(data["candidates"]),
                  "scores":totals,"results":results},indent=2))
