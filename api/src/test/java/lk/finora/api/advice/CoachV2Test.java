package lk.finora.api.advice;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;

import lk.finora.api.advice.ai.AdviceItem;
import lk.finora.api.advice.ai.CoachingInputs;
import lk.finora.api.advice.ai.CoachingInputs.Bucket;
import lk.finora.api.advice.ai.CoachingInputs.History;
import lk.finora.api.advice.ai.FactKey;
import lk.finora.api.advice.ai.FactSheet;
import lk.finora.api.advice.ai.FactSheetFactory;
import lk.finora.api.advice.rules.CoachPlanner;
import lk.finora.api.advice.verify.AdviceVerifier;
import lk.finora.api.advice.verify.AdviceVerifier.Reason;
import lk.finora.api.analytics.Metric;
import lk.finora.api.analytics.MonthMetrics;
import lk.finora.api.score.ScoreCalculator;
import tools.jackson.databind.json.JsonMapper;

/** T80.2–T80.6: hand-checked V2 facts, every focus rule, the buttons and per-section verification. */
class CoachV2Test {
    private static final String MONTH = "2026-11";
    private static final LocalDate END = LocalDate.of(2026, 11, 30);
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final long SHOPPING_ID = 7L;
    private static final long GOAL_ID = 42L;

    private static BigDecimal d(String s) { return new BigDecimal(s).setScale(2); }

    /** A month's money, debt, goal and reserve; everything else comes from the coaching inputs. */
    private static final class Month {
        String income = "100000", needs = "40000", wants = "20000", savings = "0";
        String due = "0", paid = "0", reserve = null;
        List<Bucket> wantBuckets = new ArrayList<>(List.of(bucket("Shopping", "20000", null)));
        List<Bucket> needBuckets = new ArrayList<>(List.of(new Bucket("Rent", d("25000"), null, 3L, null, null)));
        CoachingInputs.Goal goal = null;
        History history = new History(30, 20, List.of(), List.of(), List.of(), 0);
        LocalDate through = END;
        boolean checkIn = false;
        String early = "30000", middle = "20000", late = "10000";

        FactSheetFactory.Coached coach() {
            BigDecimal in = d(income), expense = d(needs).add(d(wants)).add(d(savings));
            LocalDate from = END.withDayOfMonth(1);
            java.util.function.Function<BigDecimal, Metric> m = v -> new Metric(v, from, END, 1);
            MonthMetrics metrics = new MonthMetrics(MONTH, m.apply(in), m.apply(expense), m.apply(d(needs)),
                    m.apply(d(wants)), m.apply(d("0")), m.apply(d("0")), m.apply(in.subtract(expense)), m.apply(d(savings)),
                    m.apply(d("0")), m.apply(d("0")), m.apply(d("0")), null, null, null);
            var score = ScoreCalculator.calculate(MONTH, new ScoreCalculator.Inputs(in, expense, d(savings), d(needs),
                    d(due), d(paid), d("0"), d("0"), reserve == null ? null : d(reserve), reserve == null ? null : END));
            var inputs = new CoachingInputs(wantBuckets, needBuckets, d(early), d(middle), d(late), goal, history);
            return FactSheetFactory.coach(metrics, score, inputs, through, checkIn);
        }

        CoachPlanner.Plan plan() { return CoachPlanner.plan(coach(), goal == null ? null : GOAL_ID); }
    }

    private static Bucket bucket(String label, String spend, String lowest) {
        return new Bucket(label, d(spend), lowest == null ? null : d(spend), SHOPPING_ID,
                lowest == null ? null : d(lowest), lowest == null ? null : d(spend));
    }

    private static History history(int months) {
        List<BigDecimal> needsFull = new ArrayList<>(), after = new ArrayList<>(), wants = new ArrayList<>();
        for (int i = 0; i < months; i++) {
            needsFull.add(d("40000"));
            after.add(d(i % 2 == 0 ? "20000" : "30000"));
            wants.add(d("20000"));
        }
        return new History(30, 20, needsFull, after, wants, 0);
    }

    private static void fact(FactSheet f, FactKey key, String expected) {
        assertThat(f.facts().get(key)).as(key.name()).isEqualByComparingTo(expected);
    }

