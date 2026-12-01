# T67 Paste SMS follow-up

Sahan reports that Sevindu approved the scoped Android Paste SMS improvement and instructed Sahan to complete unknown-format import and duplicate protection. This records human-reported approval.

The editor accepts multiline text and standard Android selection and paste. Paste fills the editor and Analyze checks the current text on the phone. Editing cancels active analysis and removes stale results. Text remains in the foreground workflow and clears when the screen stops or the login changes. The editor disables saved text state and Android autofill and requests no keyboard learning. The secure activity and existing parsed-transaction review, confirmation, and deduplication are preserved.

## Automatic coverage

| Bank | Verified formats | Remaining coverage |
|---|---|---|
| NSB | POS debit, outward CEFT debit, inward CEFT credit | Other alert variants remain unsupported unless verified and approved. |
| Other banks | No approved fixtures in this implementation | T76 requires owner-approved sender IDs and redacted structural samples, matching app and server definitions, and a coordinated signed APK and API release. |

Unknown or ambiguous messages can be edited and analysed again or opened in the manual transaction editor. The manual editor begins with blank values and requires an explicit type, date and positive exact amount. The review identifies user-entered details and requires a valid account and a separate Save confirmation. Unsupported descriptions never create transactions automatically. Users are instructed to continue only for a real transaction and omit codes and account numbers.

## Duplicate identity

Manual drafts use HMAC-SHA-256 over a versioned, owner-scoped, NFC-normalised source message with consistent line endings and outer whitespace removed. The key is generated in Android Keystore for this installation. The owner ID is read from the existing authenticated access token solely to scope the digest. Request authorization still uses the verified live session and the existing backend owner checks. The source text and key never enter the API payload. The existing PASTE batch submits the digest and confirmed structured fields, and the existing per-user unique database constraint handles duplicate requests. The original recognized-format identity is unchanged.

An identical source on the same installation and owner produces the same digest even if the user enters different amounts, dates or types. Draft edits and uncertain retries preserve it. Different normalized source text is expected to produce a different digest. Other installations and a Keystore reset use a different key, so reimporting the same message can create another record. If a future template recognizes a previously unknown message, the recognized-format fingerprint can differ from the manual fingerprint. Separate transactions with identical normalized text on the same installation and owner cannot be distinguished by this fingerprint. Duplicate protection is therefore limited to matching identities, including retries of the same prepared batch. Review records before using the standalone manual route for a genuinely distinct transaction, as with the existing D38 collision policy.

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
| `sms_manual_review` | Enter transaction details | ගනුදෙනු විස්තර ඇතුළත් කරන්න |
| `sms_manual_review_guidance` | Continue only for a real transaction. Enter its amount, date, and type yourself. Do not enter codes or account numbers. | සැබෑ ගනුදෙනුවක් සඳහා පමණක් ඉදිරියට යන්න. එහි මුදල, දිනය සහ වර්ගය ඔබම ඇතුළත් කරන්න. කේත හෝ ගිණුම් අංක ඇතුළත් නොකරන්න. |
| `sms_manual_required` | Choose the transaction date and type. | ගනුදෙනුවේ දිනය සහ වර්ගය තෝරන්න. |
| `sms_manual_entered` | Details entered manually | අතින් ඇතුළත් කළ විස්තර |

All eleven changed or new pairs await native-speaker review.

## Verification at the c44a229 baseline plus this follow-up

- Gradle `testV1DebugUnitTest assembleV1Debug lintV1Debug`: 204 tests, zero failures or skips, build passed, lint zero errors and four existing warnings. The D50 debug and instrumentation APKs built.
- Isolated Android 17 with Spring Boot/MySQL: `editableSmsInputRejectsUnknownAndOversizedText` passed. It covered the native Android paste command, multiline text, empty and oversized input, retained unknown text, no preview for that text and `FLAG_SECURE`.
- `syntheticPasteFeedsInsightsAndPlanningSupportsSinhala` reached confirmed NSB import and the expected exact dashboard expense, then reproduced the pre-existing Sinhala language-control failure. No successful full-journey result is claimed.
- Clipboard data was seeded by instrumentation. Cross-app clipboard copying, physical handset behavior and the final bilingual light/dark matrix remain open.

## Manual completion verification

- `testV1DebugUnitTest assembleV1Debug lintV1Debug` passed with 206 tests, zero failures or skips, and zero lint errors with four baseline warnings. D50 V1 Debug and test APKs built.
- Android 17 with the isolated Spring Boot/MySQL API: two tests passed with no failures or skips. Native Android paste preserved unknown multiline text and the secure window. Cancelling the manual editor created nothing. A confirmed LKR 1,250.75 expense saved, a second import of the same text with LKR 1,251.75 saved zero rows, and the dashboard showed only LKR 1,250.75.
- JVM cases verify owner isolation, equivalent source normalisation, distinct source identities and stable identity across manual edits. The existing pending-batch tests cover freezing retry inputs. Live network interruption and genuine cross-app clipboard copying were not rerun in this follow-up. Recognized POS persistence evidence above was reused; the wider Sinhala journey and a full light/dark accessibility matrix remain open.

## Targeted acceptance from 0602fbd

- Android 17 D50 emulator with isolated Spring Boot/MySQL: Paste SMS passed in English and Sinhala in light and dark mode at 130% text size (4/4). A separate test APK copied a synthetic multiline message. FINORA used Android's native Paste command and retained the exact text.
- Each run checked locale, night mode, text fit, the editor's accessible hint and focusability, and `FLAG_SECURE`. Balance-only and one-time-code fixtures reached manual-review feedback without a parsed transaction preview. Oversize input was rejected while preserving the last valid draft.
- The isolated API committed the first manual batch before the test dropped its response. The app presented uncertain-save recovery with one request sent. Explicit retry reused the exact frozen payload and saved zero additional rows. Reimporting the same message with a different amount was also deduplicated. The dashboard showed only the original LKR 1,250.75 expense.
- The recognized NSB POS journey passed end to end. It saved one exact LKR 1,250.75 expense and verified the dashboard, Insights and Sinhala Planning. The former Sinhala failure came from test selectors that still targeted the pre-redesign controls. The updated test uses the current More language row and Planning control IDs. No production change was required.
- V1 debug build and acceptance APK pair passed. Retained JVM reports show 206 tests, zero failures or skips. Lint reported zero errors and four existing warnings.
- Emulator accessibility results cover programmatic checks. Physical handset behavior and actual TalkBack speech for this follow-up remain unverified. The eleven Sinhala pairs still await native-speaker review.
