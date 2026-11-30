package lk.finora.api.advice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

import java.math.BigDecimal;
import java.net.ProxySelector;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.time.Duration;
import java.util.ArrayList;
import lk.finora.api.advice.ai.AdviceItem;
import lk.finora.api.advice.ai.FactSheet;
import lk.finora.api.advice.ai.GroqClient;
import lk.finora.api.advice.ai.GeminiClient;
import lk.finora.api.advice.ai.AiPrompt;
import static org.junit.jupiter.api.Assertions.*;
import java.time.YearMonth;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.MockMvcPrint;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;

import lk.finora.api.advice.ai.FactKey;
import lk.finora.api.advice.ai.LlmClient;
import lk.finora.api.advice.ai.SingleSendEvaluationClient;
import lk.finora.api.advice.rules.RuleAdviceService;
import lk.finora.api.advice.verify.AdviceVerifier;
import lk.finora.api.advice.verify.VerificationSink;
import lk.finora.api.analytics.MetricsService;
import lk.finora.api.support.IntegrationTest;
import tools.jackson.databind.JsonNode;

/** Explicit T54 experiment. IT suffix excludes ordinary Surefire discovery. */
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
@ExtendWith(OutputCaptureExtension.class)
class T54ProviderEvaluationIT extends IntegrationTest {
    private static final String MONTH = "2026-11";
    @Autowired private JdbcTemplate jdbc;
    @Autowired private MetricsService metrics;
    @Autowired private RuleAdviceService rules;
    @Autowired private VerificationSink sink;
    private record Session(long id, String token) {}
    private record Ledger(Session user, long account, long needs, long wants) {}
    @AfterEach void clearPrincipal() { SecurityContextHolder.clearContext(); }

    private JsonNode send(Session user, String method, String path, Object body, int expected) throws Exception {
        var builder = request(HttpMethod.valueOf(method), path).contentType(MediaType.APPLICATION_JSON);
        if (user != null) builder.header("Authorization", "Bearer " + user.token());
        if (body != null) builder.content(json(body));
        var response = mockMvc.perform(builder).andReturn().getResponse();
        assertThat(response.getStatus()).as("%s %s", method, path).isEqualTo(expected);
        return response.getContentAsString().isEmpty() ? null : jsonMapper.readTree(response.getContentAsString());
    }

    private Session register() throws Exception {
        String email = "synthetic-" + System.nanoTime() + "@example.com";
        var registered = send(null, "POST", "/api/v1/auth/register", Map.of("email", email,
                "password", "Synthetic123", "fullName", "PRIVATE_JOURNEY_PERSON", "language", "EN",
                "over18", true, "consentVersion", "1.0"), 201);
        var login = send(null, "POST", "/api/v1/auth/login", Map.of("email", email, "password", "Synthetic123"), 200);
        return new Session(registered.get("userId").asLong(), login.get("accessToken").asString());
    }

    private Ledger ledger() throws Exception {
        Session user = register();
        long account = send(user, "POST", "/api/v1/accounts", Map.of("name", "PRIVATE_JOURNEY_ACCOUNT",
                "type", "CASH", "openingBalance", "999999.99"), 201).get("id").asLong();
        long needs = category(user, "NEED");
        return new Ledger(user, account, needs, category(user, "WANT"));
    }

    private long category(Session user, String classification) throws Exception {
        return send(user, "POST", "/api/v1/categories", Map.of("name", "PRIVATE_JOURNEY_" + classification,
                "kind", "EXPENSE", "needOrWant", classification), 201).get("id").asLong();
    }

    private long transaction(Ledger l, String type, String amount, Long category) throws Exception {
        Map<String, Object> body = new HashMap<>(Map.of("accountId", l.account(), "type", type,
                "amount", amount, "txnDate", "2026-11-01", "merchant", "PRIVATE_JOURNEY_MERCHANT"));
        if (category != null) body.put("categoryId", category);
        return send(l.user(), "POST", "/api/v1/transactions", body, 201).get("id").asLong();
    }

    private void populate(Ledger l, String income, String needs, String wants, String savings) throws Exception {
        if (d(income).signum() > 0) transaction(l, "INCOME", income, null);
        if (d(needs).signum() > 0) transaction(l, "EXPENSE", needs, l.needs());
        if (d(wants).signum() > 0) transaction(l, "EXPENSE", wants, l.wants());
        if (d(savings).signum() > 0) transaction(l, "EXPENSE", savings,
                jdbc.queryForObject("SELECT id FROM categories WHERE user_id IS NULL AND kind='EXPENSE' AND semantic_code='SAVINGS'", Long.class));
    }

    private Map<String, Object> declarations(String reserve, boolean noDebt, boolean noGoals) {
        Map<String, Object> body = new HashMap<>(Map.of("noApplicableDebt", noDebt, "noApplicableGoals", noGoals));
        if (reserve != null) { body.put("emergencyReserve", reserve); body.put("reserveAsOf", "2026-11-01"); }
        return body;
    }

