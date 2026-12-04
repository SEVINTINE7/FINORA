# T80.8 coach V2 evaluation

Eight synthetic profiles (invented aggregates, no user data) in `api-test:advice/T80CoachEvaluationIT.java`.
Scores use the fixed 1–5 rubric in that file (S = supportive, R = realistic, Sp = specific, D = doable). The rubric
is mechanical and was written with the templates, so treat it as a regression check, not an independent judgement.

- **Dry run (2026-12-04):** rule templates only, no provider. Run: `./mvnw test -Dtest='T80CoachEvaluationIT#dryEvaluation' -Dsurefire.failIfNoSpecifiedTests=false`.
- **Live run: not run yet.** It needs a provider key in the environment (D86). Run:
  `FINORA_T80_APPROVED=true GROQ_API_KEY=… ./mvnw test -Dtest='T80CoachEvaluationIT#liveEvaluation' -Dsurefire.failIfNoSpecifiedTests=false`
  (16 sends at most: one per profile and prompt; the new-user profile sends nothing under V2). The report is written to `api/target/t80-evaluation-live.md`.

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

