# Thilina 3 — AI advice pipeline (T26–T29)
Rules and workflow: see `CLAUDE.md` (rules 2 and 3 apply to every task here). Status lives in `trackers/INDEX.md`.
**Detail: expanded backend scope** — T27–T29 are preparatory, mocked-only and pending team acceptance.

---

### T26 · AI-safe fact and response schema · `FR09`
**Lead:** Thilina · **Depends on:** T21, T25 · **Touches:** `api:advice/ai/`, `api-test:advice/`, `docs/ai-schema.md`, `docs/ai-response.schema.json`
- [x] T26.1 `FactSheet {month,facts,categoryLabels}` DTO: FactKey enum whitelist + fixed NEED/WANT/SAVINGS labels only; factory reads numeric aggregates, never user-entered labels/entities
- [x] T26.2 Strict response JSON schema: list of `{actionId,text,numbers[{factKey,value,unit,period}]}`, no extra fields, at most six eligible catalogue actions
- [x] T26.3 Fixed system prompt + serialized whitelist/eligible actions in `AiPrompt`; documented safety and missing-data contract
- [x] T26.4 Adversarial fixtures include actual database merchants/notes, email/instruction category names and cross-user source isolation
- [x] T26.5 D58: coaching FactKeys with units LKR/PERCENT/MONTHS, `slotLabels` limited to built-in names (custom → Other want/need), `factGuide` glossary in the prompt, schema up to 12 items

**Done when**
- [x] Test: FactSheet serialisation never contains fields outside the whitelist

**Handoff notes:**
- 2026-11-22 backend T25/T26 and catalogue explicitly approved by Thilina; code/doc schema share AdviceItem and FactKey. Missing facts omitted; labels are canonical, not potentially identifying category names.
- Privacy fixture proves actual transaction merchant/note/account/category injection and user details never enter serialized facts or prompts; other-user facts isolated.
- 12 advice/privacy tests passed on Java 17 + isolated `finora_test`; evidence `api/target/t25-t26-tests.log`. Schema/prompt are constraints, not a substitute for T29 verification.
- Next: review the feature PR; implement mocked providers and verification before any generated text can be delivered. No provider calls, keys, prompts or replies logged; T50 was not repeated.
- 2026-11-25 D58: FactSheet gained `slotLabels`; privacy fixtures confirm the injected custom category, goal name and merchants never reach the payload.

---

Execution 33 verified provider-disabled V1 delivered payload keys, decimal provenance and nullable IDs/ratings, plus matching Android DTO decoding. T26 review and dependency gates remain open.

### T27 · Server-only Groq integration · `FR09`
**Lead:** Thilina · **Support:** Sevindu · **Depends on:** T04, T26 · **Touches:** `api:advice/ai/`
- [x] T27.1 `LlmClient` and HTTPS Groq JSON-mode adapter; existing key property, explicit model, disabled by default; timeout 15 s
- [x] T27.2 Handle 429/5xx/timeouts/I/O with one retry then bounded failure result
- [x] T27.3 Log only request id, latency, status, token counts — never the prompt, reply, key or exception details

**Done when**
- [x] Tests with mocked HTTP: success, 429, timeout, invalid JSON

**Handoff notes:**
- 2026-11-22: Mocked HTTP client tests 19/19 PASS. Groq/Gemini clients implemented. Live provider, exact retry behavior and final security review pending.
- Final PR verification 2026-11-22: reconciled origin/main a0b5dfb without rewriting 72ec247/ed33c41. Mocked clients/verifier/pipeline 51/51 passed; full offline Java 17 verify 253/253, zero failures/errors/skips, exit 0; JaCoCo service lines 692/702 (98.58%), gate passed. Logs: api/target/final-pipeline-focused.log and final-pipeline-verify.log.
- Documentation now describes disabled configuration, explicit models, object envelope, retry and privacy contract. No live calls, credentials or provider acceptance; task remains in-progress pending review.
- D44 live acceptance needs Thilina-approved model IDs, authorized `GROQ_API_KEY` and `GEMINI_API_KEY` in the isolated environment, and a numeric call budget.