    private static List<String> ids(CoachPlanner.Plan plan) {
        return plan.items().stream().map(AdviceItem::actionId).toList();
    }

    // ------------------------------------------------------------ T80.2 data sufficiency

    @Test
    void lowDataGivesOnlyTheRecordingHabitWithItsCount() {
        for (History low : List.of(new History(9, 9, List.of(), List.of(), List.of(), 0),
                new History(40, 4, List.of(), List.of(), List.of(), 0))) {
            var month = new Month();
            month.history = low;
            var plan = month.plan();
            assertThat(plan.lowData()).isTrue();
            assertThat(ids(plan)).containsExactly("BUILD_RECORDING_HABIT");
            assertThat(plan.focus().button()).isNull();
            assertThat(plan.items().get(0).numbers()).extracting(AdviceItem.NumberFact::unit).containsExactly("COUNT");
        }
        var month = new Month();
        month.history = new History(10, 5, List.of(), List.of(), List.of(), 0);
        var f = month.coach().facts();
        assertThat(month.coach().lowData()).isFalse();
        fact(f, FactKey.RECORDED_TRANSACTIONS, "10"); fact(f, FactKey.RECORDED_DAYS, "5"); fact(f, FactKey.HISTORY_MONTHS, "0");
        assertThat(FactKey.RECORDED_DAYS.unit()).isEqualTo("DAYS");
    }

    @Test
    void usualComparisonsNeedTwoHistoryMonths() {
        var one = new Month();
        one.history = history(1);
        one.wantBuckets = List.of(bucket("Shopping", "20000", "18000"));
        var f = one.coach().facts();
        fact(f, FactKey.HISTORY_MONTHS, "1");
        assertThat(f.facts()).doesNotContainKeys(FactKey.TOP_WANT_1_AVERAGE, FactKey.TYPICAL_MONTHLY_NEEDS,
                FactKey.WANTS_BELOW_USUAL);
        fact(f, FactKey.TOP_WANT_1_CUT, "2000"); // no usable history: 10%

        var two = new Month();
        two.history = history(2);
        two.wantBuckets = List.of(bucket("Shopping", "20000", "18000"));
        f = two.coach().facts();
        fact(f, FactKey.TOP_WANT_1_AVERAGE, "20000");
        fact(f, FactKey.TYPICAL_MONTHLY_NEEDS, "40000");
        fact(f, FactKey.TOP_WANT_1_CUT, "2000"); // min(15% = 3000, 20000 − 18000)
    }

    // ------------------------------------------------------------ T80.3 realistic amounts

    @Test
    void cutsAreFifteenPercentOrTheGapToTheLowestMonthRoundedDownAndBelowFiveHundredDropped() {
        var month = new Month();
        month.history = history(2);
        month.wantBuckets = List.of(bucket("Shopping", "23456", "1000"), bucket("Entertainment", "3000", "2900"),
                new Bucket("Food delivery", d("9000"), d("9000"), 9L, d("5000"), d("9000")));
        var f = month.coach().facts();
        fact(f, FactKey.TOP_WANT_1_CUT, "3500");  // 15% of 23456 = 3518.40 → 3500
        // Entertainment: min(450, 100) = 100 < 500 → dropped; Food delivery takes slot 2.
        assertThat(f.slotLabels()).containsEntry("TOP_WANT_1", "Shopping").containsEntry("TOP_WANT_2", "Food delivery")
                .doesNotContainKey("TOP_WANT_3");
        fact(f, FactKey.TOP_WANT_2_CUT, "1300");  // 15% of 9000 = 1350 → 1300
        fact(f, FactKey.WANTS_CUT_TOTAL, "4800");
        fact(f, FactKey.TOP_WANT_1_BUDGET, "19900"); // 23456 − 3500 = 19956 → 19900

        var small = new Month();
        small.wantBuckets = List.of(bucket("Shopping", "4999", null));
        f = small.coach().facts();
        assertThat(f.facts()).doesNotContainKeys(FactKey.TOP_WANT_1_CUT, FactKey.WANTS_CUT_TOTAL);
        assertThat(f.slotLabels()).doesNotContainKey("TOP_WANT_1");
    }

