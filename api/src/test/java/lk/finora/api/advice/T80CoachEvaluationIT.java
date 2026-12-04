package lk.finora.api.advice;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.net.http.HttpClient;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;

import lk.finora.api.advice.ai.AdviceItem;
import lk.finora.api.advice.ai.CoachingInputs;
import lk.finora.api.advice.ai.CoachingInputs.Bucket;
import lk.finora.api.advice.ai.CoachingInputs.History;
import lk.finora.api.advice.ai.FactKey;
import lk.finora.api.advice.ai.FactSheet;
import lk.finora.api.advice.ai.FactSheetFactory;
import lk.finora.api.advice.ai.GeminiClient;
import lk.finora.api.advice.ai.GroqClient;
import lk.finora.api.advice.ai.LlmClient;
import lk.finora.api.advice.ai.SingleSendEvaluationClient;
import lk.finora.api.advice.rules.CoachPlanner;
import lk.finora.api.advice.rules.RuleAdviceEngine;
import lk.finora.api.advice.verify.AdviceVerifier;
import lk.finora.api.analytics.Metric;
import lk.finora.api.analytics.MonthMetrics;
import lk.finora.api.score.ScoreCalculator;

/**
 * T80.8 old (D58) versus new (coach V2) evaluation on eight synthetic profiles. Every profile is invented aggregate
 * data: no user, name, merchant or account exists. The dry test needs no network. The live test makes one send per
 * profile and prompt, only with FINORA_T80_APPROVED=true (Sevindu, D86) and a provider key in the environment.
 * Scores use the fixed rubric in {@link #score}; the report is written to target/t80-evaluation.md.
 */
class T80CoachEvaluationIT {
    private static final String MONTH = "2026-11";
    private static final LocalDate END = LocalDate.of(2026, 11, 30);

    private static BigDecimal d(String s) { return new BigDecimal(s).setScale(2); }

    record Profile(String name, String income, String needs, String wants, String savings, String reserve,
                   List<Bucket> wantBuckets, List<Bucket> needBuckets, CoachingInputs.Goal goal, History history,
                   LocalDate through, boolean checkIn) {}

    private static Bucket want(String label, String spend, String usual, String lowest) {
        return new Bucket(label, d(spend), usual == null ? d("0") : d(usual), 7L, lowest == null ? null : d(lowest),
                usual == null ? null : d(usual));
    }

    private static Bucket need(String label, String spend, String usual) {
        return new Bucket(label, d(spend), usual == null ? d("0") : d(usual), 3L, usual == null ? null : d(usual),
                usual == null ? null : d(usual));
    }

    private static History history(int txns, int days, String needs, String after, String wantsToDay, int streak, int months) {
        List<BigDecimal> n = new ArrayList<>(), a = new ArrayList<>(), w = new ArrayList<>();
        for (int i = 0; i < months; i++) { n.add(d(needs)); a.add(d(after)); w.add(d(wantsToDay)); }
        return new History(txns, days, n, a, w, streak);
    }

