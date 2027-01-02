"""Synthetic float-versus-byte cache parity check, not a real-world accuracy claim."""
import json
import sys
import subprocess
from pathlib import Path
import numpy as np

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent.parent / "backend" / "ops"))
from precompute_search_embeddings import make_embedder, quantize
from evaluate import eligible, needs_confirmation, text, lexical

# Additional authored paraphrases were not used to choose 85/15 weights or quantizer.
# Still synthetic, English, and not an independent human-labeled dataset.
HELD_OUT = [
    ["Small confidential leadership discussion in Hyderabad for 18 people with video call equipment", "A"],
    ["A shaded lawn near trees in Hyderabad for 85 guests to exchange marriage vows", "B"],
    ["Indoor glittering hotel reception in Hyderabad for 110 guests with a stage and banquet tables", "C"],
    ["A professional camera and portrait backdrop setup in Hyderabad for 8 people", "D"],
    ["Skill development class in Hyderabad for 40 people with desks and teaching aids", "E"],
    ["Open rooftop drinks at dusk in Hyderabad for 55 guests", "F"],
    ["Cake cutting and games for a kid's celebration in Hyderabad for 35 friends and family", "G"],
    ["Ring ceremony with close relatives in Hyderabad for 55 guests", "H"],
    ["Parents-to-be gift celebration in Hyderabad for 25 people", "I"],
    ["An auditorium for a keynote and networking gathering in Hyderabad for 220 people", "J"],
    ["A summer poolside gathering in Hyderabad for 35 people", "K"],
    ["A lush garden ceremony in Secunderabad for 80 guests", "L"],
]

def norm(a):
    a = np.asarray(a,dtype=np.float64)
    return a / np.linalg.norm(a)

def main():
    data = json.loads((HERE/"fixtures.json").read_text())
    embed = make_embedder(Path(sys.argv[1]))
    docs = {v["id"]:norm(embed(text(v))) for v in data["venues"]}
    compressed = {key:norm(np.frombuffer(quantize(vec),dtype=np.int8).astype(np.float64)) for key,vec in docs.items()}
    for name, cases in [("original authored queries",data["ranking"]),("additional authored paraphrases",HELD_OUT)]:
        encoded = subprocess.check_output(["node","--input-type=module","-e",
            "import fs from 'node:fs';import {parseCatalogueBrief} from './src/business/catalogue-brief.ts';"
            "console.log(JSON.stringify(JSON.parse(fs.readFileSync(0,'utf8')).map(([q,target])=>({q,target,...parseCatalogueBrief(q)}))))"],
            input=json.dumps(cases).encode(),cwd=HERE.parent.parent)
        rows=json.loads(encoded)
        float_top=byte_top=agree=no_eligible=0
        max_error=0
        for row in rows:
            query=norm(embed(row["q"]))
            selected=sorted((v for v in data["venues"] if eligible(v,row["fields"])),
                            key=lambda v:(needs_confirmation(v,row["fields"]),v["name"],v["id"]))
            if not selected:
                no_eligible+=1
                agree+=1  # both have the same empty eligible set; count as miss in top1
                print("Empty eligible set:", row["q"], "expected", row["target"])
                continue
            def order(vectors):
                return sorted(selected,key=lambda v:(needs_confirmation(v,row["fields"]),
                    -(0.85*float(query@vectors[v["id"]])+0.15*lexical(row["q"],text(v)))))[:5]
            f,b=order(docs),order(compressed)
            float_top += f[0]["id"]==row["target"]
            byte_top += b[0]["id"]==row["target"]
            agree += f[0]["id"]==b[0]["id"]
            max_error=max(max_error,max(abs(float(query@(docs[v["id"]]-compressed[v["id"]]))) for v in selected))
            assert all(eligible(v,row["fields"]) for v in b)
        print(f"{name}: float top1={float_top}/{len(rows)}, byte top1={byte_top}/{len(rows)}, top1/empty agreement={agree}/{len(rows)}, no eligible={no_eligible}, max cosine error={max_error:.5f}")
        if byte_top < float_top - 1: raise AssertionError("Material cache ranking degradation")
    print("384 signed bytes per venue; 512 base64 chars; no ineligible fixture ranked.")
if __name__=="__main__":main()