    @Test
    void checkInSpreadsTheCutOverTheWeeksLeftIncludingTheLastDayOfTheMonth() {
        var month = new Month();
        month.checkIn = true;
        month.through = LocalDate.of(2026, 11, 16); // 15 days left → 3 weeks
        month.wantBuckets = List.of(bucket("Shopping", "20000", null));
        var f = month.coach().facts();
        fact(f, FactKey.TOP_WANT_1_CUT, "2000");
        fact(f, FactKey.TOP_WANT_1_CUT_WEEKLY, "650"); // 666.66 → 650
        assertThat(f.facts()).doesNotContainKeys(FactKey.SPEND_EARLY, FactKey.TOP_WANT_1_BUDGET);

        month.through = END;
        assertThat(FactSheetFactory.coach(metricsOf(month), scoreOf(month),
                inputsOf(month), END, true).facts().facts().get(FactKey.TOP_WANT_1_CUT_WEEKLY))
                .isEqualByComparingTo("2000"); // last day: one week left
    }

    private static MonthMetrics metricsOf(Month m) {
        LocalDate from = END.withDayOfMonth(1);
        BigDecimal in = d(m.income), expense = d(m.needs).add(d(m.wants)).add(d(m.savings));
        java.util.function.Function<BigDecimal, Metric> metric = v -> new Metric(v, from, END, 1);
        return new MonthMetrics(MONTH, metric.apply(in), metric.apply(expense), metric.apply(d(m.needs)),
                metric.apply(d(m.wants)), metric.apply(d("0")), metric.apply(d("0")), metric.apply(in.subtract(expense)),
                metric.apply(d(m.savings)), metric.apply(d("0")), metric.apply(d("0")), metric.apply(d("0")), null, null, null);
    }

    private static lk.finora.api.score.dto.ScoreResponse scoreOf(Month m) {
        BigDecimal in = d(m.income), expense = d(m.needs).add(d(m.wants)).add(d(m.savings));
        return ScoreCalculator.calculate(MONTH, new ScoreCalculator.Inputs(in, expense, d(m.savings), d(m.needs),
                d(m.due), d(m.paid), d("0"), d("0"), m.reserve == null ? null : d(m.reserve), m.reserve == null ? null : END));
    }

    private static CoachingInputs inputsOf(Month m) {
        return new CoachingInputs(m.wantBuckets, m.needBuckets, d(m.early), d(m.middle), d(m.late), m.goal, m.history);
    }

    @Test
    void protectedHeadroomKeepsTheRestOfTheMonthsUsualNeeds() {
        var month = new Month();
        month.checkIn = true;
        month.through = LocalDate.of(2026, 11, 15);
        month.history = history(2); // needs after day 15: 20000 and 30000 → median 25000
        var f = month.coach().facts();
        fact(f, FactKey.EXPECTED_REMAINING_NEEDS, "25000");
        fact(f, FactKey.PROTECTED_SAVINGS_HEADROOM, "15000"); // 100000 − 60000 − 0 − 25000
        fact(f, FactKey.SAVINGS_TARGET, "5000");               // min(5% of income, headroom)
        assertThat(f.facts()).doesNotContainKey(FactKey.AFFORDABLE_SAVINGS);

        month.history = history(0); // check-in without history: remaining needs unknown, no savings ask
        f = month.coach().facts();
        assertThat(f.facts()).doesNotContainKeys(FactKey.PROTECTED_SAVINGS_HEADROOM, FactKey.SAVINGS_TARGET);

        var tight = new Month();
        tight.needs = "60000"; tight.wants = "39600"; // headroom 400 < 500: no savings ask
        f = tight.coach().facts();
        fact(f, FactKey.PROTECTED_SAVINGS_HEADROOM, "400");
        assertThat(f.facts()).doesNotContainKey(FactKey.SAVINGS_TARGET);
    }