---

### T28 · Gemini backup and rule fallback · `FR09`
**Lead:** Thilina · **Depends on:** T27 · **Touches:** `api:advice/ai/`, `api:advice/`
- [x] T28.1 HTTPS Gemini JSON-mode adapter; header key, explicit model, configurable unique provider order
- [x] T28.2 Transport failure → backup; both fail or verification rejects → canonical rule advice

**Done when**
- [x] Mocked failure paths end in valid advice; live acceptance remains pending

**Handoff notes:**
- 2026-11-22: Pipeline tests 13/13 PASS. Fallback implementation added. Full fallback acceptance and live integration pending.
- Final PR run: 51 focused / 253 full tests passed. T30 now delivers through the V1 USER endpoint. Backup, fallback and ownership were exercised with mocked providers. Live Gemini backup under D44 remains open.

---

### T29 · Number and claim verification · `FR09 / NFR-AIN`
**Lead:** Thilina · **Depends on:** T26, T27 · **Touches:** `api:advice/verify/`
- [x] T29.1 Provisional exact eligible text/number matching: LKR lossless to 2 decimals, no tolerance; return trusted canonical advice only
- [x] T29.2 Reject malformed/duplicate/extra fields, ineligible or duplicate actions, unsupported claims, wrong units/periods and fabricated values
- [x] T29.3 V8 owner-scoped verification events save verified flag and bounded reason; no raw text
- [x] T29.4 D58 free-wording check for coaching sections: every number matches a fact in order (key/unit/period), all eligible sections present (`MISSING_SECTION`), unsafe phrasing rejected (`UNSAFE_TEXT`)

**Done when**
- [x] Mocked verifier tests reject unsupported claims, fabricated values, wrong month/unit and extra precision; valid eligible replies pass

**Handoff notes:**
- 2026-11-22: Verifier tests 19/19 PASS. V8 migration validated. Final number-verification policy and real-world pass rate pending.
- Final PR run: 51 focused / 253 full tests passed; provisional exact-claim policy documented in docs/ai-schema.md. No tolerance, semantic verification or real pass rate approved; T29 stays in-progress pending team policy acceptance.
- T30 uses the existing verifier and preserves canonical fallback. Thilina's independent review covers the privacy allowlist, exact claims and live provider behavior under D44.
- 2026-11-25 D58: live Groq `openai/gpt-oss-120b` verified coaching for 2026-10 and 2026-11 on the synthetic account; one HTTP 400 fell back to rules; Gemini `gemini-3.8-flash` returned 503 each time. Unsafe-phrase list needs Thilina review.
- 2026-11-27 Thilina unsafe-phrase review: the verifier rejects listed borrowing, investment, guarantee, link and essential-cut wording and falls back on an invalid section. The eleven contradiction fixtures show that correct numbers and a phrase list cannot establish the financial conclusion. PR #30 adds sign preservation. D59/D60 do not adopt structured personalization; the existing structured adapter and Sinhala candidate remain isolated pending policy and language review.

---

### T80 · Supportive, realistic AI advice (coach V2) · `FR09 / FR10 / UX`
**Lead:** Sevindu · **Support:** Thilina (facts, verifier, evaluation), Sahan (Android advice screen) · **Depends on:** T25, T26, T29, T30, T66 (D85) · **Detail:** expanded and approved by Sevindu on 2026-12-03; implemented 2026-12-04 under D86
**Touches:** `api:advice/` (`AdviceDeliveryService`, `AdviceDeliveryRepository`, `AdvicePipelineService`), `api:advice/ai/` (`FactKey`, `FactSheetFactory`, `CoachingInputs`, `AiPrompt`), `api:advice/rules/` (`RuleAdviceEngine`, `CoachingQueries`), `api:advice/verify/AdviceVerifier`, `mig:V29__advice_coach_v2.sql`, `and:ui/advice/` (`AdviceActivity`, `AdviceRules`, view model), `res:layout/activity_advice*.xml`, `res:values*/strings.xml`, `docs/ai-schema.md`, `docs/api-contract.md`

