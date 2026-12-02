# T76/T78 offline bank SMS parser

D81 records Sevindu’s approval as reported by Sahan. Sahan confirmed that Sevindu reviewed and approved the T76.1 outline at `be59d85` and authorized proceeding within that scope. Exact sender IDs, format definitions, fixtures and any format-schema revision remain subject to their respective approval and release checks.

## Scope and sequence

1. **T76.1 outline.** The engine outline is approved. Complete the per-institution sender and alert details as fixtures are approved. T14 and T45 remain the original dependencies. T78 tracks Android integration and regression evidence, while T76 retains format and release ownership.
2. **T76.2 fixtures.** Collect approved synthetic fixtures derived from redacted observations. Each entry records institution, exact observed sender ID or senderless input, language, alert type, delimiters, numeric and date conventions, expected fields and expected review outcome. Real messages remain outside the repository.
3. **T76.3 parser and confirmation.** Implement and verify the bounded generic engine and the existing confirmation route. Add format and terminology support incrementally from approved fixtures. Preserve the existing NSB bundle, manual transaction entry and CSV.
4. **T76.4 server parity.** Reuse the shared parser for D54 validation. If approved definitions or the schema change, coordinate a forward-only seed, exact app/server template parity and compatibility checks. Keep the existing API routes and response contract. Preserve the D36 disable switch for automatic SMS extraction, including generic recognition.
5. **T76.5 release.** Verify API rollout, signed APK compatibility and physical Paste SMS checks for each format claimed. Preserve D30’s debug-only inbox permission and the approved filtered inbox path. Ship only after the required reviews.

## Recognition and confirmation

- Run locally and offline. Prefer a unique match from an approved bank-specific template. If absent, use deterministic patterns derived from reviewed fixtures. Bound input size, matching work and cancellation. Keep current template count, sender count and bundle limits until an evidence-backed joint app/server change is approved.
- Identify credit, debit, deposit, withdrawal, transfer, card payment and purchase separately from direction. A transfer term alone supplies no direction. Support English, Sinhala and Tamil terminology only where verified. Extract one positive exact LKR `BigDecimal` amount tied to the completed transaction. Classify balance, fee, reference and masked account tokens separately. Never infer an amount from balance changes or silently add fees.
- Distinguish an observed sender allowlist match from a bank inferred from body text. Neither proves authenticity. Senderless Paste can use the same transaction rules, with unknown or inferred bank attribution. Disagreement between observed sender and message evidence goes to review. Generic matching never broadens inbox sender filters.
- **Prefill** when there is one supported completed transaction and the amount, currency and direction agree across the evidence. Extract recognized date/time locally. Leave missing date or account blank and ask only for required unresolved fields, including any required category. Account hints stay local and cannot choose an account. A date absent from the SMS requires explicit selection. A recognized clock time or receipt timestamp supplies no missing transaction date.
- **Review** unknown, conflicting or ambiguous transaction candidates with the existing manual route. **Reject** OTPs, promotions, balance-only alerts and other non-transaction messages without opening a transaction preview. Conflicting amounts or directions never qualify for prefill.
- Explicit confirmation remains necessary for every write. Preserve account ownership, session replacement isolation, secure screens and existing duplicate/retry behavior, including its documented limits. Raw text, sender identifiers, account suffixes, balances, fees and references stay local and outside logs, persistent state and network payloads. Use no external AI or translation services.

## Acceptance

| Check | Evidence required |
|---|---|
| Regression baseline | D35 NSB POS debit, outgoing CEFT debit and incoming CEFT credit retain exact extraction. Verify approved and wrong sender, senderless match, malformed variants and local fallback. |
| BOC Transfer Credit | [Approved senderless synthetic fixture](../android/app/src/test/resources/sms/boc_transfer_credit_synthetic.txt). The baseline returned `UNKNOWN_FORMAT`. T76.3 adds a reusable senderless transfer grammar after approved template matching. It recognizes exactly LKR 400.00 credit, validates the masked account and parses the balance separately. Bank and account hints are transient. The existing review flow requires explicit date and account selection and final confirmation. The existing owner-scoped HMAC identity is retained across edits and retries. |
| F01–F09 senderless notices | [Approved English synthetic batch](../android/app/src/test/resources/sms/d81_senderless_notices.txt) covers cash deposit, ATM withdrawal, card purchase, online payment, transfer debit with fee, salary, bill payment, refund and interest. Each structure is tested with its original label, a fictional label and no label. Body labels supply no bank provenance. The parser validates balances and fees separately and returns only amount, direction, date and merchant for review. |
| Greeting-led debit/credit notice | [Approved synthetic batch](../android/app/src/test/resources/sms/d81_greeting_notices.txt). The baseline returned `INVALID_FIELDS` when the `Dear ` prefix reached bundled matching. The new full-message grammar can recognize this disjoint structure after that result. Other generic grammars continue to require `UNKNOWN_FORMAT`. Bundled matches, contradictory results and disabled recognition still take precedence. |
| Generic safety | Cover supported transaction kinds and languages, punctuation and grouping, fees and references, missing date, competing amounts, contradictions, wrong sender, unknown formats, OTPs, promotions and balance-only negatives. Validate cancellation and operation limits. |
| End to end | Isolated live API and Android synthetic journeys for prefill, missing-field prompts, cancel, confirmed save, exact persisted values and Dashboard totals. Include duplicate and uncertain-submit recovery, replacement login and absence of raw data in payloads and logs. |
| Compatibility | Android/server definition parity, rejection of invalid or incompatible updates, offline fallback, server disablement and debug/release permission isolation. Test English/Sinhala UI and accessible confirmation, separately from SMS terminology coverage. |
| Gates | Affected Android JVM tests, debug APKs and lint, backend MySQL tests and coverage verification where affected, isolated UI journeys and scoped physical/release checks. Independent review of parser behavior and exact fixture coverage. |

