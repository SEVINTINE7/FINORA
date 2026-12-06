package lk.finora.app.ui.advice;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;

import lk.finora.app.R;
import lk.finora.app.data.repo.MonthlyRepository;
import lk.finora.app.data.repo.MonthlyRepository.Advice;
import lk.finora.app.data.repo.MonthlyRepository.Button;
import lk.finora.app.data.repo.MonthlyRepository.Fact;
import lk.finora.app.data.repo.MonthlyRepository.Item;

/** T66.2/D70/T80.7: pure Advice display rules, kept out of the activity for unit tests. */
public final class AdviceRules {
    private AdviceRules() {}

    /** Heading for a D58/T80 coaching section, or 0 for a catalogue item ("Next step"). */
    public static int section(String actionId) {
        Integer section = AdviceActivity.SECTIONS.get(actionId);
        return section == null ? 0 : section;
    }

    public static int icon(String actionId) {
        return switch (actionId) {
            case "GOAL_PLAN" -> R.drawable.finora_ic_target;
            case "CUT_WANTS", "REVIEW_HIGH_WANTS" -> R.drawable.finora_ic_cat_bag;
            case "NEEDS_BEHAVIOUR" -> R.drawable.finora_ic_cat_cart;
            case "SPENDING_PATTERN" -> R.drawable.finora_ic_sun;
            case "SALARY_PLAN" -> R.drawable.finora_ic_cat_salary;
            case "MONTH_OVERVIEW" -> R.drawable.finora_ic_wallet;
            case "BUILD_EMERGENCY_BUFFER", "SAVE_WITHIN_AVAILABLE_HEADROOM" -> R.drawable.finora_ic_cat_savings;
            case "WIN", "KEEP_GOING" -> R.drawable.finora_ic_star;
            default -> R.drawable.finora_ic_info;
        };
    }

    /** 0 = green (plans and wins), 1 = amber (wants and timing), 2 = blue (salary), 3 = neutral (other steps). */
    public static int tone(String actionId) {
        return switch (actionId) {
            case "GOAL_PLAN", "NEEDS_BEHAVIOUR", "BUILD_EMERGENCY_BUFFER", "SAVE_WITHIN_AVAILABLE_HEADROOM",
                 "WIN", "KEEP_GOING" -> 0;
            case "CUT_WANTS", "SPENDING_PATTERN", "REVIEW_HIGH_WANTS" -> 1;
            case "SALARY_PLAN" -> 2;
            default -> 3;
        };
    }

    /** The item's checked figures in order, each shown once (the same value and unit may repeat in the text). */
    public static List<Fact> distinct(List<Fact> numbers) {
        List<Fact> out = new ArrayList<>();
        for (Fact fact : numbers) {
            boolean seen = false;
            for (Fact kept : out) {
                if (kept.unit().equals(fact.unit()) && kept.value().compareTo(fact.value()) == 0) { seen = true; break; }
            }
            if (!seen) out.add(fact);
        }
        return out;
    }

    /** {@code 8.00} → {@code 8}; percent, month, count and day figures drop trailing zeros. */
    public static String plain(BigDecimal value) {
        return value.stripTrailingZeros().toPlainString();
    }

    /** String resource for a non-LKR figure, or 0 for LKR (shown with {@code Money.rupees}). */
    public static int unitLabel(String unit) {
        return switch (unit) {
            case "PERCENT" -> R.string.advice_unit_percent;
            case "MONTHS" -> R.string.advice_unit_months;
            case "COUNT" -> R.string.advice_unit_count;
            case "DAYS" -> R.string.advice_unit_days;
            default -> 0;
        };
    }

    // ------------------------------------------------------------------ T80.7

    /** Opens on the last completed month: the current month's advice is a check-in from the 15th. */
    public static YearMonth defaultMonth(LocalDate today) {
        return YearMonth.from(today).minusMonths(1);
    }

    /** T80.9/D87: refreshes allowed for any month (shown on the button as "n of 3 left"). */
    public static final int REFRESH_LIMIT = 3;