    static List<Profile> profiles() {
        return List.of(
                new Profile("new user", "0", "3500", "1200", "0", null,
                        List.of(want("Food delivery", "1200", null, null)), List.of(need("Transport", "3500", null)),
                        null, history(4, 3, "0", "0", "0", 0, 0), END, false),
                new Profile("no income", "0", "30000", "8000", "0", null,
                        List.of(want("Shopping", "6000", "5000", "4000"), want("Entertainment", "2000", "2000", "1500")),
                        List.of(need("Rent", "20000", "20000"), need("Food", "10000", "10000")),
                        null, history(18, 9, "30000", "10000", "8000", 0, 2), END, false),
                new Profile("income at month end (check-in on the 20th)", "0", "26000", "9000", "0", null,
                        List.of(want("Shopping", "7000", "5000", "4000"), want("Food delivery", "2000", "2500", "2000")),
                        List.of(need("Rent", "20000", "20000"), need("Food", "6000", "8000")),
                        null, history(14, 8, "34000", "8000", "7000", 0, 3), LocalDate.of(2026, 11, 20), true),
                new Profile("high needs, irregular income", "45000", "48000", "6000", "0", null,
                        List.of(want("Entertainment", "6000", "4000", "3000")),
                        List.of(need("Rent", "25000", "25000"), need("Health", "15000", "5000")),
                        null, history(22, 14, "40000", "0", "5000", 0, 3), END, false),
                new Profile("goal progress", "120000", "50000", "26000", "10000", "60000",
                        List.of(want("Shopping", "16000", "18000", "14000"), want("Entertainment", "10000", "11000", "9000")),
                        List.of(need("Rent", "30000", "30000"), need("Food", "20000", "20000")),
                        new CoachingInputs.Goal(d("200000"), d("120000"), d("60000"), LocalDate.of(2027, 6, 30)),
                        history(40, 22, "50000", "0", "30000", 4, 3), END, false),
                new Profile("unrealistic goal date", "90000", "45000", "25000", "0", "5000",
                        List.of(want("Shopping", "15000", "12000", "9000"), want("Food delivery", "10000", "8000", "6000")),
                        List.of(need("Rent", "25000", "25000"), need("Food", "20000", "20000")),
                        new CoachingInputs.Goal(d("500000"), d("20000"), d("6000"), LocalDate.of(2027, 1, 31)),
                        history(35, 20, "45000", "0", "21000", 0, 3), END, false),
                new Profile("festival-month spike", "100000", "40000", "60000", "0", "20000",
                        List.of(want("Shopping", "45000", "12000", "10000"), want("Entertainment", "15000", "5000", "3000")),
                        List.of(need("Rent", "25000", "25000"), need("Food", "15000", "15000")),
                        null, history(45, 24, "40000", "0", "17000", 0, 3), END, false),
                new Profile("zero headroom", "70000", "45000", "25000", "0", "2000",
                        List.of(want("Food delivery", "14000", "12000", "10000"), want("Shopping", "11000", "9000", "8000")),
                        List.of(need("Rent", "25000", "25000"), need("Transport", "20000", "18000")),
                        null, history(38, 21, "44000", "0", "21000", 0, 3), END, false));
    }

    private static MonthMetrics metrics(Profile p) {
        BigDecimal in = d(p.income()), expense = d(p.needs()).add(d(p.wants())).add(d(p.savings()));
        LocalDate from = END.withDayOfMonth(1);
        Function<BigDecimal, Metric> m = v -> new Metric(v, from, END, 1);
        return new MonthMetrics(MONTH, m.apply(in), m.apply(expense), m.apply(d(p.needs())), m.apply(d(p.wants())),
                m.apply(d("0")), m.apply(d("0")), m.apply(in.subtract(expense)), m.apply(d(p.savings())),
                m.apply(d("0")), m.apply(d("0")), m.apply(d("0")), null, null, null);
    }

    private static lk.finora.api.score.dto.ScoreResponse score(Profile p) {
        BigDecimal in = d(p.income()), expense = d(p.needs()).add(d(p.wants())).add(d(p.savings()));
        return ScoreCalculator.calculate(MONTH, new ScoreCalculator.Inputs(in, expense, d(p.savings()), d(p.needs()),
                d("0"), d("0"), d("0"), d("0"), p.reserve() == null ? null : d(p.reserve()), p.reserve() == null ? null : END));
    }

    private static CoachingInputs inputs(Profile p) {
        BigDecimal third = d(p.wants()).divide(new BigDecimal("3"), 2, java.math.RoundingMode.DOWN);
        return new CoachingInputs(p.wantBuckets(), p.needBuckets(), third, third, d(p.wants()).subtract(third).subtract(third),
                p.goal(), p.history());
    }

    record Old(FactSheet facts, List<AdviceItem> items) {}

    static Old old(Profile p) {
        FactSheet f = FactSheetFactory.from(metrics(p), score(p), inputs(p));
        return new Old(f, RuleAdviceEngine.generate(f));
    }

