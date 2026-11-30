# FINORA — T53 Security and Privacy Checklist

## Final QA baseline, 29 November 2026

Gitleaks 8.30.0 scanned 404 commits reachable from upstream `14b29740f21506826cb183d420708dde909a11bc` with full redaction and Git text conversion disabled. Exit 1 reported eight generic-key matches. Source review classified all eight as synthetic test inputs or assertions in STAFF provisioning, Android acceptance, password reset and data-rights tests. There were no suppressions. The scan covers Git patches and excludes binary document contents.

T53.1 still requires deployed log redaction and retention evidence. OWASP Dependency-Check 13.0.0 ran against a copy of the retained database with updates disabled and exited 1 with `NoDataException: No documents exist`. T53.3 still requires a usable advisory data source and triage of remaining build-tool advisories. The local staging harness, including certificate and hostname checks, and the SUS scoring tools passed 11/11 Python tests using the existing OpenSSL installation.

## 29 November 2026 — populated-database dependency remediation

Dependency-Check 13.0.0 ran online through Maven (no Maven offline flag), with `autoUpdate=false`, JSON output, and the existing `$LOCALAPPDATA/FINORA/owasp-data` database. Its NVD data was last checked at `2026-11-29T16:30:03+0530` (modified `2026-11-29T10:16:59Z`). The RetireJS analyzer completed using its retained local feed; this avoided the prior DNS lookup but did not repair DNS or refresh that feed. The Sonatype OSS Index analyzer remained unavailable because it requires credentials; no credentials were searched for or supplied.

The actual Spring Boot 4.1.2 dependency graph resolves MySQL Connector/J 9.7.0. The JSON report associates four Oracle Connector/J findings with that exact package/version: CVE-2026-60586 (7.7), CVE-2026-60623 (7.1), CVE-2026-60624 (6.5), and CVE-2026-61082 (6.5). Oracle's [July 2026 MySQL advisory](https://www.oracle.com/security-alerts/cpujul2026.html) confirms the first two high findings affect Connector/J 9.7.0–9.7.1. The configured CVSS 7 gate therefore correctly fails; no true finding was suppressed.

The already cached Connector/J 26.10.0 candidate completed a separate JSON scan with zero unsuppressed vulnerability associations. It was not adopted: Oracle's [Connector/J 26.10 compatibility matrix](https://dev.mysql.com/doc/connector-j/en/connector-j-versions.html) specifies MySQL Server 8.4 and later, while FINORA and its CI remain on MySQL 8.0. The [26.10.0 release notes](https://dev.mysql.com/doc/relnotes/connector-j/en/news-26-10-0.html) state the same minimum. A broad overview elsewhere in the guide says 8.0+, so the specific compatibility matrix controls this release decision. No server or production configuration changed. A vendor-supported security fix compatible with MySQL 8.0, or an explicitly authorized database-version change, is still needed to pass the gate.