## Institution coverage

Target roster pinned to the [Central Bank of Sri Lanka banking roster at 31 December 2025](https://www.cbsl.gov.lk/sites/default/files/cbslweb_documents/publications/fsor/financial_statements_operations_2025_e.pdf#page=217). The roster establishes planning scope only. Each pending institution below has no verified sender/format/language combination in this inventory. Update individual entries with exact fixture and test references before claiming coverage.

| Institutions | Coverage |
|---|---|
| National Savings Bank | D35 verified English templates for POS debit and incoming/outgoing CEFT only. |
| Bank of Ceylon | Senderless English Transfer Credit fixture verified. Exact Inbox sender ID, sender-bound templates and other alert types remain pending. |
| Hatton National Bank | Senderless English card alerts (Internet, Purchase, Transaction Reversal) verified with [synthetic fixtures](../android/app/src/test/resources/sms/hnb_card_alerts_synthetic.txt); non-LKR amounts go to manual review. Inbox sender ID and other alert types pending. |
| DFCC Bank, People’s Bank, Seylan Bank, Sampath Bank, Commercial Bank of Ceylon, Nations Trust Bank | D76 priorities. Fixtures and coverage unverified. |
| Amana Bank, Bank of China, Cargills Bank, Citibank, Deutsche Bank, Habib Bank, Indian Bank, Indian Overseas Bank, MCB Bank | Licensed commercial bank targets. Coverage unverified. |
| National Development Bank, Pan Asia Banking Corporation, Public Bank, Standard Chartered Bank, State Bank of India, HSBC, Union Bank of Colombo | Licensed commercial bank targets. Coverage unverified. |
| Housing Development Finance Corporation Bank of Sri Lanka, Pradeshiya Sanwardhana Bank, SANASA Development Bank, Sri Lanka Savings Bank, State Mortgage & Investment Bank | Licensed specialised bank targets. Coverage unverified. |
| Dialog Finance | D76 finance-company target tracked separately. Coverage unverified. |

No Sinhala or Tamil transaction patterns are verified by this outline. Record coverage per alert type, language and sender evidence. A verified entry establishes support for that format alone.

### Greeting-led debit candidate

`Dear Sir/Madam, Your A/C XX1234 has been debited by Rs. 7472.00 (Just Pay Transaction @17:28 25/11/2026).Thank You.`

Expected expense of LKR 7472.00 on 2026-11-25. The grammar validates 17:28 and passes only the calendar date to confirmation. It requires the complete greeting, masked account shape, direction, amount, timestamp and closing punctuation. Account selection and explicit save confirmation remain required. Channel wording supplies no merchant or verified bank identity. The malformed-NSB regression keeps the bundled validation failure intact.

The masked-account follow-up extends this approved greeting structure to cases such as `123-4567****89`. Matching remains bounded. It requires masking characters and a two- to four-digit suffix, with optional alphanumeric prefix segments and single spaces or hyphens. Unmasked, malformed and oversized identifiers fall back to review. The account token is validated locally and excluded from the parsed result. Other grammars keep their existing account constraints.

### Balance-trailer variation and combined matrix

`Dear Sir/Madam, Your A/C 123-4567****89 has been Credited by Rs. 3300.67(Trf Credit/Claim @12:19 25/11/2026).[Av_Bal: Rs. 4426.81 at SMS generated]`

Expected LKR 3300.67 income on 2026-11-25, with 12:19 valid and 4426.81 classified as the available balance. The senderless content supplies no verified bank, merchant or selected account. On `a90dd37`, this notice returned `INVALID_FIELDS`. A control with the same casing, mask, amount and timestamp parsed correctly. Changes to the space before the parentheses, the channel wording or the balance trailer each independently reproduced the failure.

Sahan reports Sevindu approved this fixture and the combined matrix. The shared senderless components match a transaction core, independently validate a calendar date and any clock time, then separately validate labeled balances, fees and references. Available balance aliases count as one role. Duplicate roles, unknown trailing text and malformed values do not prefill. Missing dates retain recognized amount and direction for confirmation. The first increment covers strict `dd/MM/yyyy` and `yyyy-MM-dd`, `Rs`/`Rs.`/`LKR`, approved account masks, line breaks, casing, optional greeting/closing, and bounded channel spelling. Bundled precedence, format disablement and the existing owner-scoped duplicate identity remain in force.

Laboratory coverage for this increment is 37 positive synthetic cases (the exact fixture, 32 combinations and four independently written holdouts), with zero prefills across 14 focused negative cases. These numbers describe the test corpus. The institution table still distinguishes the verified NSB templates from synthetic generic coverage and pending Inbox senders.
