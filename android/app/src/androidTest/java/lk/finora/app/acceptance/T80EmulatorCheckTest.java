package lk.finora.app.acceptance;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry;
import androidx.test.runner.lifecycle.Stage;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.math.BigDecimal;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Predicate;

import lk.finora.app.R;
import lk.finora.app.data.local.TokenStore;
import lk.finora.app.ui.FormChoices;
import lk.finora.app.ui.advice.AdviceActivity;
import lk.finora.app.ui.advice.AdviceRules;
import lk.finora.app.ui.budgets.BudgetFormActivity;
import lk.finora.app.ui.goals.GoalDetailActivity;

/**
 * T80 emulator check against a local dev API and three disposable synthetic accounts seeded by
 * {@code scripts/t80_seed_advice_fixtures.py} (credentials arrive in the app's private file {@code t80-session-input},
 * deleted on read). Phase {@code monthly} (real clock): completed month with a SET_BUDGET focus button, the current
 * month before the 15th ({@code NONE}), a GOAL_TRANSFER button and a low-data user. Phase {@code checkin} (API started
 * with {@code T80CheckInServer}, advice clock fixed after the 15th of the target month): the target month as a
 * check-in. Each screen is compared with the API's own answer for the same account. The buttons only open forms;
 * nothing is saved. Never runs by default.
 */
@RunWith(AndroidJUnit4.class)
public final class T80EmulatorCheckTest {
    private static final String API = "http://127.0.0.1:8080";

    @Test public void adviceTimingFocusAndButtons() throws Exception {
        var args = InstrumentationRegistry.getArguments();
        assumeTrue("Explicit T80 run only", "true".equals(args.getString("finoraT80Check")));
        assertTrue("Emulator only", "ranchu".equals(Build.HARDWARE) || "goldfish".equals(Build.HARDWARE));
        String phase = args.getString("finoraT80Phase", "monthly");
        String target = args.getString("finoraT80Month");
        String current = args.getString("finoraT80Current");
        assertNotNull("finoraT80Month required", target);
        var instrumentation = InstrumentationRegistry.getInstrumentation();
        Context app = instrumentation.getTargetContext();
        List<String> lines = new ArrayList<>();
        try (var input = new BufferedReader(new InputStreamReader(app.openFileInput("t80-session-input"),
                StandardCharsets.UTF_8))) {
            for (String line; (line = input.readLine()) != null; ) lines.add(line);
        } finally {
            app.deleteFile("t80-session-input");
        }
        assertEquals("three accounts expected", 6, lines.size());
        var tokens = TokenStore.open(app);
        // An existing emulator session is kept in memory only and put back afterwards.
        TokenStore.Session prior = tokens.session();
        instrumentation.runOnMainSync(() -> T62ScreenshotTest.setLocales(app, "en"));
        File out = app.getExternalFilesDir("t80");
        assertNotNull(out);
        try {
            if ("checkin".equals(phase)) {
                String token = signIn(tokens, lines.get(0), lines.get(1));
                checkIn(out, token, target, args.getString("finoraT80Today"));
            } else {
                String token = signIn(tokens, lines.get(0), lines.get(1));
                completedMonthBudget(out, token, target);
                beforeCheckIn(out, token, current);
                token = signIn(tokens, lines.get(2), lines.get(3));
                goalTransfer(out, token, target);
                token = signIn(tokens, lines.get(4), lines.get(5));
                lowData(out, token, target);
            }
        } finally {
            var session = tokens.session();
            if (session != null) tokens.clear(session);
            if (prior != null) tokens.save(prior.access, prior.refresh, prior.role, prior.language);
            instrumentation.runOnMainSync(() -> T62ScreenshotTest.setLocales(app, ""));
        }
    }

    // ------------------------------------------------------------------ scenarios

    private void completedMonthBudget(File out, String token, String month) throws Exception {
        JSONObject api = get("/api/v1/advice?month=" + month + "&mode=V1", token);
        assertEquals("MONTHLY", api.getString("kind"));
        assertEquals(LocalDate.parse(month + "-01").withDayOfMonth(LocalDate.parse(month + "-01").lengthOfMonth()).toString(),
                api.getString("dataThrough"));
        JSONObject button = api.getJSONObject("focus").getJSONObject("button");
        assertEquals("SET_BUDGET", button.getString("type"));
        String category = categoryName(token, button.getLong("categoryId"));
        try (var screen = open(month)) {
            showsFocus(screen, api, "coach-monthly");
            screen.onActivity(a -> {
                assertEquals(a.getString(R.string.advice_button_budget), text(a, R.id.advice_focus_action));
                a.findViewById(R.id.advice_focus_action).performClick();
            });
            BudgetFormActivity form = resumed(BudgetFormActivity.class,
                    f -> ((EditText) f.findViewById(R.id.budget_limit)).getText().length() > 0);
            run(() -> {
                assertEquals(AdviceRules.formAmount(new BigDecimal(button.getString("amount"))),
                        ((EditText) form.findViewById(R.id.budget_limit)).getText().toString());
                FormChoices kind = form.findViewById(R.id.form_kind);
                assertEquals(category, String.valueOf(kind.getSelectedItem()));
                T62ScreenshotTest.capture(form, new File(out, "coach-budget-form.png"));
                form.finish();   // never saved
            });
            log("PASS completed month: focus " + api.getJSONObject("focus").getString("actionId")
                    + ", Set this budget opens " + category + " with " + button.getString("amount"));
        }
    }