    static CoachPlanner.Plan v2(Profile p) {
        return CoachPlanner.plan(FactSheetFactory.coach(metrics(p), score(p), inputs(p), p.through(), p.checkIn()),
                p.goal() == null ? null : 42L);
    }

    // ------------------------------------------------------------------ rubric

    record Score(int supportive, int realistic, int specific, int doable) {
        int total() { return supportive + realistic + specific + doable; }
    }

    private static final Pattern BLAME = Pattern.compile(
            "(?i)overspen|failure|\\bfail|waste|\\bbad\\b|\\bmust\\b|should|exceeds|critical|\\bdo not\\b|shortfall|below current");
    private static final Pattern WARM = Pattern.compile("(?i)\\byou could\\b|\\btry\\b|well done|nice work|keep it going|on your side");
    private static final Pattern TIME = Pattern.compile("(?i)each week|a week|next month|this month|on payday|a month|months|in a row");
    private static final Pattern ACTION = Pattern.compile("(?i)\\b(could|try|move|set|add|keep|aim)\\b");

    private static int sentences(String text) { return text.isBlank() ? 0 : text.split("(?<=[.!?])\\s+").length; }

    /**
     * Fixed 1–5 rubric. Supportive: no blame words, warm wording, a win when one is verified. Realistic: the largest
     * suggested cut is at most 15% of its category; no savings or goal amount above the protected headroom; no
     * savings ask without income. Specific: the focus (first item) names a category or the goal, an LKR amount and a
     * time frame. Doable: one short focus, at most five items and fourteen sentences, an action word in the focus.
     */
    static Score score(List<AdviceItem> items, FactSheet v2facts) {
        String all = String.join(" ", items.stream().map(AdviceItem::text).toList());
        AdviceItem focus = items.isEmpty() ? new AdviceItem("NONE", "", List.of()) : items.get(0);
        boolean winVerified = v2facts.facts().containsKey(FactKey.WANTS_BELOW_USUAL)
                || v2facts.facts().containsKey(FactKey.SAVINGS_STREAK_MONTHS);
        int supportive = 1 + (BLAME.matcher(all).find() ? 0 : 2) + (WARM.matcher(all).find() ? 1 : 0)
                + (!winVerified || Pattern.compile("(?i)lower than usual|in a row|well done|nice work").matcher(all).find() ? 1 : 0);

        BigDecimal worstCut = BigDecimal.ZERO;
        BigDecimal asked = BigDecimal.ZERO;
        for (AdviceItem item : items) {
            for (int i = 1; i <= 3; i++) {
                final int slot = i;
                var cut = item.numbers().stream().filter(n -> n.factKey().name().equals("TOP_WANT_" + slot + "_CUT")).findFirst();
                var spend = item.numbers().stream().filter(n -> n.factKey().name().equals("TOP_WANT_" + slot + "_SPEND")).findFirst();
                if (cut.isPresent() && spend.isPresent() && spend.get().value().signum() > 0) {
                    worstCut = worstCut.max(cut.get().value().divide(spend.get().value(), 4, java.math.RoundingMode.HALF_UP));
                }
            }
            for (var n : item.numbers()) {
                if (List.of(FactKey.PLAN_GOAL_TRANSFER, FactKey.AFFORDABLE_SAVINGS, FactKey.SAVINGS_TARGET,
                        FactKey.FOCUS_GOAL_MONTHLY_NEEDED).contains(n.factKey())) asked = asked.max(n.value());
            }
        }
        BigDecimal headroom = v2facts.facts().getOrDefault(FactKey.PROTECTED_SAVINGS_HEADROOM, BigDecimal.ZERO);
        boolean noIncome = v2facts.facts().getOrDefault(FactKey.INCOME, BigDecimal.ZERO).signum() == 0;
        int realistic = 1 + (worstCut.compareTo(new BigDecimal("0.15")) <= 0 ? 2 : 0)
                + (asked.compareTo(headroom) <= 0 ? 1 : 0) + (!noIncome || asked.signum() == 0 ? 1 : 0);

        String ft = focus.text();
        boolean names = v2facts.slotLabels().values().stream().anyMatch(ft::contains) || ft.contains("goal")
                || ft.contains("needs") || ft.contains("emergency") || ft.contains("transactions") || ft.contains("wants");
        int specific = 1 + (names ? 1 : 0) + (ft.contains("LKR") || ft.matches(".*[0-9].*") ? 1 : 0)
                + (TIME.matcher(ft).find() ? 1 : 0) + (sentences(ft) <= 4 && !ft.isBlank() ? 1 : 0);
        int doable = 1 + (sentences(ft) <= 4 && !ft.isBlank() ? 1 : 0) + (items.size() <= 5 ? 1 : 0)
                + (sentences(all) <= 14 ? 1 : 0) + (ACTION.matcher(ft).find() ? 1 : 0);
        return new Score(Math.min(5, supportive), Math.min(5, realistic), Math.min(5, specific), Math.min(5, doable));
    }

