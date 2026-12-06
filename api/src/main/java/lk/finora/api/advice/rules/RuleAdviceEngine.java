package lk.finora.api.advice.rules;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import lk.finora.api.advice.ai.AdviceItem;
import lk.finora.api.advice.ai.AdviceItem.NumberFact;
import lk.finora.api.advice.ai.FactKey;
import lk.finora.api.advice.ai.FactSheet;

/** Approved T25 catalogue. Review actions never assert repayment verification or prescribe essential cuts. */
public final class RuleAdviceEngine {
    public static final Set<String> ACTIONS = Set.of("REVIEW_SPENDING_DEFICIT", "REVIEW_HIGH_WANTS",
            "REVIEW_UNMARKED_LOAN_BILLS", "BUILD_EMERGENCY_BUFFER", "REVIEW_GOAL_PROGRESS", "SAVE_WITHIN_AVAILABLE_HEADROOM");
    private RuleAdviceEngine() {}

    /** D58 goal-coaching sections, in display order. Their wording may be rewritten by the LLM; numbers may not. */
    public static final List<String> SECTIONS = List.of("GOAL_PLAN", "CUT_WANTS", "NEEDS_BEHAVIOUR",
            "SPENDING_PATTERN", "SALARY_PLAN", "WIN", "MONTH_OVERVIEW");

    /** T80 fixed catalogue items (copied exactly by the LLM). */
    public static final Set<String> V2_CATALOGUE = Set.of("BUILD_RECORDING_HABIT", "BUILD_EMERGENCY_BUFFER",
            "REVIEW_UNMARKED_LOAN_BILLS", "KEEP_GOING");

    public static List<AdviceItem> generate(FactSheet f) {
        List<AdviceItem> result = new ArrayList<>(coach(f));
        if (positive(f, FactKey.SPENDING_DEFICIT)) add(result, f, "REVIEW_SPENDING_DEFICIT",
                "Recorded spending exceeds recorded income by LKR %s. Review the shortfall while protecting essential costs.", FactKey.SPENDING_DEFICIT);
        if (positive(f, FactKey.INCOME) && value(f, FactKey.WANTS).compareTo(value(f, FactKey.INCOME).multiply(new BigDecimal("0.40"))) > 0) {
            add(result, f, "REVIEW_HIGH_WANTS", "Recorded wants are LKR %s; the rounded policy reference is LKR %s. Review optional spending.",
                    FactKey.WANTS, FactKey.WANTS_REFERENCE);
        }
        if (positive(f, FactKey.UNMARKED_LOAN_BILLS)) add(result, f, "REVIEW_UNMARKED_LOAN_BILLS",
                "Loan bills totaling LKR %s are not marked paid. Review their recorded status; markers do not verify payment.", FactKey.UNMARKED_LOAN_BILLS);
        if (positive(f, FactKey.EMERGENCY_GAP)) add(result, f, "BUILD_EMERGENCY_BUFFER",
                "Declared emergency reserves are LKR %s; the next reserve milestone is LKR %s. Build gradually after essentials and due payments.",
                FactKey.EMERGENCY_RESERVE, FactKey.EMERGENCY_NEXT_TARGET);
        if (positive(f, FactKey.GOAL_REMAINING)) add(result, f, "REVIEW_GOAL_PROGRESS",
                "Recorded goal allocations remain LKR %s below current targets. Review affordability before allocating more.", FactKey.GOAL_REMAINING);
        if (positive(f, FactKey.AFFORDABLE_SAVINGS)) add(result, f, "SAVE_WITHIN_AVAILABLE_HEADROOM",
                "Recorded headroom supports up to LKR %s toward the initial savings target. Confirm all essential costs and obligations first.", FactKey.AFFORDABLE_SAVINGS);
        return List.copyOf(result);
    }

