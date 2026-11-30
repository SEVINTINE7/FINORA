# T54 Provider Evaluation

Date: 2026-11-25

## Verified baseline

- Integrated backend: 441/441 PASS.
- Coverage gate: PASS.
- Baseline: da0236fabe8ad5f4ef5b4802d7208932fa2d462e.
- Harness: T54ProviderEvaluationIT.
- Harness SHA-256: 78096E12FBF59DE9EE1E413F36DBF9732732FFBFC376AB5CDFA5CABCE2AE9424.

## D58 dry-run regression on 29 November main

The pre-D58 fixture oracle stopped on the worker's four newly eligible coaching sections. The repair verifies the explicit section list for each fixture, checks each fact's declared unit and keeps every required section in the cent-mismatch response. The regression runs the dry method explicitly in API CI.

Java 17 and disposable loopback MySQL 8 reported six passing fixture oracles, 10 accepted simulated replies, 20 exact canonical fallbacks, two zero-call controls and zero live HTTP attempts. The original finance inputs and thresholds are preserved. The [bounded live plan](#release-gates-and-invocation) still requires separate authorization.

## Execution 22: dry-run results

- Financial fixture oracles: 6/6 PASS.
- Simulated exact candidates: 10/10 accepted.
- Numerical mismatches: 10/10 rejected.
- Simulated transport failures: 10/10 handled.
- Canonical rule fallback: 20/20 PASS.
- No-records controls: 2/2 PASS.
- Actual external HTTP attempts: 0.
- Explicit JUnit dry-run method: 1/1 PASS.
- Maven exit: 0.
- Failures, errors and skips: 0.

## Evaluation boundaries

The 30 simulated scenarios are not 30 JUnit tests.
Simulated provider results are not live accuracy measurements.

The actual advice service pipeline, financial facts,
strict verifier and rule fallback were exercised.
No deployed Android or billing acceptance is claimed.

Original proposal, superseded by the single-send plan below:

- Five eligible financial fixtures per provider.
- One zero-call control per provider.
- Maximum ten live candidates.
- Maximum twenty application HTTP attempts including retries.
- Zero expenditure and synthetic data only.
- Separate recorded authorization required.
- Exact account-specific model and free-quota checks required.
- No automatic rerun.

T54 acceptance remains open pending live evidence,
billing reconciliation and independent review.

## Execution 24: live evaluation

Date: 2026-11-25.
Frozen baseline: e5f8bbd39433646de3ffd4531e5ef3a99e996bab.

Owner conditional authorization confirmed.
Free quotas and team authorization user-confirmed.
Billing reconciliation remains pending.

Execution used a detached evaluation checkout with
single-attempt provider transport and global stop.

- Compilation: PASS.
- Database identity: PASS.
- Financial oracles: 6/6 PASS.
- No-records controls: 2/2 PASS.
- Eligible live candidates: 10.
- Attempted candidates: 1.
- Accepted candidates: 0.
- Correct actual rule fallbacks: 1/1.
- Unexecuted candidates: 9.
- Application HTTP attempts: 1.
- Automatic retries: 0.
- Global stop: PASS.
- Frozen checkpoint: PASS.
- Live Maven exit: 1.

Gemini model: gemini-3.8-flash.
Fixture: worker.
HTTP response: 503.
Transport latency: 2337 ms.
Pipeline evaluation latency: 2355 ms.
Verifier outcome: PROVIDER_FAILURE.
Schema, claim and numerical verification: NOT_RUN.
Canonical rule fallback: PASS.

Groq model: openai/gpt-oss-120b.
All five Groq candidates remained unexecuted.

Numerical accuracy is unavailable, not zero percent.
Actual provider expenditure is not yet verified.
Application sends are not provider billing counts.

Isolated adapter SHA256:
3CF952C019F55543D318348D3D2E2DED87BEFF8C8CFB917C910C1617B6ADE16A

Isolated harness SHA256:
3D76FED9F12255037DDEC6E66A2DCEBC04924BD944D08A3D8158C7AF9721CFA9

Sanitized results SHA256:
09C18F2642EC59538115103F3E8AC2D5A3CB3B86363C571D4B5145F714DFC5FC

Strict-stop patch SHA256:
92991007751F3CF854BBE8D0CF702BE4F2043BE1992134EEF9B8C181FDE65A21

Classification:
LIVE_EVALUATION_BLOCKED.
REAL_FALLBACK_VERIFIED.
STRICT_STOP_PASS.

The original production retry policy remains unchanged.
No deployed Android acceptance is claimed.
No automatic rerun or provider substitution authorized.
T54 remains open pending genuine live acceptance,
billing reconciliation and independent review.

## Next bounded live run

Execution 24's detached checkout remains at e5f8bbd39433646de3ffd4531e5ef3a99e996bab.
The strict-stop adapter and harness files still match the recorded SHA-256 values above.
The current T54 runner uses PR #44's six D58 fixture oracles and the real provider
adapters through a test-only single-send adapter. The same scheduler drives fake and
live transport. Its two zero-call controls run before the first scheduled candidate.
The production generate entry point retains its existing retry limit.

### Offline qualification

| Fake transport scenario | Sends | Accepted | Verifier rejected | Adapter failed | Skipped | Zero-call controls |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| Exact replies | 10 | 10 | 0 | 0 | 0 | 2 |
| First Gemini reply has a cent mismatch | 1 | 0 | 1 | 0 | 9 | 2 |
| First Gemini send returns 429, returns 503, times out, or has an invalid envelope (each) | 1 | 0 | 0 | 1 | 9 | 2 |
| Later Groq reply has a cent mismatch | 10 | 9 | 1 | 0 | 0 | 2 |

Every rejected or failed candidate returned the complete canonical rule advice.
The preflight checked the mock HTTP call count and destinations directly. Both
no-records controls ran before the first candidate and made zero provider calls.
Offline Java 17 and disposable loopback MySQL 8.0.46 verification passed 40 tests
with zero failures, errors or skips. This includes the eight T54 invocations
and 32 existing provider transport and pipeline tests.

### Credential-free strict-stop preflight on 29 November 2026

The PR #44 command `T54ProviderEvaluationIT#dryEvaluation+fakeStrictPreflight`
completed against the loopback-only MySQL 8.0.46 instance at
`127.0.0.1:3338/finora_test`. Provider keys were absent; the test configuration
kept production LLMs disabled and approval false. Maven reported 8 tests, 0
failures, 0 errors, 0 skips, `BUILD SUCCESS` (exit 0). The dry run rechecked all
six D58 oracles, 10 simulated accepts, 20 exact canonical fallbacks, two no-records
controls and `liveHttpAttempts=0`. Fake transports verified exact-run ceiling 10,
numeric first-response stop, later mismatch fallback, global stops after 429/503,
timeout and malformed envelope, nine skipped candidates on terminal failure, and
zero external requests in every scenario. This is offline harness qualification,
not live model accuracy. The isolated MySQL instance remains available at the stated
loopback endpoint for the later guarded invocation.

### Release gates and invocation

#### D77 authorization and T29 exception (2026-11-29)

The owner confirmed in the task instruction that Sevindu approved live testing. D77
records a T54-only exception to gather synthetic D58 evaluation evidence with the
provisional verifier while T29 remains in review. It does not approve T29's production
policy or close the dependency. Authorized scope: Groq Personal / Default Project with
`openai/gpt-oss-120b`, Gemini FINORA with `gemini-3.8-flash`, free plans only, at most
five application requests per provider and ten overall, LKR 0, synthetic data only.
PR #44's strict-stop rules and unchanged production retry behavior continue to apply.
No provider keys were present for the local preflight. Execution 30 is the sole
live run recorded by this PR correction; do not repeat it. Before interpreting
provider usage or considering any separately authorized future run, reconcile both
Execution 24 and Execution 30 with account usage/billing and recheck free quota
headroom and paid-fallback settings for both accounts. The task authorization itself
does not verify those external account facts.

1. For interpretation only, reconcile both recorded Gemini 503 runs (Execution 24
   and Execution 30) against provider usage and billing. Confirm remaining free
   quota and no automatic paid fallback for both accounts before any future run.
2. Reuse the credential-free strict-stop preflight recorded above; do not repeat it
   absent a material change. At live invocation, confirm the dedicated loopback
   `finora_test` instance is still reachable at the recorded host and port.
3. After the account checks pass, inject provider secrets out of band. The historical
   candidate
   identifiers are gemini-3.8-flash and openai/gpt-oss-120b. Reconfirm both on the approved
   accounts; a mismatch stops the run. Set FINORA_T54_APPROVED=true and
   FINORA_T54_HTTP_LIMIT=10 only for that process. Keep production advice providers disabled
   and preserve the strict harness model checks.
4. After all gates pass, run the following once from the repository root in the fresh
   PowerShell process where Java 17, the verified disposable `TEST_DB_*` settings,
   and the approved provider credentials were already loaded. Use Maven's verified,
   populated local cache. The example uses the cache retained by the current QA worktree.

   ```powershell
   $toolsRoot = 'C:/Users/thili/AppData/Local/Temp/finora-t50-tools'
   $env:JAVA_HOME = "$toolsRoot/jdk-17.0.21.1+2"
   $env:FINORA_LLM_ENABLED = 'false'
   $env:FINORA_LLM_GEMINI_MODEL = 'gemini-3.8-flash'
   $env:FINORA_LLM_GROQ_MODEL = 'openai/gpt-oss-120b'
   $env:FINORA_T54_HTTP_LIMIT = '10'
   $env:FINORA_T54_APPROVED = 'true'
   $env:JDK_JAVA_OPTIONS = '-Djdk.httpclient.disableRetryConnect=true -Djdk.httpclient.enableAllMethodRetry=false'
   Set-Location api
   $repo = Join-Path (Get-Location) 'target/final-qa-m2'
   & "$toolsRoot/apache-maven-3.10.1/bin/mvn.cmd" -B -o "-Dmaven.repo.local=$repo" '-Dtest=T54ProviderEvaluationIT#liveEvaluation' test
   ```

   Close the fresh process after preserving the sanitized results. The runner connects
   directly over HTTPS with redirects disabled and evaluates each candidate using only
   its scheduled provider. A nonzero test exit can accompany retained partial evidence.

### Fixed order and stop rules

- Before any outbound request, run the no-records control for both providers.
- Run Gemini first, then Groq. Each uses worker, small-saver, unemployed, break-even and
  cent-rounding in that order. Use November 2026 values and exact LKR oracles in
  [t54-financial-fixtures.md](t54-financial-fixtures.md). Maximum ten candidate sends
  overall, one per fixture/provider. Controls consume no sends.
- Stop globally on invalid setup, any failed preflight oracle, budget exhaustion,
  any terminal adapter failure (including 429, 503, timeout and unusable envelope), or an
  unverified first Gemini worker response. Stop if trace counters or expected fallback
  differ. Mark all remaining candidates skipped. A later verifier rejection with a usable
  envelope counts as a rejection, and the canonical fallback must match exactly. No
  automatic rerun or alternate model.

### Evidence and denominators

For each assigned candidate, retain provider, model, fixture, attempted/skipped disposition,
HTTP status if available, application-send count, adapter and pipeline durations, token counts
if reported, schema/claim/numeric verdicts, rejection class, and exact canonical fallback verdict.
Use sanitized metadata. Keep absent provider usage fields unavailable.

Report the ten scheduled candidates, attempted, accepted, verifier-rejected,
transport or envelope failed, and skipped counts separately. Accepted, verifier-rejected,
transport or envelope failed, and skipped must sum to ten. Report schema and
claim acceptance over replies with an assessable envelope, numeric pass and checked counts
for assessable facts, and canonical fallback over cases that required it. A response that
never reached numeric verification contributes no numeric checks. Report the two no-records
controls separately. Keep provider transport latency, pipeline duration, and usage observations
separate. Reconcile actual provider requests, token counts and expenditure after execution
before interpreting quota or billing. Execution 24 fallback evidence is not a live AI accuracy
measurement.

### Execution 30: sanitized live run at 22:18 on 29 November 2026

Source: `api/target/t54-live-sanitized-20261129-221813.log` (SHA-256
`B6BFCF74E8D83EAD14774D0313CB8BDC6EFBE756D9C7344B852187BE9DCD5DE1`). The
sanitized harness report records six D58 fixture oracles PASS, both provider
no-records controls PASS with zero calls, and one Gemini worker send attempt.
The confirmed provider response was HTTP 503; the harness classified it as
`HTTP_ERROR` / `PROVIDER_FAILURE`, so schema, claim and numeric evaluation were
not run. Canonical rule fallback passed, and the global terminal stop skipped
the remaining nine candidates. Summary: eligible 10, attempted 1, accepted 0,
rejected 0, failed 1, skipped 9, HTTP send attempts 1, zero-call controls 2.
This yields no live model accuracy observations. The actual test process exited
1 (`MAVEN_EXIT=1`) because the expected live test ended on the provider failure;
the retained preflight evidence is separate and remains a passing offline run.

Execution 24 remains the separately preserved historical Gemini 503 record; it
is not merged into Execution 30's denominators. No provider call was repeated
to produce this correction. Provider usage, free quota headroom and billing
reconciliation remain external account checks and are not inferred from this
sanitized test report.

### 30 November 2026 - final bounded attempts

| Time | Deadline | Gemini result | Accepted | Failed | Skipped |
|---|---|---|---|---|---|
| 00:11 | 15 seconds | TIMEOUT, 15043 ms | 0 | 1 | 9 |
| 00:32 | 60 seconds | HTTP 503, 8659 ms | 0 | 1 | 9 |

Each run passed six fixture oracles, two zero-call controls,
canonical rule fallback and global strict-stop enforcement.
Each attempted one send and exited Maven with status 1.
No assessable AI replies; numerical accuracy is undefined.
Groq was not reached. All attempts remain separate measurements.

Previous sanitized evidence SHA-256: 7025B7D55E721635CD9B1B90F5F11FE2791672DC3039FD04A9FFDDB07996166B
Latest sanitized evidence SHA-256: 147C1BABD1884F0A08F6FF6B00CDA1973F78388F9C51784D1CFAA7695379321B

The 60-second evaluation-only correction at db9a276 passed
31 local regression tests across two runs and both hosted CI jobs.
Production retains its 15-second deadline.

All observed live failures delivered canonical RULE advice.
The operator confirmed the pre-invocation account conditions;
post-run provider usage and billing remain externally reconciled
only when separately evidenced.

STOP: All currently authorized attempts are consumed.
Earlier invocation instructions are historical, not authorization.
No additional calls without a new decision. Preserve both models.
T54.2 and final live pass-rate acceptance remain open.

## Independent live provider evaluation - 30 November 2026

Revision: 48d1f74b89760dd62e4d5306e37c4e311a81b34a
Hosted preflight: 20/20 passed.
Local dry evaluation: six oracles, 30 cases, two zero-call controls, PASS.

| Provider | Attempted | Accepted | Rejected | Failed | Skipped |
|---|---:|---:|---:|---:|---:|
| Groq | 3 | 1 | 1 | 1 | 2 |
| Gemini | 1 | 0 | 0 | 1 | 4 |

Groq worker: accepted, 7346 ms.
Groq small-saver: TEXT_NUMBER_MISMATCH, 4781 ms.
Groq unemployed: HTTP_ERROR, 173 ms.
Gemini worker: TIMEOUT, 60027 ms.

Groq reply-level numerical pass rate: 1/2 (50%).
Individual numeric-claim counts were not captured.
Gemini numerical pass rate: undefined (no assessable replies).
Canonical fallback: 3/3. Zero-call controls: 2/2.
Four application sends; six eligible candidates skipped.
Maven exit 1. Full candidate acceptance not established.

Evidence: t54-live-20261130-both.txt
SHA-256: 63BD1AAB819E346AC188FA5B4103118A3D15AD20E7B058D05E7201B67C21D274

The operator confirmed approval, free quotas and prior billing
reconciliation before execution. Post-run provider reconciliation
remains pending. This authorization is consumed. No automatic retry.
T54.2 remains open; production behavior and model IDs are unchanged.

### Transport reconciliation

Groq: HTTP 200 (2131 input, 2841 output tokens);
HTTP 200 (2039 input, 1980 output tokens); HTTP 429.
Gemini: TIMEOUT.
Groq token-rate exhaustion is plausible but unconfirmed.
Future evaluation requires rate-aware pacing and new approval.
No verifier weakening or automatic retries.

## Final isolated provider evaluation - 30 November 2026

Rate-paced continuation: four mocked preflight tests passed.
Groq: three remaining fixtures attempted and accepted.
Gemini: one HTTP 503, four skipped.
Continuation fallback: 1/1. Zero-call controls: 2/2.

Combined actual results from the two independent sessions:
- Eight application sends.
- Four accepted replies, one numeric rejection, three transport failures.
- Groq: all five eligible fixtures assessed; numerical reply pass rate 4/5 (80%).
- Gemini: no assessable reply; numerical pass rate undefined.
- Canonical RULE fallback: 4/4.
- Individual numeric-claim counts were not collected.

Primary-provider numerical testing completed for the fixture set.
Full two-provider acceptance remains incomplete.
Maven exit 1 reflects incomplete combined acceptance.
No automatic retry or verifier weakening.

Evidence: t54-live-remaining-20261130.txt
SHA256: 02098B2F2D004B6D469D914E1A67E0567BF3D59F10EDBDEC4D6A4ED47A34832C

Post-run provider usage and billing reconciliation remain external checks.
