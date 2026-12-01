# Final remediation checklist

Sahan reports that Sevindu approved continuing the remaining remediation discussed after the reconciliation at 40f7807. This records human-reported approval for scoped work under existing ownership. Independent acceptance and technical decisions still require their respective approvals.

- [x] T17 isolated Budget regression passed in English and Sinhala and against isolated MySQL. See the [T17 tracker](../trackers/sevindu/4-planning-data.md#t17--monthly-budgets--fr04).
- [x] T19 isolated Savings Goal regression passed under D79 in English and Sinhala on the D57 emulator and against isolated MySQL. T10 remains in review. See the [T19 tracker](../trackers/sevindu/4-planning-data.md#t19--savings-goals--fr04).
- [x] T67.2 selected account name wraps at 130%. Isolated Android 17 and synthetic API verification reproduced the defect before the fix and passed after it, including uncertain response and duplicate handling.
- [ ] T67 physical handset and spoken TalkBack follow-up. Retain the existing acceptance evidence and 11 pending Sinhala pairs.
- [x] T71.2 Sinhala search hint fits at 130%. Isolated Android 17 verified hint visibility and accessibility text, Search-button filtering and keyboard Search.
- [x] T73.4 Sign in spinner placement and Home/Records loading copy. Android 17 EN/SI light/dark at 130% passed four focused lifecycle runs. The new loading_home pair still needs native-speaker review.
- [x] T66.2 Sinhala Advice identifies server-owned English coaching and marks its language for accessibility. The original verified and rule-based prose, facts and catalogue localization are retained. The notice awaits native-speaker review.
- [ ] Full T66 Sinhala coaching requires Sevindu and Thilina to approve source wording or structured rendering, validation and fallback, and compatibility with frozen deliveries and ratings. D58 currently documents English coaching. No language parameter or alternative delivery was added.
- [ ] T74 stale Edit Profile PUT. Preserve D60 and the two-field PUT contract. Obtain approval for any changed write semantics.
- [ ] Native-speaker review of the pinned 578 pending Android pairs. Start with T67 and T58, then planning and other groups. Review the category seeds and server email wording separately.
- [ ] T39, T57 and T58 current-build acceptance, including comprehensive financial, functional, security, UI and accessibility checks.
- [ ] T40.1 and deployed T74.5. Obtain the approved signed APK, deployed API identity, authorized disposable staging accounts and mailbox.
- [ ] T76 approved sender IDs and redacted structures, synthetic fixtures and matching app/server definitions.
- [ ] T77 owner-approved financial rules and API contracts, ownership and prerequisite closure.
- [ ] Exact-revision hosted CI, independent audit and verified handover.
- [ ] API CI handover blocker. Run 46691702899 (748b159) failed at ./mvnw -B verify, as did run 46689208747 (40f7807). The GitHub log endpoint returned HTTP 403 to this session. Obtain authorized read access or ask Sevindu to provide the sanitized failing step log. Root cause remains unverified.
- [ ] [T78 functional remediation](../trackers/sahan/7-functional-remediation.md). Reuse T67 evidence. D79 permits both scoped regressions while prerequisites remain in review. T78.2 assignment regression passed without reproducing the reported failure. T78.3 restored month-aware Home score navigation and passed the four isolated bilingual theme journeys at 130%. T72 independent acceptance, visual/spoken TalkBack acceptance and final Git, tracker and documentation verification remain open.
