# US intent-extraction baseline (synthetic, Dec 29)

Run `node --experimental-strip-types research/intent-evaluation/evaluate.mjs` from the repository root. The 54 authored US briefs include the reported Florida regression (no identity data), explicit cities/states, aliases, ambiguous counts, optional/negative requirements, and exact USD budgets. Only labelled fields are scored; missing fields in a fixture are not assertions. This is a diagnostic baseline, not a test set independent of the implementation or an estimate of real customer accuracy.

Latest deterministic parser baseline: **166/195 labelled fields correct (85.1%)**, 29 omissions and **0 observed incorrect nonempty hard values** under this fixture metric. The optional-pool case initially produced an incorrect hard filter; conservative uncertainty handling now abstains rather than filtering it. Abstention can still miss genuine requirements.

| Field | Correct / labelled |
| --- | ---: |
| State | 52 / 54 |
| City | 27 / 29 |
| Guest count | 32 / 39 |
| Event type | 16 / 30 |
| Amenities | 16 / 20 |
| Layout | 7 / 7 |
| USD maximum | 13 / 13 |
| Outside catering | 2 / 2 |
| Setting | 1 / 1 |

Event understanding is the largest gap; spelled counts, city-first phrasing and scoped preferences also need work. The benchmark does not score unsupported requirement retention, per-field precision/recall across all possible unlabelled fields, actual venue rank, availability, or latency. It must not be used to claim 85% end-to-end match accuracy.

Next evaluate a compact, commercially permitted local intent model with a separate held-out set, compare extraction precision/recall and latency, and surface model suggestions for user review before they become hard SQL filters. Keep exact location/count/currency validation and eligibility constraints independent of learned suggestions. No user descriptions, contact details, or venue facts are learned automatically; feedback is subject to explicit privacy and offline evaluation.