    @Test
    void zeroIncomeMakesNoRatioOrSavingsFactsAndFocusesOnNeeds() {
        var month = new Month();
        month.income = "0";
        var f = month.coach().facts();
        assertThat(f.facts()).doesNotContainKeys(FactKey.WANTS_SHARE, FactKey.PROTECTED_SAVINGS_HEADROOM,
                FactKey.SAVINGS_TARGET, FactKey.PLAN_GOAL_TRANSFER);
        var plan = month.plan();
        assertThat(plan.focus().actionId()).isEqualTo("NEEDS_BEHAVIOUR");
        assertThat(plan.items().get(0).text()).contains("no income is recorded");
    }

    @Test
    void emergencyStepUsesTheNextMilestoneMinusTheReserve() {
        var month = new Month();
        month.reserve = "1000";
        var coached = month.coach();
        fact(coached.facts(), FactKey.EMERGENCY_STEP_AMOUNT, "9000"); // 25% of 40000 − 1000
        assertThat(coached.emergencyFirstStep()).isTrue();
        month.reserve = "15000";
        coached = month.coach();
        fact(coached.facts(), FactKey.EMERGENCY_STEP_AMOUNT, "5000"); // half of 40000 − 15000
        assertThat(coached.emergencyFirstStep()).isFalse();
    }

    // ------------------------------------------------------------ T80.4 verified wins

    @Test
    void winsAreOnlyCheckedFacts() {
        var month = new Month();
        month.history = new History(30, 20, List.of(d("40000"), d("40000")), List.of(d("0"), d("0")),
                List.of(d("30000"), d("26000")), 3);
        var f = month.coach().facts();
        fact(f, FactKey.WANTS_BELOW_USUAL, "8000");    // median 28000 − 20000
        fact(f, FactKey.WANTS_BELOW_USUAL_PCT, "28");
        fact(f, FactKey.SAVINGS_STREAK_MONTHS, "3");

        month.history = new History(30, 20, List.of(d("40000"), d("40000")), List.of(d("0"), d("0")),
                List.of(d("21000"), d("20500")), 1);
        f = month.coach().facts(); // 750 below = 3%: not a win; one month is not a streak
        assertThat(f.facts()).doesNotContainKeys(FactKey.WANTS_BELOW_USUAL, FactKey.SAVINGS_STREAK_MONTHS);
    }

    @Test
    void goalProgressMilestonesAndCompletionAndZeroTarget() {
        var month = new Month();
        month.goal = new CoachingInputs.Goal(d("100000"), d("30000"), d("9000"), LocalDate.of(2027, 2, 28));
        var f = month.coach().facts();
        fact(f, FactKey.FOCUS_GOAL_PROGRESS_PCT, "30");
        fact(f, FactKey.FOCUS_GOAL_NEXT_MILESTONE_PCT, "50");
        fact(f, FactKey.FOCUS_GOAL_MILESTONE_GAP, "20000");

        month.goal = new CoachingInputs.Goal(d("100000"), d("100000"), d("9000"), null);
        var coached = month.coach();
        assertThat(coached.goalReached()).isTrue();
        fact(coached.facts(), FactKey.FOCUS_GOAL_PROGRESS_PCT, "100");
        assertThat(coached.facts().facts()).doesNotContainKeys(FactKey.FOCUS_GOAL_REMAINING, FactKey.FOCUS_GOAL_MILESTONE_GAP);
        var plan = month.plan();
        assertThat(plan.focus().actionId()).isEqualTo("GOAL_PLAN");
        assertThat(plan.items().get(0).text()).startsWith("You reached your goal of LKR 100,000.");
        assertThat(plan.focus().button()).isNull();
        assertThat(ids(plan)).doesNotContain("WIN"); // the celebration is not repeated as a win

        month.goal = new CoachingInputs.Goal(d("0"), d("0"), d("0"), null);
        coached = month.coach();
        assertThat(coached.goalReached()).isFalse();
        assertThat(coached.facts().facts()).doesNotContainKeys(FactKey.FOCUS_GOAL_TARGET, FactKey.FOCUS_GOAL_PROGRESS_PCT);
    }

    // ------------------------------------------------------------ T80.5 focus rules

