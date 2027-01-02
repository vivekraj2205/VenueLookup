# Candidate coverage, December 31, 2026

The previous connected test deliberately omitted a relevant alphabetically 31st venue. This increment raises the bounded structured pool from 30 to 90 eligible rows plus one overflow probe. Both keyword and optional local AI rank the entire returned pool; only five results are displayed. Hard constraints, verified fit tiers and private data boundaries are unchanged. The worker verifies each pinned, current vector before inference; only 30 missing venue vectors can be computed per search. More misses (or timeout/model failure) trigger a complete lexical fallback. The immutable worker path is versioned to v4.

## Actual integrated test

Same three-role browser journey as [the prior UAT](INTEGRATED-UAT.md), using real Spring Boot JAR, TLS PostgreSQL 17.12 V1–19, Chromium 390×844 and separate customer, owner, admin HTTPS origins. The synthetic approved Boulder pool has 90 rows, including the alphabetically 90th target. All vectors were produced offline through the actual pinned MiniLM cache operation; Denver has 91 approved eligible rows with no cache. No raw query is sent to API, no offsite browser request or persisted browser state; owner access is granted and revoked explicitly.

| Test | Returned / eligible | Top result | Local measured wall time | JSON bytes |
|---|---:|---|---:|---:|
| Boulder direct phrase, keyword | 90 / 90 | Synthetic Z Telescope Terrace | 2,130 ms | 91,225 |
| Boulder paraphrase, AI + keyword | 90 / 90, 90 cached | Synthetic Z Telescope Terrace | 2,559 ms | 91,225 |
| Denver, uncached overflow | 90 / 91, truncated | Synthetic Denver Room 75 | 2,294 ms | 33,967 |
| Austin impossible 1,000 guests | 0 / 0 | none | 159 ms | 35 |
| Austin product launch + fourteen guests + banquet/catering/USD | 2 / 2, 1 cached | Synthetic Connected Business Hall | 4,328 ms | 1,902 |

On the 90-row Boulder fixture the former cap would admit 30/90 and omit the target; the new pool admits 90/90 and ranks the target first in both authored tests. Denver explicitly warns the pool is truncated and falls back to keyword ranking for all 90 rows, not arbitrary partial AI scores; 90/91 eligible coverage is **not** a global top-five guarantee. These are authored diagnostic cases, not independent production accuracy or an SLA. JSON size and browser latency are measured on a local synthetic rehearsal, not a deployed mobile network. Exact seven queries, filters, returned names, cache counts, payload sizes and displayed results: [coverage-results.json](coverage-results.json).

The real owner -> admin -> customer -> draft -> internal review -> separated owner consent -> revoke journey passed again. Verified USD exclusion, no positive prompts for negated extras, no false capacity match, model-asset blocking fallback, mobile layout and no offsite traffic persisted. 53 frontend tests, lint, the three exact role builds, 60 Java unit tests, nine Python ops tests, npm runtime audit zero, fresh OSV scan of 153 exact Maven runtime coordinates zero; Docker-dependent 33 Java integration tests skipped locally and require full CI. Exact local JAR SHA-256 `d14ca345d768902e5360b679921243664defba4da8dbc958d287dc9a1cf30ecc` (all 153 nested runtime dependency jars byte-identical to the previous scanned build).

## Reproduce and limits

Use the integrated browser prerequisites in the earlier report plus `MODEL_DIR` pointing to verified assets and Python with ONNX Runtime 1.32.0, tokenizers 0.22.2 and NumPy. `EMBED_PYTHON` may select the offline precompute environment. The temporary rehearsal invokes `precompute_search_embeddings.py --limit 200 --apply` only against its disposable TLS database of synthetic approved rows before adding uncached Denver rows. Never point the harness at live data. For wider production catalogues, refine verified structured filters or implement privacy-preserving paging/indexed retrieval and measure independent recall; do not claim all results were searched when truncated. Operator precompute is necessary for dependable AI coverage above 30 distinct uncached rows. Remaining gates include private persisted confirmation-needs labels, further independent diverse query assessment, real verified US inventory, operational readiness and authorized zero-cost private hosting. No public deployment or spend.
