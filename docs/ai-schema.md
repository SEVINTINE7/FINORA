# FINORA AI boundary (T25/T26, D58)

Backend-only catalogue and continuation were approved by Thilina on 2026-11-22. No new financial thresholds:
D10 supplies the wants reference; D20 supplies savings target and reserve milestones. D03 is V1 only.

`FactSheet` serializes only `{month, facts, categoryLabels}`. Facts are numeric aggregates keyed by `FactKey`,
not transaction entities. Category labels are fixed NEED/WANT/SAVINGS, never user-entered category names.
No merchant, note, email, name, account reference, user id, goal name or bill name enters prompts.
Missing facts are omitted, not invented. RuleAdviceService loads the owner's metrics and score in a read-only
transaction. Stored bill/goal changes can affect recorded historical aggregates; these are not verified bank balances.

Rules return `[{actionId,text,numbers:[{factKey,value,unit,period}]}]`, also the required AI response shape.
See `ai-response.schema.json`; only actions eligible for this FactSheet may be returned, at most once each.
Amounts are LKR at 2 decimals. Every numeric token in rule text has an explicit fact reference.

| Action | Condition | Number provenance |
|---|---|---|
| REVIEW_SPENDING_DEFICIT | consumption > income | consumption - income |
| REVIEW_HIGH_WANTS | income > 0 and wants > 0.40 * income | wants; D10 reference (rounded to cents for text only) |
| REVIEW_UNMARKED_LOAN_BILLS | scored debt has unmarked bill amount > 0 | scheduled bills minus marked-paid bills; not proof of nonpayment |
| BUILD_EMERGENCY_BUFFER | declared reserve below next D20 milestone | declared reserve; next milestone times NEED expenses |
| REVIEW_GOAL_PROGRESS | capped goal credit < current target | target - separately capped contributions |
| SAVE_WITHIN_AVAILABLE_HEADROOM | income > 0, savings shortfall > 0, recorded leftover > 0, known debt applicability and no unmarked bills | min(savings shortfall, max(income - all expenses,0)) |

Savings facts never add goal allocations or reserve balances to Savings transactions. Existing savings allocations
are already in expense. Extra-saving suggestions are suppressed when debt evidence is missing/unmarked, and are
conditional on the user confirming unrecorded essentials/obligations. Goal advice reviews progress, not an order
to increase allocations. Essential-spending cuts, verified-payment claims, predictions and guarantees are forbidden.

Prompt: `AiPrompt.SYSTEM` is the fixed instruction; `AiPrompt.user()` serializes only FactSheet and eligible
server-generated rule actions. User-provided labels/notes/instructions are not interpolated. Do not log prompts or replies.
The provider schema constrains the response. The T29 verifier checks strict fields, eligible action IDs,
periods, units, text and numeric provenance before delivery. Provider failure, invalid data or failed
verification falls back to canonical rules.

## D58 goal coaching (2026-11-25, pending Thilina review)

Five coaching sections come before the catalogue actions, each only when its facts exist:

| Section | Facts (all server-calculated) |
|---|---|
| GOAL_PLAN | user-selected focus goal (`goalId`): target, saved, remaining, months left, monthly amount needed, three-month pace, months at pace and with the salary plan |
| CUT_WANTS | top three want categories: this month, prior three-month average, suggested cut = max(25%, excess over average) capped at 50%, whole rupees; total cut; wants % of income |
| NEEDS_BEHAVIOUR | needs % of income; top two need categories and their average. Needs are never suggested for cuts |
| SPENDING_PATTERN | spending in days 1–10, 11–20 and 21–end; % in the first ten days |
| SALARY_PLAN | needs (all non-want consumption), wants limit = min(wants − cuts, 40% of income), weekly wants, goal transfer = min(monthly needed, income − needs − wants limit), buffer |

`FactSheet` adds `slotLabels` (`TOP_WANT_1..3`, `TOP_NEED_1..2`) restricted to built-in English category names;
custom categories are grouped as "Other want"/"Other need". Goal names stay on the server. Units are `LKR`,
`PERCENT` or `MONTHS` (whole numbers). The prompt adds a fixed `factGuide` glossary.

The LLM may word coaching sections freely. The verifier requires every eligible section exactly once, rejects
investments, borrowing, guarantees, links and cuts to need categories, and requires the numbers in the text
(thousands separators allowed) to equal, in order, the listed facts with the right key, unit and period. Accepted
sections keep the provider wording with server-built number objects. Catalogue actions keep the exact-text policy below.
Delivery is frozen per user, month and focus goal (V24). Coaching wording is English; app headings are EN/SI.

## T80 coach V2 (2026-12-04, D85/D86, pending Thilina review)

The production pipeline now uses coach V2 (`RuleAdviceService.plan` → `CoachPlanner` → `AiPrompt.SYSTEM`); the
D58 facts, templates and prompt (`AiPrompt.SYSTEM_D58`) stay only for the old-versus-new evaluation.

- **Period.** A completed month uses the whole month (MONTHLY); the current month's check-in (CHECKIN, from the
  15th) uses the 1st to today. History = the three months before with ≥ 10 transactions; history amounts cover the
  same days of the month.