    @Test
    void needsAboveIncomeFocusesOnNeedsWithoutASavingsAsk() {
        var month = new Month();
        month.income = "30000"; month.needs = "35000"; month.wants = "5000";
        month.wantBuckets = List.of(bucket("Shopping", "5000", null));
        var plan = month.plan();
        assertThat(plan.focus().actionId()).isEqualTo("NEEDS_BEHAVIOUR");
        assertThat(plan.items().get(0).text()).contains("covering your needs comes first");
        assertThat(ids(plan)).doesNotContain("SALARY_PLAN", "BUILD_EMERGENCY_BUFFER");
    }

    @Test
    void spendingAboveIncomeWithRealCutsFocusesOnWantsWithABudgetButton() {
        var month = new Month();
        month.income = "60000"; month.needs = "40000"; month.wants = "30000";
        month.wantBuckets = List.of(bucket("Shopping", "30000", null));
        var plan = month.plan();
        assertThat(plan.focus().actionId()).isEqualTo("CUT_WANTS");
        var button = plan.focus().button();
        assertThat(button.type()).isEqualTo("SET_BUDGET");
        assertThat(button.categoryId()).isEqualTo(SHOPPING_ID);
        assertThat(button.amount()).isEqualByComparingTo("27000"); // 30000 − 10% cut
        assertThat(button.amount()).isEqualByComparingTo(plan.facts().facts().get(FactKey.TOP_WANT_1_BUDGET));
        assertThat(plan.items().get(0).text()).contains("Shopping", "LKR 3,000", "LKR 27,000");

        month.wantBuckets = List.of(new Bucket("Other want", d("30000"), null, null, null, null));
        assertThat(month.plan().focus().button()).as("grouped custom categories get no button").isNull();
    }

    @Test
    void emergencyFirstStepWithRoomToSave() {
        var month = new Month();
        month.reserve = "1000";
        month.wantBuckets = List.of(bucket("Shopping", "4000", null)); // cut 400: below the floor
        var plan = month.plan();
        assertThat(plan.focus().actionId()).isEqualTo("BUILD_EMERGENCY_BUFFER");
        assertThat(plan.items().get(0).text()).isEqualTo(
                "Your emergency fund is LKR 1,000. Adding LKR 9,000 would reach your next safety step. "
                        + "You could start with LKR 5,000 this month, once your needs are covered.");
    }

    @Test
    void goalBehindFocusesOnTheGoalWithAGoalTransferButton() {
        var month = new Month();
        month.wantBuckets = List.of(bucket("Shopping", "4000", null));
        month.goal = new CoachingInputs.Goal(d("100000"), d("10000"), d("0"), LocalDate.of(2027, 2, 28));
        var plan = month.plan();
        assertThat(plan.focus().actionId()).isEqualTo("GOAL_PLAN");
        var button = plan.focus().button();
        assertThat(button.type()).isEqualTo("GOAL_TRANSFER");
        assertThat(button.goalId()).isEqualTo(GOAL_ID);
        // The next milestone (25%) needs 15000, less than the plan transfer of 30000 a month.
        assertThat(button.amount()).isEqualByComparingTo("15000");
        fact(plan.facts(), FactKey.PLAN_GOAL_TRANSFER, "30000");
    }

    @Test
    void cutsThenSalaryPlanThenLoanBillsThenWinOrKeepGoing() {
        var cuts = new Month();
        assertThat(cuts.plan().focus().actionId()).isEqualTo("CUT_WANTS");

        var salary = new Month();
        salary.wantBuckets = List.of(bucket("Shopping", "4000", null));
        salary.goal = new CoachingInputs.Goal(d("100000"), d("10000"), d("90000"), LocalDate.of(2027, 2, 28));
        var plan = salary.plan();
        assertThat(plan.focus().actionId()).isEqualTo("SALARY_PLAN");
        assertThat(plan.focus().button().type()).isEqualTo("GOAL_TRANSFER");

        var loans = new Month();
        loans.wantBuckets = List.of(bucket("Shopping", "4000", null));
        loans.due = "10000"; loans.paid = "0";
        assertThat(loans.plan().focus().actionId()).isEqualTo("REVIEW_UNMARKED_LOAN_BILLS");

        var calm = new Month();
        calm.wantBuckets = List.of(bucket("Shopping", "4000", null));
        calm.early = "10000"; calm.middle = "20000"; calm.late = "30000";
        // D89: nothing to fix still keeps the completed month's overview, as a tip and never the focus.
        assertThat(ids(calm.plan())).containsExactly("KEEP_GOING", "MONTH_OVERVIEW");
        calm.history = new History(30, 20, List.of(d("40000"), d("40000")), List.of(d("0"), d("0")),
                List.of(d("26000"), d("26000")), 2);
        plan = calm.plan();
        assertThat(ids(plan)).containsExactly("WIN", "MONTH_OVERVIEW");
        assertThat(plan.focus().actionId()).isEqualTo("WIN");
        assertThat(plan.items().get(0).text()).contains("LKR 6,000 lower than usual", "2 months in a row");
    }

