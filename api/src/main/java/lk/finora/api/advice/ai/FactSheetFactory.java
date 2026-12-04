package lk.finora.api.advice.ai;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import lk.finora.api.analytics.MonthMetrics;
import lk.finora.api.score.dto.ScoreResponse;
import lk.finora.api.score.dto.ScoreResponse.Part;

/** Constructs facts from calculated values only, never entities, labels, notes or merchants. */
public final class FactSheetFactory {
    private static final BigDecimal ZERO = new BigDecimal("0.00");
    private FactSheetFactory() {}

    /** The approved T25 facts only (no coaching facts). */
    public static FactSheet from(MonthMetrics m, ScoreResponse score) {
        return base(m, score);
    }

    /** D58: the T25 facts plus goal-coaching facts. Every coaching number is calculated here, never by the LLM. */
    public static FactSheet from(MonthMetrics m, ScoreResponse score, CoachingInputs coaching) {
        FactSheet base = base(m, score);
        EnumMap<FactKey, BigDecimal> f = new EnumMap<>(FactKey.class);
        f.putAll(base.facts());
        Map<String, String> slots = new HashMap<>();
        addCoaching(f, slots, m, coaching);
        return new FactSheet(base.month(), f, base.categoryLabels(), slots);
    }

    private static FactSheet base(MonthMetrics m, ScoreResponse score) {
        if (!m.month().equals(score.month())) throw new IllegalArgumentException("Fact periods must match");
        EnumMap<FactKey, BigDecimal> f = new EnumMap<>(FactKey.class);
        BigDecimal income = m.income().amount();
        BigDecimal savings = m.savedToCategory().amount();
        BigDecimal consumption = m.expense().amount().subtract(savings);
        BigDecimal supported = savings.min(income.subtract(consumption).max(ZERO));
        BigDecimal target = income.multiply(new BigDecimal("0.05")).setScale(2, RoundingMode.HALF_UP);
        BigDecimal headroom = m.leftOver().amount().max(ZERO);
        f.put(FactKey.INCOME, income); f.put(FactKey.CONSUMPTION, consumption);
        f.put(FactKey.NEEDS, m.needs().amount()); f.put(FactKey.WANTS, m.wants().amount());
        f.put(FactKey.WANTS_REFERENCE, income.multiply(new BigDecimal("0.40")).setScale(2, RoundingMode.HALF_UP));
        f.put(FactKey.SAVINGS_ALLOCATED, savings); f.put(FactKey.SUPPORTED_SAVINGS, supported);
        f.put(FactKey.SAVINGS_TARGET, target); f.put(FactKey.SAVINGS_SHORTFALL, target.subtract(supported).max(ZERO));
        f.put(FactKey.AVAILABLE_HEADROOM, headroom);
        f.put(FactKey.SPENDING_DEFICIT, consumption.subtract(income).max(ZERO));
        Part debt = part(score, "DEBT_PAYMENTS");
        if (debt.status().equals("NOT_APPLICABLE")) f.put(FactKey.UNMARKED_LOAN_BILLS, ZERO);
        if (debt.status().equals("SCORED")) f.put(FactKey.UNMARKED_LOAN_BILLS,
                debt.facts().get("target").subtract(debt.facts().get("credited")).max(ZERO));
        // Do not suggest extra allocations when tracked debt evidence is missing or a bill is unmarked.
        BigDecimal unmarked = f.get(FactKey.UNMARKED_LOAN_BILLS);
        if (income.signum() > 0 && unmarked != null && unmarked.signum() == 0) {
            f.put(FactKey.AFFORDABLE_SAVINGS, headroom.min(f.get(FactKey.SAVINGS_SHORTFALL)));
        }
        Part goals = part(score, "GOAL_PROGRESS");
        if (goals.status().equals("SCORED")) {
            f.put(FactKey.GOAL_TARGET, goals.facts().get("target"));
            f.put(FactKey.GOAL_CREDITED, goals.facts().get("credited"));
            f.put(FactKey.GOAL_REMAINING, goals.facts().get("target").subtract(goals.facts().get("credited")).max(ZERO));
        }
        Part emergency = part(score, "EMERGENCY_SAVINGS");
        if (emergency.status().equals("SCORED")) {
            BigDecimal reserve = emergency.facts().get("reserve");
            f.put(FactKey.EMERGENCY_RESERVE, reserve);
            for (String ratio : new String[] {"0.25", "0.5", "1", "3"}) {
                BigDecimal next = m.needs().amount().multiply(new BigDecimal(ratio)).setScale(2, RoundingMode.HALF_UP);
                if (next.compareTo(reserve) > 0) {
                    f.put(FactKey.EMERGENCY_NEXT_TARGET, next);
                    f.put(FactKey.EMERGENCY_GAP, next.subtract(reserve));
                    break;
                }
            }
        }
        ArrayList<String> labels = new ArrayList<>();
        if (m.needs().amount().signum() > 0) labels.add("NEED");
        if (m.wants().amount().signum() > 0) labels.add("WANT");
        if (savings.signum() > 0) labels.add("SAVINGS");
        return new FactSheet(m.month(), f, labels);
    }

