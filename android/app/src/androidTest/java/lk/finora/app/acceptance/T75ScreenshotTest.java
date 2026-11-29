package lk.finora.app.acceptance;

import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.action.ViewActions.click;
import static androidx.test.espresso.matcher.ViewMatchers.withId;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;

import android.app.Activity;
import android.app.Instrumentation;
import android.os.Build;
import android.view.View;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.view.ViewCompat;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.util.Locale;

import lk.finora.app.R;
import lk.finora.app.data.local.TokenStore;
import lk.finora.app.ui.advice.AdviceActivity;
import lk.finora.app.ui.bills.BillListActivity;
import lk.finora.app.ui.budgets.BudgetListActivity;
import lk.finora.app.ui.goals.GoalListActivity;
import lk.finora.app.ui.insights.InsightsActivity;
import lk.finora.app.ui.main.MainActivity;
import lk.finora.app.ui.planning.PlanningActivity;

/**
 * T75 Plan and Insights tab landing pages on an isolated emulator. Uses a throwaway session (the tabs show no
 * account data), checks every row's title, subtitle, 48dp height, group headings and the screen each row opens
 * (launches are intercepted, so no API call is made), then captures both tabs. Never runs by default.
 */
@RunWith(AndroidJUnit4.class)
public final class T75ScreenshotTest {
    @Test public void planAndInsightsTabs() throws Exception {
        var args = InstrumentationRegistry.getArguments();
        assumeTrue("Explicit T75 run only", "true".equals(args.getString("finoraT75Shots"))
                && "true".equals(args.getString("finoraIsolatedEmulator")));
        assertTrue("Emulator hardware required", "ranchu".equals(Build.HARDWARE) || "goldfish".equals(Build.HARDWARE));
        var instrumentation = InstrumentationRegistry.getInstrumentation();
        var app = instrumentation.getTargetContext();
        String language = args.getString("finoraShotLanguage", "en");
        boolean dark = "dark".equals(args.getString("finoraShotTheme"));
        String tag = args.getString("finoraShotTag", language + (dark ? "-dark" : "-light"));
        var tokens = TokenStore.open(app);
        assertNull("Preserve the existing session", tokens.session());
        instrumentation.runOnMainSync(() -> {
            AppCompatDelegate.setDefaultNightMode(dark ? AppCompatDelegate.MODE_NIGHT_YES : AppCompatDelegate.MODE_NIGHT_NO);
            T62ScreenshotTest.setLocales(app, language);
        });
        tokens.save("isolated-t75-access", "isolated-t75-refresh", "USER", language.toUpperCase(Locale.ROOT));
        File out = app.getExternalFilesDir("t75");
        assertNotNull(out);
        try (var screen = ActivityScenario.launch(MainActivity.class)) {
            onView(withId(R.string.plan_tab)).perform(click());
            T62ScreenshotTest.settle();
            screen.onActivity(a -> {
                assertEquals(language, a.getResources().getConfiguration().getLocales().get(0).getLanguage());
                headings(a, R.id.plan_limits_heading, R.id.plan_saving_heading, R.id.plan_tools_heading);
                row(a, R.id.plan_budgets, R.string.budget_list_title, R.string.plan_budgets_text);
                row(a, R.id.plan_bills, R.string.bill_list_title, R.string.plan_bills_text);
                row(a, R.id.plan_goals, R.string.goal_list_title, R.string.plan_goals_text);
                row(a, R.id.plan_guide, R.string.planning_guide, R.string.plan_guide_text);
                row(a, R.id.plan_simulator, R.string.planning_simulator, R.string.plan_simulator_text);
                T62ScreenshotTest.capture(a, new File(out, "t75-plan-" + tag + ".png"));
            });
            opens(instrumentation, screen, R.id.plan_budgets, BudgetListActivity.class);
            opens(instrumentation, screen, R.id.plan_bills, BillListActivity.class);
            opens(instrumentation, screen, R.id.plan_goals, GoalListActivity.class);
            opens(instrumentation, screen, R.id.plan_guide, PlanningActivity.class);
            opens(instrumentation, screen, R.id.plan_simulator, PlanningActivity.class);

            onView(withId(R.string.insights_tab)).perform(click());
            T62ScreenshotTest.settle();
            screen.onActivity(a -> {
                assertEquals(View.GONE, a.findViewById(R.id.plan_panel).getVisibility());
                headings(a, R.id.insights_tab_money_heading, R.id.insights_tab_advice_heading);
                row(a, R.id.insights_tab_open, R.string.insight_open, R.string.insights_open_text);
                row(a, R.id.insights_tab_advice, R.string.advice_title, R.string.insights_advice_text);
                T62ScreenshotTest.capture(a, new File(out, "t75-insights-" + tag + ".png"));
            });
            opens(instrumentation, screen, R.id.insights_tab_open, InsightsActivity.class);
            opens(instrumentation, screen, R.id.insights_tab_advice, AdviceActivity.class);
        } finally {
            var session = tokens.session();
            if (session != null) tokens.clear(session);
            instrumentation.runOnMainSync(() -> {
                T62ScreenshotTest.setLocales(app, "");
                AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM);
            });
        }
    }

    private static void headings(Activity a, int... ids) {
        for (int id : ids) {
            View heading = a.findViewById(id);
            assertEquals(View.VISIBLE, heading.getVisibility());
            assertTrue("heading for TalkBack", ViewCompat.isAccessibilityHeading(heading));
        }
    }

    private static void row(Activity a, int id, int title, int text) {
        View row = a.findViewById(id);
        assertTrue("row shown", row.isShown());
        assertTrue("row clickable", row.isClickable());
        assertTrue("48dp touch target", row.getHeight() >= a.getResources().getDimensionPixelSize(R.dimen.finora_touch));
        assertEquals(a.getString(title), ((TextView) row.findViewById(R.id.link_title)).getText().toString());
        TextView line = row.findViewById(R.id.link_text);
        assertEquals(View.VISIBLE, line.getVisibility());
        assertEquals(a.getString(text), line.getText().toString());
        TextView heading = row.findViewById(R.id.link_title);
        assertTrue("title not cut", heading.getLayout() == null
                || heading.getLayout().getEllipsisCount(heading.getLineCount() - 1) == 0);
    }

    /** Taps the row and checks the screen it starts; the launch is blocked so the tab stays in front. */
    private static void opens(Instrumentation instrumentation, ActivityScenario<MainActivity> screen, int id,
            Class<? extends Activity> target) {
        var monitor = instrumentation.addMonitor(target.getName(), null, true);
        try {
            screen.onActivity(a -> a.findViewById(id).performClick());
            instrumentation.waitForIdleSync();
            assertEquals(target.getSimpleName() + " started", 1, monitor.getHits());
        } finally {
            instrumentation.removeMonitor(monitor);
        }
    }
}
