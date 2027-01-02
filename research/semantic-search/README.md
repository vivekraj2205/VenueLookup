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

## Opt-in browser integration

The hosted pilot can now use the same pinned quantized MiniLM locally in a
dedicated browser worker. The default demo and the default hosted build ship
no weights or WASM runtime; both remain usable without a model. The authorized
API endpoint GET /api/v1/venues/shortlist/candidates uses the same hard filters
and evidence rules as the standard five-result endpoint. It returns at most 90
approved candidates (plus a truncation boolean determined by probing one extra
row), each with public listing type and at most 1000 characters of its already
public description. Prices, addresses, owner IDs and private notes are excluded
from ranking text. Public description claims are *not* verified fit.

Stage pinned assets outside the repository and explicitly enable the hosted
build:
```sh
bash frontend-ops/stage-semantic-assets.sh /tmp/new-venue-semantic-assets
VITE_PILOT_MODE=1 VITE_PUBLIC_BASE=/ VITE_ENQUIRY_API_ORIGIN=https://api.example.org \
  VITE_LOCAL_SEMANTIC=1 VENUE_SEMANTIC_ASSET_DIR=/tmp/new-venue-semantic-assets npm run build
```
The build fails if any pinned artifact digest differs, a file is larger than
25 MiB, or the isolated HTTPS pilot is not enabled. Licenses and upstream
notices are included. Model/tokenizer assets are also checked inside the worker
before inference. Host the entire isolated build at the same HTTPS origin,
serving the generated security headers (including worker-src self and
wasm-unsafe-eval only for the explicitly enabled build). No CDN or paid model
endpoint is required. First use downloads roughly 39 MB; this is not a promise
of unlimited free transfer. Use versioned assets and respect host bandwidth
limits. Avoid logging model input or output; do not send private data.

The opt-in checkbox requests local AI ranking only after the user reviews
structured constraints. The worker caps each input to 128 tokens, at most 90 candidates with at most 30 uncached embeddings, one WASM thread and a 45-second per-request deadline. The app falls back
to keyword relevance on failure, invalid scores or timeout, and to the
standard shortlist if the candidate API is unavailable. AI similarity never
overrides eligibility or known/unknown evidence tiers. We use the original
85/15 hybrid weight for this evaluation build; it is not independently
calibrated. The browser evaluates uncached candidate embeddings on demand; the V17 revision-bound cache described below avoids repeating that work. No live inference service, user data or public deployment.

### Verification and limitations (December 28, 2026)

The hosted model build was exercised through the real React search UI in an
isolated Chromium browser with a 390×844 viewport and a synthetic six-candidate
HTTP response. Browser MiniLM selected the intended quiet meeting venue;
blocking the model asset produced the keyword fallback. No network requests
went to a third-party model service, no event-description query parameter or
browser storage was observed, and the page did not overflow. First-use
end-to-end times were about 5.7–17.5 seconds on the local test computer
(includes downloads, startup and all six candidate embeddings; **not** real
mobile/network performance). The browser test is separate from the actual
Spring/PostgreSQL integration tests and does not prove catalogue-wide quality.
Before enabling by default, benchmark cold/warm devices and bandwidth,
review independent representative queries and approved real listings, and
consider revision-bound precomputed candidate embeddings to avoid repeated
inference. No price or availability guarantee.

For a local repeat, build the isolated model mode using
`https://127.0.0.1:18765` as the API origin; use a separately installed
Playwright with Chromium and run `node frontend-ops/smoke-semantic.cjs`.
The script runs a disposable HTTPS fixture server, with an ephemeral self-signed
certificate trusted only by its isolated browser context. By default it serves
synthetic fixtures; `REAL_SMOKE_API` may point only to a disposable loopback
API for the real PostgreSQL rehearsal. Never point this at a live venue or
account. Set `CHROMIUM_EXECUTABLE` if supplying a local Chromium binary. The two pinned JS package versions (ONNX Runtime Web
1.31.1 MIT and Hugging Face Tokenizers.js 0.3.0 Apache-2.0) had no matches in
the OSV direct-package check on this date. This is not a comprehensive
audit of bundled native code or all model training data.

## V17 offline catalogue vector cache (no paid inference)

The same opt-in browser search now supports revision-bound, operator-computed
venue vectors. PostgreSQL V17 stores only a 384-byte signed integer vector,
exact SHA-256 of the public listing text projection, fixed model revision and
timestamp per venue. A 384-byte vector is 512 base64 characters, at most ~45 KiB of vector data per 90-candidate response (plus field names/model/digest).
No pgvector extension, model runtime or inference service is required on the Java
host. The model stays lazy and optional in the browser. Regular shortlist still
returns five unchanged match objects; the expanded endpoint has an optional
embedding per eligible row. Server and worker independently check exact text and
revision; zero, malformed, stale and mismatched vectors are ignored. The worker validates the entire pool before inference and
computes at most 30 missing candidates; more misses cause complete keyword fallback, never partial scoring. A timeout or other failure also uses complete keyword fallback. Ranking never
overrides eligibility, approval, uncertain fact tiers or the five-result cap.

### Operator workflow (authorized database only)

Reuse the research Python environment with pinned ONNX Runtime, tokenizers and
NumPy, and the previously SHA-verified model files. Use a private TLS connection
and secure PostgreSQL environment variables/credential storage. Example, with
existing authorized connection already configured (no password on command line):

