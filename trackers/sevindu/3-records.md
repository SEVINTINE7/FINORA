# Sevindu 3 — Records and CSV import (T09, T10, T12, T77)
Rules and workflow: see `CLAUDE.md`. Status lives in `trackers/INDEX.md`.
**Detail: outline** — expand exact fields/endpoints/tests (from `docs/db-schema.md`) before coding.

---

### T09 · Accounts and categories · `FR02`
**Lead:** Sevindu · **Support:** Sahan · **Depends on:** T03, T06, T37 · **Touches:** `api:account/`, `api:category/`, `and:ui/accounts/`, `and:ui/categories/`
- [x] T09.1 [API] CRUD `/api/v1/accounts` (owner only; archive instead of delete if it has transactions)
- [x] T09.2 [API] `/api/v1/categories`: list = defaults + own; CRUD on own only; defaults read-only
- [x] T09.3 [API] Duplicate name per user → 409; delete category in use → 409 `IN_USE`
- [x] T09.4 [AND·Sahan] Accounts list + add/edit screen
  - List owned accounts including archived rows, with name, type and exact LKR opening balance. Add and edit name (required, 60 characters), account type and exact signed opening balance (13 integer digits, 2 fractional). Use USER-only GET/POST `/api/v1/accounts` and GET/PUT/DELETE `/api/v1/accounts/{id}`. Confirm removal, then reload after 204 to distinguish archive from deletion. Verify money precision, conflicts, stale-login cancellation, rotation, offline recovery and local API CRUD.
- [x] T09.5 [AND·Sahan] Categories list grouped income/expense, add/edit own
  - Group active defaults and owned rows by income and expense. Default rows are read-only. Create with required name and kind, and optional Sinhala name and Need/Want. Edit sends name and optional fields, preserving unchanged values and the server's immutable kind. Use USER-only GET/POST `/api/v1/categories` and GET/PUT/DELETE `/api/v1/categories/{id}`. Verify grouping, Sinhala fallback, default guards, duplicate and IN_USE errors, session isolation and local API CRUD.

**Done when**
- [x] Tests: CRUD, duplicate → 409, in-use delete → 409, user B cannot see user A's (404), cannot edit a default category
- [x] Screens create/edit/delete against local API

