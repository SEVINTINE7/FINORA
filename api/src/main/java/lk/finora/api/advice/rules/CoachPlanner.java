package lk.finora.api.advice.rules;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.annotation.JsonInclude;

import lk.finora.api.advice.ai.AdviceItem;
import lk.finora.api.advice.ai.FactKey;
import lk.finora.api.advice.ai.FactSheet;
import lk.finora.api.advice.ai.FactSheetFactory;

/**
 * T80.5: the server chooses one focus (first matching rule) and at most three more tips; WIN is added when a
 * verified win exists. Eligibility flags and ids stay on the server; the LLM only sees the facts and the drafts.
 */
public final class CoachPlanner {
    private static final BigDecimal FLOOR = new BigDecimal("500");
    private static final int MAX_OTHER = 3;
    /** D89: completed-month needs/wants overview tip. */
    public static final String OVERVIEW = "MONTH_OVERVIEW";

    private CoachPlanner() {}

    /** A pre-filled action for the focus card. Nothing is saved until the user confirms in the form. */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Button(String type, Long categoryId, Long goalId, BigDecimal amount) {
        public static Button budget(long categoryId, BigDecimal amount) { return new Button("SET_BUDGET", categoryId, null, amount); }
        public static Button goal(long goalId, BigDecimal amount) { return new Button("GOAL_TRANSFER", null, goalId, amount); }
    }

    public record Focus(String actionId, Button button) {}

    /** items: the focus first, then WIN (when eligible), then up to three tips. */
    public record Plan(FactSheet facts, boolean checkIn, boolean lowData, Focus focus, List<AdviceItem> items) {
        public Plan { items = List.copyOf(items); }
    }

    public static Plan plan(FactSheetFactory.Coached coached, Long goalId) {
        FactSheet f = coached.facts();
        boolean checkIn = coached.checkIn();
        if (coached.lowData()) {
            AdviceItem habit = RuleAdviceEngine.v2(f, "BUILD_RECORDING_HABIT", checkIn);
            return new Plan(f, checkIn, true, new Focus(habit.actionId(), null), List.of(habit));
        }
        BigDecimal income = value(f, FactKey.INCOME);
        BigDecimal headroom = f.facts().get(FactKey.PROTECTED_SAVINGS_HEADROOM);
        boolean roomToSave = headroom != null && headroom.compareTo(FLOOR) >= 0;
        boolean cuts = value(f, FactKey.WANTS_CUT_TOTAL).compareTo(FLOOR) >= 0;
        boolean goalOpen = f.facts().containsKey(FactKey.FOCUS_GOAL_REMAINING);
        BigDecimal pace = value(f, FactKey.FOCUS_GOAL_MONTHLY_PACE);
        BigDecimal monthsLeft = f.facts().get(FactKey.FOCUS_GOAL_MONTHS_LEFT);
        BigDecimal monthsAtPace = f.facts().get(FactKey.FOCUS_GOAL_MONTHS_AT_PACE);
        boolean goalBehind = goalOpen && (pace.signum() == 0
                || monthsLeft != null && monthsAtPace != null && monthsAtPace.compareTo(monthsLeft) > 0);

        List<String> order = new ArrayList<>();
        if (coached.goalReached()) order.add("GOAL_PLAN");                                          // 2
        if (income.signum() == 0) order.add("NEEDS_BEHAVIOUR");                                      // 3
        if (value(f, FactKey.NEEDS).compareTo(income) > 0) order.add("NEEDS_BEHAVIOUR");             // 4
        if (value(f, FactKey.CONSUMPTION).compareTo(income) > 0 && cuts) order.add("CUT_WANTS");     // 5
        if (coached.emergencyFirstStep() && roomToSave) order.add("BUILD_EMERGENCY_BUFFER");         // 6
        if (goalBehind) order.add("GOAL_PLAN");                                                      // 7
        if (cuts) order.add("CUT_WANTS");                                                            // 8
        if (roomToSave && goalOpen) order.add("SALARY_PLAN");                                        // 9
        if (value(f, FactKey.UNMARKED_LOAN_BILLS).signum() > 0) order.add("REVIEW_UNMARKED_LOAN_BILLS"); // 10
        // D89: a completed month always keeps a needs/wants picture; never the focus, never a cut.
        if (!checkIn && income.signum() > 0 && !order.contains("NEEDS_BEHAVIOUR") && !order.contains("CUT_WANTS"))
            order.add(OVERVIEW);
        // Extra tip after the ranked rules: money spent mostly early in a completed month.
        if (value(f, FactKey.EARLY_SPEND_SHARE).compareTo(new BigDecimal("50")) >= 0) order.add("SPENDING_PATTERN");

        Map<String, AdviceItem> built = new LinkedHashMap<>();
        for (String id : order) {
            if (built.containsKey(id)) continue;
            AdviceItem item = RuleAdviceEngine.v2(f, id, checkIn);
            if (item != null) built.put(id, item);
        }
        AdviceItem win = RuleAdviceEngine.v2(winFacts(f, coached.goalReached()), "WIN", checkIn);
        List<AdviceItem> items = new ArrayList<>();
        AdviceItem ranked = built.values().stream().filter(item -> !OVERVIEW.equals(item.actionId())).findFirst()
                .orElse(null);
        AdviceItem focus;
        if (ranked != null) {
            focus = ranked;
            items.add(focus);
            if (win != null) items.add(win);
        } else {
            // 11: nothing to fix: a verified win, or the fixed "keep going" item (the overview stays a tip).
            focus = win != null ? win : RuleAdviceEngine.v2(f, "KEEP_GOING", checkIn);
            items.add(focus);
        }
        built.values().stream().filter(item -> item != focus).limit(MAX_OTHER).forEach(items::add);
        return new Plan(f, checkIn, false, new Focus(focus.actionId(), button(coached, focus.actionId(), goalId)), items);
    }

    /** The goal-reached celebration is the focus, so WIN does not repeat it. */
    private static FactSheet winFacts(FactSheet f, boolean goalReached) {
        if (!goalReached) return f;
        var facts = new java.util.EnumMap<FactKey, BigDecimal>(FactKey.class);
        facts.putAll(f.facts());
        facts.remove(FactKey.FOCUS_GOAL_PROGRESS_PCT);
        return new FactSheet(f.month(), facts, f.categoryLabels(), f.slotLabels());
    }

    private static Button button(FactSheetFactory.Coached coached, String focus, Long goalId) {
        FactSheet f = coached.facts();
        if ("CUT_WANTS".equals(focus)) {
            BigDecimal budget = f.facts().get(FactKey.TOP_WANT_1_BUDGET);
            Long category = coached.topWantCategoryId();
            return budget != null && category != null ? Button.budget(category, budget) : null;
        }
        boolean goalStep = "SALARY_PLAN".equals(focus)
                || "GOAL_PLAN".equals(focus) && f.facts().containsKey(FactKey.FOCUS_GOAL_REMAINING);
        BigDecimal transfer = value(f, FactKey.PLAN_GOAL_TRANSFER);
        if (!goalStep || goalId == null || transfer.signum() <= 0) return null;
        BigDecimal gap = f.facts().get(FactKey.FOCUS_GOAL_MILESTONE_GAP);
        return Button.goal(goalId, gap != null && gap.compareTo(transfer) < 0 ? gap : transfer);
    }

    private static BigDecimal value(FactSheet f, FactKey key) { return f.facts().getOrDefault(key, BigDecimal.ZERO); }
}
