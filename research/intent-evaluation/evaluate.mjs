// Offline synthetic benchmark. No customer descriptions or model traffic.
import fs from 'node:fs';
import { parseCatalogueBrief } from '../../src/business/catalogue-brief.ts';
const fixtures=JSON.parse(fs.readFileSync(new URL('./briefs.json',import.meta.url),'utf8'));
const counts={},failures=[];
for(const f of fixtures){
  const parsed=parseCatalogueBrief(f.text);
  for(const [field,expected] of Object.entries(f.expected)){
    const actual=parsed.fields[field];
    const normalize=x=>Array.isArray(x)?[...x].sort():x;
    const pass=JSON.stringify(normalize(actual))===JSON.stringify(normalize(expected));
    const r=counts[field]??={correct:0,total:0,wrongHardValue:0};r.total++;r.correct+=Number(pass);
    if(!pass){
      // A nonempty wrong value can exclude genuinely eligible records. Missing
      // values are a distinct recall/clarification problem rather than proof of fit.
      if(Array.isArray(actual)?actual.some(v=>!expected.includes(v)):actual!==''&&actual!=='UNSPECIFIED'&&actual!==false)r.wrongHardValue++;
      failures.push({id:f.id,field,expected,actual});
    }
  }
}
const totals=Object.values(counts).reduce((a,r)=>({correct:a.correct+r.correct,total:a.total+r.total,wrongHardValue:a.wrongHardValue+r.wrongHardValue}),{correct:0,total:0,wrongHardValue:0});
console.log(JSON.stringify({fixtures:fixtures.length,totals,perField:counts,failures},null,2));
