import fs from 'node:fs'
import {parseCatalogueBrief} from '../../src/business/catalogue-brief.ts'
const fixtures=JSON.parse(fs.readFileSync(new URL(process.argv[2]||'./acceptance-holdout.json',import.meta.url),'utf8'))
let exact=0,total=0,wrongHard=0,omissions=0,failures=[]
for(const f of fixtures){
 const p=parseCatalogueBrief(f.text)
 for(const [field,expected] of Object.entries(f.expected)){
  total++
  const actual=field==='confirmationNeeds'?p.confirmationNeeds:field==='eventDateHint'?p.eventDateHint??null:p.fields[field]
  const normalize=x=>Array.isArray(x)?[...x].sort():x
  if(JSON.stringify(normalize(actual))===JSON.stringify(normalize(expected))){exact++;continue}
  const hard=!['eventDateHint','confirmationNeeds'].includes(field)
  const wrong=hard&&(Array.isArray(actual)?actual.some(x=>!expected.includes(x)):actual!==''&&actual!=='UNSPECIFIED'&&actual!==false)
  wrongHard+=Number(wrong);omissions+=Number(!wrong)
  failures.push({id:f.id,field,expected,actual,wrongHard:wrong})
 }
}
console.log(JSON.stringify({fixtures:fixtures.length,exact,total,wrongHard,otherMismatch:omissions,failures},null,2))
if(wrongHard>0||(process.argv.includes('--strict')&&failures.length>0))process.exitCode=1