**Handoff notes:**
- API part done (T09.1–T09.3); T37 is done. T09.4–T09.5 passed local-API create/edit/delete checks on the HMD Crest at `9a8967e`, including account archival and category IN_USE feedback. Sahan accepted the device evidence, confirmed TalkBack, and approved all 46 Sinhala pairs on 2026-11-22.
- `api:account/` (`Account`, `AccountType`, repo, service, controller, `dto/`) and `api:category/` (`Category`, `CategoryKind`, `NeedOrWant`, …). New error code `IN_USE`.
- Account DELETE always 204: archived if transactions use it (native count query until T10 adds `Transaction`). Accounts list includes archived ones — T10/T11 should refuse/hide archived accounts for new entries.
- Category names must be unique per user + kind **including defaults** (can't make own "Food" expense). Defaults: read OK, PUT/DELETE → 403 `FORBIDDEN`. PUT cannot change `kind`. "In use" = transactions, budgets or bills.
- Tests: `AccountControllerTest` (5), `CategoryControllerTest` (7); suite 67/67. `docs/api-contract.md` updated.
- Sahan reported an independent focused technical GO for `9a8967e` with all 32 changed-file blobs matching. Archived Android results show 54 passing JVM tests and clean lint. Independent human final approval remains pending.


---

### T10 · Income and expense records · `FR02`
**Lead:** Sevindu · **Support:** Sahan · **Depends on:** T09 · **Touches:** `api:transaction/`, `and:ui/transactions/`
- [x] T10.1 [API] CRUD `/api/v1/transactions`; account and category must belong to user (or be default)
- [x] T10.2 [API] List with filters `from`, `to`, `type`, `categoryId`, `accountId`, paging; sorted by `txn_date` desc
- [x] T10.3 [API] `GET /api/v1/transactions/summary?from&to` → totals income/expense/net (BigDecimal)
- [x] T10.4 [AND·Sahan] Transaction list with filters + edit/delete

**Done when**
- [x] Tests: totals exact to the cent after create/edit/delete; filters; other user's account/category rejected; isolation 404

**Handoff notes:**
- API part done (T10.1–T10.3); D24 authorizes Android T10.4 implementation and technical verification while T09 remains in review.
- `api:transaction/`: `Transaction`, `TransactionType`, `TransactionSource`, repo (`search` = one JPQL query with optional filters, `sumAmount`), service, controller, `dto/` (incl. `TransactionPage`, `SummaryResponse`).
- Another user's account/category in the body → **400** `VALIDATION_ERROR` ("Account not found"/"Category not found"), not 404 — 404 is only for the transaction in the URL. Category kind must equal type. Archived account: no new records, existing ones still editable.
- Summary sums in MySQL (DECIMAL), returned with scale 2; `from` > `to` → 400. `dedup_hash` is mapped for CSV and SMS/Paste deduplication under D25/D38. `AccountRepository.countTransactions` is still a native query — fine to leave.
- Tests: `TransactionControllerTest` (11); suite 78/78. `docs/api-contract.md` updated. 2026-12-01 regression gate: T17 and T19 directly require T10, which is in review in INDEX. CLAUDE.md requires done. D57 approves an emulator as the device-check environment and leaves the dependency gate in force. D24, D28, D31 and D37 are scoped to other work. Fresh isolated T17/T19 verification awaits T10 closure or a specific approved exception. Existing evidence and statuses are retained.
- T10.4 at `7bff0dd`: HMD Crest (Android 14) and isolated API verified paging, all filters, exact-cent editing, confirmed deletion, empty/error recovery and account isolation. English/Sinhala controls and TalkBack focus verified. Follow-up fixes Retry to request the failed page. T10 remains in progress under D24. T11 replaced the edit dialog with the shared form. Android 17 verified draft retention across configuration changes; HMD rotation remains unverified.


---

### T12 · CSV import · `FR03`
**Lead:** Sevindu · **Support:** Sahan · **Depends on:** T10 · **Touches:** `api:importer/`, `and:ui/importer/`, `docs/csv-template.md`
- [x] T12.1 [API] Define template `date,type,amount,category,account,merchant,note` (date `YYYY-MM-DD`) in `docs/csv-template.md`
- [x] T12.2 [API] `POST /api/v1/imports/csv/preview` → parsed rows + per-row errors + duplicate flags; nothing saved
- [x] T12.3 [API] `POST /api/v1/imports/csv/confirm` saves selected rows (source=CSV, dedup_hash)
- [x] T12.4 [API] Limits: ≤1 MB, ≤2000 rows; reject cells starting with `= + - @` (formula injection)
- [x] T12.5 [AND·Sahan] Pick file → preview list → confirm

**Done when**
- [x] Tests: valid file, bad dates/amounts, oversize, formula cells, re-import flags duplicates
  - API side passing: `CsvImportControllerTest` (10), suite 267/267 on 2026-11-23. Android checks verified on the HMD Crest at `bfc64a2`.

**Handoff notes:**
- API part done (T12.1–T12.4); decisions in **D25** (name lookup, hash + occurrence, confirm = JSON rows). Template: `docs/csv-template.md`; endpoints in `docs/api-contract.md`.
- `api:importer/`: `CsvParser` (RFC 4180, in memory), `CsvImportService`, `CsvImportController`, `dto/`. `Transaction.dedupHash` is now mapped; `TransactionService.checkNew`/`createImported` reuse the T10 checks.
- Confirm checks all rows first (any bad row → 400 `Line N: …`, nothing saved); duplicates are skipped and listed in `skippedDuplicateLines`. Formula check is repeated on confirm for merchant/note.
- New: error code `FILE_TOO_LARGE` (413), multipart limit 1 MB in `application.yml`, `GlobalExceptionHandler` maps multipart errors → 400/413 and `DataIntegrityViolationException` → 409 `CONFLICT`.
- T12.5 (Sahan): preview returns everything confirm needs, so send back each picked row's fields as-is, including `occurrence`. Rows with `errors` or `duplicate: true` can't be selected.
- HMD Crest (Android 14), `bfc64a2`: picker without storage permission, exact LKR/occurrences, confirm, duplicate and invalid rows, offline/lost-response recovery, delayed-preview account isolation, EN/SI and TalkBack verified. Retained 103 JVM tests and passing CI. T12 remains in progress under D31; T13 CSV fallback now opens the existing picker and preview flow; the permission-state evidence is in the [T13 tracker](../sahan/2-entry-sms.md#t13--sms-access-and-fallback--fr03).

---

### T77 · Account balances and getting started · `FR02 / UX`
**Lead:** Sevindu · **Support:** Sahan (Android Home + accounts), Thilina (QA, check score/insights unaffected) · **Depends on:** T09, T10, T62, T65 · **Touches:** `api:account/`, `api:dashboard/` (or wherever `GET /dashboard` lives), `docs/api-contract.md`, `and:ui/dashboard/`, `and:ui/accounts/`, `and:ui/help/`, `res:layout/`, `res:values*/`
**Detail: outline** — expand before coding (exact fields, endpoints, rounding, tests, the four open questions below) and show to Sevindu.

Requested by Sevindu on 2026-11-30 after first-time use: a bank account was added with its balance and earlier transactions were back-filled, but nothing in the app shows a running balance to compare with the bank app. Findings: `accounts.opening_balance` exists in the DB, API and the account form ("what this account held before your first record"), but nothing ever adds it up. Home's "Net balance this month" is **income − expense of the selected month only** (`DashboardRepository.validTotals` enforces `income − expense = net`). It leaves out opening balances and does not carry over, which is correct for a monthly cash-flow figure, but the label makes users expect the bank balance.

Guiding rule for users: **opening balance + every FINORA record = the bank app's balance.**

- [ ] T77.1 Outline expanded and approved. Proposal: current balance per account = `opening_balance + Σ INCOME − Σ EXPENSE` over all its non-deleted transactions (BigDecimal, no stored total). Open questions: (a) archived accounts in the total? (b) transfers between own accounts: there is no TRANSFER type, so a move shows up as expense + income and distorts spending; add a type, or leave it out of scope? (c) "Match my bank" adjusts the opening balance (proposed, keeps spending/score clean) vs. an adjustment record? (d) final wording for the renamed monthly figure, EN + SI
- [ ] T77.2 [API] `currentBalance` on `GET /api/v1/accounts` (+ total across active accounts), owner-only, tests incl. another user's data and archived accounts; balances never go to the LLM (rule 2) and are not a score input (D-rule B stays explicit)
- [ ] T77.3 [API+AND] "Match my bank": the user types the balance the bank app shows; FINORA sets the opening balance so the two agree and shows the difference; audit-free (own data), tests
- [ ] T77.4 [AND] Home: "Balance" card (total + per account), monthly figure relabelled (e.g. "Income − spending this month"); account list shows current balance next to the opening balance; EN + SI, TalkBack, 130% font
- [ ] T77.5 [AND] Getting started: first-run checklist on Home (add account with today's balance → add or paste a transaction → set a budget → add bills), hidden when done; "Getting started" FAQ entry in Help explaining the rule above and back-filling (opening balance = balance the day before the earliest record); EN + SI
- [ ] T77.6 `docs/api-contract.md` updated; screenshots (D73)

**Done when**
- [ ] `./mvnw test` and `./gradlew testV1DebugUnitTest assembleV1Debug lintV1Debug` pass; a fixture with an opening balance and records across two months shows the expected balance on Home and in Accounts, matching opening + records; monthly figures, insights and the health score are unchanged by the feature

**Handoff notes:**