```sh
# PGHOST, PGPORT, PGUSER, PGDATABASE, PGSSLMODE=verify-full, PGSSLROOTCERT
python backend/ops/precompute_search_embeddings.py /path/to/pinned-model --limit 100
python backend/ops/precompute_search_embeddings.py /path/to/pinned-model --limit 100 --apply
# When next_after is non-null, use --after <returned UUID> for the next page.
```

Without --apply this is read-only; already current valid entries are skipped.
For the explicit write the operator locks matching approved listing rows and
compares exact current bounded public text against the snapshot; changed or
unapproved rows are skipped. Changing type/first 1000 description characters
or withdrawing approval deletes old cache rows, including concurrent edits.
Deletion cascades. Recompute only after listing approval changes. Run when
adding/changing approved catalogue inventory, not per user query. The cache is
derived solely from public type/description, not private data, price, venue
access, or evidence. No new input data is sent to model providers.
A future deployment can move to a larger model/index without changing fit rules.

Local synthetic regression:
```sh
python research/semantic-search/evaluate_cache.py /path/to/pinned-model
# Build semantic frontend as above, with VITE_ENQUIRY_API_ORIGIN=https://127.0.0.1:18765.
PG_BIN=/path/to/postgres/bin PG_CLIENT_BIN=/path/to/psql/bin MODEL_DIR=/path/to/pinned-model \
  EMBED_PYTHON=/path/to/isolated/python BROWSER_SMOKE=1 bash backend/ops/rehearse-embedding-cache.sh
```

Quantization parity on the same original 34 authored queries: float and cached
byte rankings both 33/34 preferred top-one, identical top-one for all 34;
max measured cosine-score difference .00106. On 12 additional authored
paraphrases (not used to choose weights), both 10/12, identical top-one/empty
outcomes, max difference .00098. One had no eligible set ("35 friends and
family" was not parsed into a supported explicit guest-count phrase); one
other ranked differently from its preferred fixture. No ineligible venue
ranked. This is a limited English synthetic gate; still need approved real
inventory and independent planner testing. Local cold model download (~39 MB)
does not disappear, but full-cache searches do not run another model inference
for each venue. No claims about production device/network performance.

Actual disposable TLS PostgreSQL 17.12 with Java pilot: 31 approved vectors
computed (including one that is too small for the test query), pending listing
not indexed; repeat dry run skipped all 31. Real HTTP shortlist returned 30
eligible cached vectors, excluding pending/too-small listings. Chromium at
390×844 through the actual API and model worker reused all 30, then recomputed
30 with the vectors removed, then exactly one with a deliberately stale browser
digest. All ranked the quiet meeting fixture first. Blocking model assets still
returned keyword fallback, no external model calls, no browser storage or
horizontal overflow. Editing a listing removed its old cache, reindex computed
only the changed listing, and withdrawing it removed the cache.

Performance is **model-compute savings, not a guaranteed total-page speedup**.
In five alternating warmed-model local CPU runs for 30 synthetic descriptions,
the median cache query + cosine scoring was 200 ms versus 8,002 ms recomputing
all 30 descriptions (40× in that constrained local test). Browser cold total
times in the shared test environment were 33.2 s cached and 27.6 s uncached
(first download/startup and variable resource load dominate; no demonstrated
cold wall-time improvement). The number of model inference calls with a full
cache is one query instead of 31. Further reduce model startup and repeated
downloads and measure warm browser/device performance before claiming a
customer-facing latency target.

## Bounded browser model session and immutable model assets

The opted-in search panel now keeps a single worker and initialized model for
up to eight requests, five minutes total or 60 seconds idle (whichever comes
first). Each request has a separate 45-second timeout and ID; a superseding
request, failure, opt-out, hidden page, page exit or unmount terminates its
worker. It never stores query text, scores or candidate vectors across searches;
only static model/tokenizer/runtime state is reused. Per-inference tensors are
disposed. Neither eligibility nor confirmation tiers change. The browser
may still fall back to keyword relevance at any stage.

The generated static-host headers permit immutable HTTP caching only for
the exact pinned static MiniLM files and versioned worker v3. Never overwrite a
versioned asset path with different content: bump the path or filename on
updates. No HTML, API responses, session, user input or service-worker cache is
included. Preserve the CSP and verification hashes. Hosts that do not use
the generated headers must apply equivalent exact-path rules, or the browser
may re-download the model. Cache eviction, cold starts and slow client devices
remain possible; do not promise permanent zero transfer or public latency.

Local verification: real disposable TLS PostgreSQL 17.12 + previously verified
unchanged packaged Spring API + same-origin disposable HTTPS Chromium
390×844. The first 30-vector cached search took 5.751 s, a second differently
worded query in the same initialized worker 0.901 s, and a fresh worker with
cached static assets 4.349 s (one model file HTTP transfer across those
searches in an isolated normal browser profile with a 256 MiB HTTP cache).
The uncached-candidate and stale-vector tests still recomputed 30 and one
candidate respectively; opt-out closed the worker, clean-profile asset failure
returned keyword fallback, no external requests or web storage. A previous
incognito run did re-download the model after opt-out, so HTTP caching is not
guaranteed. These are single synthetic local measurements, not service-level
guarantees or representative mobile hardware benchmarks. The guest-count
parser now recognizes the explicit phrase "35 friends and family", while
ranges and multiple counts still require review.
