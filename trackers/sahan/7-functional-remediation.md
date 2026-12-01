# Sahan 7 — Android functional defect remediation and acceptance (T78)

### T78 · Android Functional Defect Remediation and Acceptance

**Lead:** Sahan (Android implementation and verification) · **Support:** Sevindu (API, design and dependency decisions), Thilina (financial reporting and QA) · **Depends on:** T78.2 → T09, T10, T11; T78.3 → T20, T24, T38. T78.1 retains T67 evidence and its open acceptance. · **Touches:** Android category and transaction forms, dashboard and Insights navigation, associated resources and tests. Backend ownership stays with Sevindu and Thilina.

**Objective:** Address the reported custom-category assignment and Home Health Score navigation defects. Preserve Java/XML, view IDs, BigDecimal accuracy, FLAG_SECURE, authorization, existing UI and API contracts. Carry forward the [final remediation checklist](../../docs/finora-final-remediation-checklist.md).

- [x] T78.1 Register the SMS regression baseline by reference. T67 commits 254f2df, 0602fbd, d058d4e and 748b159 cover editable multiline input, clipboard paste, known parsing, unknown manual completion, explicit confirmation, exact money, scoped fingerprint protection, retry and selected-account text fit. Reuse [verified T67 evidence](../../docs/t67-paste-sms-follow-up.md). Physical handset, spoken TalkBack, Sinhala review and fingerprint limitations stay open. T76 remains separate.
- [x] T78.2 Investigate and verify custom category assignment on create and edit. Trace category creation, retrieval, type filtering, Android selectors, request category ID, server ownership and validation, persistence and reporting. Verify both custom kinds, defaults, reassignment, refresh and fresh sign-in, filtering, rename and historical associations, archive/delete rules, cross-user rejection, and Dashboard/T17 budget/T21 analytics consistency. Keep semantic codes and financial values unchanged. Coordinate any backend changes with the owner.
- [x] T78.3 Reproduce Home Health Score navigation. Reuse the Insights Score Details route and selected month. Verify destination, navigation state, repeated taps, Back and the existing Insights entry point. Preserve loading, error, retry and score calculation. Verify English/Sinhala, light/dark, accessibility and 130% text.
- [ ] T78.4 Verify T76 bank SMS integration under D81 once the approved parser and definitions are available. Cover prefill, missing fields, explicit confirmation, persistence, Dashboard totals, duplicate recovery and session isolation using synthetic fixtures. Retain T67’s separate physical and translation requirements.

**Done when**

- [x] Reproduction and corrected behavior are evidenced on the isolated Android journey. Run affected JVM tests, V1 debug/test builds and lint, with focused isolated MySQL tests if backend behavior changes. Preserve baseline test results and identify any additional required device or spoken checks.
- [ ] Exact revisions, test results and limitations are recorded. Independent review covers the final revision, with owner approvals for contract or dependency changes and any required real-device acceptance.

**Handoff notes:**
- D79 records the scoped team-lead authorization reported by Sahan. T10/T11 retain review status.
- T78.2 at baseline 1011c7f: the reported failure did not reproduce. Android 17 at 130% passed a live isolated API journey with custom income/expense category selection, default-to-custom editing, exact-cent filters, category rename preserving the ID and history, Dashboard totals, and fresh sign-in persistence. The change adds regression coverage. Production Android and API behavior were preserved.
- T78.2 verification: Espresso 1/1, JVM 206/206, APKs built, zero lint errors and four baseline warnings. 47 focused backend tests passed for category/transaction contracts, isolation, in-use deletion, dashboard, budget and metrics.
- T78.3 reproduced the non-clickable Home score card on 8f62a50. Home now opens the shared Score Details route for the displayed month and suppresses repeated launches until Home resumes. Existing loading, retry, score calculation and Advice routing were preserved.
- T78.3 verification: isolated Android 17/API with synthetic accounts passed 4/4 English/Sinhala light/dark journeys at 130%, including accessible click action, rendered month, rapid taps, Back, retained Home selection and the existing Insights route. JVM 206/206, V1 debug and instrumentation APKs built, lint zero errors and four baseline warnings. This is automated accessibility evidence. Physical and spoken acceptance remain tracked separately.
- The approved senderless BOC Transfer Credit fixture still returns `UNKNOWN_FORMAT` on the current parser. The [D81 outline](../../docs/t76-bank-sms-engine.md#acceptance) pins the expected output and explicit missing-date selection for the first T76.3 increment. BOC Inbox remains pending exact sender evidence.