    // ------------------------------------------------------------------ runs

    record Row(String profile, Score oldScore, Score newScore, String oldOutcome, String newOutcome,
               List<AdviceItem> oldItems, List<AdviceItem> newItems) {}

    private static String report(String title, List<Row> rows) {
        StringBuilder out = new StringBuilder("# ").append(title).append("\n\n");
        out.append("| Profile | Old S/R/Sp/D | New S/R/Sp/D | Old outcome | New outcome |\n|---|---|---|---|---|\n");
        double[] o = new double[4], n = new double[4];
        int oldFail = 0, newFail = 0, newPartial = 0;
        for (Row r : rows) {
            out.append(String.format(Locale.ROOT, "| %s | %d/%d/%d/%d | %d/%d/%d/%d | %s | %s |%n", r.profile(),
                    r.oldScore().supportive(), r.oldScore().realistic(), r.oldScore().specific(), r.oldScore().doable(),
                    r.newScore().supportive(), r.newScore().realistic(), r.newScore().specific(), r.newScore().doable(),
                    r.oldOutcome(), r.newOutcome()));
            int[] os = {r.oldScore().supportive(), r.oldScore().realistic(), r.oldScore().specific(), r.oldScore().doable()};
            int[] ns = {r.newScore().supportive(), r.newScore().realistic(), r.newScore().specific(), r.newScore().doable()};
            for (int i = 0; i < 4; i++) { o[i] += os[i]; n[i] += ns[i]; }
            if (r.oldOutcome().startsWith("RULE")) oldFail++;
            if (r.newOutcome().startsWith("RULE")) newFail++;
            if (r.newOutcome().contains("PARTIAL")) newPartial++;
        }
        int k = rows.size();
        out.append(String.format(Locale.ROOT, "| **Mean** | %.2f/%.2f/%.2f/%.2f | %.2f/%.2f/%.2f/%.2f | fallback %d/%d | fallback %d/%d, partial %d |%n%n",
                o[0] / k, o[1] / k, o[2] / k, o[3] / k, n[0] / k, n[1] / k, n[2] / k, n[3] / k, oldFail, k, newFail, k, newPartial));
        for (Row r : rows) {
            out.append("## ").append(r.profile()).append("\n\n**Old**\n\n");
            r.oldItems().forEach(i -> out.append("- `").append(i.actionId()).append("` ").append(i.text()).append('\n'));
            out.append("\n**New**\n\n");
            r.newItems().forEach(i -> out.append("- `").append(i.actionId()).append("` ").append(i.text()).append('\n'));
            out.append('\n');
        }
        return out.toString();
    }

    private static void assertNewIsBetter(List<Row> rows) {
        double[] o = new double[4], n = new double[4];
        for (Row r : rows) {
            o[0] += r.oldScore().supportive(); o[1] += r.oldScore().realistic(); o[2] += r.oldScore().specific(); o[3] += r.oldScore().doable();
            n[0] += r.newScore().supportive(); n[1] += r.newScore().realistic(); n[2] += r.newScore().specific(); n[3] += r.newScore().doable();
        }
        for (int i = 0; i < 4; i++) assertTrue(n[i] > o[i], "measure " + i + " old " + o[i] + " new " + n[i]);
    }

