package lk.finora.api.advice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import lk.finora.api.advice.AdviceDeliveryRepository.Kind;
import lk.finora.api.advice.ai.AdviceItem;
import lk.finora.api.advice.ai.FactSheet;
import lk.finora.api.advice.ai.LlmClient;
import lk.finora.api.advice.rules.RuleAdviceService;
import lk.finora.api.advice.verify.AdviceVerifier;
import lk.finora.api.advice.verify.VerificationSink;
import lk.finora.api.support.IntegrationTest;
import lk.finora.api.user.Role;

/** T80.1 delivery timing (MONTHLY / CHECKIN / NONE), the frozen-advice fix and the T80.6 provider path. */
class CoachDeliveryTest extends IntegrationTest {
    @Autowired private JdbcTemplate jdbc;
    @Autowired private AdviceDeliveryRepository repository;
    @Autowired private RuleAdviceService rules;
    @Autowired private VerificationSink sink;

    @AfterEach void clear() { SecurityContextHolder.clearContext(); }

    private static Clock at(String date) {
        return Clock.fixed(LocalDate.parse(date).atTime(10, 0).atZone(ZoneId.of("Asia/Colombo")).toInstant(),
                ZoneId.of("Asia/Colombo"));
    }

    private static void authenticate(long owner) {
        SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                owner, null, List.of(new SimpleGrantedAuthority("ROLE_USER"))));
    }

    /** Twelve records on eleven days (ten by the 20th) in each of Aug–Nov 2026: Shopping is the largest want, a goal is behind. */
    private long[] seed() {
        long u = createUser(Role.USER).getId();
        jdbc.update("INSERT INTO accounts(user_id,name,type) VALUES (?,'Coach wallet','CASH')", u);
        long a = jdbc.queryForObject("SELECT id FROM accounts WHERE user_id=?", Long.class, u);
        for (String month : List.of("2026-08", "2026-09", "2026-10", "2026-11")) {
            boolean nov = month.equals("2026-11");
            Object[][] rows = {
                    {"Salary", "INCOME", "100000", "01"}, {"Rent", "EXPENSE", "25000", "02"},
                    {"Food", "EXPENSE", "5000", "03"}, {"Food", "EXPENSE", "5000", "10"},
                    {"Shopping", "EXPENSE", nov ? "15000" : "8000", "04"}, {"Shopping", "EXPENSE", nov ? "15000" : "8000", "18"},
                    {"Transport", "EXPENSE", "2000", "05"}, {"Transport", "EXPENSE", "2000", "20"},
                    {"Entertainment", "EXPENSE", "1000", "06"}, {"Food", "EXPENSE", "5000", "12"},
                    {"Utilities", "EXPENSE", "4000", "25"}, {"Food", "EXPENSE", "5000", "27"}};
            for (Object[] r : rows) {
                long category = jdbc.queryForObject("SELECT id FROM categories WHERE user_id IS NULL AND name=? AND kind=?",
                        Long.class, r[0], r[1]);
                jdbc.update("INSERT INTO transactions(user_id,account_id,category_id,type,amount,txn_date) VALUES (?,?,?,?,?,?)",
                        u, a, category, r[1], new BigDecimal((String) r[2]), month + "-" + r[3]);
            }
        }
        jdbc.update("INSERT INTO goals(user_id,name,target_amount,target_date,status) VALUES (?,'Private trip',100000,'2027-03-31','ACTIVE')", u);
        long goal = jdbc.queryForObject("SELECT id FROM goals WHERE user_id=?", Long.class, u);
        jdbc.update("INSERT INTO goal_contributions(goal_id,amount,contrib_date) VALUES (?,10000,'2026-06-10')", goal);
        return new long[] {u, goal};
    }

    private static final class FakeProvider implements LlmClient {
        final AtomicInteger calls = new AtomicInteger();
        Function<List<AdviceItem>, String> reply = items -> null;
        String lastFocus;
        @Override public String provider() { return "GROQ"; }
        @Override public Result generate(FactSheet facts, List<AdviceItem> eligible) { throw new AssertionError("D58 path"); }
        @Override public Result coach(FactSheet facts, String focus, List<AdviceItem> eligible) {
            calls.incrementAndGet();
            lastFocus = focus;
            String body = reply.apply(eligible);
            return body == null ? Result.failed(Failure.HTTP_ERROR) : Result.received(body);
        }
    }

    private AdviceDeliveryService service(FakeProvider provider, String today) {
        var pipeline = new AdvicePipelineService(rules, List.of(provider), new AdviceVerifier(), sink);
        return new AdviceDeliveryService(repository, pipeline, at(today));
    }

    private String echo(List<AdviceItem> items, Function<Map<String, Object>, Map<String, Object>> change) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (AdviceItem item : items) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("actionId", item.actionId());
            m.put("text", item.text());
            m.put("numbers", item.numbers().stream().map(n -> Map.of("factKey", n.factKey().name(), "value", n.value(),
                    "unit", n.unit(), "period", n.period())).toList());
            out.add(change.apply(m));
        }
        return jsonMapper.writeValueAsString(Map.of("advice", out));
    }

    @Test
    void beforeTheFifteenthTheCurrentMonthIsNoneWithoutAProviderCallOrStoredRow() {
        long[] s = seed();
        var provider = new FakeProvider();
        authenticate(s[0]);
        var none = service(provider, "2026-11-14").get("2026-11", "V1", s[1]);
        assertThat(none.kind()).isEqualTo(Kind.NONE);
        assertThat(none.checkInFrom()).isEqualTo(LocalDate.of(2026, 11, 15));
        assertThat(none.items()).isEmpty();
        assertThat(none.id()).isNull();
        assertThat(service(provider, "2026-11-14").get("2026-12", "V1", null).kind()).as("future month").isEqualTo(Kind.NONE);
        assertThat(provider.calls.get()).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM advice WHERE user_id=?", Integer.class, s[0])).isZero();
    }

    @Test
    void checkInIsGeneratedOnceThenTheCompletedMonthGetsFreshFullMonthAdvice() {
        long[] s = seed();
        var provider = new FakeProvider();
        provider.reply = items -> echo(items, m -> m);
        authenticate(s[0]);
        var checkIn = service(provider, "2026-11-20").get("2026-11", "V1", s[1]);
        assertThat(checkIn.kind()).isEqualTo(Kind.CHECKIN);
        assertThat(checkIn.dataThrough()).isEqualTo(LocalDate.of(2026, 11, 20));
        assertThat(checkIn.source()).isEqualTo("AI");
        assertThat(checkIn.items().get(0).actionId()).isEqualTo(checkIn.focus().actionId());
        // Same check-in later in the month: stored, not regenerated.
        var again = service(provider, "2026-11-28").get("2026-11", "V1", s[1]);
        assertEquals(checkIn.id(), again.id());
        assertThat(again.dataThrough()).isEqualTo(LocalDate.of(2026, 11, 20));
        assertThat(provider.calls.get()).isEqualTo(1);

        // Frozen-advice fix: once November has ended it gets MONTHLY advice for the full month, a new row.
        var monthly = service(provider, "2026-12-02").get("2026-11", "V1", s[1]);
        assertThat(monthly.kind()).isEqualTo(Kind.MONTHLY);
        assertThat(monthly.dataThrough()).isEqualTo(LocalDate.of(2026, 11, 30));
        assertThat(monthly.id()).isNotEqualTo(checkIn.id());
        assertThat(provider.calls.get()).isEqualTo(2);
        assertThat(service(provider, "2027-01-05").get("2026-11", "V1", s[1]).id()).isEqualTo(monthly.id());
    }

    @Test
    void focusButtonIsStoredAndReturnedWithItsFactAmount() {
        long[] s = seed();
        var provider = new FakeProvider(); // provider fails: rule templates, same focus
        authenticate(s[0]);
        var noGoal = service(provider, "2026-12-02").get("2026-11", "V1", null);
        assertThat(noGoal.source()).isEqualTo("RULE");
        // November: Shopping 30000 against a lowest month of 16000: cut min(4500, 14000) = 4500, budget 25500.
        assertThat(noGoal.focus().actionId()).isEqualTo("CUT_WANTS");
        var button = noGoal.focus().button();
        assertThat(button.type()).isEqualTo("SET_BUDGET");
        assertThat(button.categoryId()).isEqualTo(jdbc.queryForObject(
                "SELECT id FROM categories WHERE user_id IS NULL AND name='Shopping'", Long.class));
        assertThat(button.amount()).isEqualByComparingTo("25500");
        var stored = repository.find(s[0], "2026-11", null, Kind.MONTHLY).orElseThrow();
        assertThat(stored.focus()).isEqualTo(noGoal.focus());
        assertThat(stored.items().get(0).text()).contains("Shopping", "LKR 30,000", "LKR 4,500", "LKR 25,500");

        var withGoal = service(provider, "2026-12-02").get("2026-11", "V1", s[1]);
        assertThat(withGoal.id()).isNotEqualTo(noGoal.id());
        assertThat(withGoal.focus().actionId()).isEqualTo("GOAL_PLAN"); // no contributions in 3 months: behind
        assertThat(withGoal.focus().button().type()).isEqualTo("GOAL_TRANSFER");
        assertThat(withGoal.focus().button().goalId()).isEqualTo(s[1]);
    }

    @Test
    void aFailedTipFallsBackAloneAndIsRecordedPerSection() {
        long[] s = seed();
        var provider = new FakeProvider();
        provider.reply = items -> echo(items, m -> "CUT_WANTS".equals(m.get("actionId"))
                ? new LinkedHashMap<>(Map.of("actionId", "CUT_WANTS", "text", "Shopping came to LKR 99,999.",
                        "numbers", List.of())) : m);
        authenticate(s[0]);
        var delivered = service(provider, "2026-12-02").get("2026-11", "V1", s[1]);
        assertThat(provider.lastFocus).isEqualTo("GOAL_PLAN");
        assertThat(delivered.source()).isEqualTo("AI");
        assertThat(delivered.verified()).isTrue();
        assertThat(delivered.items()).extracting(AdviceItem::actionId).contains("CUT_WANTS");
        assertThat(delivered.items().toString()).doesNotContain("99,999");
        assertThat(jdbc.queryForList("SELECT section, reason, verified FROM advice_verification_events WHERE user_id=? ORDER BY id",
                s[0])).extracting(r -> r.get("section") + "|" + r.get("reason") + "|" + r.get("verified"))
                .containsExactly("CUT_WANTS|TEXT_NUMBER_MISMATCH|false", "null|ACCEPTED|true");
    }

    @Test
    void lowDataMakesNoProviderCall() {
        long u = createUser(Role.USER).getId();
        var provider = new FakeProvider();
        authenticate(u);
        var delivered = service(provider, "2026-12-02").get("2026-11", "V1", null);
        assertThat(delivered.focus().actionId()).isEqualTo("BUILD_RECORDING_HABIT");
        assertThat(delivered.items()).hasSize(1);
        assertThat(provider.calls.get()).isZero();
    }

    @Test
    void v29RetiresMonthlyRowsStoredBeforeTheirMonthEnded() throws Exception {
        long u = createUser(Role.USER).getId();
        String insert = "INSERT INTO advice (user_id, month, source, mode, body, verified, monthly_delivery, created_at) "
                + "VALUES (?, ?, 'RULE', 'V1', '[]', FALSE, TRUE, ?)";
        jdbc.update(insert, u, "2026-09", "2026-09-02 03:00:00");   // day-2 advice: frozen
        jdbc.update(insert, u, "2026-08", "2026-08-31 18:31:00");   // after Colombo midnight on 1 September
        String sql = Files.readString(Path.of("src/main/resources/db/migration/V29__advice_coach_v2.sql"));
        for (String statement : sql.split(";")) {
            String body = statement.replaceAll("(?m)^--.*$", "").strip();
            if (body.startsWith("UPDATE advice")) jdbc.update(body.replace("WHERE monthly_delivery = TRUE",
                    "WHERE user_id = " + u + " AND monthly_delivery = TRUE"));
        }
        assertThat(jdbc.queryForList("SELECT month, monthly_delivery, data_through FROM advice WHERE user_id=? ORDER BY month", u))
                .extracting(r -> r.get("month") + "|" + r.get("monthly_delivery") + "|" + r.get("data_through"))
                .containsExactly("2026-08|true|2026-08-31", "2026-09|null|null");
    }

    // ---- T80.9 / D87 refresh, earlier versions and the Home notice ----

    private static String code(Runnable call) {
        try {
            call.run();
        } catch (lk.finora.api.common.error.ApiException e) {
            return e.getStatus().value() + " " + e.getCode();
        }
        throw new AssertionError("expected an ApiException");
    }

    @Test
    void refreshReplacesTheAdviceAndKeepsTheOldOneWithItsRating() {
        long[] s = seed();
        var provider = new FakeProvider();
        provider.reply = items -> echo(items, m -> m);
        authenticate(s[0]);
        var service = service(provider, "2026-12-02");
        var first = service.get("2026-11", "V1", s[1]);
        assertThat(first.refreshesLeft()).isEqualTo(3);
        assertThat(first.earlierCount()).isZero();
        repository.rate(s[0], first.id(), 4);

        var refreshed = service.refresh("2026-11", "V1", s[1]);
        assertThat(refreshed.id()).isNotEqualTo(first.id());
        assertThat(refreshed.kind()).isEqualTo(Kind.MONTHLY);
        assertThat(refreshed.rating()).isNull();
        assertThat(refreshed.refreshesLeft()).isEqualTo(2);
        assertThat(refreshed.earlierCount()).isEqualTo(1);
        assertThat(provider.calls.get()).isEqualTo(2);
        // GET now returns the new version with the same counter.
        var again = service.get("2026-11", "V1", s[1]);
        assertThat(again.id()).isEqualTo(refreshed.id());
        assertThat(again.refreshesLeft()).isEqualTo(2);

        var earlier = service.earlier("2026-11", "V1", s[1]);
        assertThat(earlier).hasSize(1);
        assertThat(earlier.get(0).id()).isEqualTo(first.id());
        assertThat(earlier.get(0).rating()).isEqualTo(4);
        assertThat(earlier.get(0).items()).isEqualTo(first.items());
        // Only the current version can be rated.
        assertThat(code(() -> repository.rate(s[0], first.id(), 5))).isEqualTo("404 NOT_FOUND");
    }

    @Test
    void aGoalSavingAddedLaterKeepsTheOtherSectionsOnRefresh() {
        // T81: the server keeps every section when a past goal saving is added and the month is refreshed.
        long[] s = seed();
        var provider = new FakeProvider(); // rule templates
        authenticate(s[0]);
        var service = service(provider, "2026-12-02");
        var before = service.get("2026-11", "V1", s[1]);
        assertThat(before.items()).extracting(AdviceItem::actionId)
                .containsExactly("GOAL_PLAN", "CUT_WANTS", "SALARY_PLAN", "SPENDING_PATTERN");
        jdbc.update("INSERT INTO goal_contributions(goal_id,amount,contrib_date) VALUES (?,30000,'2026-11-20')", s[1]);
        var after = service.refresh("2026-11", "V1", s[1]);
        assertThat(after.items()).extracting(AdviceItem::actionId)
                .containsExactly("GOAL_PLAN", "WIN", "CUT_WANTS", "SALARY_PLAN", "SPENDING_PATTERN");
        assertThat(after.focus().actionId()).isEqualTo("GOAL_PLAN");
    }

    @Test
    void refreshSeesDataAddedAfterTheFirstAdvice() {
        long[] s = seed();
        var provider = new FakeProvider(); // rule templates
        authenticate(s[0]);
        var service = service(provider, "2026-12-02");
        var before = service.get("2026-11", "V1", s[1]);
        assertThat(before.items()).extracting(AdviceItem::actionId).doesNotContain("WIN");
        // The user's case: a saving dated in November, added after November's advice was made.
        jdbc.update("INSERT INTO goal_contributions(goal_id,amount,contrib_date) VALUES (?,30000,'2026-11-20')", s[1]);
        assertThat(service.get("2026-11", "V1", s[1]).id()).as("stored, not rebuilt").isEqualTo(before.id());
        var after = service.refresh("2026-11", "V1", s[1]);
        assertThat(after.items()).extracting(AdviceItem::actionId).contains("WIN");
        assertThat(after.items().toString()).contains("40%");
    }

    @Test
    void threeRefreshesPerMonthAreSharedAcrossFocusGoals() {
        long[] s = seed();
        var provider = new FakeProvider();
        authenticate(s[0]);
        var service = service(provider, "2026-12-02");
        service.get("2026-11", "V1", s[1]);
        assertThat(service.refresh("2026-11", "V1", null).refreshesLeft()).as("first no-goal advice is free").isEqualTo(3);
        assertThat(service.refresh("2026-11", "V1", s[1]).refreshesLeft()).isEqualTo(2);
        assertThat(service.refresh("2026-11", "V1", null).refreshesLeft()).isEqualTo(1);
        var last = service.refresh("2026-11", "V1", s[1]);
        assertThat(last.refreshesLeft()).isZero();
        assertThat(last.earlierCount()).as("earlier versions are per goal").isEqualTo(2);
        assertThat(code(() -> service.refresh("2026-11", "V1", null))).isEqualTo("409 ADVICE_REFRESH_LIMIT");
        assertThat(code(() -> service.refresh("2026-11", "V1", s[1]))).isEqualTo("409 ADVICE_REFRESH_LIMIT");
        // Another month has its own three.
        service.get("2026-10", "V1", s[1]);
        assertThat(service.refresh("2026-10", "V1", s[1]).refreshesLeft()).isEqualTo(2);
    }

    @Test
    void theCurrentAndFutureMonthsCannotBeRefreshed() {
        long[] s = seed();
        var provider = new FakeProvider();
        authenticate(s[0]);
        var service = service(provider, "2026-11-20");
        var checkIn = service.get("2026-11", "V1", s[1]);
        assertThat(checkIn.refreshesLeft()).as("no counter on a check-in").isNull();
        assertThat(code(() -> service.refresh("2026-11", "V1", s[1]))).isEqualTo("400 VALIDATION_ERROR");
        assertThat(code(() -> service.refresh("2026-12", "V1", s[1]))).isEqualTo("400 VALIDATION_ERROR");
        assertThat(provider.calls.get()).as("only the check-in itself").isEqualTo(1);
    }

    @Test
    void aBusyRefreshIsNotCounted() {
        long[] s = seed();
        var provider = new FakeProvider();
        authenticate(s[0]);
        var service = service(provider, "2026-12-02");
        service.get("2026-11", "V1", s[1]);
        jdbc.update("""
                INSERT INTO advice_generation_leases (user_id, month, focus_key, kind, lease_token, expires_at)
                VALUES (?, '2026-11', ?, 'MONTHLY', 'other-request', UTC_TIMESTAMP(6) + INTERVAL 60 SECOND)
                """, s[0], s[1]);
        assertThat(code(() -> service.refresh("2026-11", "V1", s[1]))).isEqualTo("503 ADVICE_PENDING");
        assertThat(repository.refreshesUsed(s[0], "2026-11")).isZero();
    }

    @Test
    void theHomeNoticeShowsOncePerMonthAndOnlyWithLastMonthsRecords() {
        long[] s = seed();
        authenticate(s[0]);
        var service = service(new FakeProvider(), "2026-12-02");
        assertThat(service.notice()).isEqualTo(new AdviceDeliveryService.Notice("2026-11", true));
        assertThat(code(() -> service.noticeShown("2026-10"))).isEqualTo("400 VALIDATION_ERROR");
        service.noticeShown("2026-11");
        assertThat(service.notice().show()).isFalse();
        // January: December had no records in this seed, so nothing to announce.
        assertThat(service(new FakeProvider(), "2027-01-01").notice()).isEqualTo(new AdviceDeliveryService.Notice("2026-12", false));

        long newcomer = createUser(Role.USER).getId();
        authenticate(newcomer);
        assertThat(service.notice().show()).isFalse();
    }
}