    /**
     * T81/D89 regression, the reported 2026-11 shape: one history month, wants too small for a LKR 500 cut,
     * needs below income, and a goal saving dated the month's last day added before the refresh.
     */
    @Test
    void aCompletedMonthWithNothingToCutStillShowsItsNeedsAndWantsOverview() {
        var month = new Month();
        month.income = "83163.64"; month.needs = "23838.83"; month.wants = "4173.33";
        month.wantBuckets = List.of(bucket("Shopping", "2890", null),
                new Bucket("Other want", d("1283.33"), null, null, null, null));
        month.needBuckets = List.of(new Bucket("Food", d("11372.62"), null, 3L, null, null));
        month.history = new History(20, 12, List.of(d("20118.33")), List.of(d("10000")), List.of(d("7125")), 0);
        month.early = "6505.01"; month.middle = "11100.34"; month.late = "10470.57";

        // Before the goal saving: no pace, so the goal is behind and is the focus.
        month.goal = new CoachingInputs.Goal(d("750000"), d("0"), d("0"), null);
        assertThat(ids(month.plan())).containsExactly("GOAL_PLAN", "SALARY_PLAN", "MONTH_OVERVIEW");

        // After the saving (the refresh): the goal is on pace; the overview is still there.
        month.goal = new CoachingInputs.Goal(d("750000"), d("200000"), d("200000"), null);
        var plan = month.plan();
        assertThat(plan.facts().facts()).doesNotContainKeys(FactKey.WANTS_CUT_TOTAL, FactKey.TOP_WANT_1_CUT);
        assertThat(ids(plan)).containsExactly("SALARY_PLAN", "WIN", "MONTH_OVERVIEW");
        AdviceItem overview = plan.items().get(2);
        assertThat(overview.text()).isEqualTo("Needs took 29% of your income in November (LKR 23,838.83) and wants "
                + "took 5% (LKR 4,173.33). Food was your largest need at LKR 11,372.62. This is just a picture of "
                + "where your money went, to compare with next month.");
        assertThat(overview.numbers()).extracting(AdviceItem.NumberFact::factKey).containsExactly(FactKey.NEEDS_SHARE,
                FactKey.NEEDS, FactKey.WANTS_SHARE, FactKey.WANTS, FactKey.TOP_NEED_1_SPEND);

        // The overview is only for a completed month with income, and not next to the needs or wants sections.
        month.checkIn = true; month.through = LocalDate.of(2026, 11, 20);
        assertThat(ids(month.plan())).doesNotContain("MONTH_OVERVIEW");
        var noIncome = new Month();
        noIncome.income = "0";
        assertThat(ids(noIncome.plan())).doesNotContain("MONTH_OVERVIEW");
        assertThat(ids(new Month().plan())).contains("CUT_WANTS").doesNotContain("MONTH_OVERVIEW");
    }

    @Test
    void focusThenWinThenAtMostThreeTips() {
        var busy = new Month();
        busy.income = "60000"; busy.needs = "40000"; busy.wants = "30000";
        busy.reserve = "1000"; busy.due = "10000";
        busy.goal = new CoachingInputs.Goal(d("100000"), d("10000"), d("0"), LocalDate.of(2027, 2, 28));
        busy.history = new History(30, 20, List.of(d("40000"), d("40000")), List.of(d("0"), d("0")),
                List.of(d("40000"), d("40000")), 2);
        var plan = busy.plan();
        assertThat(ids(plan).get(0)).isEqualTo("CUT_WANTS");
        assertThat(ids(plan).get(1)).isEqualTo("WIN");
        assertThat(plan.items()).hasSizeLessThanOrEqualTo(5);
        assertThat(ids(plan)).doesNotHaveDuplicates();
    }

