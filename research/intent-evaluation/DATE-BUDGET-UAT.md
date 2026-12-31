# Date, duration, budget and ranking diagnostics — December 31, 2026

## Reproduced and corrected

Against the previously hosted product source (PR #3 commit `040bf867d3577e058ffb9924e183bc8d5ddde854`), each of the following selected February 14 as an exact date, including a date explicitly ruled out by the customer:

- "any day except February 14, 2027"
- "no event on February 14, 2027"
- "February 14, 2027 is unavailable for us"
- "February 14, 2027 is our backup only"

A separate "under $2,500; 2 hours" clause previously lost the valid maximum USD total. All five inputs were reproduced using the original TS parser. The correction deliberately abstains on excluded or tentative dates, shows neutral date clarification, and preserves a maximum total followed by an explicitly separate duration. Hourly/per-person amounts, ambiguous totals, malformed money, multiple currencies and taxes remain unfiltered. A fresh enquiry selection with no accepted exact date no longer falls back to the previous saved draft's date. An untouched saved draft still displays its own date; a new selection cannot save without a manually chosen date.

The frontend tests include exact positive and negative pairs. Eight additional authored post-change diagnostic prompts check 58 labelled fields (58/58 exact; strict CI check). Earlier fixtures remain 172/195 labelled fields in the 54-brief baseline, 84/86 in the 20-brief diagnostic, and 32/32 in the six-brief validation. No observed incorrect nonempty hard values in those fixtures. Written hundreds and a misspelled conference label remain omissions. These are synthetic, limited checks, not independently collected customer data or an accuracy guarantee.

## Ranking: same candidate pool, different relevance method

`ranking-holdout.json` contains 12 fictional already-eligible venue descriptions and eight authored soft-relevance queries with useful/related/unknown labels assigned before initial scoring. Run:

```sh
python3 research/intent-evaluation/evaluate-ranking.py PATH_TO_PINNED_MODEL_ASSETS
```

The diagnostic uses the pinned MiniLM weights and the production quantizer for venue vectors, plus the exact TypeScript lexical/hybrid rank function. It is an offline CPU reproduction of the cached candidate path, not a browser latency test, real customer traffic, or a SQL eligibility test. The existing integrated HTTPS browser rehearsal separately exercises SQL filtering, cached browser inference and model-unavailable fallback.

| Metric | Keyword | MiniLM + keyword |
| --- | ---: | ---: |
| Useful known-fit venue ranked first | 3/8 | 6/8 |
| Useful known-fit venue in top five | 6/8 | 7/8 |
| Mean reciprocal rank (including no useful known-fit case) | 0.5417 | 0.8125 |
| Observed unknown-before-known ordering violations | 0 | 0 |

Seven briefs have a useful known-fit venue in the assumed same pool. One brief has only a useful but unknown-fit venue; neither ranker returns it in the first five because confirmed eligibility is currently prioritized before relevance. The team-bonding brief also ranks a boardroom ahead of the bowling/activity space in both modes, despite "rather than a sit-down meeting." These are leads for a separate quality increment: evaluate clear distinctions between explicit excluded activities and positive relevance, and a separately labelled needs-confirmation shortlist for genuinely relevant uncertain options, without relaxing hard filters or inventing facts. Do not tune on this diagnostic and claim independent accuracy.

## Offline real-source judgement case (not a published listing)

The reviewed Austin Central Library Special Event Center record in `backend/catalogue/austin-reviewed-fit-facts.json` distinguishes **230 banquet capacity** from the published 475 reception figure; **standing capacity remains unknown**. Its [room page](https://library.austintexas.gov/node/1734557) lists A/V facilities. The [library rental fee page](https://library.austintexas.gov/rental) reviewed December 31 lists $2,600 for up to four hours, $650 for additional hours, and a conditional 50% room-only reduction for eligible nonprofits and public/educational organizations. These are not unconditional minimum full-event prices. Outside food is conditional on insurance and catering requirements; no date availability, current quote, owner verification or onboarding is established. For an Austin nonprofit seeking 200 banquet guests, four hours, A/V and a $3,000 budget, the evidence supports capacity and discussion of A/V and conditional pricing, **not an all-in cost or guaranteed match**. Do not convert the 475 reception figure into standing capacity, auto-apply discount, or publish/import a listing.

No real records, contacts, customer data or public deployment were changed for this work.

## Executed browser verification

On December 31, the corrected React customer build, independent owner/operator builds and unchanged exact Spring Boot jar `808b467bca021466365fb9bdb46f17b0410b18c93f74dbdf57d976f9ce9fae0e` ran across three HTTPS origins with disposable PostgreSQL 17.12 over certificate-verified TLS and all 20 migrations. The complete `INTEGRATED_BROWSER_SMOKE=1` rehearsal passed on mobile Chromium (390×844). Actual synthetic input, API filters, ordered candidates and measured times are in `date-budget-integrated-results.json`.

- $2,500 + two hours: API sent 250000 cents, reviewed $2,501 venue excluded; unknown minimum remained explicitly uncertain. 2.040 s locally.
- Rejected 2027-03-01, fresh account/private enquiry: exact date blank and required, neutral date and duration labels retained; no date transmitted in search. 2.102 s locally.
- Positive product launch on 2027-01-30: explicit date, 14 guests, banquet, catering and USD budget carried through the detail and signed-in draft; known fit ranked first. 1.400 s locally.
- Rejected the already-saved 2027-01-30 in a fresh search while signed in: new draft date was blank and required, no enquiry mutation requested, existing saved draft left intact. 2.659 s locally.
- Existing owner submission, independent approval/verification, customer save/review, CHECKED gate, share/revoke and malformed/stale/idempotent request checks all passed. Actual MiniLM cached 90/90 candidate Boulder paraphrase ranked the telescope venue first (1.985 s), and Denver 90/91 uncached coverage explicitly fell back to keyword ranking (2.059 s). Zero-result case and browser no-offsite/no-storage assertions passed.

54 frontend unit tests, lint, default/customer/owner/operator builds, strict diagnostic fixture and runtime npm audit (zero vulnerabilities) passed. Backend jar was byte-identical to the prior exact CI-tested and OSV-checked artifact; no backend dependencies changed. These timings are development machine results, not production SLAs. No new private UAT or public deployment was made; the user's existing UAT stays on its approved revision.
