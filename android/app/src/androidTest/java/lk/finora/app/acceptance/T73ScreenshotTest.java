package lk.finora.app.acceptance;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.SystemClock;
import android.view.View;
import android.widget.EditText;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatDelegate;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import lk.finora.app.BuildConfig;
import lk.finora.app.R;
import lk.finora.app.data.api.PlanningTransportFixture;
import lk.finora.app.data.local.TokenStore;
import lk.finora.app.ui.advice.AdviceActivity;
import lk.finora.app.ui.common.LoadingPlan;
import lk.finora.app.ui.admin.AdminDirectoryActivity;
import lk.finora.app.ui.history.HistoryActivity;
import lk.finora.app.ui.importer.CsvImportActivity;
import lk.finora.app.ui.insights.InsightsActivity;
import lk.finora.app.ui.login.LoginActivity;
import lk.finora.app.ui.support.SupportActivity;
import okhttp3.Protocol;
import okhttp3.Response;
import okhttp3.ResponseBody;

/**
 * T73 review run: the shared loading view on Advice (staged messages, then rule-based advice with no error line),
 * Insights, History, CSV preview, the Staff and Admin lists, and the Sign in button. A local fixture holds every
 * request open, so nothing reaches a server; sessions are throwaway local tokens and the file is made up.
 * Role per run: {@code finoraT73Role} USER, STAFF, ADMIN or LOGIN. Never runs by default.
 */
@RunWith(AndroidJUnit4.class)
public final class T73ScreenshotTest {
    private static final String RULE_ADVICE = "{\"month\":\"%s\",\"id\":7,\"source\":\"RULE\",\"verified\":false,"
            + "\"items\":[{\"actionId\":\"REVIEW_SPENDING_DEFICIT\",\"text\":\"Synthetic rule-based advice.\","
            + "\"numbers\":[]}],\"rating\":null}";

