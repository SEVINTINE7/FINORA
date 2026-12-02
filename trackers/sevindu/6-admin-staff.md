# Sevindu 6 — Admin (5 functions) and Staff API (T41–T47)
Rules and workflow: see `CLAUDE.md`. Status lives in `trackers/INDEX.md`. Roles approved (D01).
**Detail: outline** — expand exact fields/endpoints/tests before coding.

---

### T41 · Admin login and dashboard · `ADMIN-01`
**Lead:** Sevindu · **Depends on:** T06, T08 · **Touches:** `api:admin/`, `and:ui/admin/`
- [x] T41.1 [API] Seed first ADMIN from env vars on startup (no hard-coded password)
- [x] T41.2 [API] `GET /api/v1/admin/stats` → user counts by status, staff count, open tickets, active SMS formats (no financial data)
- [x] T41.3 [AND] Admin home screen with these counts and links to T42–T45

**Done when**
- [x] Tests: USER/STAFF tokens and forged/expired tokens → 401/403; response contains no amounts

**Handoff notes:** D49/D53. MySQL verified first-ADMIN bootstrap, exact five counts and role/expired-token denial. Android 17 verified the new end-to-end USER and default-category links alongside existing STAFF and SMS destinations. Formal dependencies and independent review remain open.
- 2026-11-27 review (Sevindu, done): every box re-checked against code; AdminStats 2/2, AdminDependency 4/4, FirstAdminBootstrap 2/2, EndpointAuth 7/7, RoleAccess 11/11, Md05FinancialPrivacy 6/6 passed; live bootstrap ADMIN signed in on a phone against the D59 server.

---

### T42 · Admin manages user accounts · `ADMIN-02`
**Lead:** Sevindu · **Depends on:** T41 · **Touches:** `api:admin/`, `and:ui/admin/`
- [x] T42.1 [API] `GET /api/v1/admin/users?q=` (email/name search) → id, email, name, status, created_at only
- [x] T42.2 [API] `PUT /api/v1/admin/users/{id}/status` `{status, reason}` → audit event; disabling revokes tokens
- [x] T42.3 [AND] User list + enable/disable dialog with reason

**Done when**
- [x] Tests: disabled user cannot log in; admin has no endpoint returning transactions/budgets/goals

**Handoff notes:** D53. Isolated MySQL verified the exact USER projection, status audit, old credential invalidation across re-enable and finance denial. Android 17 verified search, disable and enable from ADMIN Home. Formal T41 and independent review remain open.

---

### T43 · Admin manages staff accounts · `ADMIN-03`
**Lead:** Sevindu · **Depends on:** T41 · **Touches:** `api:admin/`, `and:ui/admin/`
- [x] T43.1 [API] `POST /api/v1/admin/staff` create STAFF (temporary password, must change at first login)
- [x] T43.2 [API] Disable/enable staff; role field cannot be set to ADMIN by any endpoint
- [x] T43.3 [AND] Staff list + create/disable

**Done when**
- [x] Tests: staff cannot create staff/admins or change own role; disabled staff session → 403

**Handoff notes:** D49. Isolated Android 17 verified STAFF list, create, first-login activation and disable using the UI. MySQL denied STAFF provisioning and role changes, returned 403 while disabled and rejected the old credentials after re-enable. Formal T41 and independent review remain open.
- 2026-11-27 review (Sevindu, done): StaffProvisioning 2/2 (STAFF 403 on create/role change, disabled 403 ACCOUNT_DISABLED, old session dead after re-enable) plus the role suites above passed. D62 later adds ADMIN-only `/admin/admins` as the single route that grants ADMIN.

---

### T44 · Admin default categories · `ADMIN-04 / FR12`
**Lead:** Sevindu · **Depends on:** T41, T09 · **Touches:** `api:admin/`, `api:category/`, `and:ui/admin/`
- [x] T44.1 [API] CRUD defaults (`user_id NULL`) with EN + SI names; deactivate instead of delete when in use
- [x] T44.2 [API] Unique name per kind; user-owned categories never changed
- [x] T44.3 [AND] Category management screen

**Done when**
- [x] Tests: USER cannot edit defaults; deactivated default stays on old transactions

**Handoff notes:** D55/V22 preserves seeded savings and loan identity across bilingual renames, disallows client assignment, and deactivates semantic rows on delete. Existing transaction and budget references persist. T21/T23 still need Thilina’s semantic-code adoption and integrated downstream verification. Formal T41/T09 prerequisites and independent review remain open.

---

