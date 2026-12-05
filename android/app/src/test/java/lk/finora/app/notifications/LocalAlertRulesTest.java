package lk.finora.app.notifications;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.time.Duration;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lk.finora.app.notifications.LocalAlertRules.Alert;
import lk.finora.app.notifications.LocalAlertRules.BillDue;
import lk.finora.app.notifications.LocalAlertRules.BudgetState;
import lk.finora.app.notifications.LocalAlertRules.GoalDate;
import lk.finora.app.notifications.LocalAlertRules.Snapshot;
import org.junit.Test;

/** D88: on-phone alert rules (same as the server's T34 job, with catch-up windows). */
public class LocalAlertRulesTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 6);

    private static List<String> keys(List<Alert> alerts) {
        return alerts.stream().map(Alert::key).toList();
    }

    @Test
    public void budgetsAlertOnlyForThisMonthNearOrOver() {
        Snapshot snapshot = new Snapshot(true, false, false, List.of(
                new BudgetState(1, "2026-12", "NEAR"), new BudgetState(2, "2026-12", "OVER"),
                new BudgetState(3, "2026-12", "OK"), new BudgetState(4, "2026-11", "OVER")), List.of(), List.of());
        List<Alert> alerts = LocalAlertRules.due(snapshot, TODAY);
        assertEquals(List.of("BUDGET_NEAR:1:2026-12", "BUDGET_OVER:2:2026-12"), keys(alerts));
        assertEquals("BUDGET_NEAR", alerts.get(0).type());
        assertEquals("BUDGET_OVER", alerts.get(1).type());
    }

    @Test
    public void unpaidBillsAlertFromTwoDaysBeforeUntilTheDueDate() {
        Snapshot snapshot = new Snapshot(false, true, false, List.of(), List.of(
                new BillDue(1, "2026-12", "2026-12-08", false),   // in 2 days
                new BillDue(2, "2026-12", "2026-12-06", false),   // today (missed check catch-up)
                new BillDue(3, "2026-12", "2026-12-09", false),   // 3 days: not yet
                new BillDue(4, "2026-12", "2026-12-05", false),   // already past
                new BillDue(5, "2026-12", "2026-12-07", true),    // paid
                new BillDue(6, "2026-12", null, false)), List.of());
        assertEquals(List.of("BILL_DUE:1:2026-12", "BILL_DUE:2:2026-12"), keys(LocalAlertRules.due(snapshot, TODAY)));
    }

    @Test
    public void billsEarlyNextMonthAlertAtTheEndOfThisMonth() {
        Snapshot snapshot = new Snapshot(false, true, false, List.of(),
                List.of(new BillDue(7, "2027-01", "2027-01-01", false)), List.of());
        assertEquals(List.of("BILL_DUE:7:2027-01"), keys(LocalAlertRules.due(snapshot, LocalDate.of(2026, 12, 30))));
    }

    @Test
    public void activeGoalsAlertWithinSevenDaysOfTheTargetDate() {
        Snapshot snapshot = new Snapshot(false, false, true, List.of(), List.of(), List.of(
                new GoalDate(1, "2026-12-13", "ACTIVE"), new GoalDate(2, "2026-12-14", "ACTIVE"),
                new GoalDate(3, "2026-12-10", "COMPLETED"), new GoalDate(4, "2026-12-05", "ACTIVE"),
                new GoalDate(5, null, "ACTIVE")));
        assertEquals(List.of("GOAL_DATE_NEAR:1:2026-12-13"), keys(LocalAlertRules.due(snapshot, TODAY)));
    }

    @Test
    public void typesTurnedOffInSettingsGiveNothing() {
        Snapshot snapshot = new Snapshot(false, false, false, List.of(new BudgetState(1, "2026-12", "OVER")),
                List.of(new BillDue(1, "2026-12", "2026-12-07", false)), List.of(new GoalDate(1, "2026-12-07", "ACTIVE")));
        assertTrue(LocalAlertRules.due(snapshot, TODAY).isEmpty());
        assertTrue(LocalAlertRules.due(null, TODAY).isEmpty());
    }

    @Test
    public void adviceReminderIsForTheMonthThatEndedOnTheFirstThreeDays() {
        assertEquals(YearMonth.of(2026, 11), LocalAlertRules.adviceMonth(LocalDate.of(2026, 12, 1)));
        assertEquals(YearMonth.of(2026, 12), LocalAlertRules.adviceMonth(LocalDate.of(2027, 1, 3)));
        assertNull(LocalAlertRules.adviceMonth(LocalDate.of(2026, 12, 4)));
        assertEquals("ADVICE_READY:2026-11", LocalAlertRules.adviceKey(YearMonth.of(2026, 11)));
    }

    @Test
    public void dailyCheckIsAtNineInSriLanka() {
        // 02:00 UTC = 07:30 Colombo → 1 h 30 min to 09:00
        assertEquals(Duration.ofMinutes(90), LocalAlertRules.untilNextDaily(
                ZonedDateTime.of(2026, 12, 6, 2, 0, 0, 0, ZoneOffset.UTC)));
        // 03:30 UTC = exactly 09:00 Colombo → tomorrow
        assertEquals(Duration.ofDays(1), LocalAlertRules.untilNextDaily(
                ZonedDateTime.of(2026, 12, 6, 3, 30, 0, 0, ZoneOffset.UTC)));
        // 31 Dec 22:00 Colombo → 1 Jan 09:00, across the year
        assertEquals(Duration.ofHours(11), LocalAlertRules.untilNextDaily(
                ZonedDateTime.of(2026, 12, 31, 16, 30, 0, 0, ZoneOffset.UTC)));
    }

    @Test
    public void shownKeysAreForgottenAfterSixtyTwoDays() {
        Map<String, String> sent = new LinkedHashMap<>();
        sent.put("old", "2026-10-04");
        sent.put("kept", "2026-10-05");
        sent.put("bad", "not a date");
        assertEquals(Map.of("kept", "2026-10-05"), LocalAlertRules.prune(sent, TODAY));
    }
}
