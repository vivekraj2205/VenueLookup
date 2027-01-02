import { readFileSync } from 'node:fs'
import { parseCatalogueBrief } from '../../src/business/catalogue-brief.ts'
const data = JSON.parse(readFileSync(new URL('fixtures.json', import.meta.url), 'utf8'))
// Fixture-only adapter, NOT a substitute for the authoritative SQL integration tests.
const rows = [...data.ranking.map(([q, target]) => ({q,target})), ...data.safety]
console.log(JSON.stringify(rows.map(row => ({ ...row, ...parseCatalogueBrief(row.q) }))))
