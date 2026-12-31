#!/usr/bin/env python3
"""Compare the same pre-labelled candidate pool, before/after contrast and tier handling."""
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
data = json.loads(Path(__file__).with_name("ranking-contrast-holdout.json").read_text())
def node(code, data):
    return json.loads(subprocess.run(["node","--input-type=module","-e",code], cwd=root,
                         input=json.dumps(data),text=True,capture_output=True,check=True).stdout)
positive = node("""
import fs from 'node:fs';
import {positiveRankingText} from './src/business/catalogue-rank.ts';
console.log(JSON.stringify(JSON.parse(fs.readFileSync(0,'utf8')).map(positiveRankingText)));
""", [b["text"] for b in data["briefs"]])
embed = cache.make_embedder(Path(sys.argv[1]))
def normalized(v):
    return v / np.linalg.norm(v)
vectors = np.stack([normalized(np.frombuffer(cache.quantize(embed(c["text"])),dtype=np.int8).astype(float)) for c in data["candidates"]])
cases=[]
for brief, clean in zip(data["briefs"],positive,strict=True):
    def scores(text):
        return np.clip(vectors @ normalized(np.asarray(embed(text),dtype=float)), -1, 1).tolist()
    cases.append({"query":brief["text"],"clean":clean,"before":scores(brief["text"]),"after":scores(clean),
                  "candidates":[{"match":{"venueId":c["id"],"needsConfirmation":c["id"] in brief["unknown"]},"relevanceText":c["text"]} for c in data["candidates"]]})
ranks=node("""
import fs from 'node:fs';
import {rankCatalogueCandidates as old,rankCatalogueSections as revised} from './src/business/catalogue-rank.ts';
const ids=rows=>rows.map(row=>row.venueId);
console.log(JSON.stringify(JSON.parse(fs.readFileSync(0,'utf8')).map(r=>{
 const before=old(r.query,r.candidates,r.before);
 const after=revised(r.query,r.candidates,r.after);
 const fallback=revised(r.query,r.candidates);
 return {before:{matches:ids(before.filter(x=>!x.needsConfirmation)),uncertain:ids(before.filter(x=>x.needsConfirmation))},
 after:{matches:ids(after.matches),uncertain:ids(after.uncertain)},
 fallback:{matches:ids(fallback.matches),uncertain:ids(fallback.uncertain)}};
})));
""",cases)
totals={mode:dict(confirmedUsefulTop1=0,confirmedUsefulTop5=0,unknownUsefulVisible=0,rejectedPreferenceFirst=0,rejectedPreferenceInConfirmedTop5=0,rejectedPreferenceInUncertain=0) for mode in ["before","after","fallback"]}
rows=[]
for brief, clean, rank in zip(data["briefs"],positive,ranks,strict=True):
    useful=set(brief["useful"])-set(brief["unknown"])
    uncertain=set(brief["useful"]) & set(brief["unknown"])
    for mode, t in totals.items():
        confirmed=rank[mode]["matches"]; other=rank[mode]["uncertain"]
        assert not set(confirmed)&set(brief["unknown"])
        assert set(other)<=set(brief["unknown"])
        t["confirmedUsefulTop1"]+=int(bool(confirmed and confirmed[0] in useful))
        t["confirmedUsefulTop5"]+=int(bool(set(confirmed)&useful))
        t["unknownUsefulVisible"]+=int(bool(set(other)&uncertain))
        t["rejectedPreferenceFirst"]+=int(bool(confirmed and confirmed[0] in brief["avoid"]))
        t["rejectedPreferenceInConfirmedTop5"]+=len(set(confirmed)&set(brief["avoid"]))
        t["rejectedPreferenceInUncertain"]+=len(set(other)&set(brief["avoid"]))
    rows.append({"id":brief["id"],"positiveText":clean,**rank})
print(json.dumps({"queries":len(rows),"withConfirmedUseful":sum(bool(set(b["useful"])-set(b["unknown"])) for b in data["briefs"]),"withUnknownUseful":sum(bool(set(b["useful"])&set(b["unknown"])) for b in data["briefs"]),"metrics":totals,"rows":rows},indent=2))