### T45 · Admin bank SMS formats · `ADMIN-05 / FR12`
**Lead:** Sevindu · **Support:** Sahan · **Depends on:** T41, T14 · **Touches:** `api:smsformat/`, `and:ui/admin/`
- [x] T45.1 [API] CRUD versioned formats per bank (pattern + field mapping); only one active version per bank
- [x] T45.2 [API] Validate a format against redacted sample text before activating
- [x] T45.3 [API] `GET /api/v1/sms-formats` (USER) → active formats for the app's local parser (T14)
- [x] T45.4 [API] Roll back = activate an older version
- [x] T45.5 [AND] Format list, edit, test-sample, activate/rollback

**Done when**
- [x] Tests: invalid pattern rejected; rollback restores previous; T16 regression set still passes after a change

**Handoff notes:**
- D35/D36: NSB is the approved bank. USER receives the unchanged schema-1 snapshot or an authoritative empty response when disabled. New production definitions require separate approval.
- D54/V20 adds ADMIN-only persisted drafts and server-side validation of all three synthetic fixtures using the Android parser. Editing clears evidence. Publication and activation require the approved definition plus matching candidate and fixture digests. Published definitions are immutable.
- MySQL verified authorization, invalid definitions, stale and modified revisions, simultaneous activation, rollback and unchanged USER results. Android 17 verified ADMIN draft edit/save, fixture validation, publish, activation and rollback. D35 parser regressions remain green.
- Formal T41/T14 prerequisites and independent review remain open.

---

### T46 · Staff login and dashboard · `STAFF-01`
**Lead:** Sevindu · **Support:** Sahan · **Depends on:** T06, T08, T43 · **Touches:** `api:staff/`, `and:ui/staff/`
- [x] T46.1 [API] `GET /api/v1/staff/stats` → my open tickets, unassigned tickets
- [x] T46.2 [AND·Sahan] Staff home screen

**Done when**
- [x] Tests: STAFF → `/admin/**` 403; STAFF → user finance endpoints 403; disabled staff → 403

**Handoff notes:** D45 early start. Retained MySQL EndpointAuthTest and StaffStatsControllerTest reports verify wrong-role denial on ADMIN and USER finance routes and 403 on STAFF stats with a disabled caller. Android verified isolated STAFF dashboard counts and sign-out. Formal dependencies and independent review remain open.

---

### T47 · Staff support requests · `STAFF-02`
**Lead:** Sevindu · **Support:** Sahan · **Depends on:** T46 · **Touches:** `api:support/`, `and:ui/support/`, `and:ui/staff/`
- [x] T47.1 [API] USER: `POST /api/v1/support/tickets` (subject, body, optional error_code), list own
- [x] T47.2 [API] STAFF: list unassigned/assigned, claim, reply, change status
- [x] T47.3 [API] Strip/reject text that looks like card or account numbers; no attachments in v1
- [x] T47.4 [AND·Sahan] User "Help" form + staff ticket screens

**Done when**
- [x] Tests: user sees only own tickets; staff can reply only to claimed tickets; account-number text redacted

**Handoff notes:** D49/D50/D52. The HMD Crest verified Help and STAFF ticket screens, claim and bilingual replies. MySQL verified owner/assignee isolation and removal of bounded labeled account/card lines before persistence, while rejecting unsafe content. A synthetic regression found no identifiers in captured application logs or audit details. Formal dependencies and independent review remain open.

- T47.4 on `af76c5e`: D50 instrumentation APK built. `claimedTicketIsHiddenAfterStaffSessionReplacement` passed on isolated Android 17 with English starting locale, dark theme, 130% text and disposable MySQL (`OK (1 test)`). Reply was absent before claim and available after claim. Sign-out cleared the session. A different STAFF account could see neither the claimed ticket nor Claim/Reply actions. Reused the existing API and handset evidence above. No production or formal status changes.

---

### T76 · More bank SMS formats · `ADMIN-05 / FR12`

D81 expands implementation to a bank-independent offline parser. Sahan reports that Sevindu approved the [T76.1 outline and coverage matrix](../../docs/t76-bank-sms-engine.md) at `be59d85` and authorized proceeding within that scope.
**Lead:** Sevindu · **Support:** Sahan (Android parser, D35 owner), Thilina (QA) · **Depends on:** T14, T45 · **Touches:** `android/app/src/main/assets/sms/bank_formats.json`, `and:sms/`, `android/app/src/test/` (parser fixtures), `mig:` (new seed migration), `api:smsformat/`
**Detail: outline** — expand before coding (per bank: sender ID, alert types, exact markers/delimiters, number and date styles, synthetic fixtures) and show to Sevindu.

