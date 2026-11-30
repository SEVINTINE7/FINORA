# FINORA proposal-aligned trial analysis

Reference: submitted proposal, 5 November 2026, sections 7.5,
8.2, 8.3 and Appendix A.

Preserve the proposed four-week trial with approximately 30
young adult Android users. Any accelerated alternative requires
lecturer approval and recorded deviation.

Written consent, eligibility, withdrawal, retention and access
must be approved before participant collection.

For each participant's own month, prepare one canonical RULE
artifact and one verified AI artifact from the identical snapshot.
Randomize presentation order without source labels. Keep the
assignment key separately. Never count a fallback as AI.

Collect separate 1-5 relevance, clarity and helpfulness ratings
for both artifacts. Proposed primary analysis: exact two-sided
paired sign test on the equally weighted sum of the three ratings.
Report each dimension separately. Confirm this method before
collection. Exclude incomplete pairs without imputation.

Use the existing ten-item SUS instrument and score. Proposed
acceptance statistic: mean SUS >=70. Collect a separate 1-5
health-score agreement response. Confirm both before collection.

Use synthetic data only during rehearsal. The actual proposal
experiment requires genuine consented participant-month data.
Never send personal records, merchant names or identifiers to AI.

After data lock, join the blinded ratings and separately retained
assignment key locally. Exclude withdrawn participants. Retain
participant flow and exclusion reasons separately.

Analysis CSV header:

participant_code,order,first_relevance,first_clarity,first_helpfulness,second_relevance,second_clarity,second_helpfulness,health_agreement,q1,q2,q3,q4,q5,q6,q7,q8,q9,q10

Use random 16-character hexadecimal participant codes.
Order is AI_RULE or RULE_AI, blank for unavailable verified pairs.
Unresolved missing ratings are blank. Store data outside Git.

Run:
python -B docs/evaluation-tools/t55_study_analysis.py <coded-csv>

Publish only de-identified aggregate findings after review.
No participant observations or study results are asserted here.