    @Test
    void everyV2NumberIsAFactWithItsUnitAndThereAreNoBlameWords() {
        Pattern number = Pattern.compile("[0-9]{1,3}(?:,[0-9]{3})+(?:\\.[0-9]+)?|[0-9]+(?:\\.[0-9]+)?");
        Pattern blame = Pattern.compile("(?i)overspen|failure|waste|\\bbad\\b|\\bmust\\b|should have|\\bshould\\b");
        List<Month> months = new ArrayList<>();
        for (int i = 0; i < 6; i++) months.add(new Month());
        months.get(1).income = "0";
        months.get(2).reserve = "1000";
        months.get(3).goal = new CoachingInputs.Goal(d("100000"), d("10000"), d("0"), LocalDate.of(2027, 2, 28));
        months.get(4).checkIn = true; months.get(4).through = LocalDate.of(2026, 11, 20); months.get(4).history = history(3);
        months.get(5).due = "5000";
        for (Month m : months) {
            var plan = m.plan();
            for (AdviceItem item : plan.items()) {
                assertThat(blame.matcher(item.text()).find()).as(item.text()).isFalse();
                assertThat(item.text().split("(?<=[.!?])\\s+").length).as(item.text()).isLessThanOrEqualTo(4);
                var tokens = number.matcher(item.text()).results().map(r -> new BigDecimal(r.group().replace(",", ""))).toList();
                assertThat(tokens).as(item.text()).hasSize(item.numbers().size());
                for (int j = 0; j < tokens.size(); j++) {
                    var n = item.numbers().get(j);
                    assertThat(n.value()).isEqualByComparingTo(tokens.get(j));
                    assertThat(n.value()).isEqualByComparingTo(plan.facts().facts().get(n.factKey()));
                    assertThat(n.unit()).isEqualTo(n.factKey().unit());
                }
            }
        }
    }

    // ------------------------------------------------------------ T80.6 per-section verification

