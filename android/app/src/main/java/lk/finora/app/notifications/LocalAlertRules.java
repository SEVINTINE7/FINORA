package lk.finora.app.notifications;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * D88: which alerts the phone shows, from the last saved {@link Snapshot}. Same rules as the server's T34 job,
 * plus catch-up windows because Android may run the daily check late or skip a day while the phone sleeps.
 * Pure Java, so it is unit-tested without a device.
 */
public final class LocalAlertRules {
    public static final ZoneId COLOMBO = ZoneId.of("Asia/Colombo");
    /** The daily check runs at 09:00 Sri Lanka time. */
    public static final LocalTime DAILY_AT = LocalTime.of(9, 0);
    /** An unpaid bill alerts from 2 days before its due date until the due date. */
    public static final int BILL_DAYS_AHEAD = 2;
    /** An active goal alerts when its target date is 7 days away or less. */
    public static final int GOAL_DAYS_AHEAD = 7;
    /** The monthly advice reminder may still show on the 2nd or 3rd if the check on the 1st did not run. */
    public static final int ADVICE_LAST_DAY = 3;
    /** Shown-alert keys older than this are forgotten. */
    public static final int KEEP_SENT_DAYS = 62;

    private LocalAlertRules() {}

    /** What the phone remembers between checks: no names, amounts or merchants, only ids, states and dates. */
    public record Snapshot(boolean budget, boolean bill, boolean goal, List<BudgetState> budgets,
                           List<BillDue> bills, List<GoalDate> goals) {}

    public record BudgetState(long id, String month, String state) {}

    public record BillDue(long id, String month, String dueDate, boolean paid) {}

    public record GoalDate(long id, String targetDate, String status) {}

    /** One alert to show; {@code key} makes sure it shows only once. */
    public record Alert(String type, String key) {}

    /** Budget, bill and goal alerts that apply today, in that order. Turned-off types give nothing. */
    public static List<Alert> due(Snapshot snapshot, LocalDate today) {
        List<Alert> out = new ArrayList<>();
        if (snapshot == null) return out;
        String month = YearMonth.from(today).toString();
        if (snapshot.budget() && snapshot.budgets() != null) {
            for (BudgetState budget : snapshot.budgets()) {
                if (!month.equals(budget.month())) continue;
                if ("OVER".equals(budget.state())) {
                    out.add(new Alert("BUDGET_OVER", "BUDGET_OVER:" + budget.id() + ":" + month));
                } else if ("NEAR".equals(budget.state())) {
                    out.add(new Alert("BUDGET_NEAR", "BUDGET_NEAR:" + budget.id() + ":" + month));
                }
            }
        }
        if (snapshot.bill() && snapshot.bills() != null) {
            LocalDate last = today.plusDays(BILL_DAYS_AHEAD);
            for (BillDue bill : snapshot.bills()) {
                LocalDate due = date(bill.dueDate());
                if (!bill.paid() && due != null && !due.isBefore(today) && !due.isAfter(last)) {
                    out.add(new Alert("BILL_DUE", "BILL_DUE:" + bill.id() + ":" + bill.month()));
                }
            }
        }
        if (snapshot.goal() && snapshot.goals() != null) {
            LocalDate last = today.plusDays(GOAL_DAYS_AHEAD);
            for (GoalDate goal : snapshot.goals()) {
                LocalDate target = date(goal.targetDate());
                if ("ACTIVE".equals(goal.status()) && target != null && !target.isBefore(today) && !target.isAfter(last)) {
                    out.add(new Alert("GOAL_DATE_NEAR", "GOAL_DATE_NEAR:" + goal.id() + ":" + target));
                }
            }
        }
        return out;
    }

    /** D88: the month whose advice to remind about (the one that has just ended), or null after the 3rd. */
    public static YearMonth adviceMonth(LocalDate today) {
        return today.getDayOfMonth() <= ADVICE_LAST_DAY ? YearMonth.from(today).minusMonths(1) : null;
    }

    public static String adviceKey(YearMonth month) {
        return "ADVICE_READY:" + month;
    }

    /** Time from {@code now} until the next 09:00 in Sri Lanka (today's if it is still ahead). */
    public static Duration untilNextDaily(ZonedDateTime now) {
        ZonedDateTime local = now.withZoneSameInstant(COLOMBO);
        ZonedDateTime next = local.toLocalDate().atTime(DAILY_AT).atZone(COLOMBO);
        if (!next.isAfter(local)) next = next.plusDays(1);
        return Duration.between(local, next);
    }

    /** Shown keys (key → date shown) without the ones older than {@value #KEEP_SENT_DAYS} days. */
    public static Map<String, String> prune(Map<String, String> sent, LocalDate today) {
        Map<String, String> out = new LinkedHashMap<>();
        if (sent == null) return out;
        LocalDate oldest = today.minusDays(KEEP_SENT_DAYS);
        for (Map.Entry<String, String> entry : sent.entrySet()) {
            LocalDate shown = date(entry.getValue());
            if (shown != null && !shown.isBefore(oldest)) out.put(entry.getKey(), entry.getValue());
        }
        return out;
    }

    private static LocalDate date(String value) {
        if (value == null) return null;
        try {
            return LocalDate.parse(value);
        } catch (DateTimeParseException invalid) {
            return null;
        }
    }
}
