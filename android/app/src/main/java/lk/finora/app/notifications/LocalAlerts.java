package lk.finora.app.notifications;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.SharedPreferences;
import androidx.work.Data;
import androidx.work.ExistingPeriodicWorkPolicy;
import androidx.work.ExistingWorkPolicy;
import androidx.work.OneTimeWorkRequest;
import androidx.work.PeriodicWorkRequest;
import androidx.work.WorkManager;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import java.io.IOException;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import lk.finora.app.data.api.BillDto;
import lk.finora.app.data.api.BudgetDto;
import lk.finora.app.data.api.GoalDto;
import lk.finora.app.data.repo.AccountRepository.ProtectedRequests;
import lk.finora.app.data.repo.AlertRepository;
import lk.finora.app.data.repo.BillRepository;
import lk.finora.app.data.repo.BudgetRepository;
import lk.finora.app.data.repo.GoalRepository;
import lk.finora.app.notifications.LocalAlertRules.BillDue;
import lk.finora.app.notifications.LocalAlertRules.BudgetState;
import lk.finora.app.notifications.LocalAlertRules.GoalDate;
import lk.finora.app.notifications.LocalAlertRules.Snapshot;
import okhttp3.Response;

/**
 * D88: alerts are scheduled on the phone (WorkManager), not pushed through Firebase. A daily check at 09:00 Sri
 * Lanka time, and a check each time Home opens, refresh a small snapshot from the API when online and use the
 * saved one when offline. WorkManager keeps the schedule across restarts.
 */
public final class LocalAlerts {
    static final String DAILY_WORK = "finora_daily_alerts";
    static final String CHECK_WORK = "finora_alert_check";
    private static final String PREFS = "finora_local_alerts";
    private static final String SNAPSHOT = "snapshot";
    private static final String SENT = "sent";
    private static final Gson GSON = new Gson();
    @SuppressLint("StaticFieldLeak")  // the application context only, which lives as long as the process
    private static volatile Context app;

    private LocalAlerts() {}

    /** Home of a signed-in USER: keeps the daily check scheduled and checks now (budgets after new records). */
    public static void start(Context context) {
        Context application = context.getApplicationContext();
        app = application;
        AlertNotifications.createChannel(application);
        WorkManager work = WorkManager.getInstance(application);
        PeriodicWorkRequest daily = new PeriodicWorkRequest.Builder(LocalAlertWorker.class, 1, TimeUnit.DAYS)
                .setInitialDelay(LocalAlertRules.untilNextDaily(ZonedDateTime.now()).toMillis(), TimeUnit.MILLISECONDS)
                .setInputData(new Data.Builder().putBoolean(LocalAlertWorker.DAILY, true).build())
                .build();
        work.enqueueUniquePeriodicWork(DAILY_WORK, ExistingPeriodicWorkPolicy.KEEP, daily);
        work.enqueueUniqueWork(CHECK_WORK, ExistingWorkPolicy.REPLACE,
                new OneTimeWorkRequest.Builder(LocalAlertWorker.class).build());
    }

    /** After sign-out: no more checks, and the saved snapshot and shown list are deleted. */
    public static void stop() {
        Context application = app;
        if (application != null) forget(application);
    }

    static void forget(Context context) {
        WorkManager work = WorkManager.getInstance(context);
        work.cancelUniqueWork(DAILY_WORK);
        work.cancelUniqueWork(CHECK_WORK);
        prefs(context).edit().clear().apply();
    }

    /** Reads the user's alert switches and what they need; throws when offline or signed out. */
    static Snapshot fetch(ProtectedRequests requests, LocalDate today) throws IOException {
        AlertRepository.Settings settings;
        try (Response response = new AlertRepository(requests).load().execute()) {
            settings = AlertRepository.settings(response);
        }
        List<BudgetState> budgets = new ArrayList<>();
        if (settings.budget) {
            try (Response response = new BudgetRepository(requests).list(YearMonth.from(today).toString()).execute()) {
                for (BudgetDto row : BudgetRepository.rows(response)) {
                    budgets.add(new BudgetState(row.id(), row.month(), row.state()));
                }
            }
        }
        List<BillDue> bills = new ArrayList<>();
        if (settings.bill) {
            // This month and next, so bills due early next month still alert while the phone is offline
            for (YearMonth month : List.of(YearMonth.from(today), YearMonth.from(today).plusMonths(1))) {
                try (Response response = new BillRepository(requests).list(month.toString()).execute()) {
                    for (BillDto row : BillRepository.rows(response)) {
                        bills.add(new BillDue(row.id(), row.month(), row.dueDate(), row.paid()));
                    }
                }
            }
        }
        List<GoalDate> goals = new ArrayList<>();
        if (settings.goal) {
            try (Response response = new GoalRepository(requests).list().execute()) {
                for (GoalDto row : GoalRepository.rows(response)) {
                    goals.add(new GoalDate(row.id(), row.targetDate(), row.status()));
                }
            }
        }
        return new Snapshot(settings.budget, settings.bill, settings.goal, budgets, bills, goals);
    }

    static Snapshot snapshot(Context context) {
        String json = prefs(context).getString(SNAPSHOT, null);
        try {
            return json == null ? null : GSON.fromJson(json, Snapshot.class);
        } catch (RuntimeException unreadable) {
            return null;
        }
    }

    static void saveSnapshot(Context context, Snapshot snapshot) {
        prefs(context).edit().putString(SNAPSHOT, GSON.toJson(snapshot)).apply();
    }

    static Map<String, String> sent(Context context) {
        String json = prefs(context).getString(SENT, null);
        try {
            Map<String, String> sent = json == null ? null
                    : GSON.fromJson(json, new TypeToken<LinkedHashMap<String, String>>() {}.getType());
            return sent == null ? new LinkedHashMap<>() : sent;
        } catch (RuntimeException unreadable) {
            return new LinkedHashMap<>();
        }
    }

    static void saveSent(Context context, Map<String, String> sent) {
        prefs(context).edit().putString(SENT, GSON.toJson(sent)).apply();
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