    private static Map<String, Object> asReply(AdviceItem item) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("actionId", item.actionId());
        m.put("text", item.text());
        m.put("numbers", item.numbers().stream().map(n -> Map.of("factKey", n.factKey().name(), "value", n.value(),
                "unit", n.unit(), "period", n.period())).toList());
        return m;
    }

    private static String reply(List<Map<String, Object>> items) { return JSON.writeValueAsString(Map.of("advice", items)); }

    private static CoachPlanner.Plan busyPlan() {
        var m = new Month();
        m.goal = new CoachingInputs.Goal(d("100000"), d("10000"), d("0"), LocalDate.of(2027, 2, 28));
        m.history = new History(30, 20, List.of(d("40000"), d("40000")), List.of(d("0"), d("0")),
                List.of(d("26000"), d("26000")), 2);
        return m.plan();
    }

    @Test
    void aFailedTipIsReplacedByItsTemplateWhileTheFocusIsKept() {
        var plan = busyPlan();
        assertThat(ids(plan)).startsWith("GOAL_PLAN", "WIN").contains("CUT_WANTS");
        List<Map<String, Object>> items = new ArrayList<>(plan.items().stream().map(CoachV2Test::asReply).toList());
        items.get(0).put("text", "You are 10% of the way to your goal, with LKR 10,000 saved. Try LKR 15,000 next.");
        items.get(0).put("numbers", List.of(
                Map.of("factKey", "FOCUS_GOAL_PROGRESS_PCT", "value", d("10"), "unit", "PERCENT", "period", MONTH),
                Map.of("factKey", "FOCUS_GOAL_SAVED", "value", d("10000"), "unit", "LKR", "period", MONTH),
                Map.of("factKey", "FOCUS_GOAL_MILESTONE_GAP", "value", d("15000"), "unit", "LKR", "period", MONTH)));
        int cut = ids(plan).indexOf("CUT_WANTS");
        items.get(cut).put("text", "Shopping came to LKR 20,001.");
        items.remove(1); // WIN missing
        var verdict = new AdviceVerifier().verifyPlan(reply(items), plan.facts(), plan.items());
        assertThat(verdict.verified()).isTrue();
        assertThat(verdict.failedSections()).containsOnlyKeys("CUT_WANTS", "WIN")
                .containsEntry("WIN", Reason.MISSING_SECTION);
        assertThat(verdict.advice()).extracting(AdviceItem::actionId).containsExactlyElementsOf(ids(plan));
        assertThat(verdict.advice().get(0).text()).endsWith("Try LKR 15,000 next.");
        assertThat(verdict.advice().get(cut)).isEqualTo(plan.items().get(cut));
        assertThat(verdict.advice().get(1)).isEqualTo(plan.items().get(1));
    }

    @Test
    void aFailedFocusRejectsTheWholeReply() {
        var plan = busyPlan();
        List<Map<String, Object>> items = new ArrayList<>(plan.items().stream().map(CoachV2Test::asReply).toList());
        items.get(0).put("text", "Reduce rent to reach your goal.");
        items.get(0).put("numbers", List.of());
        var verdict = new AdviceVerifier().verifyPlan(reply(items), plan.facts(), plan.items());
        assertThat(verdict.verified()).isFalse();
        assertThat(verdict.reason()).isEqualTo(Reason.UNSAFE_TEXT);
    }

    @Test
    void countAndDaysFactsVerifyAsWholeNumbersAndCatalogueItemsMustMatchExactly() {
        var low = new Month();
        low.history = new History(1234, 4, List.of(), List.of(), List.of(), 0);
        var plan = low.plan();
        var habit = asReply(plan.items().get(0));
        assertThat((String) habit.get("text")).startsWith("You have recorded 1234 transactions");
        var verdict = new AdviceVerifier().verifyPlan(reply(List.of(habit)), plan.facts(), plan.items());
        assertThat(verdict.verified()).isTrue();
        habit.put("text", "You have recorded 1,234 transactions in November.");
        assertThat(new AdviceVerifier().verifyPlan(reply(List.of(habit)), plan.facts(), plan.items()).reason())
                .isEqualTo(Reason.UNSUPPORTED_CLAIM);

        var win = busyPlan();
        List<Map<String, Object>> items = new ArrayList<>(win.items().stream().map(CoachV2Test::asReply).toList());
        items.get(1).put("text", "You have saved money 2 months in a row.");
        items.get(1).put("numbers", List.of(Map.of("factKey", "SAVINGS_STREAK_MONTHS", "value", d("2"), "unit", "COUNT", "period", MONTH)));
        verdict = new AdviceVerifier().verifyPlan(reply(items), win.facts(), win.items());
        assertThat(verdict.failedSections()).doesNotContainKey("WIN");
        items.get(1).put("numbers", List.of(Map.of("factKey", "SAVINGS_STREAK_MONTHS", "value", d("2"), "unit", "DAYS", "period", MONTH)));
        verdict = new AdviceVerifier().verifyPlan(reply(items), win.facts(), win.items());
        assertThat(verdict.failedSections()).containsEntry("WIN", Reason.WRONG_UNIT_OR_PERIOD);
    }

    @Test
    void promptCarriesTheFocusButNoFlagsOrIds() {
        var plan = busyPlan();
        String payload = lk.finora.api.advice.ai.AiPrompt.coachUser(plan.facts(), plan.focus().actionId(), plan.items(), JSON);
        var tree = JSON.readTree(payload);
        assertThat(tree.propertyNames()).containsExactlyInAnyOrder("facts", "factGuide", "focus", "eligibleActions");
        assertThat(tree.path("focus").asString()).isEqualTo("GOAL_PLAN");
        assertThat(payload).doesNotContain("goalId", "categoryId", "lowData", "goalReached", "\"button\"", "SET_BUDGET",
                "\"GOAL_TRANSFER\"", String.valueOf(GOAL_ID) + ",", "\"amount\"");
        assertThat(lk.finora.api.advice.ai.AiPrompt.SYSTEM).contains("never add a win", "you could")
                .doesNotContain("critical");
    }
}