    private static boolean positive(FactSheet f, FactKey k) { return value(f, k).signum() > 0; }
    private static BigDecimal value(FactSheet f, FactKey k) { return f.facts().getOrDefault(k, BigDecimal.ZERO); }
    private static void add(List<AdviceItem> out, FactSheet f, String id, String template, FactKey... keys) {
        List<NumberFact> numbers = new ArrayList<>();
        List<String> formatted = new ArrayList<>();
        for (FactKey key : keys) {
            if (!f.facts().containsKey(key)) return;
            BigDecimal n = f.facts().get(key).setScale(2, java.math.RoundingMode.UNNECESSARY);
            formatted.add(n.toPlainString());
            numbers.add(new NumberFact(key, n, key.unit(), f.month()));
        }
        out.add(new AdviceItem(id, String.format(java.util.Locale.ROOT, template, formatted.toArray()), numbers));
    }

    /** Rule-based coaching sections for the facts that exist; a section is omitted when its core fact is missing. */
    public static List<AdviceItem> coach(FactSheet f) {
        List<AdviceItem> out = new ArrayList<>();
        if (f.facts().containsKey(FactKey.FOCUS_GOAL_REMAINING)) {
            out.add(new Composer(f, "GOAL_PLAN")
                    .say("Your selected goal still needs LKR %s: LKR %s saved of LKR %s.",
                            FactKey.FOCUS_GOAL_REMAINING, FactKey.FOCUS_GOAL_SAVED, FactKey.FOCUS_GOAL_TARGET)
                    .say("To reach it by the target date in %s months, move LKR %s to it every month.",
                            FactKey.FOCUS_GOAL_MONTHS_LEFT, FactKey.FOCUS_GOAL_MONTHLY_NEEDED)
                    .say("Over the last three months you added LKR %s a month on average.", FactKey.FOCUS_GOAL_MONTHLY_PACE)
                    .say("At that pace it takes about %s months.", FactKey.FOCUS_GOAL_MONTHS_AT_PACE)
                    .say("With this month's salary plan below it takes about %s months.", FactKey.FOCUS_GOAL_MONTHS_WITH_PLAN)
                    .item());
        }
        if (f.facts().containsKey(FactKey.TOP_WANT_1_SPEND)) {
            Composer c = new Composer(f, "CUT_WANTS");
            FactKey[][] keys = {
                    {FactKey.TOP_WANT_1_SPEND, FactKey.TOP_WANT_1_AVERAGE, FactKey.TOP_WANT_1_CUT},
                    {FactKey.TOP_WANT_2_SPEND, FactKey.TOP_WANT_2_AVERAGE, FactKey.TOP_WANT_2_CUT},
                    {FactKey.TOP_WANT_3_SPEND, FactKey.TOP_WANT_3_AVERAGE, FactKey.TOP_WANT_3_CUT}};
            for (int i = 0; i < keys.length; i++) {
                String label = f.slotLabels().get("TOP_WANT_" + (i + 1));
                if (label == null || !f.facts().containsKey(keys[i][0])) continue;
                if (f.facts().containsKey(keys[i][1])) {
                    c.say(label + ": LKR %s this month against a usual LKR %s. Cut LKR %s.", keys[i]);
                } else {
                    c.say(label + ": LKR %s this month. Cut LKR %s.", keys[i][0], keys[i][2]);
                }
            }
            out.add(c.say("Together these cuts free LKR %s a month for your goal.", FactKey.WANTS_CUT_TOTAL)
                    .say("Wants took %s%% of your income.", FactKey.WANTS_SHARE).item());
        }
        if (f.facts().containsKey(FactKey.NEEDS_SHARE) && f.facts().containsKey(FactKey.TOP_NEED_1_SPEND)) {
            Composer c = new Composer(f, "NEEDS_BEHAVIOUR").say("Needs took %s%% of your income.", FactKey.NEEDS_SHARE);
            FactKey[][] keys = {{FactKey.TOP_NEED_1_SPEND, FactKey.TOP_NEED_1_AVERAGE},
                    {FactKey.TOP_NEED_2_SPEND, FactKey.TOP_NEED_2_AVERAGE}};
            for (int i = 0; i < keys.length; i++) {
                String label = f.slotLabels().get("TOP_NEED_" + (i + 1));
                if (label == null || !f.facts().containsKey(keys[i][0])) continue;
                if (f.facts().containsKey(keys[i][1])) c.say(label + " cost LKR %s against a usual LKR %s.", keys[i]);
                else c.say(label + " cost LKR %s.", keys[i][0]);
            }
            out.add(c.text("Pay needs first and do not cut essentials to save faster.").item());
        }
        if (f.facts().containsKey(FactKey.SPEND_EARLY)) {
            Composer c = new Composer(f, "SPENDING_PATTERN")
                    .say("You spent LKR %s in the first ten days, LKR %s in the middle and LKR %s in the last part of the month.",
                            FactKey.SPEND_EARLY, FactKey.SPEND_MIDDLE, FactKey.SPEND_LATE)
                    .say("That puts %s%% of the month's spending in the first ten days.", FactKey.EARLY_SPEND_SHARE);
            if (f.facts().get(FactKey.EARLY_SPEND_SHARE).compareTo(new BigDecimal("50")) >= 0)
                c.text("Spending is concentrated early in the month. Plan for bills before discretionary spending.");
            out.add(c.item());
        }
        if (f.facts().containsKey(FactKey.PLAN_NEEDS)) {
            Composer c = new Composer(f, "SALARY_PLAN");
            if (f.facts().get(FactKey.PLAN_GOAL_TRANSFER).signum() > 0)
                c.say("On payday, move LKR %s to your goal or savings first.", FactKey.PLAN_GOAL_TRANSFER);
            else
                c.text("Needs and the wants limit already use this month's income, so close that gap before saving more.");
            c.say("Keep LKR %s for needs and bills.", FactKey.PLAN_NEEDS)
                    .say("Limit wants to LKR %s, about LKR %s a week.", FactKey.PLAN_WANTS_CAP, FactKey.PLAN_WEEKLY_WANTS);
            if (f.facts().get(FactKey.PLAN_BUFFER).signum() > 0)
                c.say("Keep the remaining LKR %s as a buffer for surprises.", FactKey.PLAN_BUFFER);
            out.add(c.item());
        }
        return List.copyOf(out);
    }