    @Test public void loadingStates() throws Exception {
        var args = InstrumentationRegistry.getArguments();
        assumeTrue("Explicit T73 run only", "true".equals(args.getString("finoraT73Shots")));
        assertEquals("http://127.0.0.1:8080/", BuildConfig.API_BASE_URL);
        var instrumentation = InstrumentationRegistry.getInstrumentation();
        var app = instrumentation.getTargetContext();
        String role = args.getString("finoraT73Role", "USER");
        String language = args.getString("finoraShotLanguage", "en");
        boolean dark = "dark".equals(args.getString("finoraShotTheme"));
        String tag = args.getString("finoraShotTag", language + (dark ? "-dark" : "-light"));
        File out = app.getExternalFilesDir("t73");
        assertNotNull(out);
        TokenStore store = TokenStore.open(app);
        assertTrue("Sign out on the device first", store.session() == null);
        if (!"LOGIN".equals(role)) {
            store.save("t73-local-only", "t73-local-only", role, "si".equals(language) ? "SI" : "EN");
        }
        instrumentation.runOnMainSync(() -> {
            AppCompatDelegate.setDefaultNightMode(dark ? AppCompatDelegate.MODE_NIGHT_YES : AppCompatDelegate.MODE_NIGHT_NO);
            T62ScreenshotTest.setLocales(app, language);
        });
        var release = new CountDownLatch(1);
        var adviceAnswer = new AtomicReference<String>();
        try (var transport = new PlanningTransportFixture(store, chain -> {
            var request = chain.request();
            String path = request.url().encodedPath();
            String body = null;
            if (path.endsWith("/goals")) body = "[]";
            if (path.endsWith("/advice") && adviceAnswer.get() != null) body = adviceAnswer.get();
            if (body == null) {
                try {
                    release.await(40, TimeUnit.SECONDS);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw new java.io.InterruptedIOException();
                }
                return new Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(503)
                        .message("Fixture unavailable").body(ResponseBody.create("", null)).build();
            }
            if (path.endsWith("/advice")) SystemClock.sleep(6_000);
            return new Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                    .body(ResponseBody.create(body, okhttp3.MediaType.get("application/json"))).build();
        })) {
            switch (role) {
                case "USER" -> user(out, tag, adviceAnswer);
                case "STAFF" -> list(out, "t73-staff-" + tag, new Intent(app, SupportActivity.class));
                case "ADMIN" -> list(out, "t73-admin-users-" + tag, new Intent(app, AdminDirectoryActivity.class));
                case "LOGIN" -> login(out, tag);
                default -> throw new IllegalArgumentException(role);
            }
        } finally {
            release.countDown();
            var session = store.session();
            if (session != null) store.clear(session);
            instrumentation.runOnMainSync(() -> {
                T62ScreenshotTest.setLocales(app, "");
                AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM);
            });
        }
    }

    private static void user(File out, String tag, AtomicReference<String> adviceAnswer) throws Exception {
        var app = InstrumentationRegistry.getInstrumentation().getTargetContext();
        try (var screen = ActivityScenario.launch(AdviceActivity.class)) {
            fastAnswersNeverFlash(screen, R.id.advice_loading, R.string.loading_advice_totals, R.string.loading_advice_check);
            shot(screen, R.id.advice_loading, 1_200, new File(out, "t73-advice-1-" + tag + ".png"),
                    R.string.loading_advice_totals, R.string.loading_advice_check);
            shot(screen, R.id.advice_loading, 3_400, new File(out, "t73-advice-2-" + tag + ".png"),
                    R.string.loading_advice_totals, R.string.loading_advice_check);
            shot(screen, R.id.advice_loading, 5_800, new File(out, "t73-advice-still-" + tag + ".png"),
                    R.string.loading_advice_totals, R.string.loading_advice_check);
        }
        // Rule 3: a slow answer that falls back to rule-based advice replaces the loader with no error in between.
        // T80.7: Advice opens on the last completed month.
        String month = java.time.YearMonth.now(java.time.ZoneId.of("Asia/Colombo")).minusMonths(1).toString();
        adviceAnswer.set(String.format(RULE_ADVICE, month));
        try (var screen = ActivityScenario.launch(AdviceActivity.class)) {
            long end = SystemClock.uptimeMillis() + 20_000;
            boolean shown = false;
            while (!shown && SystemClock.uptimeMillis() < end) {
                var seen = new boolean[2];
                screen.onActivity(a -> {
                    seen[0] = a.findViewById(R.id.advice_status).getVisibility() == View.VISIBLE;
                    seen[1] = a.findViewById(R.id.advice_banner).getVisibility() == View.VISIBLE;
                });
                assertTrue("No error line while waiting for advice", !seen[0]);
                shown = seen[1];
                SystemClock.sleep(100);
            }
            assertTrue("Rule-based advice shown", shown);
            screen.onActivity(a -> {
                assertEquals(View.GONE, a.findViewById(R.id.advice_loading).getVisibility());
                assertEquals(a.getString(R.string.advice_rules),
                        ((TextView) a.findViewById(R.id.advice_banner_title)).getText().toString());
            });
            T62ScreenshotTest.settle();
            screen.onActivity(a -> T62ScreenshotTest.capture(a, new File(out, "t73-advice-rules-" + tag + ".png")));
        }
        try (var screen = ActivityScenario.launch(InsightsActivity.class)) {
            shot(screen, R.id.insights_loading, 5_800, new File(out, "t73-insights-still-" + tag + ".png"),
                    R.string.loading_insights);
            screen.onActivity(a -> assertEquals(View.GONE, a.findViewById(R.id.insights_status).getVisibility()));
        }
        try (var screen = ActivityScenario.launch(HistoryActivity.class)) {
            shot(screen, R.id.history_loading, 1_200, new File(out, "t73-history-" + tag + ".png"),
                    R.string.loading_history);
            screen.onActivity(a -> skeleton(a, R.id.history_loading));
        }
        File csv = new File(app.getCacheDir(), "t73-synthetic.csv");
        java.nio.file.Files.write(csv.toPath(), "date,type,amount,category,account,merchant,note\n2026-11-02,EXPENSE,100.00,Food,Cash,Synthetic,\n"
                .getBytes(StandardCharsets.UTF_8));
        try (var screen = ActivityScenario.launch(CsvImportActivity.class)) {
            screen.onActivity(a -> {
                try {
                    var field = CsvImportActivity.class.getDeclaredField("model");
                    field.setAccessible(true);
                    var model = field.get(a);
                    var choose = model.getClass().getDeclaredMethod("choose", android.content.ContentResolver.class, Uri.class);
                    choose.setAccessible(true);
                    choose.invoke(model, a.getContentResolver(), Uri.fromFile(csv));
                } catch (ReflectiveOperationException failure) {
                    throw new AssertionError(failure);
                }
            });
            long until = SystemClock.uptimeMillis() + 5_000;
            var state = new String[1];
            while (SystemClock.uptimeMillis() < until) {
                screen.onActivity(a -> state[0] = lk.finora.app.ui.common.LoadingView.in(a.findViewById(R.id.csv_loading))
                        .running() ? null : ((TextView) a.findViewById(R.id.csv_status)).getText().toString());
                if (state[0] == null) break;
                SystemClock.sleep(100);
            }
            assertTrue("CSV preview not loading: " + state[0], state[0] == null);
            shot(screen, R.id.csv_loading, 1_200, new File(out, "t73-csv-" + tag + ".png"),
                    R.string.loading_csv);
            screen.onActivity(a -> skeleton(a, R.id.csv_loading));
        } finally {
            assertTrue(csv.delete());
        }
    }

    private static void list(File out, String name, Intent intent) {
        var app = InstrumentationRegistry.getInstrumentation().getTargetContext();
        try (var screen = ActivityScenario.<Activity>launch(intent)) {
            fastAnswersNeverFlash(screen, R.id.staff_list_loading, R.string.loading_list);
            shot(screen, R.id.staff_list_loading, 1_200, new File(out, name + ".png"),
                    R.string.loading_list);
            screen.onActivity(a -> skeleton(a, R.id.staff_list_loading));
        }
    }

    private static void login(File out, String tag) {
        var app = InstrumentationRegistry.getInstrumentation().getTargetContext();
        try (var screen = ActivityScenario.launch(LoginActivity.class)) {
            T62ScreenshotTest.settle();
            screen.onActivity(a -> {
                ((EditText) a.findViewById(R.id.email)).setText("user@example.test");
                ((EditText) a.findViewById(R.id.password)).setText("Synthetic-pass-1");
                a.findViewById(R.id.sign_in).performClick();
            });
            SystemClock.sleep(800);
            screen.onActivity(a -> {
                TextView button = a.findViewById(R.id.sign_in);
                assertEquals(app.getString(R.string.signing_in), button.getText().toString());
                assertTrue(!button.isEnabled());
                assertEquals(View.GONE, a.findViewById(R.id.login_feedback).getVisibility());
                T62ScreenshotTest.capture(a, new File(out, "t73-sign-in-" + tag + ".png"));
            });
        }
    }

    /** Restarts the screen's own loader: it stays hidden for the first 300 ms, so fast answers never flash. */
    private static <A extends Activity> void fastAnswersNeverFlash(ActivityScenario<A> screen, int loader, int... messages) {
        long[] start = new long[1];
        screen.onActivity(a -> {
            var view = lk.finora.app.ui.common.LoadingView.in(a.findViewById(loader));
            var mode = a.findViewById(loader).findViewById(R.id.loading_skeleton).getVisibility() == View.VISIBLE
                    ? lk.finora.app.ui.common.LoadingView.Mode.SKELETON : lk.finora.app.ui.common.LoadingView.Mode.INDICATOR;
            view.hide();
            view.show(mode, messages);
            start[0] = SystemClock.uptimeMillis();
            assertEquals(View.GONE, a.findViewById(loader).getVisibility());
        });
        SystemClock.sleep(Math.max(0, start[0] + 200 - SystemClock.uptimeMillis()));
        screen.onActivity(a -> {
            if (SystemClock.uptimeMillis() - start[0] < 290) assertEquals(View.GONE, a.findViewById(loader).getVisibility());
        });
        SystemClock.sleep(400);
        screen.onActivity(a -> assertEquals(View.VISIBLE, a.findViewById(loader).getVisibility()));
    }

    /**
     * Waits until {@code atMs} after the loader started, then checks it against {@link LoadingPlan} at the elapsed
     * time actually reached (the emulator can lag), and optionally captures the screen.
     */
    private static <A extends Activity> void shot(ActivityScenario<A> screen, int loader, long atMs, File file,
            int... stages) {
        long[] start = new long[1];
        screen.onActivity(a -> start[0] = startOf(a.findViewById(loader)));
        long wait = start[0] + atMs - SystemClock.uptimeMillis();
        if (wait > 0) SystemClock.sleep(wait);
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();
        screen.onActivity(a -> {
            View root = a.findViewById(loader);
            long elapsed = SystemClock.uptimeMillis() - start[0];
            var plan = LoadingPlan.at(elapsed, stages.length);
            assertEquals("loader at " + elapsed + " ms", View.VISIBLE, root.getVisibility());
            assertEquals("message at " + elapsed + " ms", a.getString(stages[plan.stage()]),
                    ((TextView) root.findViewById(R.id.loading_message)).getText().toString());
            assertEquals("still working at " + elapsed + " ms", plan.stillWorking() ? View.VISIBLE : View.GONE,
                    root.findViewById(R.id.loading_still_working).getVisibility());
            if (file != null) T62ScreenshotTest.capture(a, file);
        });
    }

    /** The loader's start time, read from its controller (so waits line up with its own clock). */
    private static long startOf(View root) {
        var controller = lk.finora.app.ui.common.LoadingView.in(root);
        try {
            var field = controller.getClass().getDeclaredField("started");
            field.setAccessible(true);
            long started = field.getLong(controller);
            assertTrue("loader running", started >= 0);
            return started;
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError(failure);
        }
    }

    private static void skeleton(Activity activity, int loader) {
        View root = activity.findViewById(loader);
        assertEquals(View.VISIBLE, root.findViewById(R.id.loading_skeleton).getVisibility());
        assertEquals(View.GONE, root.findViewById(R.id.loading_shape).getVisibility());
    }
}