    private void beforeCheckIn(File out, String token, String month) throws Exception {
        JSONObject api = get("/api/v1/advice?month=" + month + "&mode=V1", token);
        assertEquals("NONE", api.getString("kind"));
        assertEquals(0, api.getJSONArray("items").length());
        String from = api.getString("checkInFrom");
        try (var screen = open(month)) {
            await(screen, a -> a.findViewById(R.id.advice_empty).getVisibility() == View.VISIBLE, "NONE shown");
            screen.onActivity(a -> {
                assertEquals(a.getString(R.string.advice_month_ongoing, day(from)), text(a, R.id.advice_empty));
                assertEquals(View.GONE, a.findViewById(R.id.advice_focus_heading).getVisibility());
                assertEquals(View.GONE, a.findViewById(R.id.advice_rating_card).getVisibility());
                T62ScreenshotTest.capture(a, new File(out, "coach-none.png"));
            });
            log("PASS current month before the 15th: NONE, check-in from " + from);
        }
    }

    private void goalTransfer(File out, String token, String month) throws Exception {
        JSONArray goals = getArray("/api/v1/goals", token);
        assertEquals(1, goals.length());
        long goalId = goals.getJSONObject(0).getLong("id");
        JSONObject api = get("/api/v1/advice?month=" + month + "&mode=V1&goalId=" + goalId, token);
        JSONObject button = api.getJSONObject("focus").getJSONObject("button");
        assertEquals("GOAL_TRANSFER", button.getString("type"));
        assertEquals(goalId, button.getLong("goalId"));
        try (var screen = open(month)) {
            showsFocus(screen, api, "goal-monthly");
            screen.onActivity(a -> {
                assertEquals(a.getString(R.string.advice_button_goal,
                        lk.finora.app.ui.Money.rupees(a, new BigDecimal(button.optString("amount")))),
                        text(a, R.id.advice_focus_action));
                a.findViewById(R.id.advice_focus_action).performClick();
            });
            GoalDetailActivity detail = resumed(GoalDetailActivity.class,
                    g -> ((TextView) g.findViewById(R.id.goal_name)).getText().length() > 0);
            run(() -> {
                assertEquals(AdviceRules.formAmount(new BigDecimal(button.getString("amount"))),
                        ((EditText) detail.findViewById(R.id.contribution_amount)).getText().toString());
                T62ScreenshotTest.capture(detail, new File(out, "goal-contribution-form.png"));
                detail.finish();   // never saved
            });
            log("PASS goal: focus " + api.getJSONObject("focus").getString("actionId")
                    + ", Move button opens the goal with " + button.getString("amount"));
        }
    }

    private void lowData(File out, String token, String month) throws Exception {
        JSONObject api = get("/api/v1/advice?month=" + month + "&mode=V1", token);
        assertEquals("BUILD_RECORDING_HABIT", api.getJSONObject("focus").getString("actionId"));
        assertTrue(api.getJSONObject("focus").isNull("button"));
        assertEquals(1, api.getJSONArray("items").length());
        try (var screen = open(month)) {
            await(screen, a -> ((ViewGroup) a.findViewById(R.id.advice_focus)).getChildCount() > 0, "low-data focus");
            screen.onActivity(a -> {
                View card = ((ViewGroup) a.findViewById(R.id.advice_focus)).getChildAt(0);
                String shown = ((TextView) card.findViewById(R.id.advice_item_text)).getText().toString();
                assertTrue(shown, shown.contains("3"));
                assertEquals(View.GONE, a.findViewById(R.id.advice_focus_action).getVisibility());
                assertEquals(View.GONE, a.findViewById(R.id.advice_more).getVisibility());
                T62ScreenshotTest.capture(a, new File(out, "low-data.png"));
            });
            log("PASS low data: BUILD_RECORDING_HABIT only, no button, no More tips");
        }
    }

    private void checkIn(File out, String token, String month, String today) throws Exception {
        JSONObject api = get("/api/v1/advice?month=" + month + "&mode=V1", token);
        assertEquals("CHECKIN", api.getString("kind"));
        if (today != null) assertEquals(today, api.getString("dataThrough"));
        try (var screen = open(month)) {
            showsFocus(screen, api, "coach-checkin");
            log("PASS check-in: focus " + api.getJSONObject("focus").getString("actionId") + ", data through "
                    + api.getString("dataThrough") + ", button "
                    + (api.getJSONObject("focus").isNull("button") ? "none" : "shown"));
        }
    }