    /** T80.9/D87: only stored MONTHLY advice (a month that has ended) carries a refresh counter. */
    public static boolean refreshable(Advice advice) {
        return advice != null && "MONTHLY".equals(advice.kind()) && advice.id() != null
                && advice.refreshesLeft() != null;
    }

    public static boolean checkIn(Advice advice) {
        return advice != null && "CHECKIN".equals(advice.kind());
    }

    /** T80.9/D87 copy: a title, then each section as its heading and text, separated by blank lines. */
    public static String copyText(String title, List<String[]> sections) {
        StringBuilder out = new StringBuilder(title);
        for (String[] section : sections) {
            out.append("\n\n").append(section[0]).append('\n').append(section[1]);
        }
        return out.toString();
    }

    /** D87 Home pop-up: show only the server's notice for the month that has just ended. */
    public static boolean showNotice(MonthlyRepository.Notice notice, LocalDate today) {
        return notice != null && notice.show() && defaultMonth(today).toString().equals(notice.month());
    }

    public static boolean none(Advice advice) {
        return advice != null && "NONE".equals(advice.kind());
    }

    /** The focus card item: the server's focus id, or the first item from an older server. Null when empty. */
    public static Item focusItem(Advice advice) {
        if (advice == null || advice.items() == null || advice.items().isEmpty()) return null;
        if (advice.focus() != null) {
            for (Item item : advice.items()) if (item.actionId().equals(advice.focus().actionId())) return item;
        }
        return advice.items().get(0);
    }

    /** Everything after the focus, in server order, for "More tips". */
    public static List<Item> tips(Advice advice) {
        List<Item> out = new ArrayList<>();
        Item focus = focusItem(advice);
        if (focus == null) return out;
        for (Item item : advice.items()) if (item != focus) out.add(item);
        return out;
    }

    /** A focus button the app can act on, or null (unknown type, missing id or a non-positive amount). */
    public static Button button(Advice advice) {
        if (advice == null || advice.focus() == null || advice.focus().button() == null) return null;
        Button b = advice.focus().button();
        if (b.amount() == null || b.amount().signum() <= 0 || b.amount().scale() > 2) return null;
        if ("SET_BUDGET".equals(b.type()) && b.categoryId() != null && b.categoryId() > 0) return b;
        if ("GOAL_TRANSFER".equals(b.type()) && b.goalId() != null && b.goalId() > 0) return b;
        return null;
    }

    /** The amount as typed into the form fields: {@code 25500.00} → {@code 25500}, {@code 12.50} stays. */
    public static String formAmount(BigDecimal amount) {
        BigDecimal value = amount.setScale(2);
        return value.remainder(BigDecimal.ONE).signum() == 0 ? value.toBigInteger().toString() : value.toPlainString();
    }

    /** The Sinhala catalogue string for a T80 fixed item, or 0 to show the server's English text. */
    public static int localCatalogue(Item item) {
        List<String> keys = new ArrayList<>();
        for (Fact fact : item.numbers()) keys.add(fact.factKey());
        return switch (item.actionId()) {
            case "BUILD_RECORDING_HABIT" -> keys.equals(List.of("RECORDED_TRANSACTIONS")) ? R.string.advice_action_habit : 0;
            case "KEEP_GOING" -> keys.isEmpty() ? R.string.advice_action_keep_going : 0;
            case "BUILD_EMERGENCY_BUFFER" -> keys.equals(List.of("EMERGENCY_RESERVE", "EMERGENCY_STEP_AMOUNT"))
                    ? R.string.advice_action_reserve_step
                    : keys.equals(List.of("EMERGENCY_RESERVE", "EMERGENCY_STEP_AMOUNT", "SAVINGS_TARGET"))
                    ? R.string.advice_action_reserve_start : 0;
            case "REVIEW_UNMARKED_LOAN_BILLS" -> keys.equals(List.of("UNMARKED_LOAN_BILLS")) && !item.text().startsWith("Loan bills totaling")
                    ? R.string.advice_action_loan_v2 : 0;
            default -> 0;
        };
    }
}
