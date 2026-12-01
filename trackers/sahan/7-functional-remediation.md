# Sahan 7 — Android functional defect remediation and acceptance (T78)

### T78 · Android Functional Defect Remediation and Acceptance

**Lead:** Sahan (Android implementation and verification) · **Support:** Sevindu (API, design and dependency decisions), Thilina (financial reporting and QA) · **Depends on:** T78.2 → T09, T10, T11; T78.3 → T20, T24, T38. T78.1 retains T67 evidence and its open acceptance. · **Touches:** Android category and transaction forms, dashboard and Insights navigation, associated resources and tests. Backend ownership stays with Sevindu and Thilina.

**Objective:** Address the reported custom-category assignment and Home Health Score navigation defects. Preserve Java/XML, view IDs, BigDecimal accuracy, FLAG_SECURE, authorization, existing UI and API contracts. Carry forward the [final remediation checklist](../../docs/finora-final-remediation-checklist.md).

- [x] T78.1 Register the SMS regression baseline by reference. T67 commits 254f2df, 0602fbd, d058d4e and 748b159 cover editable multiline input, clipboard paste, known parsing, unknown manual completion, explicit confirmation, exact money, scoped fingerprint protection, retry and selected-account text fit. Reuse [verified T67 evidence](../../docs/t67-paste-sms-follow-up.md). Physical handset, spoken TalkBack, Sinhala review and fingerprint limitations stay open. T76 remains separate.
- [ ] T78.2 Reproduce custom category assignment on create and edit. Trace category creation, retrieval, type filtering, Android selectors, request category ID, server ownership and validation, persistence and reporting. Verify both custom kinds, defaults, reassignment, refresh and fresh sign-in, filtering, rename and historical associations, archive/delete rules, cross-user rejection, and Dashboard/T17 budget/T21 analytics consistency. Keep semantic codes and financial values unchanged. Coordinate any backend changes with the owner.
- [ ] T78.3 Reproduce Home Health Score navigation. Reuse the Insights Score Details route and selected month. Verify destination, navigation state, repeated taps, Back and the existing Insights entry point. Preserve loading, error, retry and score calculation. Verify English/Sinhala, light/dark, accessibility and 130% text.

**Done when**

- [ ] Reproduction and corrected behavior are evidenced on the isolated Android journey. Run affected JVM tests, V1 debug/test builds and lint, with focused isolated MySQL tests if backend behavior changes. Preserve baseline test results and identify any additional required device or spoken checks.
- [ ] Exact revisions, test results and limitations are recorded. Independent review covers the final revision, with owner approvals for contract or dependency changes and any required real-device acceptance.

**Handoff notes:**
- Registered from accepted baseline baf7603. T10 and T11 are in review. T78.2 requires formal closure or an explicit recorded exception for this regression. Previous exceptions do not extend to T78.
- Static trace only: the transaction form filters retrieved categories by kind and stores the selected ID. The API resolves visibility and kind. The reported defect has no fresh reproduction yet. Home renders the score, and Insights already opens ScoreDetailsActivity with a month. No navigation code changed.
- T20, T24 and T38 are in review. T78.3 remains gated. No implementation verification is claimed for either reported defect.
- Preserve release and email prerequisites, native reviews, T66 localization policy, T72 review, T76/T77 inputs, hosted API CI and final independent audit in the linked checklist.