    /** The focus card shows the API's first item, the tips wait under "More tips", and the footer names the date. */
    private void showsFocus(ActivityScenario<AdviceActivity> screen, JSONObject api, String tag) throws Exception {
        JSONArray items = api.getJSONArray("items");
        String focusText = items.getJSONObject(0).getString("text");
        String through = api.getString("dataThrough");
        File out = InstrumentationRegistry.getInstrumentation().getTargetContext().getExternalFilesDir("t80");
        await(screen, a -> ((ViewGroup) a.findViewById(R.id.advice_focus)).getChildCount() > 0, tag + " focus");
        screen.onActivity(a -> {
            View card = ((ViewGroup) a.findViewById(R.id.advice_focus)).getChildAt(0);
            assertEquals(focusText, ((TextView) card.findViewById(R.id.advice_item_text)).getText().toString());
            assertEquals(a.getString(R.string.advice_based_on, day(through)), text(a, R.id.advice_data_through));
            ViewGroup tips = a.findViewById(R.id.advice_items);
            assertEquals(View.GONE, tips.getVisibility());
            assertEquals(items.length() - 1, tips.getChildCount());
            T62ScreenshotTest.capture(a, new File(out, tag + ".png"));
            if (items.length() > 1) {
                assertEquals(a.getString(R.string.advice_more_tips), text(a, R.id.advice_more));
                a.findViewById(R.id.advice_more).performClick();
            }
        });
        T62ScreenshotTest.settle();
        screen.onActivity(a -> {
            if (items.length() > 1) {
                assertEquals(View.VISIBLE, a.findViewById(R.id.advice_items).getVisibility());
                assertEquals(a.getString(R.string.advice_fewer_tips), text(a, R.id.advice_more));
                a.findViewById(R.id.advice_more).performClick();   // back to the focus view for the button
            }
        });
        T62ScreenshotTest.settle();
    }

    // ------------------------------------------------------------------ helpers

    private static ActivityScenario<AdviceActivity> open(String month) {
        var app = InstrumentationRegistry.getInstrumentation().getTargetContext();
        return ActivityScenario.launch(new Intent(app, AdviceActivity.class).putExtra(AdviceActivity.MONTH, month));
    }

    private static String signIn(TokenStore tokens, String email, String password) throws Exception {
        var prior = tokens.session();
        if (prior != null) assertTrue(tokens.clear(prior));
        JSONObject login = T62ScreenshotTest.login(email, password);
        tokens.save(login.getString("accessToken"), login.getString("refreshToken"), "USER", "EN");
        return login.getString("accessToken");
    }

    private static String day(String iso) {
        return LocalDate.parse(iso).format(DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH));
    }

    private static String text(Activity a, int id) {
        return ((TextView) a.findViewById(id)).getText().toString();
    }

    private static String categoryName(String token, long id) throws Exception {
        JSONArray all = getArray("/api/v1/categories", token);
        for (int i = 0; i < all.length(); i++) {
            if (all.getJSONObject(i).getLong("id") == id) return all.getJSONObject(i).getString("name");
        }
        throw new AssertionError("category not visible: " + id);
    }

    private static <A extends Activity> void await(ActivityScenario<A> scenario, Predicate<A> ready, String name) {
        long end = SystemClock.uptimeMillis() + 60_000;
        var done = new java.util.concurrent.atomic.AtomicBoolean();
        while (SystemClock.uptimeMillis() < end) {
            scenario.onActivity(activity -> done.set(ready.test(activity)));
            if (done.get()) break;
            SystemClock.sleep(400);
        }
        assertTrue(name, done.get());
        T62ScreenshotTest.settle();
    }

    /** The activity of this type in RESUMED once it satisfies the condition (its data loads asynchronously). */
    @SuppressWarnings("unchecked")
    private static <A extends Activity> A resumed(Class<A> type, Predicate<A> ready) {
        long end = SystemClock.uptimeMillis() + 60_000;
        AtomicReference<A> found = new AtomicReference<>();
        while (SystemClock.uptimeMillis() < end && found.get() == null) {
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
                for (Activity a : ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)) {
                    if (type.isInstance(a) && ready.test((A) a)) found.set((A) a);
                }
            });
            if (found.get() == null) SystemClock.sleep(400);
        }
        assertNotNull(type.getSimpleName() + " opened and filled", found.get());
        T62ScreenshotTest.settle();
        return found.get();
    }

    private interface Check { void run() throws Exception; }

    private static void run(Check check) {
        AtomicReference<Throwable> failure = new AtomicReference<>();
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            try { check.run(); } catch (Throwable t) { failure.set(t); }
        });
        if (failure.get() instanceof AssertionError e) throw e;
        if (failure.get() != null) throw new AssertionError(failure.get());
    }

    private static String fetch(String path, String token) throws Exception {
        var connection = (HttpURLConnection) new URL(API + path).openConnection();
        connection.setRequestProperty("Authorization", "Bearer " + token);
        connection.setReadTimeout(90_000);
        assertEquals(path, 200, connection.getResponseCode());
        try (var stream = connection.getInputStream()) {
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static JSONObject get(String path, String token) throws Exception { return new JSONObject(fetch(path, token)); }

    private static JSONArray getArray(String path, String token) throws Exception { return new JSONArray(fetch(path, token)); }

    private static void log(String line) { android.util.Log.i("FinoraT80", line); }
}