    // ---------------------------------------------------------------- T80 coach V2 templates (EN)

    /** LKR 15,000 for whole rupees, LKR 30,333.34 otherwise; the verifier reads both as the fact value. */
    static String money(BigDecimal v) {
        java.text.DecimalFormat format = new java.text.DecimalFormat(v.stripTrailingZeros().scale() > 0 ? "#,##0.00" : "#,##0",
                java.text.DecimalFormatSymbols.getInstance(java.util.Locale.ROOT));
        format.setParseBigDecimal(true);
        return format.format(v);
    }

    /**
     * One V2 item in the supportive voice, or null when its facts are missing. Every digit is a fact; "you could"
     * and "try" wording; no blame words. checkIn: the current month so far; otherwise a completed month.
     */
    public static AdviceItem v2(FactSheet f, String id, boolean checkIn) {
        String when = checkIn ? "so far this month"
                : "in " + java.time.YearMonth.parse(f.month()).getMonth().getDisplayName(java.time.format.TextStyle.FULL,
                        java.util.Locale.ENGLISH);
        Composer c = new Composer(f, id, true);
        switch (id) {
            case "BUILD_RECORDING_HABIT" -> c.say("You have recorded %s transactions " + when + ".", FactKey.RECORDED_TRANSACTIONS)
                    .text("Adding each expense and income as it happens, for a couple of weeks, lets FINORA give you advice that fits your month.");
            case "KEEP_GOING" -> c.text("Nothing needs fixing right now.")
                    .text("Keep recording as you go, and your next advice will show what is working.");
            case "BUILD_EMERGENCY_BUFFER" -> {
                if (!c.has(FactKey.EMERGENCY_RESERVE, FactKey.EMERGENCY_STEP_AMOUNT)) return null;
                c.say("Your emergency fund is LKR %s.", FactKey.EMERGENCY_RESERVE)
                        .say("Adding LKR %s would reach your next safety step.", FactKey.EMERGENCY_STEP_AMOUNT)
                        .say("You could start with LKR %s this month, once your needs are covered.", FactKey.SAVINGS_TARGET);
            }
            case "REVIEW_UNMARKED_LOAN_BILLS" -> {
                if (!positive(f, FactKey.UNMARKED_LOAN_BILLS)) return null;
                c.say("Loan bills of LKR %s are not marked as paid yet.", FactKey.UNMARKED_LOAN_BILLS)
                        .text("If you have paid them, marking them paid keeps your plan accurate.");
            }
            case "GOAL_PLAN" -> {
                if (!c.has(FactKey.FOCUS_GOAL_TARGET, FactKey.FOCUS_GOAL_PROGRESS_PCT)) return null;
                if (!f.facts().containsKey(FactKey.FOCUS_GOAL_REMAINING)) {
                    c.say("You reached your goal of LKR %s.", FactKey.FOCUS_GOAL_TARGET)
                            .text("That took steady saving, well done.")
                            .text("When you are ready, you could choose your next goal and keep the same habit going.");
                    break;
                }
                c.say("You are %s%% of the way to your goal, with LKR %s saved.",
                        FactKey.FOCUS_GOAL_PROGRESS_PCT, FactKey.FOCUS_GOAL_SAVED);
                boolean plan = positive(f, FactKey.PLAN_GOAL_TRANSFER) && c.has(FactKey.FOCUS_GOAL_MONTHS_WITH_PLAN);
                if (plan) {
                    c.say("Moving LKR %s to it on payday would finish it in about %s months.",
                            FactKey.PLAN_GOAL_TRANSFER, FactKey.FOCUS_GOAL_MONTHS_WITH_PLAN);
                } else {
                    c.say("Adding LKR %s would take you to %s%%.", FactKey.FOCUS_GOAL_MILESTONE_GAP,
                            FactKey.FOCUS_GOAL_NEXT_MILESTONE_PCT);
                }
                if (c.has(FactKey.FOCUS_GOAL_MONTHS_LEFT, FactKey.FOCUS_GOAL_MONTHLY_NEEDED)) {
                    BigDecimal transfer = f.facts().get(FactKey.PLAN_GOAL_TRANSFER);
                    if (transfer != null && f.facts().get(FactKey.FOCUS_GOAL_MONTHLY_NEEDED).compareTo(transfer) <= 0) {
                        c.say("To finish by your target date in %s months, you could aim for LKR %s a month.",
                                FactKey.FOCUS_GOAL_MONTHS_LEFT, FactKey.FOCUS_GOAL_MONTHLY_NEEDED);
                    } else if (transfer != null) {
                        // Never present an unaffordable monthly amount as the plan (T80.3).
                        c.text("Your target date would need more than this plan allows, so you could move it later.");
                    }
                }
            }
            case "CUT_WANTS" -> {
                String label = f.slotLabels().get("TOP_WANT_1");
                if (label == null || !c.has(FactKey.TOP_WANT_1_SPEND, FactKey.TOP_WANT_1_CUT)) return null;
                c.say(label + " came to LKR %s " + when + ".", FactKey.TOP_WANT_1_SPEND);
                BigDecimal usual = f.facts().get(FactKey.TOP_WANT_1_AVERAGE);
                if (usual != null && f.facts().get(FactKey.TOP_WANT_1_SPEND).compareTo(usual) > 0) {
                    c.say(checkIn ? "By this point you usually spend about LKR %s." : "You usually spend about LKR %s.",
                            FactKey.TOP_WANT_1_AVERAGE);
                }
                if (checkIn && c.has(FactKey.TOP_WANT_1_CUT_WEEKLY)) {
                    c.say("Try spending about LKR %s less on it each week for the rest of the month.",
                            FactKey.TOP_WANT_1_CUT_WEEKLY);
                } else {
                    c.say("Trying LKR %s less on it next month would free that money for your plans.", FactKey.TOP_WANT_1_CUT);
                }
                if (c.has(FactKey.TOP_WANT_1_BUDGET)) {
                    c.say("A LKR %s budget for " + label + " could help you stick to it.", FactKey.TOP_WANT_1_BUDGET);
                }
            }
            case "NEEDS_BEHAVIOUR" -> {
                String label = f.slotLabels().get("TOP_NEED_1");
                if (!positive(f, FactKey.NEEDS)) return null;
                if (!positive(f, FactKey.INCOME)) {
                    c.say("Your needs came to LKR %s " + when + ", and no income is recorded yet.", FactKey.NEEDS);
                    if (label != null) c.say(label + " was the largest at LKR %s.", FactKey.TOP_NEED_1_SPEND);
                    c.text("Paying these first is the right call; adding your income when it arrives gives a fuller picture.");
                } else if (f.facts().get(FactKey.NEEDS).compareTo(f.facts().get(FactKey.INCOME)) > 0) {
                    c.say("Your needs came to LKR %s, more than the LKR %s income recorded " + when + ".",
                            FactKey.NEEDS, FactKey.INCOME);
                    if (label != null) c.say(label + " was the largest at LKR %s.", FactKey.TOP_NEED_1_SPEND);
                    c.text("For now, covering your needs comes first, so there is no saving step this month.");
                } else {
                    c.say("Needs took %s%% of your income " + when + ".", FactKey.NEEDS_SHARE);
                    if (label != null && c.has(FactKey.TOP_NEED_1_AVERAGE)) {
                        c.say(label + " cost LKR %s against a usual LKR %s.", FactKey.TOP_NEED_1_SPEND, FactKey.TOP_NEED_1_AVERAGE);
                    } else if (label != null) {
                        c.say(label + " cost LKR %s.", FactKey.TOP_NEED_1_SPEND);
                    }
                    c.text("Paying these first keeps the essentials safe.");
                }
            }
            case "MONTH_OVERVIEW" -> {
                // D89: a picture of the completed month only; no cut, no saving ask.
                if (checkIn || !positive(f, FactKey.INCOME) || !c.has(FactKey.NEEDS_SHARE, FactKey.WANTS_SHARE)) return null;
                boolean needs = positive(f, FactKey.NEEDS);
                boolean wants = positive(f, FactKey.WANTS);
                if (!needs && !wants) return null;
                if (needs && wants) {
                    c.say("Needs took %s%% of your income " + when + " (LKR %s) and wants took %s%% (LKR %s).",
                            FactKey.NEEDS_SHARE, FactKey.NEEDS, FactKey.WANTS_SHARE, FactKey.WANTS);
                } else if (needs) {
                    c.say("Needs took %s%% of your income " + when + " (LKR %s), with nothing recorded on wants.",
                            FactKey.NEEDS_SHARE, FactKey.NEEDS);
                } else {
                    c.say("Wants took %s%% of your income " + when + " (LKR %s).", FactKey.WANTS_SHARE, FactKey.WANTS);
                }
                String label = f.slotLabels().get("TOP_NEED_1");
                if (label != null) c.say(label + " was your largest need at LKR %s.", FactKey.TOP_NEED_1_SPEND);
                c.text("This is just a picture of where your money went, to compare with next month.");
            }
            case "SPENDING_PATTERN" -> {
                if (!c.has(FactKey.SPEND_EARLY, FactKey.EARLY_SPEND_SHARE)) return null;
                c.say("%s%% of your spending " + when + " happened in the first ten days (LKR %s).",
                                FactKey.EARLY_SPEND_SHARE, FactKey.SPEND_EARLY)
                        .text("Setting aside bill money on payday could make the end of the month easier.");
            }
            case "SALARY_PLAN" -> {
                if (!c.has(FactKey.PLAN_NEEDS, FactKey.PLAN_GOAL_TRANSFER, FactKey.PLAN_WEEKLY_WANTS)) return null;
                if (positive(f, FactKey.PLAN_GOAL_TRANSFER))
                    c.say("On payday, you could move LKR %s to your goal first.", FactKey.PLAN_GOAL_TRANSFER);
                c.say("Keep LKR %s for needs and bills, and try to keep wants to about LKR %s a week.",
                        FactKey.PLAN_NEEDS, FactKey.PLAN_WEEKLY_WANTS);
                if (positive(f, FactKey.PLAN_BUFFER)) c.say("The LKR %s left over is your cushion for surprises.", FactKey.PLAN_BUFFER);
            }
            case "WIN" -> {
                if (c.has(FactKey.WANTS_BELOW_USUAL, FactKey.WANTS_BELOW_USUAL_PCT)) {
                    c.say(checkIn ? "Your wants are LKR %s lower than usual at this point in the month (%s%% less)."
                                    : "Your wants were LKR %s lower than usual (%s%% less).",
                            FactKey.WANTS_BELOW_USUAL, FactKey.WANTS_BELOW_USUAL_PCT);
                }
                // Goal progress is a win from the first milestone (25%).
                if (c.has(FactKey.FOCUS_GOAL_REMAINING) && f.facts().getOrDefault(FactKey.FOCUS_GOAL_PROGRESS_PCT,
                        BigDecimal.ZERO).compareTo(new BigDecimal("25")) >= 0) {
                    c.say("You have already saved %s%% of your goal.", FactKey.FOCUS_GOAL_PROGRESS_PCT);
                }
                if (c.has(FactKey.SAVINGS_STREAK_MONTHS)) {
                    c.say("You have put money into savings %s months in a row.", FactKey.SAVINGS_STREAK_MONTHS);
                }
                if (c.empty()) return null;
                c.text("Nice work, keep it going.");
            }
            default -> { return null; }
        }
        return c.empty() ? null : c.item();
    }