Requested by Sevindu on 2026-11-29 (D76) after a pasted HNB alert came back "Needs manual review": Paste SMS (and the D30 debug inbox scan) only knows the three D35 NSB layouts. Banks to add: HNB, BOC, DFCC, People's Bank, Seylan, Sampath, Commercial Bank, NTB, Dialog Finance.

Why it needs an app release, not only an admin change: the app bundles the approved formats and accepts the server's `/api/v1/sms-formats` list only when it is identical to the bundle, or empty (off switch) — `and:ui/sms/RemoteSmsFormats` (`hasSameTemplates`). So every new layout goes into the bundle **and** a matching server seed, then a new APK + server release.

Limits to plan for: the parser takes at most 32 templates in total (`SmsTemplateLoader.MAX_TEMPLATES`, 3 used by NSB → about 3 per bank), 16 sender IDs per template, 64 literal characters per marker/delimiter, 64 KB bundle. Layouts the D32 schema cannot express (new number or date styles, amount before currency, etc.) need parser changes, reviewed by Sahan.

- [ ] T76.1 Engine outline approved as reported by Sahan. Per-bank exact sender IDs and alert types remain open. Keep the 32-template limit unless an app and API change is approved.
- [ ] T76.2 [Sevindu] Redacted real samples, one per alert type per bank: account numbers, balances, names, reference numbers replaced by placeholders, every other character kept exactly. Turned into synthetic fixtures only; real texts are not committed
  - [x] HNB · [ ] BOC · [ ] DFCC · [ ] People's Bank · [ ] Seylan · [ ] Sampath · [ ] Commercial Bank · [ ] NTB · [ ] Dialog Finance
- [ ] T76.3 [AND] Templates in `bank_formats.json` + parser regression tests with synthetic fixtures for every template (match, wrong sender, edited text → manual review); D35 NSB tests stay green
- [ ] T76.4 [API] Seed migration with byte-identical definitions, active per bank; admin validation (D54) passes the same fixtures; `GET /sms-formats` returns the new bundle
- [ ] T76.5 Release: deploy the API, build the signed APK, Paste SMS check on a phone for each bank (synthetic or redacted text only); `docs/api-contract.md`/`docs/decisions.md` updated

**Done when**
- [ ] `./mvnw test` and `./gradlew testV1DebugUnitTest assembleV1Debug lintV1Debug` pass; every bank's fixtures parse to the expected amount/date/type/merchant; unknown text still goes to manual review; no real SMS text in the repo or logs (rule 1)