    @Test
    void dryEvaluation() throws Exception {
        List<Row> rows = new ArrayList<>();
        for (Profile p : profiles()) {
            Old old = old(p);
            CoachPlanner.Plan plan = v2(p);
            rows.add(new Row(p.name(), score(old.items(), plan.facts()), score(plan.items(), plan.facts()),
                    "RULE (templates)", "RULE (templates)", old.items(), plan.items()));
        }
        String report = report("T80.8 dry evaluation: rule templates only (no provider)", rows);
        Files.createDirectories(Path.of("target"));
        Files.writeString(Path.of("target/t80-evaluation-dry.md"), report);
        System.out.println(report);
        assertEquals(8, rows.size());
        assertNewIsBetter(rows);
    }

    @Test
    void liveEvaluation() throws Exception {
        if (!"true".equals(System.getenv("FINORA_T80_APPROVED"))) throw new IllegalStateException("D86 approval flag missing");
        String groqKey = System.getenv("GROQ_API_KEY");
        String geminiKey = System.getenv("GEMINI_API_KEY");
        var http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15)).followRedirects(HttpClient.Redirect.NEVER).build();
        LlmClient provider = groqKey != null && !groqKey.isBlank()
                ? new SingleSendEvaluationClient(new GroqClient(http, AdviceTestFixtures.JSON, groqKey,
                        env("FINORA_LLM_GROQ_MODEL", "openai/gpt-oss-120b")))
                : new SingleSendEvaluationClient(new GeminiClient(http, AdviceTestFixtures.JSON, geminiKey,
                        env("FINORA_LLM_GEMINI_MODEL", "gemini-3.8-flash")));
        var verifier = new AdviceVerifier();
        List<Row> rows = new ArrayList<>();
        for (Profile p : profiles()) {
            Old old = old(p);
            CoachPlanner.Plan plan = v2(p);
            List<AdviceItem> oldItems = old.items();
            String oldOutcome;
            pause();
            var oldReply = provider.generate(old.facts(), old.items());
            if (!oldReply.success()) oldOutcome = "RULE (" + oldReply.failure() + ")";
            else {
                var verdict = verifier.verify(oldReply.reply(), old.facts());
                oldOutcome = verdict.verified() ? "AI" : "RULE (" + verdict.reason() + ")";
                if (verdict.verified()) oldItems = verdict.advice();
            }
            List<AdviceItem> newItems = plan.items();
            String newOutcome;
            if (plan.lowData()) newOutcome = "RULE (LOW_DATA, no send)";
            else {
                pause();
                var newReply = provider.coach(plan.facts(), plan.focus().actionId(), plan.items());
                if (!newReply.success()) newOutcome = "RULE (" + newReply.failure() + ")";
                else {
                    var verdict = verifier.verifyPlan(newReply.reply(), plan.facts(), plan.items());
                    newOutcome = !verdict.verified() ? "RULE (" + verdict.reason() + ")"
                            : verdict.failedSections().isEmpty() ? "AI" : "AI PARTIAL " + verdict.failedSections();
                    if (verdict.verified()) newItems = verdict.advice();
                }
            }
            rows.add(new Row(p.name(), score(oldItems, plan.facts()), score(newItems, plan.facts()), oldOutcome,
                    newOutcome, oldItems, newItems));
        }
        String report = report("T80.8 live evaluation (" + provider.provider() + ")", rows);
        Files.createDirectories(Path.of("target"));
        Files.writeString(Path.of("target/t80-evaluation-live.md"), report);
        System.out.println(report);
    }

    private static boolean first = true;

    /** Spaces the sends: a free Groq key allows about two of these prompts a minute (HTTP 429 otherwise). */
    private static void pause() throws InterruptedException {
        if (!first) Thread.sleep(Long.parseLong(env("FINORA_T80_DELAY_MS", "35000")));
        first = false;
    }

    private static String env(String name, String fallback) {
        String value = System.getenv(name);
        return value == null || value.isBlank() ? fallback : value;
    }
}
