package lk.finora.api.advice.ai;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Server-side aggregates for D58 goal coaching. Labels are built-in category names or "Other want"/"Other need";
 * the goal carries amounts and a date only, never its name. T80 adds {@link History} and, per bucket, the built-in
 * category id (for the budget button; it never reaches the LLM), the lowest history month and the usual full month.
 */
public record CoachingInputs(List<Bucket> wants, List<Bucket> needs, BigDecimal early, BigDecimal middle,
                             BigDecimal late, Goal goal, History history) {
    public CoachingInputs {
        wants = List.copyOf(wants);
        needs = List.copyOf(needs);
        if (history == null) history = History.none();
    }

    public CoachingInputs(List<Bucket> wants, List<Bucket> needs, BigDecimal early, BigDecimal middle,
                          BigDecimal late, Goal goal) {
        this(wants, needs, early, middle, late, goal, History.none());
    }

    /**
     * Spending in one category group this period and its usual amount. D58: average = the three months before.
     * T80: average and lowest cover the same part of the month in the history months; usualMonth is their
     * full-month average. categoryId is the built-in category, or null for the "Other" groups.
     */
    public record Bucket(String label, BigDecimal spend, BigDecimal average, Long categoryId, BigDecimal lowest,
                         BigDecimal usualMonth) {
        public Bucket(String label, BigDecimal spend, BigDecimal average) {
            this(label, spend, average, null, null, null);
        }
    }

    /** saved = contributions up to the period end; recent = contributions in the 3 months ending with the month. */
    public record Goal(BigDecimal target, BigDecimal saved, BigDecimal recent, LocalDate targetDate) {}

    /**
     * T80.2 counts for the period and, for each history month (an earlier month with at least ten transactions,
     * at most three), its NEEDS for the full month, its NEEDS after the cut-off day and its WANTS up to that day.
     * savingsStreak = consecutive completed months with savings allocated.
     */
    public record History(int transactions, int days, List<BigDecimal> needsFull, List<BigDecimal> needsAfterDay,
                          List<BigDecimal> wantsToDay, int savingsStreak) {
        public History {
            needsFull = List.copyOf(needsFull);
            needsAfterDay = List.copyOf(needsAfterDay);
            wantsToDay = List.copyOf(wantsToDay);
            if (needsFull.size() != needsAfterDay.size() || needsFull.size() != wantsToDay.size())
                throw new IllegalArgumentException("History months must align");
        }

        public int months() { return needsFull.size(); }

        /** Comparisons with "usual" need at least two history months (T80.2). */
        public boolean usable() { return months() >= 2; }

        public static History none() { return new History(0, 0, List.of(), List.of(), List.of(), 0); }
    }

    public static CoachingInputs none() {
        BigDecimal zero = new BigDecimal("0.00");
        return new CoachingInputs(List.of(), List.of(), zero, zero, zero, null);
    }
}