- **Data sufficiency.** `RECORDED_TRANSACTIONS` (COUNT), `RECORDED_DAYS` (DAYS), `HISTORY_MONTHS` (COUNT). Fewer than
  10 transactions or 5 recorded days = low data: only the fixed `BUILD_RECORDING_HABIT` item, no provider call.
  Averages ("usual") and medians need two history months.
- **Amounts.** `TOP_WANT_n_CUT` = round down to LKR 100 of min(15% of spend, spend − lowest history month), 10%
  without history; slots under LKR 500 are dropped. `TOP_WANT_n_CUT_WEEKLY` (check-in) = cut ÷ weeks left, down to
  LKR 50. `TOP_WANT_1_BUDGET` = spend − cut (completed month) or usual full month − cut (check-in, only above the
  spend so far). `TYPICAL_MONTHLY_NEEDS`, `EXPECTED_REMAINING_NEEDS` = medians. `PROTECTED_SAVINGS_HEADROOM` =
  max0(income − consumption − savings − remaining needs); a check-in without history has none. `SAVINGS_TARGET` =
  min(5% of income, headroom), only when headroom ≥ LKR 500 and no loan bill is unmarked. `EMERGENCY_STEP_AMOUNT` =
  next milestone − reserve, against the larger of this period's and a typical month's needs.
- **Wins** (only facts): `WANTS_BELOW_USUAL` / `_PCT` (≥ 5%, two history months), `FOCUS_GOAL_PROGRESS_PCT` (a win
  from 25%), `FOCUS_GOAL_NEXT_MILESTONE_PCT`, `FOCUS_GOAL_MILESTONE_GAP`, `SAVINGS_STREAK_MONTHS` (≥ 2).
- **Focus.** First match of: low data → `BUILD_RECORDING_HABIT`; goal reached → `GOAL_PLAN`; no income or needs >
  income → `NEEDS_BEHAVIOUR`; consumption > income with cuts ≥ 500 → `CUT_WANTS`; emergency below its first step
  with headroom ≥ 500 → `BUILD_EMERGENCY_BUFFER`; goal behind → `GOAL_PLAN`; cuts ≥ 500 → `CUT_WANTS`; headroom ≥ 500
  and goal open → `SALARY_PLAN`; unmarked loan bills → `REVIEW_UNMARKED_LOAN_BILLS`; else `WIN`, or the fixed
  `KEEP_GOING`. Items = focus, `WIN` (when a win exists), then at most three more matches (plus `MONTH_OVERVIEW`,
  then `SPENDING_PATTERN` when ≥ 50% was spent in the first ten days). D89: `MONTH_OVERVIEW` (needs and wants as %
  and LKR of income, the largest need; no cut or saving ask) is added for a completed month with income when neither
  `NEEDS_BEHAVIOUR` nor `CUT_WANTS` is in the plan; it is never the focus. Flags, category ids and goal ids never reach the LLM; the payload adds
  only `focus` (an action id).
- **Verification.** `verifyPlan` checks each item: coaching sections (`GOAL_PLAN`, `CUT_WANTS`, `NEEDS_BEHAVIOUR`,
  `SPENDING_PATTERN`, `SALARY_PLAN`, `WIN`, `MONTH_OVERVIEW`) under the D58 number rules (COUNT and DAYS as whole numbers); fixed items
  (`BUILD_*`, `REVIEW_*`, `KEEP_GOING`) as exact copies. A failed or missing section is replaced by its rule
  template and recorded in `advice_verification_events.section`; a failed focus or a structural error sends the
  whole reply to the rule templates. A soft tone check (blame words, more than five sentences, missing win) only
  logs the action id.

## Preparatory T27–T29 integration (pending team acceptance)

HTTP transports request an object containing only `advice`, whose array uses the item schema above.
The verifier also accepts the canonical array directly. This transport envelope does not change AdviceItem.
The provisional policy permits only exact eligible rule text and exact numeric provenance; AI may select
and reorder eligible actions, but paraphrases, additional claims and fabricated numbers fall back to rules.
Accepted objects are rebuilt from trusted rules, never returned directly from provider JSON.

Providers are disabled by default (`finora.llm.enabled=false`). Future explicit enablement requires
`finora.llm.groq-api-key` / `finora.llm.gemini-api-key` and corresponding `groq-model` / `gemini-model`
properties; no model is selected automatically. Existing environment mappings remain unchanged.
`finora.llm.provider-order` defaults to GROQ,GEMINI. Each attempt has a 15-second timeout; 429, 5xx,
timeout and I/O failures receive one retry. Transport failures try the backup; rejected advice goes
directly to rules. No eligible actions or disabled providers require no provider traffic.

Only generated request id, latency, bounded status and token counts are logged. V8 stores owner/month,
provider, verified flag, bounded reason and UTC creation time, never prompts or rejected text.
T30 delivers the verified canonical result or rule fallback through the [USER-only V1 contract](api-contract.md#d41-monthly-history-and-v1-advice). Provider verification used mocked HTTP. D44 live verification still needs Thilina-approved Groq and Gemini model IDs, authorized isolated credentials and a numeric call budget. Live-provider acceptance, provider privacy capture and a measured live pass rate remain open.
