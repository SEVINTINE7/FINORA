package lk.finora.app.notifications;

import android.content.Context;
import androidx.annotation.NonNull;
import androidx.work.Worker;
import androidx.work.WorkerParameters;
import java.io.IOException;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Map;
import lk.finora.app.data.local.TokenStore;
import lk.finora.app.data.repo.AccountRepository.ProtectedRequests;
import lk.finora.app.notifications.LocalAlertRules.Alert;
import lk.finora.app.notifications.LocalAlertRules.Snapshot;

/** D88: one alert check. Online it refreshes the snapshot first; offline it uses the saved one. */
public final class LocalAlertWorker extends Worker {
    /** Input flag of the 09:00 daily run, which also shows the monthly advice reminder. */
    static final String DAILY = "daily";
    private static final Object LOCK = new Object();

    public LocalAlertWorker(@NonNull Context context, @NonNull WorkerParameters parameters) {
        super(context, parameters);
    }

    @NonNull
    @Override
    public Result doWork() {
        Context context = getApplicationContext();
        try {
            TokenStore.open(context);  // a fresh process started by WorkManager has not loaded the session yet
        } catch (Exception storageUnavailable) {
            return Result.success();
        }
        ProtectedRequests requests = ProtectedRequests.currentUser();
        if (requests == null) {
            LocalAlerts.forget(context);  // signed out (or not a USER): stop checking and drop saved data
            return Result.success();
        }
        LocalDate today = LocalDate.now(LocalAlertRules.COLOMBO);
        Snapshot snapshot;
        try {
            snapshot = LocalAlerts.fetch(requests, today);
            LocalAlerts.saveSnapshot(context, snapshot);
        } catch (IOException | RuntimeException offline) {
            snapshot = LocalAlerts.snapshot(context);
        }
        synchronized (LOCK) {
            Map<String, String> sent = LocalAlertRules.prune(LocalAlerts.sent(context), today);
            for (Alert alert : LocalAlertRules.due(snapshot, today)) {
                if (!sent.containsKey(alert.key()) && AlertNotifications.show(context, alert.type())) {
                    sent.put(alert.key(), today.toString());
                }
            }
            YearMonth ended = LocalAlertRules.adviceMonth(today);
            if (getInputData().getBoolean(DAILY, false) && ended != null) {
                String key = LocalAlertRules.adviceKey(ended);
                if (!sent.containsKey(key) && AlertNotifications.show(context, "ADVICE_READY")) {
                    sent.put(key, today.toString());
                }
            }
            LocalAlerts.saveSent(context, sent);
        }
        return Result.success();
    }
}