    /** Builds one section from sentences; a sentence is skipped when one of its facts is missing. */
    private static final class Composer {
        private final FactSheet f;
        private final String id;
        private final StringBuilder text = new StringBuilder();
        private final List<NumberFact> numbers = new ArrayList<>();

        private final boolean grouped;
        private int sentences;

        Composer(FactSheet f, String id) { this(f, id, false); }

        /** grouped: T80 style, LKR 15,000 or LKR 30,333.34. */
        Composer(FactSheet f, String id, boolean grouped) { this.f = f; this.id = id; this.grouped = grouped; }

        boolean has(FactKey... keys) {
            for (FactKey key : keys) if (!f.facts().containsKey(key)) return false;
            return true;
        }

        int sentences() { return sentences; }

        Composer say(String template, FactKey... keys) {
            Object[] shown = new Object[keys.length];
            for (int i = 0; i < keys.length; i++) {
                BigDecimal v = f.facts().get(keys[i]);
                if (v == null) return this;
                shown[i] = !"LKR".equals(keys[i].unit()) ? v.stripTrailingZeros().toPlainString()
                        : grouped ? money(v) : v.setScale(2).toPlainString();
            }
            for (FactKey key : keys) numbers.add(new NumberFact(key, f.facts().get(key).setScale(2), key.unit(), f.month()));
            return text(String.format(java.util.Locale.ROOT, template, shown));
        }

        Composer text(String sentence) {
            if (!text.isEmpty()) text.append(' ');
            text.append(sentence);
            sentences++;
            return this;
        }

        boolean empty() { return text.isEmpty(); }

        AdviceItem item() { return new AdviceItem(id, text.toString(), numbers); }
    }
}
