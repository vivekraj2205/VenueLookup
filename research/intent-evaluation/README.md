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

## Local event-type suggestions (December 29)

The opt-in semantic build now uses the **same pinned browser MiniLM model** for a
different job: suggesting a missing event category. The 25 public taxonomy
prototypes in `event-prototypes.json` are precomputed and quantized with the
existing model-cache functions; the browser verifies each text digest and model
key before scoring. No new model asset or external inference call is required.

`generate-prototypes.py PATH_TO_STAGED_ASSETS` regenerates
`src/business/event-prototypes.json` with Python ONNX Runtime and Tokenizers.
`evaluate-event.py PATH_TO_STAGED_ASSETS` runs the exact quantized-vector
classification and actual TypeScript parser/gate against the 30 labelled
synthetic prompts in `event-holdout.json`. Set up the existing offline Python
embedding dependencies (see semantic-search docs). The threshold 0.30 and
top-two distinct class margin 0.06 were chosen on the separate exploratory
development corpus; they are neither probabilities nor evidence of venue fit.
No threshold change was made using this held-out set.

Results: 13/30 exact baseline event labels (including correct blanks),
13 suggestions, 11 correct, 2 wrong (both incorrectly suggested Private
Party for unspecified occasions). Median CPU embedding time 25.3 ms on the
development computer. In a real browser using the pinned ONNX assets, cold
event inference took 3.1 s and warmed inference 253 ms; actual device/network
performance varies. Because the model can be wrong, accepting a suggestion
is an explicit customer action; it never silently becomes a hard SQL filter.
No model suggestion is offered for a known event or an ambiguous/negative
brief. If unavailable, customers can still edit the fields or search normally.
This is not a full language-model entity extractor nor a real-world accuracy
estimate. Exact numeric, currency, location and amenity criteria remain
deterministic; the SQL backend validates the reviewed filters.

The parser supports independently scoped requirements such as
`Board meeting in Austin, TX for 15 guests; a pool is required and parking is optional`.
Ambiguous lists are still conservatively reviewed. The existing 54-prompt
benchmark has 169/195 exact labelled fields, 26 omissions and no observed wrong
non-empty labelled hard values (synthetic diagnostic only). Supplementary
paired tests cover mandatory/optional/negated amenities and conflicting mentions.
Unverified food, A/V, DJ, activities are displayed through the shortlist and pending draft selection. V20 allows eight fixed confirmation labels to be explicitly saved in a private draft and separately consented internal review. An unresolved label blocks CHECKED; owners never receive these labels. This changes persistence, not search accuracy or verified venue fit.
