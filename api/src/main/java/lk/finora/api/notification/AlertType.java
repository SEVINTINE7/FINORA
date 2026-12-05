package lk.finora.api.notification;

/** T34.2 alert events. The push carries only this name; the app shows a fixed message with no amounts. */
public enum AlertType {
    BUDGET_NEAR,
    BUDGET_OVER,
    BILL_DUE,
    GOAL_DATE_NEAR,
    /** T80.9/D87: last month's advice can be opened. Stored once per user and month (period = YYYY-MM). */
    ADVICE_READY,
    /** T79: staff wrote in the user's support request. Sent directly, never stored in alert_events. */
    SUPPORT_REPLY
}
