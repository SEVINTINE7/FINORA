# T67 Paste SMS follow-up

Sahan reports that Sevindu approved the scoped Android Paste SMS improvement. This records human-reported approval. The duplicate identity policy for unrecognised messages remains open.

The editor accepts multiline text and standard Android selection and paste. Paste fills the editor and Analyze checks the current text on the phone. Editing cancels active analysis and removes stale results. Text remains in the foreground workflow and clears when the screen stops or the login changes. The editor disables saved text state and Android autofill and requests no keyboard learning. The secure activity and existing parsed-transaction review, confirmation, and deduplication are preserved.

## Automatic coverage

| Bank | Verified formats | Remaining coverage |
|---|---|---|
| NSB | POS debit, outward CEFT debit, inward CEFT credit | Other alert variants remain unsupported unless verified and approved. |
| Other banks | No approved fixtures in this implementation | T76 requires owner-approved sender IDs and redacted structural samples, matching app and server definitions, and a coordinated signed APK and API release. |

Unknown or ambiguous messages can be edited and analysed again. They never acquire a transaction preview from this path. The existing standalone manual form remains available from SMS Access.

For in-flow manual saving, approve the duplicate identity policy first. A conservative option is to validate all user-entered transaction fields, freeze a separately versioned structured fingerprint before the existing confirmation, and retain it for edits and retries within that draft. This uses the existing batch contract and can detect repeat entries with equivalent canonical fields. It cannot identify the same unknown message if re-entered later with different values. If that stronger guarantee is mandatory, Sevindu must approve a separate privacy-preserving identity design before this route can save.

## Sinhala review

| Resource | English | Sinhala |
|---|---|---|
| `sms_input_label` | Bank SMS text | බැංකු SMS පණිවිඩයේ පෙළ |
| `sms_clipboard_paste` | Paste | අලවන්න |
| `sms_analyze` | Analyze | විශ්ලේෂණය කරන්න |
| `sms_input_empty` | Paste or type a message first. | පළමුව පණිවිඩයක් අලවන්න හෝ ටයිප් කරන්න. |
| `sms_input_too_large` | This message is too long to analyze. | මෙම පණිවිඩය විශ්ලේෂණය කිරීමට දිග වැඩියි. |
| `sms_input_review` | %1$s You can edit the message and try again. | %1$s පණිවිඩය සංස්කරණය කර නැවත උත්සාහ කළ හැක. |
| `sms_paste_step_2` | Paste or type the message, then choose Analyze. | පණිවිඩය අලවන්න හෝ ටයිප් කරන්න. ඉන්පසු විශ්ලේෂණය කරන්න තෝරන්න. |

All seven changed or new pairs await native-speaker review.

## Verification at the c44a229 baseline plus this follow-up

- Gradle `testV1DebugUnitTest assembleV1Debug lintV1Debug`: 204 tests, zero failures or skips, build passed, lint zero errors and four existing warnings. The D50 debug and instrumentation APKs built.
- Isolated Android 17 with Spring Boot/MySQL: `editableSmsInputRejectsUnknownAndOversizedText` passed. It covered the native Android paste command, multiline text, empty and oversized input, retained unknown text, no preview for that text and `FLAG_SECURE`.
- `syntheticPasteFeedsInsightsAndPlanningSupportsSinhala` reached confirmed NSB import and the expected exact dashboard expense, then reproduced the pre-existing Sinhala language-control failure. No successful full-journey result is claimed.
- Clipboard data was seeded by instrumentation. Cross-app clipboard copying, physical handset behavior and the final bilingual light/dark matrix remain open.
