# Contrast-aware relevance and separate confirmation section

## Scope

US synthetic private-pilot increment only. No changes to SQL eligibility, source
verification, owner-sharing authorization, the model, or the public demo. The
existing optional on-device MiniLM uses the same positive ranking text as keyword
scoring. Explicit contrast clauses (rather than, instead of, not a/an, avoid a/an)
are removed from positive soft relevance. The clause ends at punctuation or
"but". This is deliberately limited, not general natural-language understanding,
and never a hard exclusion. "No more than 40 guests" stays intact. The user
still controls the actual filters. The original brief stays in the browser.

Expanded results show up to five eligible candidates without a known applied
fit mismatch, then up to two other eligible candidates with unresolved fit in
a separately labelled "Needs confirmation" group. The browser also treats an applied USD cap without a reviewed minimum as unresolved, independently of the backend capacity/catering flag. The first integrated test caught this distinction; the next test explicitly checks the corrected classification. This does not claim
availability, fully verified fit, or relevance beyond the returned candidate
pool. A complete finite semantic vector is still required before splitting;
otherwise both groups use keywords. Standard shortlist fallback is also visibly
grouped (without making additional calls). No change to existing backend bounds.

## Independent diagnostic

10 authored briefs, 12 synthetic prefiltered candidates per brief. Labels were
written before the change; no real venue claims. Exact prior JS rank and the
new JS rank use the same pinned quantized venue vectors, with raw versus
positive query vectors respectively. Reproduce:
`PYTHONPATH=<dependencies> python research/intent-evaluation/evaluate-contrast.py <pinned-model-dir>`.

| Metric | Prior hybrid | Revised hybrid | Revised keyword fallback |
|---|---:|---:|---:|
| Useful confirmed first (7 applicable) | 4 | 7 | 7 |
| Useful confirmed in top five (7 applicable) | 7 | 7 | 7 |
| Useful uncertain visible (3 applicable) | 0 | 3 | 3 |
| Explicitly rejected preference first | 3 | 0 | 0 |
| Rejected preference in confirmed top five | 6 | 5 | 5 |
| Rejected preference in uncertain group | 0 | 1 | 1 |

The expanded group can include a low-relevance or disfavored option; a soft
preference is not treated as a verified hard conflict. This small synthetic
test does not support a general accuracy percentage or prove AI beats lexical
matching. Results in ranking-contrast-results.json; future evaluation needs
fresh real-world briefs, scoped multi-clause preferences, and usefulness scores
for uncertain options. Do not silently relax a user's explicit hard filters.

## Verification

55 frontend tests, lint, default and three role builds passed; npm runtime
audit zero advisories. Backend jar unchanged (SHA256
808b467bca021466365fb9bdb46f17b0410b18c93f74dbdf57d976f9ce9fae0e).
Integrated mobile browser test exercises separate uncertain results and
continued eligibility, exact USD/date behavior, real local model and fallback,
and customer/owner/admin consent flow against disposable TLS PostgreSQL.

**Integrated repeat passed** after separating unknown budget from the
capacity/catering flag. Unknown Austin USD minimum appeared only in the
uncertain region; reviewed $2,501 remained excluded by $2,500. Real cached
90/90 MiniLM candidates, "stargazing and night sky photography rather than a
general event room," telescope terrace first (1,411 ms local mobile rehearsal).
90/91 uncached Denver fallback, relevant result first (2,016 ms), explicit
truncation. Zero-result 1,000 guests in Austin (62 ms). Earlier date and budget
cases and full owner/admin/customer review, consent, revoke, invalid retries,
privacy and mobile checks passed. Evidence: contrast-integrated-results.json.
These are local rehearsal timings, not public-host performance.
