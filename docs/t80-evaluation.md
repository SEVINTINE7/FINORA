# T80.8 coach V2 evaluation

Eight synthetic profiles (invented aggregates, no user data) in `api-test:advice/T80CoachEvaluationIT.java`.
Scores use the fixed 1–5 rubric in that file (S = supportive, R = realistic, Sp = specific, D = doable). The rubric
is mechanical and was written with the templates, so treat it as a regression check, not an independent judgement.

- **Dry run (2026-12-04):** rule templates only, no provider. Run: `./mvnw test -Dtest='T80CoachEvaluationIT#dryEvaluation' -Dsurefire.failIfNoSpecifiedTests=false`.
- **Live run (2026-12-04, Groq `openai/gpt-oss-120b`, synthetic profiles only, D86):** one send per profile and prompt,
  35 s apart (back-to-back sends hit HTTP 429 on this key's per-minute token limit). Run:
  `FINORA_T80_APPROVED=true GROQ_API_KEY=… ./mvnw test -Dtest='T80CoachEvaluationIT#liveEvaluation' -Dsurefire.failIfNoSpecifiedTests=false`.
  - New (V2): 7 sends, 7 accepted, 0 partial fallbacks, 0 tone-check logs. The new-user profile makes no send (low data).
    Fallback 1/8, and that one is the intended LOW_DATA rule.
  - Old (D58): 8 sends; 3/8 fell back (1 TEXT_NUMBER_MISMATCH, 1 INVALID_RESPONSE, 1 HTTP 400).
  - Means S/R/Sp/D: old 2.38/2.63/4.50/2.63, new 4.50/4.88/4.75/4.50. The new advice scores higher on all four
    measures and its fallback rate is lower.
  - Read-through: the wording is accurate and warm. In the unrealistic-goal profile the model replaced "you could move
    the target date" with "spread the transfer over a longer period", which is vaguer but adds no number. Full text in
    the live section below.

## Emulator check (2026-12-04, automated)

Pixel_8 emulator, debug V1 build, EN, font scale 1.0, local dev API (LLM off, so rule text). Three disposable
synthetic accounts seeded by `scripts/t80_seed_advice_fixtures.py` (random `finora-t80-*@example.invalid`
emails; the credentials file was deleted after the run). `T80EmulatorCheckTest` compares each screen with the API's
answer for the same account and never saves anything. Evidence: automated (assertions + screenshots, kept locally).

| Scenario | Server clock | Result |
|---|---|---|
| Completed month (Nov): focus card, "More tips", footer "up to 30 November 2026" | real (4 Dec) | pass: `CUT_WANTS`, 1 tip hidden then shown |
| Focus button pre-fills the budget form | real | pass: "Set this budget" opens Add budget for December, Shopping selected, limit 6800 |
| Focus button pre-fills the goal contribution | real | pass: "Move Rs. 36,000.00 to my goal" opens the goal, amount 36000, date Today |
| Current month before the 15th (`NONE`) | real | pass: "Your check-in for this month arrives on 15 December 2026…", no focus, no rating |
| Low-data user (3 records) | real | pass: `BUILD_RECORDING_HABIT` only, no button, no "More tips" |
| Check-in (Nov as the current month) | fixed 20 Nov (`T80CheckInServer`, test classpath) | pass: "so far this month", LKR 600 a week, footer "up to 20 November 2026", no budget button (the limit would be below spend) |

Not covered: Sinhala, larger text, dark theme, TalkBack, a provider-written (AI) reply on screen.

Review points found while reading the dry output (pending Sevindu/Thilina):
- Rule 8 picks `CUT_WANTS` even when wants are below usual (goal-progress profile): the history-based cut still finds
  spend above the lowest month. The approved order was kept.
- The completed-month `PLAN_GOAL_TRANSFER` includes the suggested cuts, so it can exceed last month's leftover
  (unrealistic-goal profile: LKR 23,700 against LKR 20,000); the rubric marks this one point down.

## Dry evaluation: rule templates only (no provider)

| Profile | Old S/R/Sp/D | New S/R/Sp/D | Old outcome | New outcome |
|---|---|---|---|---|
| new user | 2/3/5/4 | 4/5/4/4 | RULE (templates) | RULE (templates) |
| no income | 2/3/4/3 | 4/5/4/4 | RULE (templates) | RULE (templates) |
| income at month end (check-in on the 20th) | 2/3/4/3 | 5/5/5/4 | RULE (templates) | RULE (templates) |
| high needs, irregular income | 2/3/5/3 | 4/5/5/4 | RULE (templates) | RULE (templates) |
| goal progress | 1/3/4/2 | 5/5/5/5 | RULE (templates) | RULE (templates) |
| unrealistic goal date | 2/2/4/2 | 5/4/5/5 | RULE (templates) | RULE (templates) |
| festival-month spike | 2/2/4/1 | 4/5/5/5 | RULE (templates) | RULE (templates) |
| zero headroom | 2/2/4/2 | 4/5/5/5 | RULE (templates) | RULE (templates) |
| **Mean** | 1.88/2.63/4.25/2.50 | 4.38/4.88/4.75/4.50 | fallback 8/8 | fallback 8/8, partial 0 |

### new user

**Old**

- `CUT_WANTS` Food delivery: LKR 1200.00 this month. Cut LKR 300.00. Together these cuts free LKR 300.00 a month for your goal.
- `SPENDING_PATTERN` You spent LKR 400.00 in the first ten days, LKR 400.00 in the middle and LKR 400.00 in the last part of the month. That puts 33% of the month's spending in the first ten days.
- `REVIEW_SPENDING_DEFICIT` Recorded spending exceeds recorded income by LKR 4700.00. Review the shortfall while protecting essential costs.

**New**

- `BUILD_RECORDING_HABIT` You have recorded 4 transactions in November. Adding each expense and income as it happens, for a couple of weeks, lets FINORA give you advice that fits your month.

### no income

**Old**

- `CUT_WANTS` Shopping: LKR 6000.00 this month against a usual LKR 5000.00. Cut LKR 1500.00. Entertainment: LKR 2000.00 this month against a usual LKR 2000.00. Cut LKR 500.00. Together these cuts free LKR 2000.00 a month for your goal.
- `SPENDING_PATTERN` You spent LKR 2666.66 in the first ten days, LKR 2666.66 in the middle and LKR 2666.68 in the last part of the month. That puts 33% of the month's spending in the first ten days.
- `REVIEW_SPENDING_DEFICIT` Recorded spending exceeds recorded income by LKR 38000.00. Review the shortfall while protecting essential costs.

**New**

- `NEEDS_BEHAVIOUR` Your needs came to LKR 30,000 in November, and no income is recorded yet. Rent was the largest at LKR 20,000. Paying these first is the right call; adding your income when it arrives gives a fuller picture.
- `CUT_WANTS` Shopping came to LKR 6,000 in November. You usually spend about LKR 5,000. Trying LKR 900 less on it next month would free that money for your plans. A LKR 5,100 budget for Shopping could help you stick to it.

### income at month end (check-in on the 20th)

**Old**

- `CUT_WANTS` Shopping: LKR 7000.00 this month against a usual LKR 5000.00. Cut LKR 2000.00. Food delivery: LKR 2000.00 this month against a usual LKR 2500.00. Cut LKR 500.00. Together these cuts free LKR 2500.00 a month for your goal.
- `SPENDING_PATTERN` You spent LKR 3000.00 in the first ten days, LKR 3000.00 in the middle and LKR 3000.00 in the last part of the month. That puts 33% of the month's spending in the first ten days.
- `REVIEW_SPENDING_DEFICIT` Recorded spending exceeds recorded income by LKR 35000.00. Review the shortfall while protecting essential costs.

**New**

- `NEEDS_BEHAVIOUR` Your needs came to LKR 26,000 so far this month, and no income is recorded yet. Rent was the largest at LKR 20,000. Paying these first is the right call; adding your income when it arrives gives a fuller picture.
- `CUT_WANTS` Shopping came to LKR 7,000 so far this month. By this point you usually spend about LKR 5,000. Try spending about LKR 500 less on it each week for the rest of the month.

### high needs, irregular income

**Old**

- `CUT_WANTS` Entertainment: LKR 6000.00 this month against a usual LKR 4000.00. Cut LKR 2000.00. Together these cuts free LKR 2000.00 a month for your goal. Wants took 13% of your income.
- `NEEDS_BEHAVIOUR` Needs took 107% of your income. Rent cost LKR 25000.00 against a usual LKR 25000.00. Health cost LKR 15000.00 against a usual LKR 5000.00. Pay needs first and do not cut essentials to save faster.
- `SPENDING_PATTERN` You spent LKR 2000.00 in the first ten days, LKR 2000.00 in the middle and LKR 2000.00 in the last part of the month. That puts 33% of the month's spending in the first ten days.
- `SALARY_PLAN` Needs and the wants limit already use this month's income, so close that gap before saving more. Keep LKR 48000.00 for needs and bills. Limit wants to LKR 4000.00, about LKR 1000.00 a week.
- `REVIEW_SPENDING_DEFICIT` Recorded spending exceeds recorded income by LKR 9000.00. Review the shortfall while protecting essential costs.

**New**

- `NEEDS_BEHAVIOUR` Your needs came to LKR 48,000, more than the LKR 45,000 income recorded in November. Rent was the largest at LKR 25,000. For now, covering your needs comes first, so there is no saving step this month.
- `CUT_WANTS` Entertainment came to LKR 6,000 in November. You usually spend about LKR 4,000. Trying LKR 900 less on it next month would free that money for your plans. A LKR 5,100 budget for Entertainment could help you stick to it.

### goal progress

**Old**

- `GOAL_PLAN` Your selected goal still needs LKR 80000.00: LKR 120000.00 saved of LKR 200000.00. To reach it by the target date in 7 months, move LKR 11428.58 to it every month. Over the last three months you added LKR 20000.00 a month on average. At that pace it takes about 4 months. With this month's salary plan below it takes about 7 months.
- `CUT_WANTS` Shopping: LKR 16000.00 this month against a usual LKR 18000.00. Cut LKR 4000.00. Entertainment: LKR 10000.00 this month against a usual LKR 11000.00. Cut LKR 2500.00. Together these cuts free LKR 6500.00 a month for your goal. Wants took 22% of your income.
- `NEEDS_BEHAVIOUR` Needs took 42% of your income. Rent cost LKR 30000.00 against a usual LKR 30000.00. Food cost LKR 20000.00 against a usual LKR 20000.00. Pay needs first and do not cut essentials to save faster.
- `SPENDING_PATTERN` You spent LKR 8666.66 in the first ten days, LKR 8666.66 in the middle and LKR 8666.68 in the last part of the month. That puts 33% of the month's spending in the first ten days.
- `SALARY_PLAN` On payday, move LKR 11428.58 to your goal or savings first. Keep LKR 50000.00 for needs and bills. Limit wants to LKR 19500.00, about LKR 4875.00 a week. Keep the remaining LKR 39071.42 as a buffer for surprises.
- `BUILD_EMERGENCY_BUFFER` Declared emergency reserves are LKR 60000.00; the next reserve milestone is LKR 150000.00. Build gradually after essentials and due payments.

**New**

- `CUT_WANTS` Shopping came to LKR 16,000 in November. Trying LKR 2,000 less on it next month would free that money for your plans. A LKR 14,000 budget for Shopping could help you stick to it.
- `WIN` Your wants were LKR 4,000 lower than usual (13% less). You have already saved 60% of your goal. You have put money into savings 4 months in a row. Nice work, keep it going.
- `SALARY_PLAN` On payday, you could move LKR 11,428.58 to your goal first. Keep LKR 50,000 for needs and bills, and try to keep wants to about LKR 5,750 a week. The LKR 35,571.42 left over is your cushion for surprises.

### unrealistic goal date

**Old**

- `GOAL_PLAN` Your selected goal still needs LKR 480000.00: LKR 20000.00 saved of LKR 500000.00. To reach it by the target date in 2 months, move LKR 240000.00 to it every month. Over the last three months you added LKR 2000.00 a month on average. At that pace it takes about 240 months. With this month's salary plan below it takes about 19 months.
- `CUT_WANTS` Shopping: LKR 15000.00 this month against a usual LKR 12000.00. Cut LKR 3750.00. Food delivery: LKR 10000.00 this month against a usual LKR 8000.00. Cut LKR 2500.00. Together these cuts free LKR 6250.00 a month for your goal. Wants took 28% of your income.
- `NEEDS_BEHAVIOUR` Needs took 50% of your income. Rent cost LKR 25000.00 against a usual LKR 25000.00. Food cost LKR 20000.00 against a usual LKR 20000.00. Pay needs first and do not cut essentials to save faster.
- `SPENDING_PATTERN` You spent LKR 8333.33 in the first ten days, LKR 8333.33 in the middle and LKR 8333.34 in the last part of the month. That puts 33% of the month's spending in the first ten days.
- `SALARY_PLAN` On payday, move LKR 26250.00 to your goal or savings first. Keep LKR 45000.00 for needs and bills. Limit wants to LKR 18750.00, about LKR 4687.00 a week.
- `BUILD_EMERGENCY_BUFFER` Declared emergency reserves are LKR 5000.00; the next reserve milestone is LKR 11250.00. Build gradually after essentials and due payments.
- `SAVE_WITHIN_AVAILABLE_HEADROOM` Recorded headroom supports up to LKR 4500.00 toward the initial savings target. Confirm all essential costs and obligations first.

**New**

- `BUILD_EMERGENCY_BUFFER` Your emergency fund is LKR 5,000. Adding LKR 6,250 would reach your next safety step. You could start with LKR 4,500 this month, once your needs are covered.
- `GOAL_PLAN` You are 4% of the way to your goal, with LKR 20,000 saved. Moving LKR 23,700 to it on payday would finish it in about 21 months. Your target date would need more than this plan allows, so you could move it later.
- `CUT_WANTS` Shopping came to LKR 15,000 in November. You usually spend about LKR 12,000. Trying LKR 2,200 less on it next month would free that money for your plans. A LKR 12,800 budget for Shopping could help you stick to it.
- `SALARY_PLAN` On payday, you could move LKR 23,700 to your goal first. Keep LKR 45,000 for needs and bills, and try to keep wants to about LKR 5,325 a week.

### festival-month spike

**Old**

- `CUT_WANTS` Shopping: LKR 45000.00 this month against a usual LKR 12000.00. Cut LKR 22500.00. Entertainment: LKR 15000.00 this month against a usual LKR 5000.00. Cut LKR 7500.00. Together these cuts free LKR 30000.00 a month for your goal. Wants took 60% of your income.
- `NEEDS_BEHAVIOUR` Needs took 40% of your income. Rent cost LKR 25000.00 against a usual LKR 25000.00. Food cost LKR 15000.00 against a usual LKR 15000.00. Pay needs first and do not cut essentials to save faster.
- `SPENDING_PATTERN` You spent LKR 20000.00 in the first ten days, LKR 20000.00 in the middle and LKR 20000.00 in the last part of the month. That puts 33% of the month's spending in the first ten days.
- `SALARY_PLAN` On payday, move LKR 30000.00 to your goal or savings first. Keep LKR 40000.00 for needs and bills. Limit wants to LKR 30000.00, about LKR 7500.00 a week.
- `REVIEW_HIGH_WANTS` Recorded wants are LKR 60000.00; the rounded policy reference is LKR 40000.00. Review optional spending.
- `BUILD_EMERGENCY_BUFFER` Declared emergency reserves are LKR 20000.00; the next reserve milestone is LKR 40000.00. Build gradually after essentials and due payments.

**New**

- `CUT_WANTS` Shopping came to LKR 45,000 in November. You usually spend about LKR 12,000. Trying LKR 6,700 less on it next month would free that money for your plans. A LKR 38,300 budget for Shopping could help you stick to it.

### zero headroom

**Old**

- `CUT_WANTS` Food delivery: LKR 14000.00 this month against a usual LKR 12000.00. Cut LKR 3500.00. Shopping: LKR 11000.00 this month against a usual LKR 9000.00. Cut LKR 2750.00. Together these cuts free LKR 6250.00 a month for your goal. Wants took 36% of your income.
- `NEEDS_BEHAVIOUR` Needs took 64% of your income. Rent cost LKR 25000.00 against a usual LKR 25000.00. Transport cost LKR 20000.00 against a usual LKR 18000.00. Pay needs first and do not cut essentials to save faster.
- `SPENDING_PATTERN` You spent LKR 8333.33 in the first ten days, LKR 8333.33 in the middle and LKR 8333.34 in the last part of the month. That puts 33% of the month's spending in the first ten days.
- `SALARY_PLAN` On payday, move LKR 6250.00 to your goal or savings first. Keep LKR 45000.00 for needs and bills. Limit wants to LKR 18750.00, about LKR 4687.00 a week.
- `BUILD_EMERGENCY_BUFFER` Declared emergency reserves are LKR 2000.00; the next reserve milestone is LKR 11250.00. Build gradually after essentials and due payments.

**New**

- `CUT_WANTS` Food delivery came to LKR 14,000 in November. You usually spend about LKR 12,000. Trying LKR 2,100 less on it next month would free that money for your plans. A LKR 11,900 budget for Food delivery could help you stick to it.

## Live evaluation (GROQ)

| Profile | Old S/R/Sp/D | New S/R/Sp/D | Old outcome | New outcome |
|---|---|---|---|---|
| new user | 2/3/5/4 | 4/5/4/4 | AI | RULE (LOW_DATA, no send) |
| no income | 2/3/4/3 | 4/5/4/5 | RULE (TEXT_NUMBER_MISMATCH) | AI |
| income at month end (check-in on the 20th) | 2/3/4/3 | 5/5/5/4 | AI | AI |
| high needs, irregular income | 2/3/5/3 | 4/5/5/4 | RULE (INVALID_RESPONSE) | AI |
| goal progress | 1/3/5/2 | 5/5/5/5 | AI | AI |
| unrealistic goal date | 2/2/4/2 | 5/4/5/5 | RULE (HTTP_ERROR) | AI |
| festival-month spike | 4/2/5/2 | 4/5/5/4 | AI | AI |
| zero headroom | 4/2/4/2 | 5/5/5/5 | AI | AI |
| **Mean** | 2.38/2.63/4.50/2.63 | 4.50/4.88/4.75/4.50 | fallback 3/8 | fallback 1/8, partial 0 |

### new user

**Old**

- `CUT_WANTS` Your Food delivery spend is LKR 1,200.00 this month. Cutting LKR 300.00 will free LKR 300.00 each month for your goal.
- `SPENDING_PATTERN` You spent LKR 400.00 in the first ten days, LKR 400.00 in the middle ten days, and LKR 400.00 in the last part of the month. This means 33% of your monthly spending occurs early.
- `REVIEW_SPENDING_DEFICIT` Recorded spending exceeds recorded income by LKR 4700.00. Review the shortfall while protecting essential costs.

**New**

- `BUILD_RECORDING_HABIT` You have recorded 4 transactions in November. Adding each expense and income as it happens, for a couple of weeks, lets FINORA give you advice that fits your month.

### no income

**Old**

- `CUT_WANTS` Shopping: LKR 6000.00 this month against a usual LKR 5000.00. Cut LKR 1500.00. Entertainment: LKR 2000.00 this month against a usual LKR 2000.00. Cut LKR 500.00. Together these cuts free LKR 2000.00 a month for your goal.
- `SPENDING_PATTERN` You spent LKR 2666.66 in the first ten days, LKR 2666.66 in the middle and LKR 2666.68 in the last part of the month. That puts 33% of the month's spending in the first ten days.
- `REVIEW_SPENDING_DEFICIT` Recorded spending exceeds recorded income by LKR 38000.00. Review the shortfall while protecting essential costs.

**New**

- `NEEDS_BEHAVIOUR` You spent LKR 30,000 on needs in November, with rent accounting for LKR 20,000. Since no income is recorded yet, covering rent first is a solid approach. You can add any income when it arrives to complete the picture.
- `CUT_WANTS` You spent LKR 6,000 on Shopping in November, while your usual spend is around LKR 5,000. Cutting LKR 900 next month could free up cash for your goals. Setting a budget of LKR 5,100 for Shopping may help you stay on track.

### income at month end (check-in on the 20th)

**Old**

- `CUT_WANTS` Your Shopping spend this month is LKR 7000.00, compared with a usual LKR 5000.00. Reduce Shopping by LKR 2000.00. Your Food delivery spend this month is LKR 2000.00, compared with a usual LKR 2500.00. Reduce Food delivery by LKR 500.00. These cuts free LKR 2500.00 for your goal.
- `SPENDING_PATTERN` You spend LKR 3000.00 in the first ten days, another LKR 3000.00 in the middle ten days, and LKR 3000.00 in the final days of the month. This means 33% of all spending occurs early in the month. Consider delaying non‑essential purchases to later weeks to smooth cash flow.
- `REVIEW_SPENDING_DEFICIT` Recorded spending exceeds recorded income by LKR 35000.00. Review the shortfall while protecting essential costs.

**New**

- `NEEDS_BEHAVIOUR` Your needs have reached LKR 26,000 so far this month, with Rent accounting for LKR 20,000. Paying those essential expenses first is a solid approach. When your income arrives, adding it will complete the picture.
- `CUT_WANTS` Shopping has reached LKR 7,000 this month, while you usually spend around LKR 5,000. You could try reducing it by LKR 500 each week for the rest of the month.

### high needs, irregular income

**Old**

- `CUT_WANTS` Entertainment: LKR 6000.00 this month against a usual LKR 4000.00. Cut LKR 2000.00. Together these cuts free LKR 2000.00 a month for your goal. Wants took 13% of your income.
- `NEEDS_BEHAVIOUR` Needs took 107% of your income. Rent cost LKR 25000.00 against a usual LKR 25000.00. Health cost LKR 15000.00 against a usual LKR 5000.00. Pay needs first and do not cut essentials to save faster.
- `SPENDING_PATTERN` You spent LKR 2000.00 in the first ten days, LKR 2000.00 in the middle and LKR 2000.00 in the last part of the month. That puts 33% of the month's spending in the first ten days.
- `SALARY_PLAN` Needs and the wants limit already use this month's income, so close that gap before saving more. Keep LKR 48000.00 for needs and bills. Limit wants to LKR 4000.00, about LKR 1000.00 a week.
- `REVIEW_SPENDING_DEFICIT` Recorded spending exceeds recorded income by LKR 9000.00. Review the shortfall while protecting essential costs.

**New**

- `NEEDS_BEHAVIOUR` Your needs totaled LKR 48,000 in November, which is above your income of LKR 45,000. Rent was the biggest need at LKR 25,000. Covering your needs comes first, so there’s no saving step this month.
- `CUT_WANTS` Entertainment cost LKR 6,000 in November, higher than your usual LKR 4,000. Cutting LKR 900 from it next month could free money for your plans, and a budget of LKR 5,100 for Entertainment can help you stay on track.

### goal progress

**Old**

- `GOAL_PLAN` Your goal still needs LKR 80,000.00; you have already saved LKR 120,000.00 toward the target of LKR 200,000.00. To finish in the remaining 7 months you should transfer LKR 11,428.58 each month. In the past three months you averaged LKR 20,000.00 per month, which would have let you complete it in about 4 months. Following this month's plan keeps the timeline at 7 months.
- `CUT_WANTS` Shopping cost you LKR 16,000.00 this month versus the usual LKR 18,000.00, so cut LKR 4,000.00. Entertainment was LKR 10,000.00 against a typical LKR 11,000.00; reduce it by LKR 2,500.00. These cuts free LKR 6,500.00 for your goal, and your wants represent 22% of income.
- `NEEDS_BEHAVIOUR` Needs consume 42% of your income. Rent is LKR 30,000.00, matching its usual amount of LKR 30,000.00. Food costs LKR 20,000.00, also equal to its usual LKR 20,000.00. Prioritize paying these needs first and avoid cutting essentials.
- `SPENDING_PATTERN` You spent LKR 8,666.66 in the first ten days, another LKR 8,666.66 in the middle ten days, and LKR 8,666.68 in the final period. This places 33% of your monthly spending in the early part of the month.
- `SALARY_PLAN` On payday move LKR 11,428.58 to your goal or savings first. Keep LKR 50,000.00 for needs and bills. Limit wants to LKR 19,500.00, about LKR 4,875.00 each week. Retain the remaining LKR 39,071.42 as a buffer for unexpected expenses.
- `BUILD_EMERGENCY_BUFFER` Declared emergency reserves are LKR 60000.00; the next reserve milestone is LKR 150000.00. Build gradually after essentials and due payments.

**New**

- `CUT_WANTS` You spent LKR 16,000 on Shopping this month. Try cutting LKR 2,000 next month and aim for a LKR 14,000 budget.
- `WIN` Great job—your wants are LKR 4,000 lower than usual (13% less), you’ve already saved 60% of your goal, and you’ve kept up savings for 4 months straight. Keep this momentum by continuing to set aside your savings each month. That will keep your goal on track and strengthen your savings habit.
- `SALARY_PLAN` When you get paid, move LKR 11,428.58 to your goal right away. Keep LKR 50,000 for needs and aim for about LKR 5,750 in wants each week. The remaining LKR 35,571.42 can stay as a buffer for any surprise expenses.

### unrealistic goal date

**Old**

- `GOAL_PLAN` Your selected goal still needs LKR 480000.00: LKR 20000.00 saved of LKR 500000.00. To reach it by the target date in 2 months, move LKR 240000.00 to it every month. Over the last three months you added LKR 2000.00 a month on average. At that pace it takes about 240 months. With this month's salary plan below it takes about 19 months.
- `CUT_WANTS` Shopping: LKR 15000.00 this month against a usual LKR 12000.00. Cut LKR 3750.00. Food delivery: LKR 10000.00 this month against a usual LKR 8000.00. Cut LKR 2500.00. Together these cuts free LKR 6250.00 a month for your goal. Wants took 28% of your income.
- `NEEDS_BEHAVIOUR` Needs took 50% of your income. Rent cost LKR 25000.00 against a usual LKR 25000.00. Food cost LKR 20000.00 against a usual LKR 20000.00. Pay needs first and do not cut essentials to save faster.
- `SPENDING_PATTERN` You spent LKR 8333.33 in the first ten days, LKR 8333.33 in the middle and LKR 8333.34 in the last part of the month. That puts 33% of the month's spending in the first ten days.
- `SALARY_PLAN` On payday, move LKR 26250.00 to your goal or savings first. Keep LKR 45000.00 for needs and bills. Limit wants to LKR 18750.00, about LKR 4687.00 a week.
- `BUILD_EMERGENCY_BUFFER` Declared emergency reserves are LKR 5000.00; the next reserve milestone is LKR 11250.00. Build gradually after essentials and due payments.
- `SAVE_WITHIN_AVAILABLE_HEADROOM` Recorded headroom supports up to LKR 4500.00 toward the initial savings target. Confirm all essential costs and obligations first.

**New**

- `BUILD_EMERGENCY_BUFFER` Your emergency fund is LKR 5,000. Adding LKR 6,250 would reach your next safety step. You could start with LKR 4,500 this month, once your needs are covered.
- `GOAL_PLAN` You’ve reached 4 % of your goal and already have LKR 20,000 saved. You could move LKR 23,700 to the goal on payday, which would put you on track for about 21 months. If that timing feels tight, you might spread the transfer over a longer period.
- `CUT_WANTS` In November you spent LKR 15,000 on Shopping, while your usual amount is around LKR 12,000. You could try cutting LKR 2,200 next month, and aim for a budget of LKR 12,800 to stay on track.
- `SALARY_PLAN` When payday arrives, you could transfer LKR 23,700 to your goal first. Then set aside LKR 45,000 for needs and bills, and try to limit wants to about LKR 5,325 each week.

### festival-month spike

**Old**

- `CUT_WANTS` Your Shopping spend this month is LKR 45,000, far above the usual LKR 12,000, so cut LKR 22,500. Entertainment is LKR 15,000 versus the usual LKR 5,000; cut LKR 7,500. These cuts free LKR 30,000 for your goal, and wants currently represent 60 % of your income.
- `NEEDS_BEHAVIOUR` Needs account for 40 % of your income. Rent is LKR 25,000, matching its usual amount of LKR 25,000. Food expenses are LKR 15,000, also equal to the usual LKR 15,000. Keep these essentials protected and avoid cutting them.
- `SPENDING_PATTERN` You spent LKR 20,000 in the first ten days, another LKR 20,000 in the middle ten days, and LKR 20,000 in the final days. This means 33 % of the month’s spending occurs early.
- `SALARY_PLAN` When you receive your salary, transfer LKR 30,000 straight to your goal or savings. Allocate LKR 40,000 for needs and bills. Cap your wants at LKR 30,000, which works out to roughly LKR 7,500 each week.
- `REVIEW_HIGH_WANTS` Recorded wants are LKR 60000.00; the rounded policy reference is LKR 40000.00. Review optional spending.
- `BUILD_EMERGENCY_BUFFER` Declared emergency reserves are LKR 20000.00; the next reserve milestone is LKR 40000.00. Build gradually after essentials and due payments.

**New**

- `CUT_WANTS` Your Shopping spend was LKR 45,000 this month. Your usual amount is around LKR 12,000, so cutting LKR 6,700 next month can free up cash for your goals. Setting a budget of LKR 38,300 for Shopping may help you stay on track.

### zero headroom

**Old**

- `CUT_WANTS` Food delivery cost you LKR 14000 this month versus the usual LKR 12000. Cutting LKR 3500 from that category frees money. Shopping cost you LKR 11000 this month against the usual LKR 9000. A cut of LKR 2750 there adds to the total reduction of LKR 6250, which can be directed to your goal. Your wants currently represent 36% of your income.
- `NEEDS_BEHAVIOUR` Needs account for 64% of your income. Your rent is LKR 25000, matching the usual amount of LKR 25000. Transport expenses are LKR 20000 this month, compared with the usual LKR 18000. Prioritise these essential needs and avoid cutting them while you work on reducing wants.
- `SPENDING_PATTERN` You spent LKR 8333.33 in the first ten days of the month. Another LKR 8333.33 was spent in the middle ten days. The remaining LKR 8333.34 was used in the final days. This means 33% of your monthly spending occurs early in the month.
- `SALARY_PLAN` On payday move LKR 6250 straight to your goal or savings. Allocate LKR 45000 for your needs and regular bills. Cap your wants at LKR 18750 for the month. That works out to about LKR 4687 each week for discretionary spending.
- `BUILD_EMERGENCY_BUFFER` Declared emergency reserves are LKR 2000.00; the next reserve milestone is LKR 11250.00. Build gradually after essentials and due payments.

**New**

- `CUT_WANTS` You spent LKR 14,000 on Food delivery this month, while you typically spend around LKR 12,000. You could try cutting LKR 2,100 from that category next month, which would free money for your plans. Setting a budget of LKR 11,900 for Food delivery can help you stay on track.