    private void principal(Session user) {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                user.id(), null, AuthorityUtils.createAuthorityList("ROLE_USER")));
    }
    private AdvicePipelineService pipeline(LlmClient provider) {
        return new AdvicePipelineService(rules, List.of(provider), new AdviceVerifier(), sink);
    }
    private static BigDecimal d(String value) { return new BigDecimal(value); }
    private void money(JsonNode value, String expected) {
        if (expected == null) assertThat(value.isNull()).isTrue();
        else assertThat(value.decimalValue()).isEqualByComparingTo(expected);
    }

    private record Fixture(String name, Session user, FactSheet facts, List<AdviceItem> eligible) {}
    private static final List<String> ROWS = List.of(
        "worker,50000,30000,15000,1000,7500,79,45,4,2.50,1500,CUT_WANTS|NEEDS_BEHAVIOUR|SPENDING_PATTERN|SALARY_PLAN|BUILD_EMERGENCY_BUFFER|SAVE_WITHIN_AVAILABLE_HEADROOM",
        "small-saver,40000,38000,1600,400,0,50,30.60,2,0,0,CUT_WANTS|NEEDS_BEHAVIOUR|SPENDING_PATTERN|SALARY_PLAN|BUILD_EMERGENCY_BUFFER",
        "unemployed,0,10000,0,0,0,NULL,NULL,NULL,0,NULL,SPENDING_PATTERN|REVIEW_SPENDING_DEFICIT|BUILD_EMERGENCY_BUFFER",
        "break-even,100000,60000,40000,0,30000,49,27,0,5,0,CUT_WANTS|NEEDS_BEHAVIOUR|SPENDING_PATTERN|SALARY_PLAN|BUILD_EMERGENCY_BUFFER",
        "cent-rounding,10000.01,5000.01,4000,499.99,1250,88,45,10,2.50,0.01,CUT_WANTS|NEEDS_BEHAVIOUR|SPENDING_PATTERN|SALARY_PLAN|BUILD_EMERGENCY_BUFFER|SAVE_WITHIN_AVAILABLE_HEADROOM",
        "no-records,0,0,0,0,NULL,NULL,NULL,NULL,NULL,NULL,NULL");

    private List<Fixture> fixtures() throws Exception {
        var result = new ArrayList<Fixture>();
        for (String row : ROWS) {
            String[] a = row.split(",", -1);
            for (int j=0;j<a.length;j++) if ("NULL".equals(a[j])) a[j]=null;
            result.add(prepare(a[0],a[1],a[2],a[3],a[4],a[5],a[6]==null?null:Integer.valueOf(a[6]),a[7],a[8],a[9],a[10],a[11]));
        }
        assertEquals(6,result.size());
        assertEquals(5,result.stream().filter(f -> !f.eligible().isEmpty()).count());
        return List.copyOf(result);
    }
    private Fixture prepare(String name, String income, String needs,
            String wants, String savings, String reserve, Integer total, String spendingPoints, String savingsPoints,
            String emergencyPoints, String affordable, String actions) throws Exception {
        Ledger l = ledger(); populate(l, income, needs, wants, savings);
        send(l.user(), "PUT", "/api/v1/score-inputs/" + MONTH, declarations(reserve, true, true), 200);
        var dashboard = send(l.user(), "GET", "/api/v1/dashboard?month=" + MONTH, null, 200);
        BigDecimal expense = d(needs).add(d(wants)).add(d(savings));
        money(dashboard.get("income"), income); money(dashboard.get("expense"), expense.toPlainString());
        money(dashboard.get("net"), d(income).subtract(expense).toPlainString());
        BigDecimal categorySum = BigDecimal.ZERO;
        for (var category : dashboard.get("byCategory")) categorySum = categorySum.add(category.get("total").decimalValue());
        assertThat(categorySum).isEqualByComparingTo(expense);
        var m = metrics.forMonth(l.user().id(), YearMonth.parse(MONTH));
        assertThat(m.needs().amount()).isEqualByComparingTo(needs);
        assertThat(m.wants().amount()).isEqualByComparingTo(wants);
        assertThat(m.unclassified().amount()).isEqualByComparingTo(savings);
        var score = send(l.user(), "GET", "/api/v1/score?month=" + MONTH, null, 200);
        if (total == null) assertThat(score.get("total").isNull()).isTrue();
        else assertThat(score.get("total").asInt()).isEqualTo(total);
        money(score.get("parts").get(0).get("points"), spendingPoints);
        money(score.get("parts").get(3).get("points"), savingsPoints);
        money(score.get("parts").get(4).get("points"), emergencyPoints);
        var facts = rules.facts(l.user().id(), MONTH);
        if (affordable == null) assertThat(facts.facts()).doesNotContainKey(FactKey.AFFORDABLE_SAVINGS);
        else assertThat(facts.facts().get(FactKey.AFFORDABLE_SAVINGS)).isEqualByComparingTo(affordable);
        var eligible = rules.forMonth(l.user().id(), MONTH);
        assertThat(eligible.stream().map(AdviceItem::actionId).toList()).as("eligible actions for %s", name)
                .containsExactlyElementsOf(actions == null ? List.of() : List.of(actions.split("\\|")));
        for (var item : eligible) for (var number : item.numbers()) {
            assertThat(number.value()).isEqualByComparingTo(facts.facts().get(number.factKey()));
            assertThat(number.unit()).isEqualTo(number.factKey().unit());
            assertThat(number.period()).isEqualTo(MONTH);
        }
        String payload = AiPrompt.user(facts, eligible, jsonMapper);
        assertThat(payload).doesNotContain("PRIVATE_JOURNEY", "999999.99", l.user().token(), "accountId", "userId", "merchant", "email");
        System.out.printf("T54_ORACLE fixture=%s status=PASS actions=%d%n", name,eligible.size());
        return new Fixture(name,l.user(),facts,eligible);
    }

    private static final class Probe implements LlmClient {
        final LlmClient delegate;
        final Fixture fixture;
        int calls;
        Result response;
        Probe(LlmClient delegate, Fixture fixture) { this.delegate=delegate; this.fixture=fixture; }
        public String provider() { return delegate.provider(); }
        public Result generate(FactSheet facts, List<AdviceItem> eligible) {
            assertEquals(0,calls,"Only one candidate per fixture/provider");
            calls++;
            assertEquals(fixture.facts(),facts);
            assertEquals(fixture.eligible(),eligible);
            response=delegate.generate(facts,eligible);
            return response;
        }
    }
    private record Outcome(boolean accepted, boolean transportFailed, int attempts) {}
    private Outcome evaluate(Fixture f, LlmClient client, String scenario, boolean live) {
        var probe = new Probe(client,f);
        var before = eventCount(f);
        principal(f.user());
        long start=System.nanoTime();
        AdvicePipelineService.Delivery delivery;
        try { delivery=pipeline(probe).forCurrentUser(MONTH); }
        finally { SecurityContextHolder.clearContext(); }
        long ms=Duration.ofNanos(System.nanoTime()-start).toMillis();
        if (f.eligible().isEmpty()) {
            assertEquals(0,probe.calls);
            assertEquals(before,eventCount(f));
            assertEquals("NO_ELIGIBLE_ACTIONS",delivery.reason());
            assertEquals("RULE",delivery.source());
            assertFalse(delivery.verified());
            assertTrue(delivery.advice().isEmpty());
            System.out.printf("T54_CONTROL provider=%s fixture=%s calls=0 status=PASS%n",client.provider(),f.name());
            return new Outcome(false,false,0);
        }
        assertEquals(1,probe.calls);
        assertNotNull(probe.response,"Provider did not return bounded metadata; stop");
        int attempts=probe.response.httpAttempts();
        if (live) assertEquals(1, attempts, "Each candidate must send exactly once");
        else assertEquals(0,attempts);
        var verdict=probe.response.success()?new AdviceVerifier().verify(probe.response.reply(),f.facts()):null;
        boolean accepted=verdict!=null && verdict.verified();
        var reason=verdict==null?AdviceVerifier.Reason.PROVIDER_FAILURE:verdict.reason();
        assertEquals(before+1,eventCount(f));
        var event=jdbc.queryForMap("SELECT provider,verified,reason FROM advice_verification_events WHERE user_id=? ORDER BY id DESC LIMIT 1",f.user().id());
        assertEquals(client.provider(),event.get("provider"));
        assertEquals(reason.name(),event.get("reason"));
        assertEquals(accepted, jdbc.queryForObject("SELECT verified FROM advice_verification_events WHERE user_id=? ORDER BY id DESC LIMIT 1",Boolean.class,f.user().id()));
        if (accepted) {
            assertEquals("AI",delivery.source()); assertTrue(delivery.verified());
            assertEquals(verdict.advice(),delivery.advice());
        } else {
            assertEquals("RULE",delivery.source()); assertFalse(delivery.verified());
            assertEquals(f.eligible(),delivery.advice());
        }
        assertEquals(accepted?"ACCEPTED":verdict==null?"PROVIDERS_FAILED":reason.name(),delivery.reason());
        System.out.printf("T54_%s provider=%s fixture=%s scenario=%s httpSendAttempts=%d adapter=%s verifier=%s %s delivered=%s fallback=%s latencyMs=%d%n",
            "FAKE_PREFLIGHT".equals(scenario) ? "PREFLIGHT" : live ? "LIVE" : "DRY",client.provider(),f.name(),scenario,attempts,
            probe.response.success()?"REPLY":probe.response.failure().name(),reason.name(),
            LiveProviderAcceptanceIT.verificationEvidence(verdict),delivery.source(),accepted?"NOT_REQUIRED":"PASS",ms);
        return new Outcome(accepted,!probe.response.success(),attempts);
    }
    private int eventCount(Fixture f) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM advice_verification_events WHERE user_id=?",Integer.class,f.user().id());
    }
    private LlmClient simulated(String provider, String scenario) {
        return new LlmClient() {
            public String provider() { return provider; }
            public Result generate(FactSheet facts,List<AdviceItem> eligible) {
                if (scenario.equals("TRANSPORT_FAILURE")) return Result.failed(Failure.TIMEOUT);
                if (scenario.equals("EXACT")) return Result.received(json(Map.of("advice",eligible)));
                return Result.received(json(Map.of("advice", withCentMismatch(eligible))));
            }
        };
    }
    @Test void dryEvaluation() throws Exception {
        assertTrue(System.getenv("GROQ_API_KEY")==null && System.getenv("GEMINI_API_KEY")==null,"Dry run requires absent provider keys");
        assertFalse("true".equals(System.getenv("FINORA_T54_APPROVED")));
        var all=fixtures(); int cases=0,controls=0;
        for (String provider:List.of("GEMINI","GROQ")) for (Fixture f:all) {
            if (f.eligible().isEmpty()) { evaluate(f,simulated(provider,"EXACT"),"CONTROL",false); controls++; continue; }
            for (String scenario:List.of("EXACT","NUMBER_MISMATCH","TRANSPORT_FAILURE")) {
                var outcome=evaluate(f,simulated(provider,scenario),scenario,false);
                assertEquals(scenario.equals("EXACT"),outcome.accepted());
                if (scenario.equals("NUMBER_MISMATCH")) assertEquals("FACT_MISMATCH",jdbc.queryForObject("SELECT reason FROM advice_verification_events WHERE user_id=? ORDER BY id DESC LIMIT 1",String.class,f.user().id()));
                cases++;
            }
        }
        assertEquals(30,cases); assertEquals(2,controls);
        System.out.println("T54_DRY_SUMMARY oracles=6 cases=30 accepted=10 fallback=20 zeroCallControls=2 liveHttpAttempts=0");
    }
    private static List<AdviceItem> withCentMismatch(List<AdviceItem> eligible) {
        var item = eligible.get(0);
        var firstNumber = item.numbers().get(0);
        var numbers = new ArrayList<>(item.numbers());
        numbers.set(0, new AdviceItem.NumberFact(firstNumber.factKey(),
                firstNumber.value().add(new BigDecimal("0.01")), firstNumber.unit(), firstNumber.period()));
        var reply = new ArrayList<>(eligible);
        reply.set(0, new AdviceItem(item.actionId(), item.text(), numbers));
        return reply;
    }

    @ParameterizedTest
    @ValueSource(strings = {"EXACT", "NUMERIC_MISMATCH", "LATER_MISMATCH", "HTTP_429", "HTTP_503", "TIMEOUT", "MALFORMED_ENVELOPE"})
    void fakeStrictPreflight(String scenario, CapturedOutput output) throws Exception {
        assertNull(System.getenv("GROQ_API_KEY"));
        assertNull(System.getenv("GEMINI_API_KEY"));
        assertNotEquals("true", System.getenv("FINORA_T54_APPROVED"));
        var all = fixtures();
        HttpClient fake = mock(HttpClient.class);
        var modeledCalls = new AtomicInteger();
        var clients = List.of(
                preflightClient("GEMINI", fake, scenario, modeledCalls),
                preflightClient("GROQ", fake, scenario, modeledCalls));
        var totals = runStrict(all, clients, "FAKE_PREFLIGHT");
        boolean success = "EXACT".equals(scenario);
        boolean rejected = "NUMERIC_MISMATCH".equals(scenario);
        boolean later = "LATER_MISMATCH".equals(scenario);
        if (later) {
            assertEquals(new RunTotals(10, 9, 1, 0, 0, 10, 2), totals);
            assertThat(output).contains("verifier=FACT_MISMATCH", "fallback=PASS")
                    .doesNotContain("T54_STOP ");
        } else {
            assertEquals(new RunTotals(success ? 10 : 1, success ? 10 : 0, rejected ? 1 : 0,
                    success || rejected ? 0 : 1, success ? 0 : 9, success ? 10 : 1, 2), totals);
        }
        assertEquals(totals.attempted(), modeledCalls.get());
        var requests = ArgumentCaptor.forClass(HttpRequest.class);
        verify(fake, times(totals.attempts())).send(requests.capture(), any());
        assertThat(requests.getAllValues()).allSatisfy(request -> assertEquals(Duration.ofSeconds(60), request.timeout().orElseThrow()));
        var hosts = requests.getAllValues().stream().map(request -> request.uri().getHost()).toList();
        if (success || later) {
            assertThat(hosts.subList(0, 5)).containsOnly("generativelanguage.googleapis.com");
            assertThat(hosts.subList(5, 10)).containsOnly("api.groq.com");
        } else {
            assertThat(hosts).containsExactly("generativelanguage.googleapis.com");
        }
        assertThat(output).contains("latencyMs=", "T54_FAKE_PREFLIGHT_SUMMARY", "T54_CONTROL provider=GEMINI",
                "T54_CONTROL provider=GROQ")
                .doesNotContain("PRIVATE_JOURNEY", "T54_SYNTHETIC_KEY", "T54_PRIVATE_RESPONSE",
                        "T54_PRIVATE_TIMEOUT", "eligibleActions", "Authorization:");
        assertTrue(output.getOut().indexOf("T54_CONTROL provider=GROQ")
                < output.getOut().indexOf("T54_PREFLIGHT provider=GEMINI fixture=worker"));
        if (success) assertThat(output).contains("inputTokens=10", "outputTokens=20");
        else if (!later) assertThat(output).contains("T54_STOP provider=GEMINI fixture=worker", "fallback=PASS");
        if (rejected) assertThat(output).contains("verifier=FACT_MISMATCH");
        System.out.printf("T54_PREFLIGHT scenario=%s %s externalRequests=0%n", scenario, totals);
    }

    private LlmClient preflightClient(String provider, HttpClient fake, String scenario,
            AtomicInteger calls) {
        LlmClient delegate = provider.equals("GEMINI")
                ? new SingleSendEvaluationClient(new GeminiClient(fake, jsonMapper, "T54_SYNTHETIC_KEY", "fake-model"))
                : new SingleSendEvaluationClient(new GroqClient(fake, jsonMapper, "T54_SYNTHETIC_KEY", "fake-model"));
        return new LlmClient() {
            public String provider() { return provider; }

            public Result generate(FactSheet facts, List<AdviceItem> eligible) {
                int callNumber = calls.incrementAndGet();
                assertTrue(callNumber <= 10);
                boolean mismatch = "NUMERIC_MISMATCH".equals(scenario)
                        || ("LATER_MISMATCH".equals(scenario) && callNumber == 6);
                String reply = json(Map.of("advice", mismatch ? withCentMismatch(eligible) : eligible));
                String envelope = provider.equals("GEMINI")
                        ? AdviceTestFixtures.geminiEnvelope(reply) : AdviceTestFixtures.groqEnvelope(reply);
                try {
                    if ("TIMEOUT".equals(scenario)) {
                        when(fake.<String>send(any(), any()))
                                .thenThrow(new java.net.http.HttpTimeoutException("T54_PRIVATE_TIMEOUT"));
                    } else {
                        @SuppressWarnings("unchecked")
                        java.net.http.HttpResponse<String> response = mock(java.net.http.HttpResponse.class);
                        int status = switch (scenario) {
                            case "HTTP_429" -> 429;
                            case "HTTP_503" -> 503;
                            default -> 200;
                        };
                        when(response.statusCode()).thenReturn(status);
                        when(response.body()).thenReturn(
                                "MALFORMED_ENVELOPE".equals(scenario) ? "T54_PRIVATE_RESPONSE" : envelope);
                        when(fake.<String>send(any(), any())).thenReturn(response);
                    }
                } catch (java.io.IOException | InterruptedException e) {
                    throw new AssertionError(e);
                }
                return delegate.generate(facts, eligible);
            }
        };
    }

    private record RunTotals(int attempted, int accepted, int rejected, int failed, int skipped,
            int attempts, int controls) {}

    private RunTotals runStrict(List<Fixture> all, List<LlmClient> clients, String scenario) {
        int attempted=0,accepted=0,rejected=0,failed=0,attempts=0,skipped=0,controls=0;
        boolean stopped=false;
        for (var client:clients) for (var f:all) {
            if (f.eligible().isEmpty()) { evaluate(f,client,"CONTROL",true); controls++; }
        }
        assertEquals(2,controls);
        for (var client:clients) {
            int providerCases=0;
            for (var f:all) {
                if (f.eligible().isEmpty()) continue;
                if (stopped) { skipped++; System.out.printf("T54_SKIPPED provider=%s fixture=%s reason=GLOBAL_STOP%n",client.provider(),f.name()); continue; }
                assertTrue(attempted<10 && attempts<10,"Insufficient remaining HTTP allowance");
                var outcome=evaluate(f,client,scenario,true);
                attempted++; providerCases++; attempts+=outcome.attempts();
                if (outcome.accepted()) accepted++;
                else if (outcome.transportFailed()) failed++;
                else rejected++;
                if (outcome.transportFailed() || (client.provider().equals("GEMINI") && providerCases==1 && !outcome.accepted())) {
                    stopped=true;
                    System.out.printf("T54_STOP provider=%s fixture=%s reason=%s%n",client.provider(),f.name(),outcome.transportFailed()?"ADAPTER_FAILURE":"GEMINI_RECOVERY_NOT_VERIFIED");
                }
            }
        }
        assertEquals(attempted, accepted + rejected + failed);
        assertEquals(10,attempted+skipped); assertEquals(2,controls); assertTrue(attempts<=10);
        System.out.printf("T54_%s_SUMMARY eligible=10 attempted=%d accepted=%d rejected=%d failed=%d skipped=%d httpSendAttempts=%d zeroCallControls=%d%n",scenario.equals("REAL")?"LIVE":scenario,attempted,accepted,rejected,failed,skipped,attempts,controls);
        // A partial run or failed candidate remains a valid measurement, not full acceptance.
        return new RunTotals(attempted, accepted, rejected, failed, skipped, attempts, controls);
    }

    private RunTotals runIndependentArm(List<Fixture> all, LlmClient client,
            String scenario) {
        assertTrue(List.of("GROQ","GEMINI").contains(client.provider()));
        var eligible = all.stream().filter(f -> !f.eligible().isEmpty()).toList();
        var controls = all.stream().filter(f -> f.eligible().isEmpty()).toList();
        assertEquals(5, eligible.size());
        assertEquals(1, controls.size());
        evaluate(controls.get(0), client, "CONTROL", true);

        int attempted=0, accepted=0, rejected=0, failed=0, sends=0;
        boolean stopped=false;
        for (var f : eligible) {
            if (stopped) {
                System.out.printf("T54_ARM_SKIPPED provider=%s fixture=%s%n", client.provider(), f.name());
                continue;
            }
            assertTrue(sends < 5 && attempted < 5);
            var outcome = evaluate(f, client, scenario, true);
            attempted++;
            sends += outcome.attempts();
            if (outcome.accepted()) accepted++;
            else if (outcome.transportFailed()) failed++;
            else rejected++;

            stopped = outcome.transportFailed()
                    || (attempted == 1 && !outcome.accepted());
        }

        assertEquals(attempted, accepted + rejected + failed);
        assertEquals(attempted, sends);
        var totals = new RunTotals(attempted, accepted, rejected,
                failed, 5-attempted, sends, 1);
        System.out.printf("T54_%s_ONLY_SUMMARY scenario=%s %s%n", client.provider(),
                scenario, totals);
        return totals;
    }

    @ParameterizedTest
    @ValueSource(strings={"EXACT","NUMERIC_MISMATCH","HTTP_429",
            "HTTP_503","TIMEOUT","MALFORMED_ENVELOPE"})
    void fakeGroqOnlyPreflight(String scenario, CapturedOutput output)
            throws Exception {
        assertNull(System.getenv("GROQ_API_KEY"));
        assertNull(System.getenv("GEMINI_API_KEY"));
        assertNotEquals("true", System.getenv("FINORA_T54_GROQ_ONLY_APPROVED"));

        HttpClient fake = mock(HttpClient.class);
        var calls = new AtomicInteger();
        var client = preflightClient("GROQ", fake, scenario, calls);
        var totals = runIndependentArm(fixtures(), client, "FAKE_PREFLIGHT");

        boolean success = scenario.equals("EXACT");
        boolean rejected = scenario.equals("NUMERIC_MISMATCH");
        assertEquals(new RunTotals(success?5:1, success?5:0,
                rejected?1:0, success||rejected?0:1,
                success?0:4, success?5:1, 1), totals);

        assertEquals(totals.attempted(), calls.get());
        var requests = ArgumentCaptor.forClass(HttpRequest.class);
        verify(fake, times(totals.attempts())).send(requests.capture(), any());
        assertThat(requests.getAllValues()).allSatisfy(r -> {
            assertEquals("api.groq.com", r.uri().getHost());
            assertEquals(Duration.ofSeconds(60), r.timeout().orElseThrow());
        });
        assertThat(output).contains("T54_GROQ_ONLY_SUMMARY",
                "T54_CONTROL provider=GROQ")
                .doesNotContain("T54_SYNTHETIC_KEY", "PRIVATE_JOURNEY",
                        "Authorization:", "T54_PRIVATE_RESPONSE",
                        "T54_PRIVATE_TIMEOUT", "provider=GEMINI");
        if (!success) assertThat(output).contains("fallback=PASS");
    }

    @Test void liveGroqOnlyEvaluation() throws Exception {
        assertEquals("true", System.getenv("FINORA_T54_GROQ_ONLY_APPROVED"));
        assertNotEquals("true", System.getenv("FINORA_T54_APPROVED"));
        assertEquals("5", System.getenv("FINORA_T54_HTTP_LIMIT"));
        assertEquals("false", System.getenv("FINORA_LLM_ENABLED"));
        assertNull(System.getenv("GEMINI_API_KEY"));
        assertTrue(required("TEST_DB_URL").matches(
                "jdbc:mariadb://127\\.0\\.0\\.1:[0-9]+/finora_test"));
        assertTrue(Boolean.getBoolean("jdk.httpclient.disableRetryConnect"));
        assertEquals("false", System.getProperty("jdk.httpclient.enableAllMethodRetry"));
        assertEquals("openai/gpt-oss-120b", required("FINORA_LLM_GROQ_MODEL"));

        var http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(60))
                .proxy(ProxySelector.of(null)).followRedirects(HttpClient.Redirect.NEVER)
                .version(HttpClient.Version.HTTP_1_1).build();

        var client = new SingleSendEvaluationClient(new GroqClient(http,
                jsonMapper, required("GROQ_API_KEY"),
                required("FINORA_LLM_GROQ_MODEL")));

        var totals = runIndependentArm(fixtures(), client, "REAL");
        assertEquals(5, totals.accepted(),
                "Full Groq acceptance not established");
    }

    @ParameterizedTest
    @ValueSource(strings={"EXACT","NUMERIC_MISMATCH","HTTP_429",
            "HTTP_503","TIMEOUT","MALFORMED_ENVELOPE"})
    void fakeGeminiIndependentPreflight(String scenario, CapturedOutput output)
            throws Exception {
        assertNull(System.getenv("GROQ_API_KEY"));
        assertNull(System.getenv("GEMINI_API_KEY"));

        HttpClient fake = mock(HttpClient.class);
        var calls = new AtomicInteger();
        var client = preflightClient("GEMINI", fake, scenario, calls);
        var totals = runIndependentArm(fixtures(), client, "FAKE_PREFLIGHT");

        boolean success = scenario.equals("EXACT");
        boolean rejected = scenario.equals("NUMERIC_MISMATCH");
        assertEquals(new RunTotals(success?5:1, success?5:0,
                rejected?1:0, success||rejected?0:1,
                success?0:4, success?5:1, 1), totals);

        assertEquals(totals.attempted(), calls.get());
        var requests = ArgumentCaptor.forClass(HttpRequest.class);
        verify(fake, times(totals.attempts())).send(requests.capture(), any());

        assertThat(requests.getAllValues()).allSatisfy(r -> {
            assertEquals("generativelanguage.googleapis.com", r.uri().getHost());
            assertEquals(Duration.ofSeconds(60), r.timeout().orElseThrow());
        });

        assertThat(output).contains("T54_GEMINI_ONLY_SUMMARY",
                "T54_CONTROL provider=GEMINI")
                .doesNotContain("T54_SYNTHETIC_KEY", "PRIVATE_JOURNEY",
                        "Authorization:", "T54_PRIVATE_RESPONSE",
                        "T54_PRIVATE_TIMEOUT");
        if (!success) assertThat(output).contains("fallback=PASS");
    }

    @Test void liveGroqGeminiEvaluation() throws Exception {
        assertEquals("true", System.getenv("FINORA_T54_BOTH_APPROVED"));
        assertNotEquals("true", System.getenv("FINORA_T54_APPROVED"));
        assertEquals("10", System.getenv("FINORA_T54_HTTP_LIMIT"));
        assertEquals("false", System.getenv("FINORA_LLM_ENABLED"));
        assertTrue(required("TEST_DB_URL").matches(
                "jdbc:mariadb://127\\.0\\.0\\.1:[0-9]+/finora_test"));
        assertTrue(Boolean.getBoolean("jdk.httpclient.disableRetryConnect"));
        assertEquals("false", System.getProperty("jdk.httpclient.enableAllMethodRetry"));
        assertEquals("openai/gpt-oss-120b", required("FINORA_LLM_GROQ_MODEL"));
        assertEquals("gemini-3.8-flash", required("FINORA_LLM_GEMINI_MODEL"));

        var http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(60))
                .proxy(ProxySelector.of(null)).followRedirects(HttpClient.Redirect.NEVER)
                .version(HttpClient.Version.HTTP_1_1).build();

        var groq = new SingleSendEvaluationClient(new GroqClient(http,
                jsonMapper, required("GROQ_API_KEY"),
                required("FINORA_LLM_GROQ_MODEL")));

        var gemini = new SingleSendEvaluationClient(new GeminiClient(http,
                jsonMapper, required("GEMINI_API_KEY"),
                required("FINORA_LLM_GEMINI_MODEL")));

        var all = fixtures();
        var g = runIndependentArm(all, groq, "REAL");
        var m = runIndependentArm(all, gemini, "REAL");

        assertTrue(g.attempts()+m.attempts() <= 10);
        System.out.printf("T54_BOTH_SUMMARY groq=%s gemini=%s%n",g,m);

        assertEquals(10, g.accepted()+m.accepted(),
                "Full two-provider acceptance not established");
    }


    private static List<String> remainingNames(String provider) {
        return switch (provider) {
            case "GROQ" -> List.of("unemployed", "break-even", "cent-rounding");
            case "GEMINI" -> List.of("worker", "small-saver", "unemployed",
                    "break-even", "cent-rounding");
            default -> throw new IllegalArgumentException("Unexpected provider");
        };
    }

    private RunTotals runRemainingArm(List<Fixture> all, LlmClient client,
            String scenario, Runnable pace) {
        var names = remainingNames(client.provider());
        var eligible = all.stream()
                .filter(f -> !f.eligible().isEmpty() && names.contains(f.name()))
                .toList();
        var controls = all.stream().filter(f -> f.eligible().isEmpty()).toList();

        assertEquals(names, eligible.stream().map(Fixture::name).toList());
        assertEquals(1, controls.size());
        evaluate(controls.get(0), client, "CONTROL", true);

        int attempted=0, accepted=0, rejected=0, failed=0, sends=0;
        boolean stopped=false;

        for (var f : eligible) {
            if (stopped) {
                System.out.printf("T54_REMAINING_SKIPPED provider=%s fixture=%s%n",
                        client.provider(), f.name());
                continue;
            }

            assertTrue(sends < names.size());
            if (attempted > 0) pace.run();

            var outcome = evaluate(f, client, scenario, true);
            attempted++;
            sends += outcome.attempts();

            if (outcome.accepted()) accepted++;
            else if (outcome.transportFailed()) failed++;
            else rejected++;

            stopped = outcome.transportFailed()
                    || (attempted == 1 && !outcome.accepted());
        }

        assertEquals(attempted, sends);
        assertEquals(attempted, accepted + rejected + failed);

        var totals = new RunTotals(attempted, accepted, rejected,
                failed, names.size()-attempted, sends, 1);
        System.out.printf("T54_REMAINING_SUMMARY provider=%s scenario=%s %s%n",
                client.provider(), scenario, totals);
        return totals;
    }

    @ParameterizedTest
    @ValueSource(strings={"EXACT","NUMERIC_MISMATCH","HTTP_429","TIMEOUT"})
    void fakeRemainingPreflight(String scenario) throws Exception {
        assertNull(System.getenv("GROQ_API_KEY"));
        assertNull(System.getenv("GEMINI_API_KEY"));

        var all = fixtures();

        for (String provider : List.of("GROQ","GEMINI")) {
            var fake = mock(HttpClient.class);
            var calls = new AtomicInteger();
            var pauses = new AtomicInteger();
            var client = preflightClient(provider, fake, scenario, calls);
            var totals = runRemainingArm(all, client, "FAKE_PREFLIGHT",
                    pauses::incrementAndGet);

            int n = remainingNames(provider).size();
            boolean exact = scenario.equals("EXACT");
            boolean rejected = scenario.equals("NUMERIC_MISMATCH");

            assertEquals(new RunTotals(exact?n:1, exact?n:0,
                    rejected?1:0, exact||rejected?0:1,
                    exact?0:n-1, exact?n:1, 1), totals);
            assertEquals(totals.attempts(), calls.get());
            assertEquals(Math.max(0,totals.attempted()-1), pauses.get());

            var requests = ArgumentCaptor.forClass(HttpRequest.class);
            verify(fake, times(totals.attempts())).send(requests.capture(), any());

            assertThat(requests.getAllValues()).allSatisfy(r -> {
                assertEquals(provider.equals("GROQ") ? "api.groq.com"
                        : "generativelanguage.googleapis.com", r.uri().getHost());
                assertEquals(Duration.ofSeconds(60), r.timeout().orElseThrow());
            });
        }
    }

    private static void pauseSeconds(long seconds) {
        try {
            Thread.sleep(seconds * 1000L);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Evaluation pacing interrupted");
        }
    }

    @Test void liveRemainingEvaluation() throws Exception {
        assertEquals("true", System.getenv("FINORA_T54_REMAINING_APPROVED"));
        assertNotEquals("true", System.getenv("FINORA_T54_APPROVED"));
        assertNotEquals("true", System.getenv("FINORA_T54_BOTH_APPROVED"));
        assertNotEquals("true", System.getenv("FINORA_T54_GROQ_ONLY_APPROVED"));
        assertEquals("8", System.getenv("FINORA_T54_HTTP_LIMIT"));
        assertEquals("false", System.getenv("FINORA_LLM_ENABLED"));
        assertEquals("jdbc:mariadb://127.0.0.1:3307/finora_test",
                required("TEST_DB_URL"));
        assertTrue(Boolean.getBoolean("jdk.httpclient.disableRetryConnect"));
        assertEquals("false", System.getProperty("jdk.httpclient.enableAllMethodRetry"));
        assertEquals("openai/gpt-oss-120b", required("FINORA_LLM_GROQ_MODEL"));
        assertEquals("gemini-3.8-flash", required("FINORA_LLM_GEMINI_MODEL"));

        var http = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(60))
                .proxy(ProxySelector.of(null))
                .followRedirects(HttpClient.Redirect.NEVER)
                .version(HttpClient.Version.HTTP_1_1).build();

        var all = fixtures();
        var groq = new SingleSendEvaluationClient(new GroqClient(http,
                jsonMapper, required("GROQ_API_KEY"),
                required("FINORA_LLM_GROQ_MODEL")));

        var gemini = new SingleSendEvaluationClient(new GeminiClient(http,
                jsonMapper, required("GEMINI_API_KEY"),
                required("FINORA_LLM_GEMINI_MODEL")));

        var g = runRemainingArm(all, groq, "REAL", () -> pauseSeconds(65));
        var m = runRemainingArm(all, gemini, "REAL", () -> pauseSeconds(15));

        assertTrue(g.attempts()+m.attempts() <= 8);
        System.out.printf("T54_REMAINING_BOTH groq=%s gemini=%s%n",g,m);
        assertEquals(8,g.accepted()+m.accepted(),
                "Full remaining candidate acceptance not established");
    }

    private static String required(String name) {
        String value=System.getenv(name);
        if (value==null || value.isBlank()) throw new IllegalStateException("Missing "+name);
        return value;
    }
    @Test void liveEvaluation() throws Exception {
        assertEquals("true",System.getenv("FINORA_T54_APPROVED"),"Separate recorded T54 approval required");
        assertEquals("10",System.getenv("FINORA_T54_HTTP_LIMIT"));
        assertEquals("false", System.getenv("FINORA_LLM_ENABLED"));
        assertTrue(required("TEST_DB_URL").matches("jdbc:mariadb://127\\.0\\.0\\.1:[0-9]+/finora_test"));
        assertTrue(Boolean.getBoolean("jdk.httpclient.disableRetryConnect"));
        assertEquals("false", System.getProperty("jdk.httpclient.enableAllMethodRetry"));
        assertEquals("openai/gpt-oss-120b",required("FINORA_LLM_GROQ_MODEL"));
        assertEquals("gemini-3.8-flash",required("FINORA_LLM_GEMINI_MODEL"));
        var http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(60))
                .proxy(ProxySelector.of(null)).followRedirects(HttpClient.Redirect.NEVER)
                .version(HttpClient.Version.HTTP_1_1).build();
        var clients = List.<LlmClient>of(
                new SingleSendEvaluationClient(new GeminiClient(http, jsonMapper,
                        required("GEMINI_API_KEY"), required("FINORA_LLM_GEMINI_MODEL"))),
                new SingleSendEvaluationClient(new GroqClient(http, jsonMapper,
                        required("GROQ_API_KEY"), required("FINORA_LLM_GROQ_MODEL"))));
        var all = fixtures(); // All six hand oracles must pass before any live call.
        var totals = runStrict(all, clients, "REAL");
        assertEquals(10, totals.accepted(), "Full live candidate acceptance not established");
    }
}