    private static Part part(ScoreResponse score, String key) {
        return score.parts().stream().filter(p -> p.key().equals(key)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Missing D20 component"));
    }

    private static final BigDecimal HUNDRED = new BigDecimal("100");

    private static void addCoaching(EnumMap<FactKey, BigDecimal> f, Map<String, String> slots, MonthMetrics m,
                                    CoachingInputs c) {
        BigDecimal income = m.income().amount();
        BigDecimal wants = m.wants().amount();
        BigDecimal consumption = f.get(FactKey.CONSUMPTION);
        if (income.signum() > 0) {
            f.put(FactKey.WANTS_SHARE, percent(wants, income));
            f.put(FactKey.NEEDS_SHARE, percent(m.needs().amount(), income));
        }
        BigDecimal cutTotal = ZERO;
        FactKey[][] wantKeys = {
                {FactKey.TOP_WANT_1_SPEND, FactKey.TOP_WANT_1_AVERAGE, FactKey.TOP_WANT_1_CUT},
                {FactKey.TOP_WANT_2_SPEND, FactKey.TOP_WANT_2_AVERAGE, FactKey.TOP_WANT_2_CUT},
                {FactKey.TOP_WANT_3_SPEND, FactKey.TOP_WANT_3_AVERAGE, FactKey.TOP_WANT_3_CUT}};
        for (int i = 0; i < Math.min(3, c.wants().size()); i++) {
            CoachingInputs.Bucket b = c.wants().get(i);
            BigDecimal cut = suggestedCut(b);
            slots.put("TOP_WANT_" + (i + 1), b.label());
            f.put(wantKeys[i][0], b.spend());
            if (b.average().signum() > 0) f.put(wantKeys[i][1], b.average());
            f.put(wantKeys[i][2], cut);
            cutTotal = cutTotal.add(cut);
        }
        if (!c.wants().isEmpty()) f.put(FactKey.WANTS_CUT_TOTAL, cutTotal);
        FactKey[][] needKeys = {{FactKey.TOP_NEED_1_SPEND, FactKey.TOP_NEED_1_AVERAGE},
                {FactKey.TOP_NEED_2_SPEND, FactKey.TOP_NEED_2_AVERAGE}};
        for (int i = 0; i < Math.min(2, c.needs().size()); i++) {
            CoachingInputs.Bucket b = c.needs().get(i);
            slots.put("TOP_NEED_" + (i + 1), b.label());
            f.put(needKeys[i][0], b.spend());
            if (b.average().signum() > 0) f.put(needKeys[i][1], b.average());
        }
        BigDecimal timed = c.early().add(c.middle()).add(c.late());
        if (timed.signum() > 0) {
            f.put(FactKey.SPEND_EARLY, c.early());
            f.put(FactKey.SPEND_MIDDLE, c.middle());
            f.put(FactKey.SPEND_LATE, c.late());
            f.put(FactKey.EARLY_SPEND_SHARE, percent(c.early(), timed));
        }

        BigDecimal remaining = null;
        BigDecimal needed = null;
        CoachingInputs.Goal g = c.goal();
        if (g != null && g.target().compareTo(g.saved()) > 0) {
            remaining = g.target().subtract(g.saved());
            f.put(FactKey.FOCUS_GOAL_TARGET, g.target());
            f.put(FactKey.FOCUS_GOAL_SAVED, g.saved());
            f.put(FactKey.FOCUS_GOAL_REMAINING, remaining);
            if (g.targetDate() != null && !YearMonth.from(g.targetDate()).isBefore(YearMonth.parse(m.month()))) {
                long months = Math.max(1, ChronoUnit.MONTHS.between(YearMonth.parse(m.month()), YearMonth.from(g.targetDate())));
                f.put(FactKey.FOCUS_GOAL_MONTHS_LEFT, whole(BigDecimal.valueOf(months)));
                needed = remaining.divide(BigDecimal.valueOf(months), 2, RoundingMode.CEILING);
                f.put(FactKey.FOCUS_GOAL_MONTHLY_NEEDED, needed);
            }
            BigDecimal pace = g.recent().divide(new BigDecimal("3"), 2, RoundingMode.HALF_UP);
            f.put(FactKey.FOCUS_GOAL_MONTHLY_PACE, pace);
            if (pace.signum() > 0) f.put(FactKey.FOCUS_GOAL_MONTHS_AT_PACE, monthsToFinish(remaining, pace));
        }

        if (income.signum() > 0) {
            BigDecimal planNeeds = consumption.subtract(wants).max(ZERO);
            BigDecimal cap = wants.subtract(cutTotal).max(ZERO).min(
                    income.multiply(new BigDecimal("0.40")).setScale(2, RoundingMode.DOWN));
            BigDecimal free = income.subtract(planNeeds).subtract(cap).max(ZERO);
            BigDecimal transfer = needed == null ? free : needed.min(free);
            f.put(FactKey.PLAN_NEEDS, planNeeds);
            f.put(FactKey.PLAN_WANTS_CAP, cap);
            f.put(FactKey.PLAN_WEEKLY_WANTS, cap.divide(new BigDecimal("4"), 0, RoundingMode.DOWN).setScale(2));
            f.put(FactKey.PLAN_GOAL_TRANSFER, transfer);
            f.put(FactKey.PLAN_BUFFER, free.subtract(transfer));
            if (remaining != null && transfer.signum() > 0)
                f.put(FactKey.FOCUS_GOAL_MONTHS_WITH_PLAN, monthsToFinish(remaining, transfer));
        }
    }

    // ---------------------------------------------------------------- T80 coach V2

    private static final BigDecimal FLOOR = new BigDecimal("500.00");
    private static final int LOW_TRANSACTIONS = 10;
    private static final int LOW_DAYS = 5;

    /**
     * T80 facts plus the server-only signals the focus planner needs. Signals and category ids never reach the LLM.
     * checkIn: the current month up to {@code through}; otherwise a completed month.
     */
    public record Coached(FactSheet facts, boolean checkIn, boolean lowData, boolean goalReached,
                          Long topWantCategoryId, boolean emergencyFirstStep) {}

    /** T80.2–T80.4: every number is calculated here from aggregates, never by the LLM. */
    public static Coached coach(MonthMetrics m, ScoreResponse score, CoachingInputs c, LocalDate through,
                                boolean checkIn) {
        FactSheet base = base(m, score);
        EnumMap<FactKey, BigDecimal> f = new EnumMap<>(FactKey.class);
        f.putAll(base.facts());
        // V2 replaces the D58 savings ask and emergency step below.
        f.remove(FactKey.AFFORDABLE_SAVINGS);
        f.remove(FactKey.SAVINGS_TARGET);
        f.remove(FactKey.SAVINGS_SHORTFALL);
        f.remove(FactKey.EMERGENCY_NEXT_TARGET);
        f.remove(FactKey.EMERGENCY_GAP);
        Map<String, String> slots = new HashMap<>();
        CoachingInputs.History h = c.history();
        boolean usable = h.usable();
        BigDecimal income = m.income().amount();
        BigDecimal needs = m.needs().amount();
        BigDecimal wants = m.wants().amount();

        f.put(FactKey.RECORDED_TRANSACTIONS, count(h.transactions()));
        f.put(FactKey.RECORDED_DAYS, count(h.days()));
        f.put(FactKey.HISTORY_MONTHS, count(h.months()));
        boolean lowData = h.transactions() < LOW_TRANSACTIONS || h.days() < LOW_DAYS;

        if (income.signum() > 0) {
            f.put(FactKey.WANTS_SHARE, percent(wants, income));
            f.put(FactKey.NEEDS_SHARE, percent(needs, income));
        }

        // T80.3 smaller cuts based on the user's own history; slots below LKR 500 are dropped.
        FactKey[][] wantKeys = {
                {FactKey.TOP_WANT_1_SPEND, FactKey.TOP_WANT_1_AVERAGE, FactKey.TOP_WANT_1_CUT, FactKey.TOP_WANT_1_CUT_WEEKLY},
                {FactKey.TOP_WANT_2_SPEND, FactKey.TOP_WANT_2_AVERAGE, FactKey.TOP_WANT_2_CUT, FactKey.TOP_WANT_2_CUT_WEEKLY},
                {FactKey.TOP_WANT_3_SPEND, FactKey.TOP_WANT_3_AVERAGE, FactKey.TOP_WANT_3_CUT, FactKey.TOP_WANT_3_CUT_WEEKLY}};
        int weeksLeft = checkIn ? weeksLeft(through) : 0;
        BigDecimal cutTotal = ZERO;
        Long topCategory = null;
        int slot = 0;
        for (CoachingInputs.Bucket b : c.wants()) {
            if (slot == 3) break;
            BigDecimal cut = realisticCut(b, usable);
            if (cut.compareTo(FLOOR) < 0) continue;
            FactKey[] k = wantKeys[slot];
            slots.put("TOP_WANT_" + (slot + 1), b.label());
            f.put(k[0], b.spend());
            if (usable && b.average() != null && b.average().signum() > 0) f.put(k[1], b.average());
            f.put(k[2], cut);
            if (checkIn) {
                BigDecimal weekly = roundDown(cut.divide(BigDecimal.valueOf(weeksLeft), 2, RoundingMode.DOWN), 50);
                if (weekly.signum() > 0) f.put(k[3], weekly);
            }
            if (slot == 0) {
                BigDecimal budgetBase = checkIn ? (usable ? b.usualMonth() : null) : b.spend();
                if (budgetBase != null) {
                    BigDecimal budget = roundDown(budgetBase.subtract(cut), 100);
                    // Mid-month a budget below what is already spent cannot be kept, so none is offered.
                    if (budget.signum() > 0 && (!checkIn || budget.compareTo(b.spend()) > 0)) {
                        f.put(FactKey.TOP_WANT_1_BUDGET, budget);
                        topCategory = b.categoryId();
                    }
                }
            }
            cutTotal = cutTotal.add(cut);
            slot++;
        }
        if (slot > 0) f.put(FactKey.WANTS_CUT_TOTAL, cutTotal);

        FactKey[][] needKeys = {{FactKey.TOP_NEED_1_SPEND, FactKey.TOP_NEED_1_AVERAGE},
                {FactKey.TOP_NEED_2_SPEND, FactKey.TOP_NEED_2_AVERAGE}};
        for (int i = 0; i < Math.min(2, c.needs().size()); i++) {
            CoachingInputs.Bucket b = c.needs().get(i);
            slots.put("TOP_NEED_" + (i + 1), b.label());
            f.put(needKeys[i][0], b.spend());
            if (usable && b.average() != null && b.average().signum() > 0) f.put(needKeys[i][1], b.average());
        }

        BigDecimal timed = c.early().add(c.middle()).add(c.late());
        if (!checkIn && timed.signum() > 0) {
            f.put(FactKey.SPEND_EARLY, c.early());
            f.put(FactKey.SPEND_MIDDLE, c.middle());
            f.put(FactKey.SPEND_LATE, c.late());
            f.put(FactKey.EARLY_SPEND_SHARE, percent(c.early(), timed));
        }

        // T80.3 protected headroom: what is left after the rest of this month's usual needs.
        BigDecimal remainingNeeds = ZERO;
        if (usable) {
            f.put(FactKey.TYPICAL_MONTHLY_NEEDS, median(h.needsFull()));
            if (checkIn) {
                remainingNeeds = median(h.needsAfterDay());
                f.put(FactKey.EXPECTED_REMAINING_NEEDS, remainingNeeds);
            }
        }
        BigDecimal headroom = null;
        if (income.signum() > 0 && (!checkIn || usable)) {
            headroom = income.subtract(f.get(FactKey.CONSUMPTION)).subtract(f.get(FactKey.SAVINGS_ALLOCATED))
                    .subtract(remainingNeeds).max(ZERO);
            f.put(FactKey.PROTECTED_SAVINGS_HEADROOM, headroom);
        }
        BigDecimal unmarked = f.get(FactKey.UNMARKED_LOAN_BILLS);
        if (headroom != null && headroom.compareTo(FLOOR) >= 0 && unmarked != null && unmarked.signum() == 0) {
            BigDecimal target = income.multiply(new BigDecimal("0.05")).setScale(2, RoundingMode.HALF_UP).min(headroom);
            f.put(FactKey.SAVINGS_TARGET, target);
            f.put(FactKey.SAVINGS_SHORTFALL, target.subtract(f.get(FactKey.SUPPORTED_SAVINGS)).max(ZERO));
        }

        // Emergency step: against the larger of this period's needs and a typical month's needs.
        boolean firstStep = false;
        BigDecimal reserve = f.get(FactKey.EMERGENCY_RESERVE);
        BigDecimal needsBase = needs.max(f.getOrDefault(FactKey.TYPICAL_MONTHLY_NEEDS, ZERO));
        if (reserve != null && needsBase.signum() > 0) {
            for (String ratio : new String[] {"0.25", "0.5", "1", "3"}) {
                BigDecimal next = needsBase.multiply(new BigDecimal(ratio)).setScale(2, RoundingMode.HALF_UP);
                if (next.compareTo(reserve) > 0) {
                    f.put(FactKey.EMERGENCY_NEXT_TARGET, next);
                    f.put(FactKey.EMERGENCY_GAP, next.subtract(reserve));
                    f.put(FactKey.EMERGENCY_STEP_AMOUNT, next.subtract(reserve));
                    firstStep = "0.25".equals(ratio);
                    break;
                }
            }
        }

        // Goal facts; T80.4 progress and milestones.
        boolean reached = false;
        BigDecimal remaining = null;
        BigDecimal needed = null;
        CoachingInputs.Goal g = c.goal();
        if (g != null && g.target().signum() > 0) {
            BigDecimal progress = whole(g.saved().min(g.target()).multiply(HUNDRED)
                    .divide(g.target(), 0, RoundingMode.DOWN));
            f.put(FactKey.FOCUS_GOAL_TARGET, g.target());
            f.put(FactKey.FOCUS_GOAL_SAVED, g.saved());
            f.put(FactKey.FOCUS_GOAL_PROGRESS_PCT, progress);
            if (g.saved().compareTo(g.target()) >= 0) {
                reached = true;
            } else {
                remaining = g.target().subtract(g.saved());
                f.put(FactKey.FOCUS_GOAL_REMAINING, remaining);
                for (int milestone : new int[] {25, 50, 75, 100}) {
                    if (progress.intValue() < milestone) {
                        BigDecimal at = g.target().multiply(BigDecimal.valueOf(milestone))
                                .divide(HUNDRED, 2, RoundingMode.CEILING);
                        BigDecimal gap = at.subtract(g.saved());
                        if (gap.signum() > 0) {
                            f.put(FactKey.FOCUS_GOAL_NEXT_MILESTONE_PCT, whole(BigDecimal.valueOf(milestone)));
                            f.put(FactKey.FOCUS_GOAL_MILESTONE_GAP, gap);
                            break;
                        }
                    }
                }
                YearMonth month = YearMonth.parse(m.month());
                if (g.targetDate() != null && !YearMonth.from(g.targetDate()).isBefore(month)) {
                    long months = Math.max(1, ChronoUnit.MONTHS.between(month, YearMonth.from(g.targetDate())));
                    f.put(FactKey.FOCUS_GOAL_MONTHS_LEFT, whole(BigDecimal.valueOf(months)));
                    needed = remaining.divide(BigDecimal.valueOf(months), 2, RoundingMode.CEILING);
                    f.put(FactKey.FOCUS_GOAL_MONTHLY_NEEDED, needed);
                }
                BigDecimal pace = g.recent().divide(new BigDecimal("3"), 2, RoundingMode.HALF_UP);
                f.put(FactKey.FOCUS_GOAL_MONTHLY_PACE, pace);
                if (pace.signum() > 0) f.put(FactKey.FOCUS_GOAL_MONTHS_AT_PACE, monthsToFinish(remaining, pace));
            }
        }

        if (income.signum() > 0) {
            BigDecimal consumption = f.get(FactKey.CONSUMPTION);
            BigDecimal planNeeds = consumption.subtract(wants).max(ZERO);
            BigDecimal cap = wants.subtract(cutTotal).max(ZERO).min(
                    income.multiply(new BigDecimal("0.40")).setScale(2, RoundingMode.DOWN));
            BigDecimal free = income.subtract(planNeeds).subtract(cap).max(ZERO);
            BigDecimal transfer = needed == null ? free : needed.min(free);
            // Mid-month, money already spent is gone: never ask for more than the protected headroom.
            if (checkIn) transfer = headroom == null ? ZERO : transfer.min(headroom);
            if (remaining != null) transfer = transfer.min(remaining);
            f.put(FactKey.PLAN_NEEDS, planNeeds);
            f.put(FactKey.PLAN_WANTS_CAP, cap);
            f.put(FactKey.PLAN_WEEKLY_WANTS, cap.divide(new BigDecimal("4"), 0, RoundingMode.DOWN).setScale(2));
            f.put(FactKey.PLAN_GOAL_TRANSFER, transfer);
            f.put(FactKey.PLAN_BUFFER, free.subtract(transfer));
            if (remaining != null && transfer.signum() > 0)
                f.put(FactKey.FOCUS_GOAL_MONTHS_WITH_PLAN, monthsToFinish(remaining, transfer));
        }

        // T80.4 wins: only facts the server can check, never invented.
        if (usable) {
            BigDecimal usual = median(h.wantsToDay());
            BigDecimal below = usual.subtract(wants).max(ZERO);
            if (usual.signum() > 0 && below.signum() > 0) {
                BigDecimal pct = whole(below.multiply(HUNDRED).divide(usual, 0, RoundingMode.DOWN));
                if (pct.compareTo(new BigDecimal("5")) >= 0) {
                    f.put(FactKey.WANTS_BELOW_USUAL, below);
                    f.put(FactKey.WANTS_BELOW_USUAL_PCT, pct);
                }
            }
        }
        if (h.savingsStreak() >= 2) f.put(FactKey.SAVINGS_STREAK_MONTHS, count(h.savingsStreak()));

        return new Coached(new FactSheet(base.month(), f, base.categoryLabels(), slots), checkIn, lowData, reached,
                topCategory, firstStep && reserve != null);
    }

    /** T80.3: min(15% of spend, spend − lowest history month), or 10% without history; down to LKR 100. */
    static BigDecimal realisticCut(CoachingInputs.Bucket b, boolean history) {
        BigDecimal cut;
        if (history && b.lowest() != null) {
            cut = b.spend().multiply(new BigDecimal("0.15")).min(b.spend().subtract(b.lowest()));
        } else {
            cut = b.spend().multiply(new BigDecimal("0.10"));
        }
        return roundDown(cut.max(ZERO), 100);
    }

    /** Whole weeks left in the month counting today, at least one. */
    static int weeksLeft(LocalDate through) {
        int daysLeft = through.lengthOfMonth() - through.getDayOfMonth() + 1;
        return Math.max(1, (daysLeft + 6) / 7);
    }

    static BigDecimal median(List<BigDecimal> values) {
        if (values.isEmpty()) return ZERO;
        List<BigDecimal> sorted = values.stream().sorted().toList();
        int n = sorted.size();
        BigDecimal mid = n % 2 == 1 ? sorted.get(n / 2)
                : sorted.get(n / 2 - 1).add(sorted.get(n / 2)).divide(new BigDecimal("2"), 2, RoundingMode.DOWN);
        return mid.setScale(2, RoundingMode.DOWN);
    }

    private static BigDecimal roundDown(BigDecimal value, int step) {
        BigDecimal unit = BigDecimal.valueOf(step);
        return value.divide(unit, 0, RoundingMode.DOWN).multiply(unit).setScale(2);
    }

    private static BigDecimal count(int value) { return whole(BigDecimal.valueOf(value)); }

    /** A quarter of the category, or the excess over the usual average if larger, capped at half; whole rupees. */
    static BigDecimal suggestedCut(CoachingInputs.Bucket b) {
        BigDecimal quarter = b.spend().multiply(new BigDecimal("0.25"));
        BigDecimal excess = b.average().signum() > 0 ? b.spend().subtract(b.average()).max(ZERO) : ZERO;
        BigDecimal half = b.spend().multiply(new BigDecimal("0.5"));
        return quarter.max(excess).min(half).setScale(0, RoundingMode.HALF_UP)
                .min(half.setScale(0, RoundingMode.DOWN)).setScale(2);
    }

    private static BigDecimal monthsToFinish(BigDecimal remaining, BigDecimal perMonth) {
        return whole(remaining.divide(perMonth, 0, RoundingMode.CEILING));
    }

    private static BigDecimal percent(BigDecimal part, BigDecimal whole) {
        return whole(part.multiply(HUNDRED).divide(whole, 0, RoundingMode.HALF_UP));
    }

    private static BigDecimal whole(BigDecimal value) { return value.setScale(2, RoundingMode.UNNECESSARY); }
}