**Handoff notes:**
- T76.2 first fixture: Sahan reports Sevindu approved the synthetic BOC Transfer Credit message for senderless Paste and explicit selection of the missing date. The [D81 outline](../../docs/t76-bank-sms-engine.md) pins the fixture and expected output. Exact Inbox sender ID and other bank/alert fixtures remain open.
- T76.3 senderless increment: recognises the approved Transfer Credit shape without a bank-specific rule. Android 17 EN/SI at 130% passed 2/2 for exact LKR 400.00 income, date and confirmation gates, persistence, duplicate repeat and Dashboard totals. JVM 208/208, V1 debug and instrumentation APKs built, lint zero errors and four baseline warnings, and isolated MySQL format/batch 17/17. Broader T76.3 coverage remains open. The template bundle, seed and API contract were unchanged.
- D81 F01–F09: verified nine English synthetic structures with original, replaced and absent labels. F10 and NSB regression tests passed. Android 17 at 130% passed 2/2 live save/repeat journeys for undated BOC and dated fee-bearing debit. JVM 210/210, MySQL format/batch 17/17, V1 debug and test APKs built, and lint reported four baseline warnings and zero errors. Official formats, Inbox senders and physical release acceptance stay open.
- D81 greeting-led increment: recovered the bundled prefix collision and the masked-account regression. The original mask accepted only mask characters followed by three or four digits. The bounded greeting grammar now accepts segmented masked identifiers and shorter visible suffixes. Both exact synthetic debit fixtures prefilled LKR 7472.00 on 2026-11-25 in Paste, and a synthetic credit with spaces and letters passed JVM verification. Other bank formats, sender approvals and release gates remain open.
- D81 balance-trailer follow-up: Sevindu’s reported approval covers the exact fixture and combined matrix. The shared transaction, date and trailer validation passed 37 positive synthetic cases with zero prefills across 14 focused negatives. See the [coverage evidence](../../docs/t76-bank-sms-engine.md#balance-trailer-variation-and-combined-matrix). Official formats and Inbox sender approvals remain open.
- HNB card alerts (2026-12-02, Paste only): `and:sms/SmsHnbAlert` recognises `HNB SMS ALERT:INTERNET`, `HNB SMS ALERT: PURCHASE` (expense) and `TRANSACTION REVERSAL` (income), date `dd.MM.yy`, merchant = Location without country code. Non-LKR amounts → manual review (`UNSUPPORTED_CURRENCY`). Account, balance and time are validated then dropped. Synthetic fixtures `hnb_card_alerts_synthetic.txt`, `SmsHnbAlertTest` (4); JVM 218/218, lint 0 errors / 4 baseline warnings (run lint with the Android Studio JDK; JDK 17 crashes lint). Open: HNB Inbox sender ID, sender-bound template + server seed, Sahan review, phone check.
- Proposed BOC scope for owner review: match only the reported Transfer Credit structure, with `Transfer Credit Rs ` before the transaction amount, ` To A/C No ` before the masked account, `. Balance available Rs ` before the balance and ` - Thank you for banking with BOC` at the end. Use dot decimals and credit direction. Validate the masked account shape locally. Exclude the balance and account suffix from the outgoing transaction. Show the parsed income amount in the existing confirmation flow, require explicit date and account selection and keep existing duplicate and session safeguards. No merchant is supplied. The existing schema has only message and receipt date sources, so the owner must also approve a missing-date parser and template representation that requires explicit date selection. Publish matching Android and server definitions after review.

---

### T79 · Support chat · `STAFF-02 / UX`
**Lead:** Sevindu · **Support:** Sahan (Android review, instrumentation suites), Thilina (QA, privacy) · **Depends on:** T47, T70 (D84) · **Touches:** `api:support/`, `api:notification/AlertType`, `mig:V28__support_chat.sql`, `and:ui/support/`, `and:data/repo/SupportRepository`, `and:notifications/AlertNotifications`, `res:layout/activity_support*.xml`, `res:values*/strings.xml`

Requested by Sevindu on 2026-12-02 after testing Support with Sahan: users could only send the four standard sentences and staff only approved saved replies, so neither side could explain a real problem. Decisions in D84.

- [x] T79.1 [API] V28 (`closed_at`, `author_role`); `{custom,subject,body}` requests (5 active per user); owner/staff message endpoints (404 for others, read-only after close, 200 per request); `SupportText` guard → 400 `SENSITIVE_TEXT`
- [x] T79.2 [API] `SUPPORT_REPLY` push to the owner on any staff message (no text); nightly erase of CLOSED requests 6 months after `closed_at` with a count-only audit event
- [x] T79.3 [AND] Shared chat screen for USER and STAFF (bubbles, 10 s refresh, composer with privacy warning, send errors kept separate, read-only note when closed; staff "Saved reply" and "Close request"); "Something else" tile with subject/message; list and queue open the chat; EN + SI strings
- [x] T79.4 Tests: `SupportChatTest` (5) + existing support tests; instrumentation suites updated for the chat (`UserJourneyTest` support journeys, `T68ScreenshotTest`) and compiled, not run
- [ ] T79.5 Review: Sahan (Android), native-speaker check of the new Sinhala strings, instrumentation runs on the acceptance profile, staff push (needs staff device registration) if wanted

**Done when**
- [x] `./mvnw test` and `./gradlew testV1DebugUnitTest assembleV1Debug lintV1Debug` pass; owner/assignee isolation, read-only after close, privacy guard and the 6-month boundary are covered by tests
- [ ] Human review (`done` = reviewed + tests passing)

**Handoff notes:**
- API: `SupportText` (guard), `SupportTicketService` chat/purge, `SupportNotifier`, `SupportRetentionScheduler` (cron `finora.support.purge-cron`, default 03:30 Colombo). Existing canonical topics, saved replies and `/replies` are unchanged for older apps.
- Android: `SupportChatActivity`/`SupportChatViewModel`; the old in-place thread view in `SupportActivity` was removed. Staff queue "Send a saved reply" became "Open chat" (saved replies are inside the chat).
- Verified 2026-12-02 on the Pixel 8 emulator with the local API: custom request, OTP refused with the reason shown, user follow-up, staff reply picked up by the 10 s refresh, staff card-number request refused, staff close → read-only on both sides, `closed_at` set.
- Leftovers: staff phones get no push; Sinhala strings need native review; acceptance-profile instrumentation runs.