Fifteen exact package-URL/version/CVE suppressions in `api/dependency-check-suppressions.xml` correct confirmed CPE false positives: the OpenTelemetry advisory [GHSA-8988-4f7v-96qf](https://github.com/advisories/GHSA-8988-4f7v-96qf) applies to the npm `@opentelemetry/core` package, and the separately cited OpenTelemetry advisories apply to Go modules, not the identified Java Maven coordinates. The candidate JSON report contains no remaining unsuppressed associations; the actual-version report retains only the four Connector/J findings above.

Android build-classpath pins resolve the retained advisories to Guava 33.7.2-jre, Commons Lang 3.20.0, jose4j 0.9.6, Bouncy Castle 1.85, JDOM2 2.0.6.1, and Kotlin Gradle Plugin 2.4.21. The final resolved Gradle environment shows the KGP upgrade; `:app:testV1DebugUnitTest` passed (26 tasks), and the earlier complete run passed V1 debug/release, instrumentation APK, unit tests, and lint (134 tasks). A fresh OSV query could not resolve `api.osv.dev` (`getaddrinfo failed`); the retained query had identified the now-replaced KGP 2.2.10 as its remaining match. No live provider calls, server upgrades, or dependency database downloads occurred.

### Follow-up verification, 29 November 2026

The PR #45 worktree's full Android graphs were resolved from the checked-in Gradle declarations with Java 17 and the retained Gradle cache: `:app:buildEnvironment` and `:app:dependencies --configuration v1DebugRuntimeClasspath` completed with `BUILD SUCCESSFUL` in offline mode. The complete build-classpath graph selected all eight corrected coordinates: Guava 33.7.2-jre, Commons Lang 3.20.0, jose4j 0.9.6, Bouncy Castle `bcpkix`/`bcprov`/`bcutil` 1.85, JDOM2 2.0.6.1, and Kotlin Gradle Plugin 2.4.21. The V1 debug runtime graph also resolved successfully. This reused existing CI test evidence; no test suite was rerun for graph collection.

The owner supplied a fresh OSV querybatch result in the 29 November follow-up: zero findings for each of those eight corrected Android dependencies. The query was not repeated; this is recorded as supplied verification, not as an independently rerun query.

Oracle's [Connector/J 9.6.0 release notes](https://dev.mysql.com/doc/relnotes/connector-j/en/news-9-6-0.html) describe it as a GA release recommended for production and compatible with MySQL Server 8.0+. Oracle's [July 2026 security advisory](https://www.oracle.com/security-alerts/cpujul2026.html) lists the four current Connector/J CVEs as affecting 9.7.0–9.7.1; 9.6.0 is outside that listed range, but is an older pre-range release rather than a patched successor. Its current security posture was not verified. Connector/J 26.7 supersedes 9.7 and is production-recommended, but its [release notes](https://docs.oracle.com/cd/E17952_01/connector-j-relnotes-en/news-26-7-0.html) require MySQL Server 8.4+. The already scanned 26.10.0 candidate has the same 8.4 minimum in the [version-specific compatibility matrix](https://dev.mysql.com/doc/connector-j/en/connector-j-versions.html).

An exploratory full-project scan with `-Dmysql.version=9.6.0`, Dependency-Check 13.0.0, JSON output, `autoUpdate=false`, and the retained database stopped before analysis: Maven Central could not resolve `repo.maven.apache.org` (`No such host is known`) for the 9.6.0 POM. No dependency was adopted. No vendor-patched Connector/J release verified here is both free of the current findings and supported with MySQL Server 8.0. The actual 9.7.0 gate remains failed; no server upgrade or production change was made.

## 27 November 2026 — D59 staging

The reviewed repository revision is `f52f3163a59e05b47b28e46bbed5c0aa670c2851`. The T56 operator identifies the deployed API as `api-20261127T070942Z.jar`, built from `29e73a91b045c58f9a861d8a4a8d040636e17519`. The synchronized project checkout is older (`e53b8e5`).

| Requirement | Evidence and disposition |
|---|---|
| Trusted HTTPS | Execution 71 used the existing staging checker's default certificate trust and hostname verification for one anonymous GET to `https://finorafinance.duckdns.org/actuator/health`. HTTP 200, allowed JSON fields, status UP. Sevindu separately recorded a stock phone health check and a signed V1 Release invalid-login response. Successful signed-release login remains open. |
| Operations and recovery | Sevindu records loopback-only API/MySQL listeners, port 80 closed outside certificate renewal, restricted service files, schema-scoped application DML grants, and an encrypted backup restored into a separate schema with 34 equal table counts. These are operator observations. See the [T56 handoff](../trackers/sevindu/7-testing-release.md). |
| Authenticated staging checks | No run. The scoped operator approval, effective disabled-provider/Firebase attestation, two consented synthetic users and their owned account IDs, and a genuine expired token for user A were unavailable. No staging login, financial request or port probe was made by this execution. See the [harness procedure](t53-staging-verification.md). |
| T53.1 | Trusted public HTTPS, BCrypt and the retained expiry/application-log regressions have evidence. Exact lifetime boundaries and deployed access-log redaction/retention still require verification. |
| T53.2 | The [emulator screen capture](t53-android-sms-wire-evidence.md) covered six paste/inbox/diagnostic/retry requests. Both provider request builders have [loopback serialization and logging evidence](t53-local-security-evidence.md). The November 27 delta since `bf2af3d` did not change the SMS import or provider request builders. Coverage is synthetic and local. |
| T53.3 | Gitleaks 8.30.0, verified against the retained archive and checksum, scanned 44 commits in `b48be9b..f52f316` with full redaction. One generic-api-key finding at `StaffProvisioningControllerTest.java:80` in `fdab512` is the literal synthetic password supplied by the mocked activation test. No suppression. The existing eleven Android build-classpath advisory matches remain the retained assessment. The November 27 delta did not change the dependency declarations. OWASP still requires authorized fresh feed access or a trusted populated database. |

Execution 73 locally checked normal login issuance at exactly 30 minutes for the access JWT and 14 days for the stored refresh credential. The atomic refresh comparison rejected database-clock equality without revocation and accepted one microsecond of remaining life. The two new AuthControllerTest cases passed on disposable MySQL 8. These results supplement the earlier dated entries. Deployed log redaction and retention remain operator checks.

Independent security acceptance remains pending. The dated entries below retain their original verification scope.

## Current merged local verification

[PR #36](https://github.com/SEVINTINE7/FINORA/pull/36) supplies explicit JWT and refresh boundary regressions. Deployed access-log redaction and retention remain operator checks. [PR #37](https://github.com/SEVINTINE7/FINORA/pull/37) pins backend Guava to 33.7.2-jre and the OpenTelemetry BOM to 1.67.0. The retained Android build-classpath observations have a separate scope. The isolated AGP candidate left one critical finding and the Kotlin experiment failed compatibility, so neither experiment supplies an adopted correction. A current trusted OWASP data source remains outstanding.

The [merged PR #39 verification](https://github.com/SEVINTINE7/FINORA/actions/runs/46039086735/job/140646145075) passed the JWT lifetime suite 3/3, the refresh lifetime suite 2/2 and the password-reset controller and mailer suites 8/8 and 3/3 respectively. The [route inventory](t52-route-evidence.md#merged-inventory-delta--27-november-2026) maps the new ADMIN-only and password-recovery routes.

Gitleaks 8.30.0 scanned the 63 commits from the last assessed head `f52f3163a59e05b47b28e46bbed5c0aa670c2851` through merged main `b457d46e61bec0ade0164d26446ea24844943929`. The retained archive checksum and binary were verified. The scan used default rules, an empty ignore file, full redaction and scanned lines marked for inline allowlisting. All three generic-api-key matches were synthetic test password literals after source-context review. One was in `PasswordResetDispatchTest.java:54` at `9c6ad9bd1142`. Two were in `PasswordResetConcurrencyTest.java:67–68` at `ece64fb151d8`. No exclusions or credential values were added to the repository. This records the newly merged Git range only. Deployment attestations and authorized authenticated fixtures, Android build-classpath remediation and a trusted current OWASP database remain separate requirements.

## Historical baseline

Audit date: 2026-11-22
Status: PARTIAL — NOT FINAL SECURITY ACCEPTANCE
Baseline: `2c788c7`, `codex/t53-security-baseline`; existing uncommitted expiry test preserved.

## Static inspection results

| Check | Finding | Status |
|---|---|---|
| Password hashing | BCrypt strength 12 in SecurityConfig.java | OBSERVED |
| Registration | PasswordEncoder.encode in AuthService.java | OBSERVED |
| Login | PasswordEncoder.matches in AuthService.java | OBSERVED |
| JWT expiry | Expiration set in JwtService.java | OBSERVED |
| JWT signature | verifyWith(key) in JwtService.java | OBSERVED |
| HTTPS | No enforcement found in searched application sources | UNVERIFIED |
| Error logging | Handler now logs exception type only; regression excludes raw URI/query and exception text | VERIFIED LOCALLY |

OBSERVED means the code pattern was found, not that complete security acceptance passed.

## Pending verification

- [ ] Exact JWT/refresh lifetime boundary tests (expired-token rejection is verified)
- [ ] Deployment HTTPS/TLS verification
- [ ] Sensitive-data logging review
- [ ] SMS import network privacy (T14)
- [ ] AI request privacy (T27)
- [ ] Comprehensive secret scan
- [ ] Dependency vulnerability scan and triage
- [ ] Final reviewer acceptance

No live SMS or LLM testing, comprehensive secret scan, or dependency vulnerability scan was performed.

## Local authentication and logging checks

- Focused Java 17/offline Maven run: 17 tests, zero failures/errors/skips, exit 0 (`api/target/t53-focused.log`): 16 authentication tests and one logging regression. Final full verify result is recorded in the T53 handoff.
- Final backend `verify`: 151/151 tests, zero failures/errors/skips, exit 0; JaCoCo service lines 602/610 (98.69%), gate passed (`api/target/t53-verify.log`, `api/target/site/jacoco/index.html`). Only isolated finora_test used; no dependency downloads.
- Refresh expiry fixture: clearing JPA managed state alone still returned 200. Direct JDBC Timestamp binding used local time for a UTC DATETIME column. Database `UTC_TIMESTAMP(6) - INTERVAL 5 MINUTE`, an expired-row assertion and EntityManager.clear correctly preserve HTTP 401 / INVALID_REFRESH_TOKEN. Production AuthService unchanged.
- Tests cover BCrypt cost 12, password validation, invalid credentials, access-token expiry/malformed/wrong signature, refresh rotation/replay, hashed storage, revocation, expiry and disabled-account rejection. The 14-day refresh lifetime is statically observed, not tested at its exact clock boundary.
- MockMvc assertion-failure dumps caused the synthetic password/JWT/refresh-token output. Authentication tests now set MockMvcPrint.NONE and check application logs exclude issued tokens. CI uploads Surefire artifacts on failure, so this suppression also protects those diagnostics; CI configuration unchanged.
- GlobalExceptionHandler previously logged raw request URI and full exception details. It now logs exception type only; ErrorLoggingPrivacyTest proves sensitive exception/path/query markers are absent. Error responses retain path per the existing contract; never put secrets in URLs. Deployment access logging remains unverified.
- Stateless security configuration limits finance routes to USER and checks disabled accounts. Existing authorization tests run in backend verify; future ADMIN/STAFF functionality still blocks full T52 acceptance.
- gitleaks and dependency-check were not found on PATH. Limited tracked-file git-grep checks found zero recognizable private-key blocks or Google/GitHub/Groq token patterns (exit 1 = no matches). This is not a comprehensive/history scan; no installation or vulnerability database request occurred.
- HTTPS is deployment-dependent: verify certificate, redirects, trusted forwarded headers and direct backend restrictions with Sevindu/T56. Local tests do not establish deployed TLS.

## Recovered work and integration

- Read-only inspection retained pipeline commits `72ec247` and `ed33c41`; fork head matches `ed33c41`. Clients have HTTPS, 15-second timeouts, one retry and metadata-only logs. Pipeline tries backup for transport failure, rules immediately for rejected claims; verification events exclude rejected text. Configuration defaults disabled.
- Exact eligible-claim matching remains provisional. Historical 253 passing tests belong to that pipeline branch, not this T53 run; no live provider privacy or pass-rate claim is made.
- GitHub confirmed PRs #5/#6/#7 merged. Only the two pipeline commits are unique relative to fetched origin/main. An approved pipeline PR may target main without unmerged parent work; no new PR or push performed.
- Outstanding: deployed TLS/proxy/log retention review, real-device SMS capture (T14), controlled provider privacy and final policy acceptance (T27/T29), comprehensive secret/history and OWASP dependency scans, human acceptance. T53 remains in-progress.

## Final PR compatibility verification

Preserved 8d38725 and merged origin/main a0b5dfb without rewriting history. Final offline Java 17
Maven verify: 206 tests, zero failures/errors/skips, exit 0; service lines 668/677 (98.67%),
JaCoCo gate passed (`api/target/final-t53-verify.log`). Increase from 151 reflects merged upstream
analytics/score/advice tests. Added-line checks found no recognizable provider tokens, private-key blocks
or serialized JWTs; synthetic test passwords/signing keys are deliberately test-only. This limited check
does not replace comprehensive scanning. git diff --check passed. No live calls or Android modifications.

## MD05 artifact checks

The unsigned V1 release APK was inspected for backup and transfer rules, cleartext blocking, absence of READ_SMS, common credential signatures, and app-owned calls to Android logging or HTTP body logging. The Android 17 emulator checked FLAG_SECURE on the login activity and its language dialog. The remaining device lifecycle, screenshot, Recents and sanitized runtime-log checks are tracked under T40.

## Execution 33 evidence status

- Local provider runtime and application log privacy: verified for both adapters on loopback.
- Android structured SMS batch: verified at the repository wire boundary. End-to-end synthetic
  paste and inbox capture remains open.
- Differential secret scan: verified for the recorded commits and source paths.
- Dependencies: complementary OSV matches recorded. The OWASP report remains blocked.
- Deployed HTTPS, external provider runtime evidence and independent acceptance remain open.

See [Execution 33 security evidence](t53-local-security-evidence.md#execution-33-security-and-advice-verification).

### PR #39 integrated candidate follow-up

The unsigned D59 V1 Release passed vital lint and the scoped static package checks in the [integrated acceptance evidence](acceptance.md#integrated-acceptance-follow-up). This adds no authenticated signed-release or deployed evidence. The D59 operator’s signed invalid-login check and earlier anonymous trusted-HTTPS probe remain the observed deployed scope. No staging requests, external provider calls, SMTP sends or physical-device operations were made for this follow-up.

## T53.3 MariaDB Connector/J 3.5.11 candidate

Candidate base is PR #45 at b7ec521. The runtime driver is
org.mariadb.jdbc:mariadb-java-client:3.5.11. MariaDB lists this release as GA and
documents MySQL server and Java 17 compatibility
([compatibility](https://mariadb.com/docs/connectors/mariadb-connector-j/about-mariadb-connector-j),
[release list](https://mariadb.org/connector-java/all-releases/)).
Flyway 12.4.0 retains its MySQL module and identifies MySQL 8.0 correctly.

All four exported JSON columns use explicit utf8mb4 text conversion with their
existing aliases: insights.facts, health_scores.parts, monthly_history.insights,
and advice.body. Regression coverage checks both owners, Sinhala, Tamil, emoji,
nested JSON null and top-level JSON null. The four schema columns are NOT NULL.
Existing export response and owner-isolation assertions remain in place.

Application defaults, CI and isolated runners use the native jdbc:mariadb URL.
Flyway shares the datasource URL unless explicitly overridden. Deployment
templates require sslMode=verify-full and connectionTimeZone=UTC. Deployment
requires a trusted MySQL CA and a certificate identifying the URL host, including
any separate Flyway URL. JdbcTlsVerificationTest retains actual wrong-CA,
wrong-hostname and plaintext rejection checks. Its dedicated local fixture
requires FINORA_TEST_TLS_WRONG_CA and a TEST_DB_URL with an explicit trusted CA.
Ordinary CI skips this fixture-dependent test.

The isolated MySQL 8.0.46 instance used loopback port 3347 and required secure
transport. All 26 existing migrations applied successfully in the initial
candidate run. The unchanged migration files are validated on subsequent runs.
The initial driver-only run exposed Base64 export output and failed one of 547
tests. This correction addresses that observed failure.

Retained OWASP evidence applies to the same dependency graph and exact JAR.
Dependency-Check 13.0.0 ran online with autoUpdate=false, JSON output and the
existing database. The CVSS 7 gate passed over 144 dependencies with zero
unsuppressed findings. RetireJS completed using the cached feed. OSS Index was
unavailable without credentials. Report SHA-256:
064C0494F472327E68AD8507D21B6D09858A74D9AFEC302D62E987A351B9B97F.
The NVD last-checked timestamp was 2026-11-29T16:30:03+0530.
The exact OSV query for 3.5.11 returned HTTP 200 and an empty object.

The Central JAR SHA-256 matches the publisher's checksum:
42604178B9E57EC08EE0035079961516F086E455D0141F0B22C6EFF29FB2FFF4.
[Publisher checksums](https://dlm.mariadb.com/Connectors/java/connector-java-3.5.11/sha256sums.txt).
The export correction changes source and URL configuration while retaining that
dependency graph, scan settings and suppression file.

Focused export, guard and TLS verification reported 13 tests, zero failures,
zero errors and one optional fixture skip. The local evaluation script passed
10 component checks. Logs remain under api/target/t53-export-focused.log and
api/target/t53-local-harness-check.log in the isolated candidate worktree.

Final Java 17 backend verification passed: 549 tests, 0 failures, 0 errors,
1 existing optional persistent-fixture skip, BUILD SUCCESS, exit 0.
Packaging and the existing JaCoCo service coverage gate passed. This run included
the expanded Unicode export assertion and the live local TLS rejection test.
Log: api/target/t53-mariadb-final-verify.log. The 27 concurrency tests passed.
Team approval of this driver candidate and the existing T53 independent review
and deployed operational evidence remain required.

## T53.3 merged security remediation - 30 November 2026

PRs #45 and #48 are merged. Main f440700 retains MariaDB
Connector/J 3.5.11, the Android dependency corrections and
the verified dependency-check configuration.

Reused OWASP CVSS 7 gate: PASS, 144 backend dependencies.
The eight corrected Android coordinates returned zero OSV
findings. OSS Index remained unavailable.

Gitleaks 8.30.0 scanned 17 new commits from 14b2974 through
f440700. One generic-api-key finding occurred in
docs/security-checklist.md at line 170, commit c8ae3a8.
Source inspection confirmed a documented OWASP report
SHA-256 checksum, not a credential. No confirmed new secrets.

Merged-main CI: 549 tests, zero failures/errors, one skip.
Coverage and Android CI passed.

T53.3 technical verification complete. T53.1 deployed
security verification and independent review remain open.

## Isolated testing closure - 30 November 2026

Thilina reports Sevindu's authorization to complete independent
testing and update the index before original-system integration.

Retained evidence: trusted HTTPS health probe, local TLS rejection
tests, BCrypt, exact JWT and refresh expiry boundaries, redacted
application logs, SMS wire capture, provider payload privacy,
OWASP CVSS 7 gate and Gitleaks source-reviewed results.

Isolated testing criteria verified. Independent review requested.
Deployed authenticated HTTPS, operational log retention/redaction
and final integration checks remain outstanding. No release
acceptance or unperformed test is claimed.
