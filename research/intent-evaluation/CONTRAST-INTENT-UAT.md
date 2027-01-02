# Contrast-aware extraction: candidate recall and private enquiry

## Reproduction and change

The previous contrast ranking fix removed a rejected idea from the embedding
query but did not remove it from categorical extraction. On actual parser
input prefixed "Event in Austin, TX for 14 guests; ":

- "family dinner rather than a wedding" selected the Wedding hard event filter.
- "games instead of outside catering" selected the outside-catering hard filter.
- "games instead of a projector" generated a false positive A/V confirmation.
- "outside catering required rather than in-house catering" retained the correct
  outside-catering filter but added a false food requirement.

A shared bounded contrast recognizer now informs both ranking and categorical
extraction, before API eligibility. Review the remaining requirements; the
contrast is NOT a verified exclusion of venues. Conflicting repeated positive
and rejected hard labels abstain. Explicit contrast also abstains from model
event suggestions rather than suggesting a rejected event. Numeric, location,
date and budget checks retain the original brief with additional rejected-clause
guards (no misleading accepted amount, city or headcount). Do not infer venue
availability or final pricing. The phrase scope remains limited to punctuation
and "but"; numeric commas and decimals inside a number do not break the
contrast scope. A multi-clause intention may need manual review.

## Evaluation

The 15 cases in intent-contrast-regression.json were authored before changing
the implementation, with six expected fields each (event, catering, layout,
setting, amenities and confirmation labels). Exact whole-case matches increased
from 3/15 to 15/15 on this diagnostic set, plus unit assertions checking that
the common prefix retains the exact US location and headcount. These are
synthetic regressions, not a general accuracy percentage. The separate existing
20-brief evaluation remains 84/86 checked fields, zero observed incorrect hard
values and two omissions. No model or SQL eligibility rule changed; the earlier
ranking benchmark was prefiltered and does not establish raw-query recall or
an AI advantage over keyword matching.

Full integrated browser verification is separately recorded below. The
customer test compares rejected wedding vs positive wedding and rejected
catering vs explicit required catering using actual backend candidate pools,
and checks the chosen venue's private draft for the wanted games label without
a rejected projector label.

## Final integrated verification

Passed 56 frontend tests, lint, default/customer/owner/admin builds and runtime
npm audit (zero reported vulnerabilities). Backend Java artifact unchanged:
808b467bca021466365fb9bdb46f17b0410b18c93f74dbdf57d976f9ce9fae0e.
Real mobile Chromium, three HTTPS origins, Spring Boot with disposable
TLS PostgreSQL 17.12, migrations V1–20. Full repeat after numeric-scope guard:

- Family dinner rather than a wedding: event unset, three eligible candidates;
  positive Wedding control: zero; 2,033 ms / 879 ms.
- Games instead of outside catering: false, three eligible; explicit outside
  catering rather than in-house: true, two eligible, verified NOT_ALLOWED
  excluded; 1,045 ms / 2,355 ms.
- Actual private draft selected from a launch search with "games instead of a
  2.5 hour projector session": wanted games label selected; projector and
  duration labels absent. Independent date, 14 guests, banquet and $2,500 cap
  retained and the full review/consent/revoke path succeeded.
- 90/90 cached on-device MiniLM Boulder contrast: correct terrace first in
  7,425 ms; 90/91 uncached Denver fallback correct first in 2,983 ms with
  coverage warning, zero-result 1,000 guests remains zero.
- Exact date rejection, budget floor, role isolation, invalid retry, privacy
  and mobile layout regressions passed. No user data, external inference,
  live UAT or public deployment touched.

The test fixture uses synthetic reviewed facts. Timings are from this slower
local rehearsal, not production SLA. Prior exact ranking diagnostic reproduced
byte-for-byte. Evidence: intent-contrast-integrated-results.json.
