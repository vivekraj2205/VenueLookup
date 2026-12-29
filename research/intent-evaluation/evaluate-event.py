"""Offline holdout diagnostic for the exact quantized event suggestion vectors.
No threshold tuning on this set; compare to browser and report abstentions.
"""
import base64, json, statistics, subprocess, sys, time
from pathlib import Path
import numpy as np
ROOT=Path(__file__).resolve().parents[2]
sys.path.insert(0,str(ROOT/'backend/ops'))
from precompute_search_embeddings import make_embedder
rows=json.loads((Path(__file__).parent/'event-holdout.json').read_text())
prototypes=json.loads((ROOT/'src/business/event-prototypes.json').read_text())
embed=make_embedder(Path(sys.argv[1]))
vectors=np.array([np.frombuffer(base64.b64decode(x['embedding']['vector']),dtype=np.int8) for x in prototypes],dtype=np.float64)
vectors/=np.linalg.norm(vectors,axis=1,keepdims=True)
scores=[]; times=[]
for r in rows:
    t=time.perf_counter()
    q=embed(r['text']); q=q/np.linalg.norm(q)
    scores.append(np.clip(vectors@q,-1,1).tolist()); times.append((time.perf_counter()-t)*1000)
# Use the actual TypeScript parser, confidence gate, and classifier.
js="""import fs from 'node:fs';
import {parseCatalogueBrief} from './src/business/catalogue-brief.ts';
import {canSuggestEvent,eventFromScores} from './src/business/intent-suggestion.ts';
const rows=JSON.parse(fs.readFileSync(0,'utf8'));
console.log(JSON.stringify(rows.map(({text,expected,scores})=>{
const event=parseCatalogueBrief(text).fields.event;
return {text,expected,event,suggestion:canSuggestEvent(text,event)?eventFromScores(scores)??'':''};
})));"""
evaluated=json.loads(subprocess.run(['node','--experimental-strip-types','--input-type=module','-e',js],text=True,capture_output=True,check=True,cwd=ROOT,input=json.dumps([{**r,'scores':s} for r,s in zip(rows,scores)])).stdout)
suggestions=[r for r in evaluated if r['suggestion']]
print(json.dumps({'rows':len(rows),'baseline_exact':sum(r['event']==r['expected'] for r in evaluated),
  'suggestions':len(suggestions),'correct_suggestions':sum(r['suggestion']==r['expected'] for r in suggestions),
  'wrong_suggestions':sum(r['suggestion']!=r['expected'] for r in suggestions),
  'wrong_suggestion_rows':[r for r in suggestions if r['suggestion']!=r['expected']],
  'abstained_or_explicit':len(rows)-len(suggestions),'median_cpu_embedding_ms':statistics.median(times)},indent=2))