Why: users find the advice critical, unrealistic and hard to act on. Causes found in the code: advice for the current month is generated on first view and frozen (day-2 advice for the whole month); cuts are 25–50% of a category (`suggestedCut`); no progress facts, so nothing positive can be said; no data-sufficiency check; up to five long sections; one failed section sends the whole reply to the rule templates (`AdvicePipelineService`). Sources: DeepSeek and ChatGPT proposals reviewed 2026-12-03 (ChatGPT's docx is not committed).

- [x] **T80.1 [API] Advice timing (frozen-advice fix)**
  - V29: `advice.kind ENUM('MONTHLY','CHECKIN') NOT NULL DEFAULT 'MONTHLY'`, `advice.data_through DATE NULL`; delivery key becomes (user, month, goal, kind). Existing rows stay MONTHLY.
  - `GET /api/v1/advice?month=M`: M before the current Colombo month → MONTHLY advice for the completed month (generated on first view, stored). M = current month and day ≥ 15 → CHECKIN (generated once, month-to-date facts). M = current month and day < 15 → 200 `{kind:"NONE", checkInFrom:"YYYY-MM-15", items:[]}`; no LLM call.
  - Response adds `kind`, `dataThrough`, `focus` (see T80.5). Old fields unchanged for older apps.
- [x] **T80.2 [API] Data sufficiency**
  - New facts: `RECORDED_TRANSACTIONS` (COUNT, income + expense in the period), `RECORDED_DAYS` (DAYS, distinct transaction dates), `HISTORY_MONTHS` (COUNT, earlier completed months with ≥ 10 transactions, max 3).
  - `LOW_DATA` = < 10 transactions or < 5 recorded days. Then no coaching sections; focus = new catalogue item `BUILD_RECORDING_HABIT` (fixed text with `RECORDED_TRANSACTIONS`).
  - Any "compared with usual" fact needs `HISTORY_MONTHS` ≥ 2, otherwise omitted.
  - Verifier and Android unit rendering accept `COUNT` and `DAYS` (whole numbers).
- [x] **T80.3 [API] Realistic amounts**
  - Replace `suggestedCut`: `TOP_WANT_n_CUT` = round down to LKR 100 of min(15% of spend, spend − the user's lowest month for that category in history); no history → 10% of spend. Slot dropped when the cut < LKR 500. `WANTS_CUT_TOTAL` = sum of kept slots.
  - `TOP_WANT_n_CUT_WEEKLY` (check-in only) = cut ÷ weeks left in the month, round down to LKR 50.
  - `TYPICAL_MONTHLY_NEEDS` = median NEEDS over history. Check-in only: `EXPECTED_REMAINING_NEEDS` = median NEEDS spent after today's day-of-month in history months.
  - `PROTECTED_SAVINGS_HEADROOM` = max0(INCOME − CONSUMPTION − SAVINGS_ALLOCATED − EXPECTED_REMAINING_NEEDS) (monthly: remaining needs = 0). Replaces `AFFORDABLE_SAVINGS` in saving suggestions. `SAVINGS_TARGET` = min(5% of income, headroom); no savings ask when headroom < LKR 500.
  - `EMERGENCY_STEP_AMOUNT` = max0(`EMERGENCY_NEXT_TARGET` − `EMERGENCY_RESERVE`); text uses the step, not the target.
- [x] **T80.4 [API] Verified wins** (new section `WIN`, eligible only when at least one win fact exists; never invented)
  - `WANTS_BELOW_USUAL` (LKR) = max0(median wants for the same part of the month in history − WANTS); `WANTS_BELOW_USUAL_PCT`; win only when ≥ 5% and `HISTORY_MONTHS` ≥ 2.
  - `FOCUS_GOAL_PROGRESS_PCT` = 100 × min(saved, target) ÷ target; `FOCUS_GOAL_NEXT_MILESTONE_PCT` (next of 25/50/75/100); `FOCUS_GOAL_MILESTONE_GAP` (LKR).
  - `SAVINGS_STREAK_MONTHS` (COUNT) = consecutive completed months with savings allocated > 0; win only when ≥ 2.
  - Budgets kept and other win types are phase 2.
- [x] **T80.5 [API] One focus, chosen by the server** (first match wins; flags stay on the server)
  1. `LOW_DATA` → `BUILD_RECORDING_HABIT`
  2. Focus goal reached → `GOAL_PLAN` (celebrate, next goal)
  3. No recorded income → `NEEDS_BEHAVIOUR` (protect needs, no savings ask)
  4. NEEDS > INCOME → `NEEDS_BEHAVIOUR` (no savings ask)
  5. CONSUMPTION > INCOME and `WANTS_CUT_TOTAL` ≥ 500 → `CUT_WANTS`
  6. Emergency reserve below its first step and headroom ≥ 500 → `BUILD_EMERGENCY_BUFFER`
  7. Goal behind (months at pace > months left, or no pace) → `GOAL_PLAN`
  8. `WANTS_CUT_TOTAL` ≥ 500 → `CUT_WANTS`
  9. Headroom ≥ 500 and goal incomplete → `SALARY_PLAN`
  10. Unmarked loan bills → `REVIEW_UNMARKED_LOAN_BILLS`
  11. Otherwise → `WIN` only ("keep going")
  - The LLM gets the focus, `WIN` when eligible, and at most 3 other eligible sections (by the order above). The response adds `focus: {actionId, button}` where `button` is `SET_BUDGET {categoryId, amount}` (from the CUT_WANTS top slot: this month's spend − cut, as a fact) or `GOAL_TRANSFER {goalId, amount}` (from `PLAN_GOAL_TRANSFER` or the milestone gap), or null. IDs stay on the server side of the LLM call.
- [x] **T80.6 [API] Prompt, per-section fallback, templates**
  - `AiPrompt.SYSTEM`: supportive and specific coach (name the category, the amount and the time frame); focus = win (if eligible) → one step → why, 2–4 sentences; tips 2–3 sentences; "you could/try" wording; banned: overspending, failure, waste, bad, must, should have; no invented equivalents ("one meal a week"); no repeated disclaimers (the app shows one footer). Number rules unchanged.
  - Per-section fallback: verify each item; a failed section is replaced by its rule template; if the focus fails, the whole reply falls back (current behaviour). Verification events record each failed section's reason.
  - Rewrite `RuleAdviceEngine` templates in the same voice (EN); Android `AdviceRules` SI wording to match.
  - Soft tone check (log only, no fallback): banned words, > 5 sentences, missing win when eligible.
- [x] **T80.7 [AND] Advice screen**
  - Opens on the last completed month; current month shows the check-in, or "Your check-in arrives on the 15th" for `kind:"NONE"`.
  - Focus card at the top with its button: "Set this budget" opens the budget form pre-filled; "Move LKR X to my goal" opens the goal contribution pre-filled. Nothing is saved without the user confirming.
  - "More tips" collapsed below; footer "Based on your records up to {dataThrough}". COUNT/DAYS units rendered. EN + SI strings.
- [x] **T80.8 Tests and evaluation**
  - API unit tests per fact (zero income, no history, one history month, goal complete, zero target, cut below floor, last day of month) and per focus rule; verifier tests for COUNT/DAYS and per-section fallback; delivery tests for MONTHLY / CHECKIN / NONE and the frozen-advice fix.
  - Synthetic profiles (no live calls without Sevindu's OK): new user; no income; income at month end; high needs with irregular income; goal progress; unrealistic goal date; festival-month spike; zero headroom. Run old and new prompts, score each 1–5 on supportive / realistic / specific / doable, and record the fallback rate.
  - Android JVM tests for focus card, button pre-fill and `NONE`; instrumentation suites updated.

- [ ] **T80.9 Refresh, earlier advice, copy and "advice ready" (D87)**
  - [x] T80.9.1 [API] V30: `advice.replaced_at DATETIME(6) NULL`; `users.advice_notice_month CHAR(7) NULL`; `alert_events.type` adds `ADVICE_READY`.
  - [x] T80.9.2 [API] `POST /api/v1/advice/refresh?month&mode&goalId`: completed months only (current/future → 400), 3 per user and month across goals (→ 409 `ADVICE_REFRESH_LIMIT`), same lease as delivery; the old row gets `monthly_delivery = NULL`, `replaced_at = now` in the same transaction as the insert; an empty pipeline result is not counted. MONTHLY responses add `refreshesLeft` and `earlierCount`.
  - [x] T80.9.3 [API] `GET /api/v1/advice/earlier?month&goalId`: replaced MONTHLY versions for that month and goal, newest first, with `createdAt` and rating (read-only).
  - [x] T80.9.4 [API] `ADVICE_READY` alert: 09:00 Colombo on the 1st, users with ≥ 1 transaction last month (eligibility as T34), stored once per user and month, type-only push. `GET /api/v1/advice/notice` → `{month, show}`; `POST /api/v1/advice/notice {month}` marks it shown.
  - [ ] T80.9.5 [AND] Advice screen: current-month message, Refresh button with count and confirmation, "Earlier advice (n)", copy icon per section, "Copy all", selectable text; EN + SI strings.
  - [ ] T80.9.6 [AND] `ADVICE_READY` notification opens last month's advice; Home pop-up (View advice / Later) on the first open in a new month.
  - [x] T80.9.7 Tests: API refresh/limit/shared-across-goals/not-counted/earlier/rating, alert recording and notice; Android JVM tests for the refresh label, copy text and notice month.
- [ ] **T80.10 Alerts raised on the phone, no Firebase (D88)**
  - [x] T80.10.1 [AND] `LocalAlerts` + `LocalAlertWorker` (WorkManager 2.10.1): periodic check at 09:00 Colombo and a one-off check on each Home open; online it saves a snapshot (alert switches, budget states, bills this + next month, goals: ids/states/dates only), offline it uses the saved one; sign-out (or no USER session) cancels both and clears it.
  - [x] T80.10.2 [AND] `LocalAlertRules`: budget NEAR/OVER this month; unpaid bill due within 0–2 days; active goal ≤ 7 days; advice reminder on days 1–3 for the month that ended; each key once, kept 62 days.
  - [x] T80.10.3 [AND] Wording: "{Month} has ended. Check your {Month} advice in FINORA."; Home pop-up "{Month} has ended"; bill text "due within 2 days" (EN + SI).
  - [x] T80.10.4 [AND] Firebase removed: `FinoraMessagingService`, `PushRegistration`, manifest service, FCM gradle properties and dependency.
  - [x] T80.10.5 Tests: `LocalAlertRulesTest` (8: rules, settings off, advice days, 09:00 delay incl. year rollover, pruning).
  - [ ] T80.10.6 Device check: notifications appear offline (airplane mode) from the saved snapshot; tap opens last month's advice; nothing after sign-out.

**Phase 2 (not in this task):** conservative income for irregular earners, wants in the 7 days after a major income, budgets kept last month, emergency cover in days, festival planning the month before (labels only from user settings), Sinhala advice written directly by the LLM (the API has no advice language today).

**Approved 2026-12-03 (Sevindu):** thresholds (10 transactions / 5 days, 15% cut, LKR 500 floor, day 15); `kind:"NONE"` before the 15th; the 3-tip limit; button types.

**Done when**
- [x] `./mvnw test` passes with the new fact, focus, verifier and delivery tests; `./gradlew testV1DebugUnitTest assembleV1Debug lintV1Debug` pass
- [x] Synthetic evaluation shows the new advice scores higher than the old on all four measures and the fallback rate is not higher
- [x] Emulator check: completed month, check-in, `NONE`, low-data user, focus button pre-fills the form
- [ ] Human review (`done` = reviewed + tests passing)

**Handoff notes:**
- 2026-12-03: outline written from D85 and approved by Sevindu; implementation deferred, no code yet.
- 2026-12-05 (D87, T80.9): V30; `AdviceDeliveryService.refresh/earlier/notice`, `AdviceDeliveryRepository.replace/claimRefresh/earlier`; `AlertService.runAdviceReady` + 09:00-on-the-1st cron; Android Refresh button/confirm, "Earlier advice", copy icon + "Copy all", `AdviceNoticeModel` Home pop-up, ADVICE_READY tap → `SessionNavigation.OPEN_ADVICE` → Advice.
  Tests: API 604/604 (2 skipped) incl. 6 new delivery, 1 controller, 2 alert tests; Android 231/231 unit incl. `AdviceRefreshRulesTest`; lint 0 errors. T80.9.5/.6 not yet checked on a device; SI strings need Sahan's review; push needs `FIREBASE_CREDENTIALS` on the server.
- 2026-12-06 (D88, T80.10): alerts moved to the phone (`notifications/LocalAlerts`, `LocalAlertWorker`, `LocalAlertRules`), Firebase removed from the app; server alert code untouched (sends nothing without device tokens). Android 239/239 unit tests, debug build OK, lint 0 errors (4 old warnings). Device check T80.10.6 and SI wording review pending.
- 2026-12-04 (D86 early start): V29 + `CoachPlanner`, V2 facts in `FactSheetFactory.coach`/`CoachingQueries.loadV2`, V2 templates `RuleAdviceEngine.v2`, `AdviceVerifier.verifyPlan`, `AiPrompt.SYSTEM` (D58 prompt kept as `SYSTEM_D58` for evaluation), delivery MONTHLY/CHECKIN/NONE with a Colombo clock; Android focus card, button pre-fill, "More tips", footer, EN/SI strings.
- Tests: API 26 new (`CoachV2Test`, `CoachDeliveryTest`) + updated delivery/coaching tests; Android `AdviceFocusRulesTest` + preset tests. Lint needs JDK 21+: run Gradle with `JAVA_HOME` = Android Studio `jbr` (JDK 17 crashes lint on `List.removeLast`).
- 2026-12-04 (to review): T80.8 ticked. `./mvnw test` 596 tests, 0 failures/errors, 2 skipped (gated live ITs); `CoachV2Test` 20/20, `CoachDeliveryTest` 6/6. Android `testV1DebugUnitTest` 227/227 (`AdviceFocusRulesTest` 7/7), assemble + lint OK. Open review point: rule 8 `CUT_WANTS` when wants are below usual (see `docs/t80-evaluation.md`).
- T80.8: live Groq evaluation done (`docs/t80-evaluation.md`): new beats old on all four measures, fallback 1/8 (low data, no send) vs 3/8; sends need ~35 s spacing on this key (429). Open: `D58GoalPickerTest` rebaseline. D86 choices await Sevindu's review; SI strings need language review.
- Emulator check 2026-12-04 passed (Pixel_8, EN, rule text): `T80EmulatorCheckTest` phases `monthly` and `checkin` (API via `api-test:advice/T80CheckInServer`, advice clock fixed at 20 Nov), fixtures `scripts/t80_seed_advice_fixtures.py`; table in `docs/t80-evaluation.md`. SI/large text/TalkBack not checked.
- `D58GoalPickerTest` not re-baselined: it needs the T55 benchmark fixtures and asserts the current month is Nov 2026, so it cannot run now; its D58 wording checks need replacing when T55 picks a new benchmark month. T66/T73 instrumentation tests updated for the focus card and the last-completed-month default.


### T81 · Refreshed advice shows only "What is going well" · `FR09 / bug`
**Lead:** Sevindu · **Depends on:** T80 (T80.9) · **Touches:** `api:advice/rules/CoachPlanner`, `api:advice/ai/FactSheetFactory`, `api:advice/rules/CoachingQueries`, `api:advice/AdviceDeliveryService`, `api-test:advice/CoachDeliveryTest`

Reported 2026-12-06 by Sevindu on the live server: after adding a past goal saving dated in a completed month and tapping **Refresh advice**, the new advice showed only `WIN`; "Where to cut wants" (`CUT_WANTS`) and "Your needs spending" (`NEEDS_BEHAVIOUR`), shown before the refresh, were gone.

Found so far (code reading + test): the app shows every item the server returns (focus card + "More tips"); `AdviceVerifier.verifyPlan` always returns every planned item (a failed section falls back to its rule text, it is not dropped); a goal contribution is not a transaction and does not change `INCOME`, `NEEDS` or the wants cuts. So "only WIN" means `CoachPlanner.plan` matched none of rules 2–10 for the refreshed month: some other fact changed (e.g. income or needs for that month, history months, or the focus goal sent with the refresh), or a rule depends on a fact in a way the tests do not cover. The seeded reproduction keeps every section.

- [x] T81.1 Collect from the server (read-only): both versions of that month (sections, focus, source, verified, `data_through`, created/replaced, focus goal) and the verification events after the refresh.
- [x] T81.2 Rebuild that month's facts locally from the account's numbers only (no names or merchants) and find which planner rules stopped matching, and why.
- [x] T81.3 Fix the cause. If "a win and nothing to fix" turns out to be correct for that data, decide whether a completed month should still show its needs/wants overview, and record it in `docs/decisions.md`. → correct for the data; Sevindu chose an overview section (D89).
- [x] T81.4 Regression test with the reported data shape; full `./mvnw verify`: `CoachV2Test.aCompletedMonthWithNothingToCutStillShowsItsNeedsAndWantsOverview`; verify 606 tests, 0 failures, 2 skipped, coverage met.
- [x] T81.5 Seeded refresh after a later goal saving keeps every section: `CoachDeliveryTest.aGoalSavingAddedLaterKeepsTheOtherSectionsOnRefresh` (CoachDeliveryTest 13/13).

**Done when**
- Refreshing a completed month after adding a goal saving keeps every section that still applies to the data; full API tests pass.

**Handoff notes:**
- 2026-12-06 cause (server data, read-only): replaced version id 6 was written by the D58 rules on 2026-11-30, before V29 (2026-12-05 16:48 UTC); the refresh (id 11) was the first T80 run for that goal. Under T80: 1 history month, wants cuts < LKR 500 (Shopping 2,890 / Other 1,283.33 at 10%), needs 29% of income, and the 200,000 saving put the goal on pace → only SALARY_PLAN + WIN. No storage, verifier or app defect.
- D89: new section `MONTH_OVERVIEW` (`CoachPlanner`, `RuleAdviceEngine.v2`, `RuleAdviceEngine.SECTIONS`, `AiPrompt.SYSTEM`), completed months with income only, when no NEEDS_BEHAVIOUR/CUT_WANTS; never the focus. Android heading "Your month at a glance" (`advice_section_overview`, EN + SI), wallet icon. Docs: `ai-schema.md`, `ai-response.schema.json` (also added the missing T80 ids and COUNT/DAYS).
- Updated `CoachV2Test.cutsThenSalaryPlanThenLoanBillsThenWinOrKeepGoing` (calm month now KEEP_GOING/WIN + overview). Android `testV1DebugUnitTest` 239/239, `assembleV1Debug` OK, lint 0 errors (4 old warnings). Existing stored advice is unchanged until refreshed. SI heading needs Sahan's review (T39); not yet checked on a device.
