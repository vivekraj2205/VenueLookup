# Offline semantic-search feasibility gate

**Status:** research experiment, not a deployed or integrated AI feature. No inference endpoint,
new runtime dependency, model asset or customer record is added to the application.
All names and descriptions in the fixtures are invented, not real venue inventory.

## Method

- Node invokes the actual browser `parseCatalogueBrief`. The fixture adapter mirrors
  approved catalogue eligibility and confirmation ordering; it does **not** call
  PostgreSQL or prove the SQL implementation. The existing HTTP integration tests
  remain authoritative for that implementation.
- 34 English paraphrase queries specify one preferred fixture venue each; 20 separate
  guard cases check explicit capacity, layout, policies, city, invalid input,
  uncertainty and unsupported budget. This is a small authored feasibility set, not
  an independent validation set or production accuracy estimate.
- Compare the existing alphabetical shortlist capped at five; lexical overlap on the
  whole eligible fixture set; semantic reranking of only the first five; semantic
  reranking of all eligible fixtures; and a fixed 85% cosine / 15% lexical hybrid.
  Every method preserves checked-before-needs-confirmation order, excludes
  known incompatible candidates and returns at most five. Unknowns stay unknown.
  MRR is mean reciprocal rank, with a missing target scored zero.
- Use one CPU-local, quantized [MiniLM model](https://huggingface.co/Xenova/all-MiniLM-L6-v2/tree/cb3d680149bf9a3209564e1b27ab3bb355b65707)
  (Apache-2.0, 384 dimensions), with mean pooling over attention-mask tokens and
  L2 normalization. The [original model card](https://huggingface.co/sentence-transformers/all-MiniLM-L6-v2)
  describes intended semantic retrieval usage. No fine-tuning, remote inference or
  generated venue facts. Candidate descriptions are embedded once.

## Reproduce locally (isolated research environment)

Node 24 and Python 3.12. Create a disposable virtual environment outside the web
app. Tested direct library versions below; these are **not** production dependencies.
Recheck dependency advisories before reusing them. On 2026-12-28 OSV returned no advisories for these three direct pinned versions; this is not a full transitive or browser-runtime audit.

```sh
python -m venv /tmp/venue-eval-venv
. /tmp/venue-eval-venv/bin/activate
python -m pip install onnxruntime==1.32.0 tokenizers==0.22.2 numpy==2.5.5
mkdir -p /tmp/venue-model-assets
BASE=https://huggingface.co/Xenova/all-MiniLM-L6-v2/resolve/cb3d680149bf9a3209564e1b27ab3bb355b65707
curl --fail --location "$BASE/tokenizer.json" -o /tmp/venue-model-assets/tokenizer.json
curl --fail --location "$BASE/onnx/model_quantized.onnx" -o /tmp/venue-model-assets/model_quantized.onnx
python research/semantic-search/evaluate.py /tmp/venue-model-assets
```

The evaluator checks SHA-256 of both assets before loading, uses only local files,
disables ONNX Runtime telemetry, and never makes requests with query text. Run
in an isolated environment with outbound network denied after staging the assets.
The model file is 22,972,370 bytes; tokenizer 711,661 bytes. No asset is checked in.

## Observed results (2026-12-28, local x86_64 CPU, two inference threads)

| Method | Top 1 | Top 5 | MRR |
|---|---:|---:|---:|
| Current order / first five | 7/34 | 20/34 | .325 |
| Lexical, all eligible | 27/34 | 33/34 | .868 |
| Semantic, first five only | 19/34 | 20/34 | .574 |
| Semantic, all eligible | 30/34 | 34/34 | .941 |
| Hybrid, all eligible | 33/34 | 34/34 | .985 |

20/20 fixture guard checks, zero ranked ineligible fixtures. This includes the
new regression fix for shorthand Indian price expressions (e.g. 50k, 1.5 lakh):
a warning, not an inferred currency-aware price filter. The local model/tokenizer
startup was about 215 ms, median query inference 23.1 ms, maximum 59.6 ms, entire
Python process peak RSS around 106 MiB. These are local CPU measurements, **not**
browser/mobile/network or free-tier host measurements.

The retrieval cap matters as much as AI: reranking only five cannot recover an
eligible venue already omitted by the database. Pure semantic top-one errors
included a portrait studio, two engagement cases and an expecting-parents
celebration; semantic relatedness alone cannot certify fit. Even lexical ranking
improved substantially over the alphabetical baseline. Hybrid results need an
independent set and real owner-verified listings before deciding on weights.

## Integration gate

1. Keep hard filters, current listing visibility and evidence validity on the
   server; expand eligible candidate selection within an explicit bounded budget,
   rather than claiming catalogue-wide ranking from the first five. Capture only
   current approved public listing fields for descriptive text; no invented
   attributes, contact info, private notes, or outdated embeddings.
2. Consider an opt-in, lazy browser worker with pinned, self-hosted model and
   runtime assets. Verify model/runtime licences, integrity, WASM/CSP compatibility,
   static asset size limits and realistic mobile download/memory/latency. No
   third-party request containing the planner's query. No silent fallback to a
   paid or remote model. A model-free search must remain fully usable.
3. Rerank only currently eligible results; reject malformed or stale vectors,
   never replace hard filters or confirmed-vs-unknown ordering. Do not treat
   similarity as validation of catering, capacity, price or availability.
4. Build another independently authored multilingual/English holdout, add
   explicit negation, ambiguity and stale-record regressions, and run actual
   API/browser tests and dependency/security checks. Evaluate BGE-small-en-v1.5
   ([model card](https://huggingface.co/BAAI/bge-small-en-v1.5)) as a second
   candidate if it offers meaningful quality/size benefit; it was not benchmarked
   in this run. No model-based production dependency until these gates pass.
5. The experiment does not resolve free persistent hosting, venue data acquisition
   or live enquiry operations; no public launch, recurring model charge, new
   account or deployment is part of this change.
