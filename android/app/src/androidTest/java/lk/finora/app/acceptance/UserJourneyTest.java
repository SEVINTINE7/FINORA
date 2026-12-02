package lk.finora.app.acceptance;

import android.Manifest;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Rect;
import android.os.Build;
import android.os.Process;
import android.os.SystemClock;
import android.os.UserManager;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.ScrollView;
import android.widget.TextView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.espresso.UiController;
import androidx.test.espresso.ViewAction;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry;
import androidx.test.runner.lifecycle.Stage;
import androidx.test.uiautomator.By;
import androidx.test.uiautomator.BySelector;
import androidx.test.uiautomator.UiDevice;
import androidx.test.uiautomator.Until;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.atomic.AtomicBoolean;
import lk.finora.app.BuildConfig;
import lk.finora.app.R;
import lk.finora.app.data.api.AccountDto;
import lk.finora.app.data.api.GoalDto;
import lk.finora.app.data.api.PlanningTransportFixture;
import lk.finora.app.data.local.TokenStore;
import lk.finora.app.data.repo.AccountRepository;
import lk.finora.app.data.repo.CategoryRepository;
import lk.finora.app.data.repo.GoalRepository;
import lk.finora.app.data.repo.TransactionRepository;
import lk.finora.app.ui.planning.PlanningActivity;
import okhttp3.Protocol;
import okhttp3.Response;
import okhttp3.ResponseBody;
import lk.finora.app.ui.login.LoginActivity;
import lk.finora.app.ui.main.MainActivity;
import lk.finora.app.ui.register.RegisterActivity;
import lk.finora.app.util.LocaleHelper;
import org.hamcrest.Matcher;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import static androidx.test.espresso.Espresso.*;
import static androidx.test.espresso.action.ViewActions.click;
import static androidx.test.espresso.assertion.ViewAssertions.doesNotExist;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.matcher.RootMatchers.isDialog;
import static androidx.test.espresso.matcher.ViewMatchers.isChecked;
import static androidx.test.espresso.matcher.ViewMatchers.*;
import static org.hamcrest.Matchers.*;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class UserJourneyTest {
    private static final long UI_TIMEOUT_MS = 12_000;
    private static final String MERCHANT = "Synthetic UI purchase";
    private static final String DRAFTER = "support-drafter@example.test";
    private static final String REVIEWER = "support-reviewer@example.test";
    private static final String SUPPORT_FIXTURE_PASSWORD = "Synthetic9-support-suite";
    private Context app;
    private UiDevice device;
    private TokenStore sessions;
    private boolean keepAccessibilityFixture;

    @Before public void requireIsolatedTarget() throws Exception {
        var instrumentation = InstrumentationRegistry.getInstrumentation();
        var arguments = InstrumentationRegistry.getArguments();
        app = instrumentation.getTargetContext();
        assertTrue(BuildConfig.DEBUG);
        assertEquals("http://127.0.0.1:8080/", BuildConfig.API_BASE_URL);
        boolean emulator = "ranchu".equals(Build.HARDWARE) || "goldfish".equals(Build.HARDWARE);
        if ("true".equals(arguments.getString("finoraIsolatedHandset"))) {
            assertFalse("Handset mode requires physical hardware", emulator);
            assertTrue("Handset mode requires an isolated acceptance package", isAcceptancePackage());
            long serial = app.getSystemService(UserManager.class).getSerialNumberForUser(Process.myUserHandle());
            assertTrue("Handset mode requires a known Android user serial", serial > 0);
            assertEquals("Wrong Android test profile", Long.toString(serial),
                    arguments.getString("finoraTestUserSerial"));
        } else {
            assertEquals("An explicit isolated-emulator opt-in is required", "true",
                    arguments.getString("finoraIsolatedEmulator"));
            assertTrue("Emulator mode requires emulator hardware", emulator);
        }
        device = UiDevice.getInstance(instrumentation);
        assertEquals("Revoke READ_SMS on this isolated emulator before running this suite",
                PackageManager.PERMISSION_DENIED, app.checkSelfPermission(Manifest.permission.READ_SMS));
        sessions = TokenStore.open(app);
        clearSession();
        String fixtureLanguage = arguments.getString("finoraSmsLanguage", "EN");
        instrumentation.runOnMainSync(() -> LocaleHelper.apply(fixtureLanguage));
    }

    private boolean isAcceptancePackage() {
        return "lk.finora.app.acceptance".equals(app.getPackageName())
                || "lk.finora.app.t57handset".equals(app.getPackageName());
    }

    @After public void clearSession() throws Exception {
        if (keepAccessibilityFixture) return;
        if (sessions != null) {
            var current = sessions.session();
            if (current != null) assertTrue(sessions.clear(current));
        }
    }

    @Test public void stageHandsetAccessibilityFixture() {
        var arguments = InstrumentationRegistry.getArguments();
        org.junit.Assume.assumeTrue("Opt-in handset fixture only",
                "true".equals(arguments.getString("finoraIsolatedHandset"))
                        && "true".equals(arguments.getString("finoraStageAccessibility")));
        var screen = ActivityScenario.launch(LoginActivity.class);
        try {
            if ("STAFF".equals(arguments.getString("finoraStageRole"))) {
                signInStaff(DRAFTER, SUPPORT_FIXTURE_PASSWORD);
                openCatalog();
                awaitButton(R.string.support_approve);
                clickText(R.string.support_approve);
                confirm();
                await(By.descContains(app.getString(R.string.support_sign_in) + " · "
                        + app.getString(R.string.support_active)));
                pressBack();
                awaitActivity(lk.finora.app.ui.staff.StaffHomeActivity.class);
                signOut();
                signInStaff(REVIEWER, SUPPORT_FIXTURE_PASSWORD);
            } else {
                signInNewUser(UUID.randomUUID().toString().replace("-", ""));
            }
            keepAccessibilityFixture = true;
        } finally {
            screen.close();
        }
    }

    @Test public void verifyFaqTextLayoutAtLargeScale() {
        var arguments = InstrumentationRegistry.getArguments();
        org.junit.Assume.assumeTrue("Explicit isolated layout probe only",
                ("true".equals(arguments.getString("finoraIsolatedHandset")) || "true".equals(arguments.getString("finoraIsolatedEmulator")))
                        && "true".equals(arguments.getString("finoraCheckFaqLayout")));
        float scale = Float.parseFloat(arguments.getString("finoraExpectedFontScale", "1.3"));
        try (var screen = ActivityScenario.launch(LoginActivity.class)) {
            chooseTestLanguage("en");
            signInNewUser(UUID.randomUUID().toString().replace("-", ""));
            var problems = new java.util.ArrayList<String>();
            checkFaqLayout("en", scale, problems);
            tab(R.string.more_tab);
            clickText(R.string.language_selector);
            dialogChoice(app.getString(R.string.language_sinhala));
            var sinhala = new android.content.res.Configuration(app.getResources().getConfiguration());
            sinhala.setLocale(java.util.Locale.forLanguageTag("si"));
            await(By.desc(app.createConfigurationContext(sinhala).getString(R.string.more_tab)));
            checkFaqLayout("si", scale, problems);
            assertTrue(String.join("\n", problems), problems.isEmpty());
        }
    }

    @Test public void bilingualUserRoutesFitText() {
        var arguments = InstrumentationRegistry.getArguments();
        org.junit.Assume.assumeTrue("Explicit isolated layout walkthrough only",
                isTextFitTarget(arguments) && "true".equals(arguments.getString("finoraCheckUserTextFit")));
        float scale = Float.parseFloat(arguments.getString("finoraExpectedFontScale"));
        var problems = new java.util.ArrayList<String>();
        try (var ignored = ActivityScenario.launch(LoginActivity.class)) {
            chooseTestLanguage("en");
            checkScreenText(LoginActivity.class, "en", scale, problems);
            checkRecoveryText("en", scale, problems);
            signInNewUser(UUID.randomUUID().toString().replace("-", ""));
            checkUserRoutes("en", scale, problems);
            tab(R.string.more_tab);
            clickText(R.string.language_selector);
            dialogChoice(app.getString(R.string.language_sinhala));
            var sinhala = new android.content.res.Configuration(app.getResources().getConfiguration());
            sinhala.setLocale(java.util.Locale.forLanguageTag("si"));
            await(By.desc(app.createConfigurationContext(sinhala).getString(R.string.more_tab)));
            checkUserRoutes("si", scale, problems);
            signOut();
            checkScreenText(LoginActivity.class, "si", scale, problems);
            checkRecoveryText("si", scale, problems);
        }
        assertTrue(String.join("\n", problems), problems.isEmpty());
    }

    @Test public void longMoreEmailFitsAndRetainsAccessibleText() {
        var arguments = InstrumentationRegistry.getArguments();
        org.junit.Assume.assumeTrue("Explicit isolated layout walkthrough only",
                isTextFitTarget(arguments) && "true".equals(arguments.getString("finoraCheckMoreEmail")));
        String identity = UUID.randomUUID().toString().replace("-", "");
        String email = "t51-" + identity + "@example.test";
        try (var ignored = ActivityScenario.launch(LoginActivity.class)) {
            chooseTestLanguage("en");
            signInNewUser(identity);
            tab(R.string.more_tab);
            checkMoreEmail("en", email);
            clickText(R.string.language_selector);
            dialogChoice(app.getString(R.string.language_sinhala));
            checkMoreEmail("si", email);
        }
    }

    private void checkMoreEmail(String language, String email) {
        var problems = new java.util.ArrayList<String>();
        checkScreenText(MainActivity.class, language, 1.3f, problems, R.id.profile_email);
        assertTrue(String.join("\n", problems), problems.isEmpty());
        onView(withId(R.id.profile_email)).check((view, error) -> {
            if (error != null) throw error;
            var label = (android.widget.TextView) view;
            assertEquals(email, label.getText().toString());
            var node = label.createAccessibilityNodeInfo();
            assertEquals(email, node.getText().toString());
            var layout = label.getLayout();
            assertEquals(1, layout.getLineCount());
            int availableWidth = label.getWidth() - label.getCompoundPaddingLeft()
                    - label.getCompoundPaddingRight();
            assertTrue("Rendered email exceeds available width in " + language,
                    layout.getLineMax(0) <= availableWidth + 1f);
        });
    }

    @Test public void bilingualRoleRoutesFitText() {
        var arguments = InstrumentationRegistry.getArguments();
        org.junit.Assume.assumeTrue("Explicit isolated layout role fixtures only",
                isTextFitTarget(arguments) && "true".equals(arguments.getString("finoraCheckRoleTextFit")));
        float scale = Float.parseFloat(arguments.getString("finoraExpectedFontScale"));
        var problems = new java.util.ArrayList<String>();
        try (var ignored = ActivityScenario.launch(LoginActivity.class)) {
            chooseTestLanguage("en");
            signInAdmin("delivery-admin@example.test", "Synthetic9-delivery-admin");
            checkRoleRoutes(true, "en", scale, problems);
            clickText(R.string.language_selector);
            dialogChoice(app.getString(R.string.language_sinhala));
            checkRoleRoutes(true, "si", scale, problems);
            signOut();
            signInStaff(REVIEWER, SUPPORT_FIXTURE_PASSWORD);
            checkRoleRoutes(false, "si", scale, problems);
            clickText(R.string.language_selector);
            dialogChoice(app.getString(R.string.language_english));
            checkRoleRoutes(false, "en", scale, problems);
        }
        assertTrue(String.join("\n", problems), problems.isEmpty());
    }

    private static boolean isTextFitTarget(android.os.Bundle arguments) {
        return "true".equals(arguments.getString("finoraIsolatedEmulator"))
                || ("true".equals(arguments.getString("finoraIsolatedHandset"))
                        && "true".equals(arguments.getString("finoraT39Handset")));
    }

    @Test public void staffCreateActionFitsInBothLanguages() {
        var problems = new java.util.ArrayList<String>();
        var directory = lk.finora.app.ui.admin.AdminDirectoryActivity.class;
        try (var ignored = ActivityScenario.launch(LoginActivity.class)) {
            chooseTestLanguage("en");
            signInAdmin("delivery-admin@example.test", "Synthetic9-delivery-admin");
            for (String language : new String[]{"en", "si"}) {
                clickText(R.string.staff_manage);
                awaitButton(R.string.staff_create);
                checkScreenText(directory, language, 1.3f, problems);
                onView(withId(R.id.staff_list_fab)).check(matches(allOf(isDisplayed(), isClickable(),
                        withText(R.string.staff_create))));
                onView(withId(R.id.staff_list_fab)).check((view, failure) -> {
                    if (failure != null) throw failure;
                    var action = (TextView) view;
                    int required = action.getLayout().getHeight();
                    int available = action.getHeight() - action.getCompoundPaddingTop() - action.getCompoundPaddingBottom();
                    assertTrue(language + " Create Staff text needs " + required + "px, available " + available
                            + "px (view height " + action.getHeight() + "px)", required <= available + 1);
                });
                pressBack();
                awaitActivity(lk.finora.app.ui.admin.AdminHomeActivity.class);
                if ("en".equals(language)) {
                    clickText(R.string.language_selector);
                    dialogChoice(app.getString(R.string.language_sinhala));
                }
            }
        }
        assertTrue(String.join("\n", problems), problems.isEmpty());
    }

    @Test public void csvImportOpensFromRecordsInBothLanguages() {
        var problems = new java.util.ArrayList<String>();
        try (var ignored = ActivityScenario.launch(LoginActivity.class)) {
            chooseTestLanguage("en");
            signInNewUser(UUID.randomUUID().toString().replace("-", ""));
            for (String language : new String[]{"en", "si"}) {
                tab(R.string.records_tab);
                clickId(R.id.shell_add_transaction);
                awaitActivity(lk.finora.app.ui.transactions.TransactionFormActivity.class);
                pressBack();
                awaitActivity(MainActivity.class);
                openImport(R.string.sms_csv_import);
                checkScreenText(lk.finora.app.ui.importer.CsvImportActivity.class, language, 1.3f, problems);
                onView(withId(R.id.csv_choose)).check(matches(allOf(isDisplayed(), isClickable())));
                pressBack();
                awaitActivity(MainActivity.class);
                if ("en".equals(language)) {
                    tab(R.string.more_tab);
                    clickText(R.string.language_selector);
                    dialogChoice(app.getString(R.string.language_sinhala));
                    var sinhala = new android.content.res.Configuration(app.getResources().getConfiguration());
                    sinhala.setLocale(java.util.Locale.forLanguageTag("si"));
                    await(By.desc(app.createConfigurationContext(sinhala).getString(R.string.more_tab)));
                }
            }
        }
        assertTrue(String.join("\n", problems), problems.isEmpty());
    }

    @Test public void sinhalaRegistrationAnnouncesPasswordRuleStates() {
        var args = InstrumentationRegistry.getArguments();
        org.junit.Assume.assumeTrue("Explicit isolated registration accessibility check only",
                isTextFitTarget(args) && "true".equals(args.getString("finoraRegistrationRules")));
        try (var ignored = ActivityScenario.launch(LoginActivity.class)) {
            clickId(R.id.create_account);
            awaitActivity(RegisterActivity.class);
            onView(withId(R.id.register_rule_length)).check((view, error) -> {
                if (error != null) throw error;
                assertEquals("si", view.getResources().getConfiguration().getLocales().get(0).getLanguage());
            });
            enter(R.id.register_password, "");
            checkRegistrationRuleStates(R.string.password_rule_missing);
            enter(R.id.register_password, "Synthetic9");
            checkRegistrationRuleStates(R.string.password_rule_met);
        }
    }

    private void checkRegistrationRuleStates(int state) {
        int[] rows = {R.id.register_rule_length, R.id.register_rule_letter, R.id.register_rule_digit};
        int[] labels = {R.string.password_rule_length, R.string.password_rule_letter, R.string.password_rule_digit};
        for (int index = 0; index < rows.length; index++) {
            String expected = app.getString(state, app.getString(labels[index]));
            onView(withId(rows[index])).perform(reveal()).check((view, error) -> {
                if (error != null) throw error;
                assertTrue(isDisplayed().matches(view));
                assertEquals(expected, String.valueOf(view.createAccessibilityNodeInfo().getContentDescription()));
            });
        }
    }

    @Test public void bilingualRegistrationTextFits() {
        var arguments = InstrumentationRegistry.getArguments();
        org.junit.Assume.assumeTrue("Explicit isolated emulator registration text check only",
                "true".equals(arguments.getString("finoraIsolatedEmulator"))
                        && "true".equals(arguments.getString("finoraCheckRegistrationTextFit")));
        float scale = Float.parseFloat(arguments.getString("finoraExpectedFontScale"));
        var problems = new java.util.ArrayList<String>();
        try (var ignored = ActivityScenario.launch(LoginActivity.class)) {
            for (String language : new String[]{"en", "si"}) {
                chooseTestLanguage(language);
                awaitActivity(LoginActivity.class);
                clickId(R.id.create_account);
                checkScreenText(RegisterActivity.class, language, scale, problems);
                clickId(R.id.register_back);
                awaitActivity(LoginActivity.class);
            }
        }
        assertTrue(String.join("\n", problems), problems.isEmpty());
    }

    @Test public void stageAdminTalkBackFocus() {
        var instrumentation = InstrumentationRegistry.getInstrumentation();
        var arguments = InstrumentationRegistry.getArguments();
        org.junit.Assume.assumeTrue("Explicit isolated listener session only",
                isTextFitTarget(arguments) && "true".equals(arguments.getString("finoraAdminListener")));
        var automation = instrumentation.getUiAutomation(
                android.app.UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES);
        var manager = app.getSystemService(android.view.accessibility.AccessibilityManager.class);
        long deadline = SystemClock.elapsedRealtime() + UI_TIMEOUT_MS;
        while (!manager.isTouchExplorationEnabled() && SystemClock.elapsedRealtime() < deadline) {
            SystemClock.sleep(100);
        }
        assertTrue("TalkBack touch exploration must be enabled", manager.isTouchExplorationEnabled());
        try (var ignored = ActivityScenario.launch(LoginActivity.class)) {
            chooseTestLanguage("en");
            signInAdmin("delivery-admin@example.test", "Synthetic9-delivery-admin");
            for (String language : new String[]{"en", "si"}) {
                chooseTestLanguage(language);
                awaitActivity(lk.finora.app.ui.admin.AdminHomeActivity.class);
                var config = new android.content.res.Configuration(app.getResources().getConfiguration());
                config.setLocale(java.util.Locale.forLanguageTag(language));
                var localized = app.createConfigurationContext(config);
                SystemClock.sleep(2_500);
                automation = instrumentation.getUiAutomation(
                        android.app.UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES);
                for (int id : new int[]{R.string.admin_manage_users, R.string.admin_default_categories,
                        R.string.staff_manage, R.string.sms_diagnostic_admin}) {
                    String label = localized.getString(id);
                    var root = automation.getRootInActiveWindow();
                    assertNotNull(root);
                    assertEquals(app.getPackageName(), root.getPackageName().toString());
                    // T71: the entries are rows; focus the clickable row that holds the label.
                    var node = root.findAccessibilityNodeInfosByText(label).stream()
                            .filter(item -> item.isVisibleToUser() && item.getText() != null
                                    && label.equalsIgnoreCase(item.getText().toString()))
                            .map(item -> {
                                var target = item;
                                while (target != null && !target.isClickable()) target = target.getParent();
                                return target;
                            })
                            .filter(java.util.Objects::nonNull)
                            .findFirst().orElseThrow();
                    if (node.isAccessibilityFocused()) {
                        node.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLEAR_ACCESSIBILITY_FOCUS);
                        node.refresh();
                    }
                    node.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS);
                    assertTrue(node.refresh());
                    assertTrue(node.isAccessibilityFocused());
                    android.util.Log.i("FinoraTextFitTest", "Listener focus " + language + ": " + label);
                    SystemClock.sleep(4_500);
                }
            }
        }
    }

    /** T34.5: alert switches load and save through /me; refusing notifications keeps the app working. */
    @Test public void alertSwitchesSaveAndRefusedNotificationsKeepTheAppWorking() {
        try (var ignored = ActivityScenario.launch(LoginActivity.class)) {
            signInNewUser(UUID.randomUUID().toString().replace("-", ""));
            tab(R.string.more_tab);
            clickText(R.string.settings_title);
            awaitActivity(lk.finora.app.ui.settings.SettingsActivity.class);
            for (int id : new int[]{R.id.settings_alert_budget, R.id.settings_alert_bill, R.id.settings_alert_goal}) {
                awaitEnabled(id);
                onView(withId(id)).check(matches(isChecked()));
            }
            clickId(R.id.settings_alert_bill);
            awaitEnabled(R.id.settings_alert_bill);
            onView(withId(R.id.settings_alert_bill)).check(matches(not(isChecked())));

            // A fresh screen reads the saved values back from the server
            pressBack();
            awaitActivity(MainActivity.class);
            clickText(R.string.settings_title);
            awaitActivity(lk.finora.app.ui.settings.SettingsActivity.class);
            awaitEnabled(R.id.settings_alert_bill);
            onView(withId(R.id.settings_alert_budget)).check(matches(isChecked()));
            onView(withId(R.id.settings_alert_bill)).check(matches(not(isChecked())));
            onView(withId(R.id.settings_alert_goal)).check(matches(isChecked()));

            if (Build.VERSION.SDK_INT >= 33) {
                assertEquals(PackageManager.PERMISSION_DENIED, app.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS));
                onView(withId(R.id.settings_notifications_status)).perform(reveal()).check(matches(isDisplayed()));
                clickId(R.id.settings_notifications_allow);
                clickSmsPermissionChoice("deny");
                awaitActivity(lk.finora.app.ui.settings.SettingsActivity.class);
                assertEquals(PackageManager.PERMISSION_DENIED, app.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS));
                onView(withId(R.id.settings_notifications_status)).perform(reveal()).check(matches(isDisplayed()));
            }

            // Still fully usable after the refusal: switches save and other screens open
            awaitEnabled(R.id.settings_alert_goal);
            clickId(R.id.settings_alert_goal);
            awaitEnabled(R.id.settings_alert_goal);
            onView(withId(R.id.settings_alert_goal)).check(matches(not(isChecked())));
            pressBack();
            awaitActivity(MainActivity.class);
            tab(R.string.plan_tab);
            clickText(R.string.budget_list_title);
            awaitActivity(lk.finora.app.ui.budgets.BudgetListActivity.class);
            awaitText(app.getString(R.string.records_empty));
        }
    }

    private static void awaitEnabled(int id) {
        long deadline = SystemClock.elapsedRealtime() + UI_TIMEOUT_MS;
        while (true) {
            try {
                onView(withId(id)).perform(reveal()).check(matches(isEnabled()));
                return;
            } catch (RuntimeException | AssertionError notYet) {
                if (SystemClock.elapsedRealtime() > deadline) throw notYet;
                SystemClock.sleep(200);
            }
        }
    }

    /** Opt-in: leaves a signed-in USER with one budget, bill and goal for a human TalkBack listen (D57). */
    @Test public void stagePlanningTalkBackFixture() {
        org.junit.Assume.assumeTrue("Opt-in planning fixture only",
                "true".equals(InstrumentationRegistry.getArguments().getString("finoraStagePlanning")));
        try (var ignored = ActivityScenario.launch(LoginActivity.class)) {
            signInNewUser(UUID.randomUUID().toString().replace("-", ""));
            tab(R.string.plan_tab);
            clickText(R.string.budget_list_title);
            awaitActivity(lk.finora.app.ui.budgets.BudgetListActivity.class);
            clickId(R.id.records_add);
            awaitActivity(lk.finora.app.ui.budgets.BudgetFormActivity.class);
            select(R.id.form_kind, "Food");
            enter(R.id.budget_limit, "100.00");
            clickId(R.id.records_save);
            awaitText(app.getString(R.string.budget_state_ok));
            pressBack();
            awaitActivity(MainActivity.class);
            clickText(R.string.bill_list_title);
            awaitActivity(lk.finora.app.ui.bills.BillListActivity.class);
            clickId(R.id.records_add);
            awaitActivity(lk.finora.app.ui.bills.BillFormActivity.class);
            enter(R.id.form_name, "Synthetic rent");
            enter(R.id.bill_amount, "5000.00");
            onView(withContentDescription(app.getString(R.string.bill_day_number, 31))).perform(reveal(), click());
            clickId(R.id.records_save);
            awaitText(app.getString(R.string.bill_mark_paid));
            pressBack();
            awaitActivity(MainActivity.class);
            clickText(R.string.goal_list_title);
            awaitActivity(lk.finora.app.ui.goals.GoalListActivity.class);
            clickId(R.id.records_add);
            awaitActivity(lk.finora.app.ui.goals.GoalFormActivity.class);
            enter(R.id.form_name, "Synthetic laptop");
            enter(R.id.goal_target, "1000.00");
            clickId(R.id.goal_deadline_date);
            onView(withId(com.google.android.material.R.id.confirm_button)).inRoot(isDialog()).perform(activateControl());
            clickId(R.id.records_save);
            awaitActivity(lk.finora.app.ui.goals.GoalListActivity.class);
            onView(withContentDescription(startsWith("Synthetic laptop. ")))
                    .perform(activateControl());
            awaitActivity(lk.finora.app.ui.goals.GoalDetailActivity.class);
            enter(R.id.contribution_amount, "250.00");
            clickId(R.id.contribution_add);
            expandActions("LKR 250.00");
            keepAccessibilityFixture = true;
        }
    }

    /**
     * T17.3 / T18.4 / T19.3 emulator acceptance (D57): list and form flows, 409 on a stale budget form,
     * rotation keeps typed values, TalkBack labels in the accessibility tree, Sinhala rendering.
     */
    @Test public void planningScreensBudgetsBillsGoals() throws Exception {
        String identity = UUID.randomUUID().toString().replace("-", "");
        var colombo = java.time.ZoneId.of("Asia/Colombo");
        String month = java.time.YearMonth.now(colombo).toString();
        try (var ignored = ActivityScenario.launch(LoginActivity.class)) {
            signInNewUser(identity);

            // T17.3 budgets: add, progress label, rotation keeps the typed limit, edit
            tab(R.string.plan_tab);
            clickText(R.string.budget_list_title);
            awaitActivity(lk.finora.app.ui.budgets.BudgetListActivity.class);
            awaitText(app.getString(R.string.records_empty));
            clickId(R.id.records_add);
            awaitActivity(lk.finora.app.ui.budgets.BudgetFormActivity.class);
            select(R.id.form_kind, "Food");
            enter(R.id.budget_limit, "100.00");
            device.setOrientationLeft();
            awaitActivity(lk.finora.app.ui.budgets.BudgetFormActivity.class);
            onView(withId(R.id.budget_limit)).check(matches(withText("100.00")));
            device.setOrientationNatural();
            awaitActivity(lk.finora.app.ui.budgets.BudgetFormActivity.class);
            clickId(R.id.records_save);
            // T63.2: the card shows "Rs. 0.00 of Rs. 100.00" and speaks the exact LKR sentence; tap edits.
            String left = app.getString(R.string.budget_left, "0.00", "100.00", "100.00");
            String rs = app.getString(R.string.form_rupees_prefix).trim() + " ";
            awaitText(app.getString(R.string.budget_used_of, rs + "0.00", rs + "100.00"));
            awaitText(app.getString(R.string.budget_state_ok));
            await(By.desc("Food. " + left));
            onView(withContentDescription("Food. " + left)).perform(activateControl());
            awaitActivity(lk.finora.app.ui.budgets.BudgetFormActivity.class);
            onView(withId(R.id.budget_limit)).check(matches(withText("100.00")));
            enter(R.id.budget_limit, "250.00");
            clickId(R.id.records_save);
            String raised = "Food. " + app.getString(R.string.budget_left, "0.00", "250.00", "250.00");
            await(By.desc(raised));
            device.setOrientationLeft();
            awaitActivity(lk.finora.app.ui.budgets.BudgetListActivity.class);
            onView(withContentDescription(raised)).perform(reveal()).check(matches(isDisplayed()));
            device.setOrientationNatural();
            pressBack();
            awaitActivity(MainActivity.class);
        }

        // T17.3 409: a form opened before Food was taken (another device) gets the duplicate message
        try (var ignored = ActivityScenario.launch(new android.content.Intent(app,
                lk.finora.app.ui.budgets.BudgetFormActivity.class)
                .putExtra("budget_month", month).putExtra("budget_taken_categories", new long[0]))) {
            awaitActivity(lk.finora.app.ui.budgets.BudgetFormActivity.class);
            select(R.id.form_kind, "Food");
            enter(R.id.budget_limit, "300.00");
            clickId(R.id.records_save);
            awaitText(app.getString(R.string.budget_duplicate));
            awaitActivity(lk.finora.app.ui.budgets.BudgetFormActivity.class);
        }

        // T18.4 bills: due day 31 shows the month's last day, paid toggle updates the summary and status
        String due = java.time.YearMonth.now(colombo).atEndOfMonth().format(java.time.format.DateTimeFormatter
                .ofLocalizedDate(java.time.format.FormatStyle.MEDIUM).withLocale(java.util.Locale.getDefault()));
        try (var ignored = ActivityScenario.launch(lk.finora.app.ui.bills.BillListActivity.class)) {
            awaitText(app.getString(R.string.records_empty));
            clickId(R.id.records_add);
            awaitActivity(lk.finora.app.ui.bills.BillFormActivity.class);
            enter(R.id.form_name, "Synthetic rent");
            enter(R.id.bill_amount, "5000.00");
            onView(withContentDescription(app.getString(R.string.bill_day_number, 31))).perform(reveal(), click());
            device.setOrientationLeft();
            awaitActivity(lk.finora.app.ui.bills.BillFormActivity.class);
            onView(withId(R.id.form_name)).check(matches(withText("Synthetic rent")));
            onView(withContentDescription(app.getString(R.string.bill_day_number, 31))).check(matches(isChecked()));
            device.setOrientationNatural();
            awaitActivity(lk.finora.app.ui.bills.BillFormActivity.class);
            clickId(R.id.records_save);
            // T63.3: the row and summary speak the exact LKR sentences; "Mark paid" is the visible toggle.
            await(By.desc("Synthetic rent. " + app.getString(R.string.bill_details, "5000.00", due)));
            awaitText(app.getString(R.string.bill_mark_paid));
            await(By.desc(app.getString(R.string.bill_summary, "5000.00", "0.00", "5000.00")));
            String paidLabel = app.getString(R.string.bill_paid_named, "Synthetic rent");
            onView(withContentDescription(paidLabel)).perform(activateControl());
            await(By.desc(app.getString(R.string.bill_summary, "5000.00", "5000.00", "0.00")));
            awaitText(app.getString(R.string.bill_paid));
            onView(withContentDescription(paidLabel)).check(matches(isChecked()));
            onView(withContentDescription(paidLabel)).perform(activateControl());
            await(By.desc(app.getString(R.string.bill_summary, "5000.00", "0.00", "5000.00")));
            onView(withContentDescription(paidLabel)).check(matches(not(isChecked())));
        }

        // T19.3 goals: list → detail, add/remove contributions, progress, rotation on detail
        try (var ignored = ActivityScenario.launch(lk.finora.app.ui.goals.GoalListActivity.class)) {
            awaitText(app.getString(R.string.records_empty));
            clickId(R.id.records_add);
            awaitActivity(lk.finora.app.ui.goals.GoalFormActivity.class);
            enter(R.id.form_name, "Synthetic laptop");
            enter(R.id.goal_target, "1000.00");
            clickId(R.id.goal_deadline_date);
            onView(withId(com.google.android.material.R.id.confirm_button)).inRoot(isDialog()).perform(activateControl());
            clickId(R.id.records_save);
            awaitActivity(lk.finora.app.ui.goals.GoalListActivity.class);
            await(By.descContains(app.getString(R.string.goal_progress_text, "0.00", "1000.00", "1000.00", 0)));
            onView(withContentDescription(startsWith("Synthetic laptop. ")))
                    .perform(activateControl());
            awaitActivity(lk.finora.app.ui.goals.GoalDetailActivity.class);
            awaitText(app.getString(R.string.goal_no_contributions));
            enter(R.id.contribution_amount, "250.00");
            clickId(R.id.contribution_add);
            await(By.descContains(app.getString(R.string.goal_progress_text, "250.00", "1000.00", "750.00", 25)));
            enter(R.id.contribution_amount, "100.00");
            clickId(R.id.contribution_add);
            await(By.descContains(app.getString(R.string.goal_progress_text, "350.00", "1000.00", "650.00", 35)));
            device.setOrientationLeft();
            awaitActivity(lk.finora.app.ui.goals.GoalDetailActivity.class);
            await(By.descContains(app.getString(R.string.goal_progress_text, "350.00", "1000.00", "650.00", 35)));
            device.setOrientationNatural();
            awaitActivity(lk.finora.app.ui.goals.GoalDetailActivity.class);
            removeGoalContribution("250.00");
            await(By.descContains(app.getString(R.string.goal_progress_text, "100.00", "1000.00", "900.00", 10)));
            pressBack();
            awaitActivity(lk.finora.app.ui.goals.GoalListActivity.class);
            await(By.descContains(app.getString(R.string.goal_progress_text, "100.00", "1000.00", "900.00", 10)));
        }

        // Sinhala: switch while the budget list is open (as the Settings picker does), then the other lists
        var configuration = new android.content.res.Configuration(app.getResources().getConfiguration());
        configuration.setLocale(java.util.Locale.forLanguageTag("si"));
        var si = app.createConfigurationContext(configuration);
        try (var ignored = ActivityScenario.launch(lk.finora.app.ui.budgets.BudgetListActivity.class)) {
            await(By.desc("Food. " + app.getString(R.string.budget_left, "0.00", "250.00", "250.00")));
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> LocaleHelper.apply("SI"));
            await(By.desc("Food. " + si.getString(R.string.budget_left, "0.00", "250.00", "250.00")));
            awaitText(si.getString(R.string.budget_state_ok));
        }
        try (var ignored = ActivityScenario.launch(lk.finora.app.ui.bills.BillListActivity.class)) {
            await(By.desc(si.getString(R.string.bill_summary, "5000.00", "0.00", "5000.00")));
            awaitText(si.getString(R.string.bill_mark_paid));
            await(By.desc(si.getString(R.string.bill_paid_named, "Synthetic rent")));
        }
        try (var ignored = ActivityScenario.launch(lk.finora.app.ui.goals.GoalListActivity.class)) {
            await(By.descContains(si.getString(R.string.goal_progress_text, "100.00", "1000.00", "900.00", 10)));
            await(By.descStartsWith("Synthetic laptop. "));
        } finally {
            device.setOrientationNatural();
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> LocaleHelper.apply("EN"));
        }
    }

    private void chooseTestLanguage(String language) {
        var config = new android.content.res.Configuration(app.getResources().getConfiguration());
        config.setLocale(java.util.Locale.ENGLISH);
        String english = app.createConfigurationContext(config).getString(R.string.language_selector);
        config.setLocale(java.util.Locale.forLanguageTag("si"));
        var sinhala = app.createConfigurationContext(config);
        onView(anyOf(withText(english), withText(sinhala.getString(R.string.language_selector))))
                .perform(reveal(), activateControl());
        dialogChoice(sinhala.getString("en".equals(language) ? R.string.language_english : R.string.language_sinhala));
    }

    private void checkRecoveryText(String language, float scale, java.util.List<String> problems) {
        clickId(R.id.forgot_password);
        checkScreenText(lk.finora.app.ui.login.PasswordResetActivity.class, language, scale, problems);
        typeFixture(onView(withId(R.id.reset_email)), "synthetic-layout@example.test");
        clickText(R.string.reset_request);
        awaitText(app.getString(R.string.reset_code_title));
        checkScreenText(lk.finora.app.ui.login.PasswordResetActivity.class, language, scale, problems);
        pressBack();  // T69.2: back to the email step, then out
        pressBack();
        awaitActivity(LoginActivity.class);
    }

    private void checkRoleRoutes(boolean admin, String language, float scale, java.util.List<String> problems) {
        var home = admin ? lk.finora.app.ui.admin.AdminHomeActivity.class
                : lk.finora.app.ui.staff.StaffHomeActivity.class;
        var diagnostics = lk.finora.app.ui.support.DiagnosticQueueActivity.class;
        checkScreenText(home, language, scale, problems);
        if (admin) {
            for (int label : new int[]{R.string.admin_manage_users, R.string.admin_default_categories,
                    R.string.admin_manage_admins, R.string.staff_manage}) {
                clickText(label);
                checkScreenText(lk.finora.app.ui.admin.AdminDirectoryActivity.class, language, scale, problems);
                pressBack();
                awaitActivity(home);
            }
        } else {
            clickText(R.string.support_tickets);
            checkScreenText(lk.finora.app.ui.support.SupportActivity.class, language, scale, problems);
            pressBack();
            awaitActivity(home);
        }
        clickText(admin ? R.string.sms_diagnostic_admin : R.string.sms_diagnostic_queue);
        checkScreenText(diagnostics, language, scale, problems);
        if (admin) {
            clickText(R.string.sms_format_sample_check);
            checkScreenText(lk.finora.app.ui.support.FormatSampleActivity.class, language, scale, problems);
            pressBack();
            awaitActivity(diagnostics);
        }
        pressBack();
        awaitActivity(home);
    }

    private void checkUserRoutes(String language, float scale, java.util.List<String> problems) {
        tab(R.string.home_tab);
        checkScreenText(MainActivity.class, language, scale, problems);
        tab(R.string.records_tab);
        checkScreenText(MainActivity.class, language, scale, problems);
        clickId(R.id.shell_add_transaction);
        checkScreenText(lk.finora.app.ui.transactions.TransactionFormActivity.class, language, scale, problems);
        pressBack();
        awaitActivity(MainActivity.class);
        openImport(R.string.sms_csv_import);
        checkScreenText(lk.finora.app.ui.importer.CsvImportActivity.class, language, scale, problems);
        pressBack();
        awaitActivity(MainActivity.class);
        openImport(R.string.sms_access_title);
        checkScreenText(lk.finora.app.ui.sms.SmsAccessActivity.class, language, scale, problems);
        clickId(R.id.sms_paste_entry_action);
        checkScreenText(lk.finora.app.ui.sms.PasteSmsActivity.class, language, scale, problems);
        pressBack();
        awaitActivity(lk.finora.app.ui.sms.SmsAccessActivity.class);
        pressBack();
        awaitActivity(MainActivity.class);

        tab(R.string.plan_tab);
        checkScreenText(MainActivity.class, language, scale, problems);
        checkRoute(R.string.planning_guide, PlanningActivity.class, null, language, scale, problems);
        checkRoute(R.string.planning_simulator, PlanningActivity.class, null, language, scale, problems);
        checkRoute(R.string.budget_list_title, lk.finora.app.ui.budgets.BudgetListActivity.class,
                lk.finora.app.ui.budgets.BudgetFormActivity.class, language, scale, problems);
        checkRoute(R.string.bill_list_title, lk.finora.app.ui.bills.BillListActivity.class,
                lk.finora.app.ui.bills.BillFormActivity.class, language, scale, problems);
        checkRoute(R.string.goal_list_title, lk.finora.app.ui.goals.GoalListActivity.class,
                lk.finora.app.ui.goals.GoalFormActivity.class, language, scale, problems);
        clickText(R.string.goal_list_title);
        awaitActivity(lk.finora.app.ui.goals.GoalListActivity.class);
        if ("en".equals(language)) {
            clickId(R.id.records_add);
            awaitActivity(lk.finora.app.ui.goals.GoalFormActivity.class);
            enter(R.id.form_name, "Synthetic text-fit goal");
            enter(R.id.goal_target, "25000.00");
            clickId(R.id.records_save);
            awaitActivity(lk.finora.app.ui.goals.GoalListActivity.class);
        }
        awaitText("Synthetic text-fit goal");
        clickId(R.id.goal_open);
        checkScreenText(lk.finora.app.ui.goals.GoalDetailActivity.class, language, scale, problems);
        pressBack();
        awaitActivity(lk.finora.app.ui.goals.GoalListActivity.class);
        pressBack();
        awaitActivity(MainActivity.class);

        tab(R.string.insights_tab);
        checkScreenText(MainActivity.class, language, scale, problems);
        checkRoute(R.string.insight_open, lk.finora.app.ui.insights.InsightsActivity.class,
                null, language, scale, problems);
        checkRoute(R.string.advice_title, lk.finora.app.ui.advice.AdviceActivity.class,
                null, language, scale, problems);

        tab(R.string.more_tab);
        checkScreenText(MainActivity.class, language, scale, problems, R.id.profile_email);
        checkRoute(R.string.account_list_title, lk.finora.app.ui.accounts.AccountListActivity.class,
                lk.finora.app.ui.accounts.AccountFormActivity.class, language, scale, problems);
        checkRoute(R.string.category_list_title, lk.finora.app.ui.categories.CategoryListActivity.class,
                lk.finora.app.ui.categories.CategoryFormActivity.class, language, scale, problems);
        checkRoute(R.string.settings_title, lk.finora.app.ui.settings.SettingsActivity.class,
                null, language, scale, problems);
        checkRoute(R.string.history_title, lk.finora.app.ui.history.HistoryActivity.class,
                null, language, scale, problems);
        checkRoute(R.string.support_tickets, lk.finora.app.ui.support.SupportActivity.class,
                null, language, scale, problems);
    }

    private void checkRoute(int label, Class<? extends android.app.Activity> screen,
            Class<? extends android.app.Activity> form, String language, float scale,
            java.util.List<String> problems) {
        clickText(label);
        if (screen == lk.finora.app.ui.settings.SettingsActivity.class) {
            checkScreenText(screen, language, scale, problems, R.id.profile_email);
        } else {
            checkScreenText(screen, language, scale, problems);
        }
        if (form != null) {
            clickId(R.id.records_add);
            checkScreenText(form, language, scale, problems);
            pressBack();
            awaitActivity(screen);
        }
        pressBack();
        awaitActivity(MainActivity.class);
    }

    private static void checkScreenText(Class<? extends android.app.Activity> screen, String language,
            float scale, java.util.List<String> problems, int... intentionalEllipsis) {
        awaitActivity(screen);
        var instrumentation = InstrumentationRegistry.getInstrumentation();
        var localeReady = new AtomicBoolean();
        long deadline = SystemClock.elapsedRealtime() + UI_TIMEOUT_MS;
        do {
            instrumentation.runOnMainSync(() -> localeReady.set(
                    ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                            .stream().anyMatch(activity -> screen.isInstance(activity)
                                    && language.equals(activity.getResources().getConfiguration()
                                            .getLocales().get(0).getLanguage()))));
            if (localeReady.get()) break;
            SystemClock.sleep(100);
        } while (SystemClock.elapsedRealtime() < deadline);
        assertTrue("Expected " + screen.getSimpleName() + " in " + language, localeReady.get());
        instrumentation.waitForIdleSync();
        instrumentation.runOnMainSync(() -> {
            var activity = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                    .stream().filter(screen::isInstance).findFirst().orElseThrow();
            var config = activity.getResources().getConfiguration();
            assertEquals(language, config.getLocales().get(0).getLanguage());
            assertEquals(scale, config.fontScale, 0.01f);
            String night = InstrumentationRegistry.getArguments().getString("finoraExpectedNightMode");
            if (night != null) {
                int expected = "yes".equals(night) ? android.content.res.Configuration.UI_MODE_NIGHT_YES
                        : android.content.res.Configuration.UI_MODE_NIGHT_NO;
                assertEquals(expected, config.uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK);
            }
            String context = screen.getSimpleName() + "/" + language + "/" + scale;
            assertTrue("No visible text checked on " + context,
                    checkVisibleText(activity.findViewById(android.R.id.content), context, problems, intentionalEllipsis) > 0);
            android.util.Log.i("FinoraTextFitTest", "Checked " + context);
        });
    }

    private static int checkVisibleText(View view, String context, java.util.List<String> problems,
            int... intentionalEllipsis) {
        if (!view.isShown()) return 0;
        int count = 0;
        if (view instanceof TextView text && !(text instanceof EditText) && text.length() > 0) {
            var layout = text.getLayout();
            if (layout != null && text.getWidth() > 0 && text.getHeight() > 0) {
                count++;
                String label = context + ": " + text.getText();
                if (layout.getHeight() > text.getHeight() - text.getCompoundPaddingTop()
                        - text.getCompoundPaddingBottom() + 1) {
                    problems.add("Text height exceeded on " + label);
                }
                for (int line = 0; line < layout.getLineCount(); line++) {
                    boolean expectedEllipsis = text.getEllipsize() == android.text.TextUtils.TruncateAt.MIDDLE
                            && java.util.Arrays.stream(intentionalEllipsis).anyMatch(id -> id == text.getId());
                    if ((!expectedEllipsis && layout.getEllipsisCount(line) != 0)
                            || layout.getLineMax(line) > layout.getWidth() + 1f) {
                        problems.add("Text width exceeded on " + label);
                        break;
                    }
                }
            }
        }
        if (view instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) {
                count += checkVisibleText(group.getChildAt(i), context, problems, intentionalEllipsis);
            }
        }
        return count;
    }

    private void checkFaqLayout(String language, float scale, java.util.List<String> problems) {
        tab(R.string.more_tab);
        clickText(R.string.finance_help);
        checkScreenText(lk.finora.app.ui.help.FaqActivity.class, language, scale, problems);
        var instrumentation = InstrumentationRegistry.getInstrumentation();
        instrumentation.runOnMainSync(() -> {
            var activity = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                    .stream().filter(lk.finora.app.ui.help.FaqActivity.class::isInstance).findFirst().orElseThrow();
            // T68.3: four expandable entries. Open every answer, then check headings and that no text is cut.
            var labels = new java.util.ArrayList<android.widget.TextView>();
            labels.add(activity.findViewById(R.id.faq_heading));
            labels.add(activity.findViewById(R.id.faq_title));
            for (int entry : new int[]{R.id.faq_login, R.id.faq_navigation, R.id.faq_language, R.id.faq_privacy}) {
                var item = activity.findViewById(entry);
                var header = item.findViewById(R.id.faq_header);
                assertTrue(androidx.core.view.ViewCompat.isAccessibilityHeading(header));
                if (item.findViewById(R.id.faq_answer).getVisibility() != android.view.View.VISIBLE) header.performClick();
                assertEquals(android.view.View.VISIBLE, item.findViewById(R.id.faq_answer).getVisibility());
                labels.add(item.findViewById(R.id.faq_question));
                labels.add(item.findViewById(R.id.faq_answer));
            }
            assertTrue(androidx.core.view.ViewCompat.isAccessibilityHeading(labels.get(0)));
            assertTrue(androidx.core.view.ViewCompat.isAccessibilityHeading(labels.get(1)));
        });
        instrumentation.waitForIdleSync();
        instrumentation.runOnMainSync(() -> {
            var activity = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                    .stream().filter(lk.finora.app.ui.help.FaqActivity.class::isInstance).findFirst().orElseThrow();
            var labels = new java.util.ArrayList<android.widget.TextView>();
            labels.add(activity.findViewById(R.id.faq_heading));
            labels.add(activity.findViewById(R.id.faq_title));
            for (int entry : new int[]{R.id.faq_login, R.id.faq_navigation, R.id.faq_language, R.id.faq_privacy}) {
                var item = activity.findViewById(entry);
                labels.add(item.findViewById(R.id.faq_question));
                labels.add(item.findViewById(R.id.faq_answer));
            }
            for (int index = 0; index < labels.size(); index++) {
                var label = labels.get(index);
                var layout = label.getLayout();
                assertNotNull(layout);
                assertTrue(layout.getHeight() <= label.getHeight() - label.getCompoundPaddingTop()
                        - label.getCompoundPaddingBottom());
                for (int line = 0; line < layout.getLineCount(); line++) {
                    assertEquals(0, layout.getEllipsisCount(line));
                    assertTrue("FAQ label " + index + ", line " + line + " exceeds its text width",
                            layout.getLineMax(line) <= layout.getWidth() + 1f);
                }
            }
        });
        pressBack();
        awaitActivity(MainActivity.class);
    }

    @Test public void moreRoutesRestoreAccessibilityFocus() {
        var arguments = InstrumentationRegistry.getArguments();
        org.junit.Assume.assumeTrue("Requires TalkBack on the isolated device",
                "true".equals(arguments.getString("finoraCheckBackFocus")));
        var sinhala = new android.content.res.Configuration(app.getResources().getConfiguration());
        sinhala.setLocale(java.util.Locale.forLanguageTag("si"));
        try (var screen = ActivityScenario.launch(LoginActivity.class)) {
            signInNewUser(UUID.randomUUID().toString().replace("-", ""));
            tab(R.string.more_tab);
            checkBackFocus(R.string.finance_help, lk.finora.app.ui.help.FaqActivity.class, MainActivity.class);
            checkBackFocus(R.string.support_tickets, lk.finora.app.ui.support.SupportActivity.class, MainActivity.class);
            clickText(R.string.language_selector);
            dialogChoice(app.getString(R.string.language_sinhala));
            await(By.desc(app.createConfigurationContext(sinhala).getString(R.string.more_tab)));
            tab(R.string.more_tab);
            checkBackFocus(R.string.finance_help, lk.finora.app.ui.help.FaqActivity.class, MainActivity.class);
            checkBackFocus(R.string.support_tickets, lk.finora.app.ui.support.SupportActivity.class, MainActivity.class);
        }
    }

    @Test public void staffSupportRestoresAccessibilityFocus() {
        var arguments = InstrumentationRegistry.getArguments();
        org.junit.Assume.assumeTrue("Requires TalkBack and isolated STAFF fixtures",
                "true".equals(arguments.getString("finoraCheckBackFocus"))
                        && "true".equals(arguments.getString("finoraSupportFixtures")));
        try (var screen = ActivityScenario.launch(LoginActivity.class)) {
            signInStaff(REVIEWER, SUPPORT_FIXTURE_PASSWORD);
            checkBackFocus(R.string.support_tickets, lk.finora.app.ui.support.SupportActivity.class,
                    lk.finora.app.ui.staff.StaffHomeActivity.class);
        }
    }

    private void checkBackFocus(int label, Class<? extends android.app.Activity> screen,
                               Class<? extends android.app.Activity> origin) {
        var automation = InstrumentationRegistry.getInstrumentation().getUiAutomation(
                android.app.UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES);
        var manager = app.getSystemService(android.view.accessibility.AccessibilityManager.class);
        long serviceDeadline = SystemClock.elapsedRealtime() + UI_TIMEOUT_MS;
        while (!manager.isTouchExplorationEnabled() && SystemClock.elapsedRealtime() < serviceDeadline) {
            SystemClock.sleep(100);
        }
        assertTrue("Touch exploration must be enabled", manager.isTouchExplorationEnabled());
        String expected = app.getString(label);
        var root = automation.getRootInActiveWindow();
        assertNotNull(root);
        var button = root.findAccessibilityNodeInfosByText(expected).stream()
                .filter(node -> node.isClickable() && node.getText() != null
                        && expected.equalsIgnoreCase(node.getText().toString()))
                .findFirst().orElseThrow();
        button.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS);
        assertTrue(button.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK));
        awaitActivity(screen);
        long now = SystemClock.uptimeMillis();
        for (int action : new int[]{android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.ACTION_UP}) {
            assertTrue(automation.injectInputEvent(
                    new android.view.KeyEvent(now, now, action, android.view.KeyEvent.KEYCODE_BACK, 0), true));
        }
        awaitActivity(origin);
        long deadline = SystemClock.elapsedRealtime() + 3000;
        CharSequence actual = null;
        do {
            var focused = automation.findFocus(android.view.accessibility.AccessibilityNodeInfo.FOCUS_ACCESSIBILITY);
            if (focused != null && app.getPackageName().contentEquals(focused.getPackageName())) {
                actual = focused.getText() != null ? focused.getText() : focused.getContentDescription();
                if (actual != null && expected.equalsIgnoreCase(actual.toString())) return;
            }
            SystemClock.sleep(100);
        } while (SystemClock.elapsedRealtime() < deadline);
        fail("Expected restored focus " + expected + ", observed " + actual);
    }

    @Test public void adminManagesAdminsAndPromotesAnIsolatedSyntheticUser() {
        org.junit.Assume.assumeTrue("Requires the disposable ADMIN fixture",
                "true".equals(InstrumentationRegistry.getArguments().getString("finoraAdminFixture")));
        String identity = UUID.randomUUID().toString().replace("-", "");
        String userEmail = "t51-" + identity + "@example.test";
        String createdEmail = "admin-" + identity + "@example.test";
        try (var screen = ActivityScenario.launch(LoginActivity.class)) {
            signInNewUser(identity);
            signOut();
            signInAdmin("delivery-admin@example.test", "Synthetic9-delivery-admin");
            clickText(R.string.admin_manage_admins);
            awaitButton(R.string.admin_create_admin);
            clickText(R.string.admin_create_admin);
            typeFixture(onView(withHint(R.string.admin_new_email)).inRoot(isDialog()), createdEmail);
            typeFixture(onView(withHint(R.string.admin_new_name)).inRoot(isDialog()), "Synthetic new administrator");
            typeFixture(onView(withHint(R.string.admin_new_password)).inRoot(isDialog()), "Synthetic2026");
            typeFixture(onView(withHint(R.string.admin_confirm_password)).inRoot(isDialog()), "Synthetic2026");
            confirm();
            await(By.textContains(createdEmail));
            pressBack();
            awaitActivity(lk.finora.app.ui.admin.AdminHomeActivity.class);
            signOut();
            signInAdmin(createdEmail, "Synthetic2026");
            signOut();
            signInAdmin("delivery-admin@example.test", "Synthetic9-delivery-admin");
            clickText(R.string.admin_manage_admins);
            await(By.textContains(createdEmail));
            String disable = app.getString(R.string.admin_disable_user) + ". Synthetic new administrator · "
                    + createdEmail + " · " + app.getString(R.string.support_active);
            onView(withContentDescription(disable)).perform(reveal(), activateControl());
            confirm();
            await(By.descContains(createdEmail + " · " + app.getString(R.string.admin_inactive)));
            pressBack();
            awaitActivity(lk.finora.app.ui.admin.AdminHomeActivity.class);
            clickText(R.string.admin_manage_users);
            await(By.textContains(userEmail));
            String makeStaff = app.getString(R.string.admin_make_staff) + ". Synthetic UI user · "
                    + userEmail + " · " + app.getString(R.string.support_active);
            onView(withContentDescription(makeStaff)).perform(reveal(), activateControl());
            var approval = onView(withHint(R.string.admin_promote_confirmation)).inRoot(isDialog());
            approval.check(matches(isDisplayed()));
            onView(withText(app.getString(R.string.admin_promote_warning, userEmail)))
                    .inRoot(isDialog()).check(matches(isDisplayed()));
            typeFixture(approval, "DELETE_FINANCIAL_DAT");
            confirm();
            approval.check(matches(androidx.test.espresso.matcher.ViewMatchers.hasErrorText(
                    app.getString(R.string.records_invalid))));
            typeFixture(approval, "DELETE_FINANCIAL_DATA");
            confirm();
            assertTrue(device.wait(Until.gone(By.textContains(userEmail)), UI_TIMEOUT_MS));
            pressBack();
            awaitActivity(lk.finora.app.ui.admin.AdminHomeActivity.class);
            signOut();
            signInStaff(userEmail, "Test-" + identity + "-9");
        }
    }

    @Test public void recoveryOpensInBothLanguagesAndRejectsAnInvalidCode() {
        try (var screen = ActivityScenario.launch(LoginActivity.class)) {
            clickId(R.id.forgot_password);
            awaitActivity(lk.finora.app.ui.login.PasswordResetActivity.class);
            typeFixture(onView(withId(R.id.reset_email)), "unknown-" + UUID.randomUUID() + "@example.test");
            clickText(R.string.reset_request);
            awaitText(app.getString(R.string.reset_code_title));
            typeFixture(onView(withId(R.id.reset_code_input)), "012345");
            typeFixture(onView(withId(R.id.reset_password)), "Synthetic2026");
            typeFixture(onView(withId(R.id.reset_repeat)), "Synthetic2026");
            onView(allOf(withText(R.string.reset_confirm), isAssignableFrom(android.widget.Button.class)))
                    .perform(reveal(), activateControl());
            awaitText(app.getString(R.string.reset_code_invalid));
            pressBack();  // T69.2: Back from the code step returns to the email step first
            awaitText(app.getString(R.string.reset_title));
            pressBack();
            awaitActivity(LoginActivity.class);
            chooseTestLanguage("si");
            clickId(R.id.forgot_password);
            awaitActivity(lk.finora.app.ui.login.PasswordResetActivity.class);
            var config = new android.content.res.Configuration(app.getResources().getConfiguration());
            config.setLocale(java.util.Locale.forLanguageTag("si"));
            awaitText(app.createConfigurationContext(config).getString(R.string.reset_request));
        }
    }

    @Test public void successfulResetReturnsToLoginWithConfirmation() {
        try (var screen = ActivityScenario.launch(LoginActivity.class)) {
            clickId(R.id.forgot_password);
            awaitActivity(lk.finora.app.ui.login.PasswordResetActivity.class);
            var instrumentation = InstrumentationRegistry.getInstrumentation();
            instrumentation.runOnMainSync(() -> {
                var active = ActivityLifecycleMonitorRegistry.getInstance()
                        .getActivitiesInStage(Stage.RESUMED).stream().findFirst().orElseThrow();
                assertTrue(active instanceof lk.finora.app.ui.login.PasswordResetActivity);
                var api = (lk.finora.app.data.api.AuthApi) java.lang.reflect.Proxy.newProxyInstance(
                        lk.finora.app.data.api.AuthApi.class.getClassLoader(),
                        new Class<?>[]{lk.finora.app.data.api.AuthApi.class}, (proxy, method, ignored) ->
                                switch (method.getName()) {
                                    case "requestPasswordReset" -> resetReply(202);
                                    case "resetPassword" -> resetReply(204);
                                    default -> throw new AssertionError("Unexpected request in reset fixture");
                                });
                try {
                    var field = active.getClass().getDeclaredField("api");
                    field.setAccessible(true);
                    field.set(active, api);
                } catch (ReflectiveOperationException exception) {
                    throw new AssertionError("Unable to attach the isolated reset fixture", exception);
                }
            });
            typeFixture(onView(withId(R.id.reset_email)), "synthetic-reset@example.test");
            clickText(R.string.reset_request);
            awaitText(app.getString(R.string.reset_code_title));
            typeFixture(onView(withId(R.id.reset_code_input)), "012345");
            typeFixture(onView(withId(R.id.reset_password)), "Synthetic2026");
            typeFixture(onView(withId(R.id.reset_repeat)), "Synthetic2026");
            onView(allOf(withText(R.string.reset_confirm), isAssignableFrom(android.widget.Button.class)))
                    .perform(reveal(), activateControl());
            awaitActivity(LoginActivity.class);
            onView(withId(R.id.state_message)).check(matches(withText(R.string.reset_success)))
                    .perform(reveal()).check(matches(isDisplayed()));
            onView(withId(R.id.password)).check(matches(withText("")));
        }
    }

    private static retrofit2.Call<Void> resetReply(int status) {
        return new retrofit2.Call<>() {
            private boolean invoked;
            private boolean cancelled;

            @Override public retrofit2.Response<Void> execute() {
                invoked = true;
                return retrofit2.Response.success(status, null);
            }
            @Override public void enqueue(retrofit2.Callback<Void> callback) {
                if (!cancelled) callback.onResponse(this, execute());
            }
            @Override public boolean isExecuted() { return invoked; }
            @Override public void cancel() { cancelled = true; }
            @Override public boolean isCanceled() { return cancelled; }
            @Override public retrofit2.Call<Void> clone() { return resetReply(status); }
            @Override public okhttp3.Request request() {
                return new okhttp3.Request.Builder().url(BuildConfig.API_BASE_URL).build();
            }
            @Override public okio.Timeout timeout() { return okio.Timeout.NONE; }
        };
    }

    @Test public void adminListsCreatesAndDisablesStaff() {
        var arguments = InstrumentationRegistry.getArguments();
        org.junit.Assume.assumeTrue("Requires a disposable ADMIN bootstrap",
                "true".equals(arguments.getString("finoraAdminFixture")));
        String adminEmail = "delivery-admin@example.test";
        String adminPassword = "Synthetic9-delivery-admin";
        String staffEmail = "staff-" + UUID.randomUUID() + "@example.test";
        String fullName = "Synthetic provisioning staff";
        try (var screen = ActivityScenario.launch(LoginActivity.class)) {
            signInNewUser(UUID.randomUUID().toString().replace("-", ""));
            awaitActivity(MainActivity.class);
            assertEquals("USER", sessions.verifiedSession().role);
            signOut();
            assertNull(sessions.session());

            // ADMIN creates an ACTIVE staff account; it signs in on the same form.
            signInAdmin(adminEmail, adminPassword);
            assertEquals("ADMIN", sessions.verifiedSession().role);
            clickText(R.string.staff_manage);
            awaitButton(R.string.staff_create);
            clickText(R.string.staff_create);
            typeFixture(onView(withHint(R.string.admin_new_email)).inRoot(isDialog()), staffEmail);
            typeFixture(onView(withHint(R.string.admin_new_name)).inRoot(isDialog()), fullName);
            typeFixture(onView(withHint(R.string.admin_new_password)).inRoot(isDialog()), "Synthetic9-staff-pass");
            typeFixture(onView(withHint(R.string.admin_confirm_password)).inRoot(isDialog()), "Synthetic9-staff-pass");
            confirm();
            String summary = fullName + " · " + staffEmail + " · " + app.getString(R.string.support_active);
            await(By.desc(summary));
            pressBack();
            awaitActivity(lk.finora.app.ui.admin.AdminHomeActivity.class);
            signOut();
            assertNull(sessions.session());

            signInStaff(staffEmail, "Synthetic9-staff-pass");
            assertEquals("STAFF", sessions.verifiedSession().role);
            signOut();
            assertNull(sessions.session());

            signInAdmin(adminEmail, adminPassword);
            assertEquals("ADMIN", sessions.verifiedSession().role);
            clickText(R.string.staff_manage);
            String disable = app.getString(R.string.staff_disable) + ". " + summary;
            await(By.desc(disable));
            onView(withContentDescription(disable)).perform(reveal(), activateControl());
            onView(withId(android.R.id.message)).inRoot(isDialog()).check(matches(withText(staffEmail)));
            confirm();
            await(By.desc(fullName + " · " + staffEmail + " · " + app.getString(R.string.admin_inactive)));
            pressBack();
            awaitActivity(lk.finora.app.ui.admin.AdminHomeActivity.class);
            signOut();
            assertNull(sessions.session());

            enter(R.id.email, staffEmail);
            enter(R.id.password, "Synthetic9-staff-pass");
            clickId(R.id.sign_in);
            awaitText(app.getString(R.string.account_disabled));
            assertNull("A disabled staff account must not get a session", sessions.session());
        }
    }

    private static void typeFixture(androidx.test.espresso.ViewInteraction field, String value) {
        field.perform(reveal(), new ViewAction() {
            @Override public Matcher<View> getConstraints() { return isAssignableFrom(EditText.class); }
            @Override public String getDescription() { return "enter disposable fixture input"; }
            @Override public void perform(UiController controller, View view) { ((EditText) view).setText(value); }
        });
    }

    private static void signInAdmin(String email, String password) {
        enter(R.id.email, email);
        enter(R.id.password, password);
        clickId(R.id.sign_in);
        awaitActivity(lk.finora.app.ui.admin.AdminHomeActivity.class);
    }

    @Test public void adminUserSearchHintFitsAtLargeText() {
        org.junit.Assume.assumeTrue("Requires a disposable ADMIN bootstrap",
                "true".equals(InstrumentationRegistry.getArguments().getString("finoraAdminFixture")));
        String identity = UUID.randomUUID().toString().replace("-", "");
        String email = "t51-" + identity + "@example.test";
        var runner = InstrumentationRegistry.getInstrumentation();
        try (var screen = ActivityScenario.launch(LoginActivity.class)) {
            signInNewUser(identity);
            signOut();
            runner.runOnMainSync(() -> LocaleHelper.apply("SI"));
            awaitActivity(LoginActivity.class);
            signInAdmin("delivery-admin@example.test", "Synthetic9-delivery-admin");
            clickText(R.string.admin_manage_users);
            awaitActivity(lk.finora.app.ui.admin.AdminDirectoryActivity.class);
            onView(withId(R.id.staff_list_search)).check((view, failure) -> {
                if (failure != null) throw failure;
                var field = (EditText) view;
                var config = field.getResources().getConfiguration();
                assertEquals("si", config.getLocales().get(0).getLanguage());
                assertEquals(1.3f, config.fontScale, 0.01f);
                String hint = field.getResources().getString(R.string.admin_user_search);
                assertEquals(hint, String.valueOf(field.getHint()));
                assertEquals(hint, String.valueOf(field.createAccessibilityNodeInfo().getHintText()));
                int available = field.getWidth() - field.getCompoundPaddingLeft() - field.getCompoundPaddingRight();
                assertTrue("Expanded Sinhala hint fits without ellipsis",
                        android.text.Layout.getDesiredWidth(hint, field.getPaint()) <= available);
            });
            enter(R.id.staff_list_search, "absent-" + identity + "@example.test");
            clickId(R.id.staff_list_search_go);
            awaitText(app.getString(R.string.records_empty));
            enter(R.id.staff_list_search, email);
            onView(withId(R.id.staff_list_search)).perform(androidx.test.espresso.action.ViewActions.pressImeActionButton());
            await(By.descContains(email));
        } finally {
            runner.runOnMainSync(() -> LocaleHelper.apply("EN"));
        }
    }

    @Test public void adminDashboardOpensWorkingUserAndCategoryManagement() {
        org.junit.Assume.assumeTrue("Requires a disposable ADMIN bootstrap",
                "true".equals(InstrumentationRegistry.getArguments().getString("finoraAdminFixture")));
        String identity = UUID.randomUUID().toString().replace("-", "");
        String email = "t51-" + identity + "@example.test";
        try (var screen = ActivityScenario.launch(LoginActivity.class)) {
            signInNewUser(identity);
            signOut();
            signInAdmin("delivery-admin@example.test", "Synthetic9-delivery-admin");
            clickText(R.string.admin_manage_users);
            typeFixture(onView(withHint(R.string.admin_user_search)), email);
            clickText(R.string.admin_search);
            awaitButton(R.string.admin_disable_user);
            clickText(R.string.admin_disable_user);
            confirm();
            awaitButton(R.string.admin_enable_user);
            clickText(R.string.admin_enable_user);
            confirm();
            awaitButton(R.string.admin_disable_user);
            pressBack();
            awaitActivity(lk.finora.app.ui.admin.AdminHomeActivity.class);
            clickText(R.string.admin_default_categories);
            awaitButton(R.string.records_add);
            clickText(R.string.records_add);
            String name = "Synthetic default " + identity.substring(0, 8);
            String sinhala = "පරීක්ෂණ " + identity.substring(0, 8);
            typeFixture(onView(withHint(R.string.admin_category_name_en)).inRoot(isDialog()), name);
            typeFixture(onView(withHint(R.string.admin_category_name_si)).inRoot(isDialog()), sinhala);
            confirm();
            // T71: each default category is a card whose header reads this summary.
            String row = name + " · " + sinhala + " · " + app.getString(R.string.support_active);
            awaitDescriptionShown(row);
            onView(withContentDescription(app.getString(R.string.records_edit) + ". " + row))
                    .perform(reveal(), activateControl());
            typeFixture(onView(withHint(R.string.admin_category_name_en)).inRoot(isDialog()), name + " edited");
            confirm();
            row = name + " edited · " + sinhala + " · " + app.getString(R.string.support_active);
            awaitDescriptionShown(row);
            onView(withContentDescription(app.getString(R.string.records_remove) + ". " + row))
                    .perform(reveal(), activateControl());
            confirm();
            assertTrue(device.wait(Until.gone(By.desc(row)), UI_TIMEOUT_MS));
            pressBack();
            awaitActivity(lk.finora.app.ui.admin.AdminHomeActivity.class);
            clickText(R.string.sms_diagnostic_admin);
            awaitButton(R.string.sms_format_sample_check);
            clickText(R.string.sms_format_sample_check);
            typeFixture(onView(withHint(R.string.sms_format_synthetic_sample)), "Synthetic unmatched text");
            clickText(R.string.sms_format_sample_check);
            // T70.3: the two results are separate lines with an icon each.
            awaitText(app.getString(R.string.sms_format_approved_match));
            awaitShown(app.getString(R.string.sms_format_sample_unmatched));
        }
    }

    @Test public void userExportsThroughSystemPickerAndConfirmsAccountDeletion() {
        org.junit.Assume.assumeTrue("Creates a synthetic export on the isolated emulator",
                "true".equals(InstrumentationRegistry.getArguments().getString("finoraDataRightsFixture")));
        String identity = UUID.randomUUID().toString().replace("-", "");
        try (var screen = ActivityScenario.launch(LoginActivity.class)) {
            signInNewUser(identity);
            tab(R.string.more_tab);
            clickText(R.string.settings_title);
            awaitActivity(lk.finora.app.ui.settings.SettingsActivity.class);
            clickText(R.string.settings_export_data);
            var save = device.wait(Until.findObject(By.text(java.util.regex.Pattern.compile("Save",
                    java.util.regex.Pattern.CASE_INSENSITIVE))), UI_TIMEOUT_MS);
            assertNotNull("System document picker did not offer Save", save);
            save.click();
            awaitText(app.getString(R.string.settings_export_saved));
            clickText(R.string.settings_delete);
            confirm();
            typeFixture(onView(withHint(R.string.password)).inRoot(isDialog()), "Test-" + identity + "-9");
            confirm();
            awaitActivity(LoginActivity.class);
        }
    }

    @Test public void adminCanDiscardAnUnpublishedNsbDraft() {
        org.junit.Assume.assumeTrue("Requires a disposable ADMIN bootstrap",
                "true".equals(InstrumentationRegistry.getArguments().getString("finoraAdminFixture")));
        try (var screen = ActivityScenario.launch(LoginActivity.class)) {
            signInAdmin("delivery-admin@example.test", "Synthetic9-delivery-admin");
            clickText(R.string.sms_diagnostic_admin);
            awaitButton(R.string.sms_format_draft);
            clickText(R.string.sms_format_draft);
            typeFixture(onView(withHint(R.string.sms_format_revision_number)).inRoot(isDialog()), "999");
            confirm();
            String draft = app.getString(R.string.sms_format_revision, 999, app.getString(R.string.support_draft_state));
            awaitText(draft);
            onView(withContentDescription(app.getString(R.string.records_remove) + ". " + draft))
                    .perform(reveal(), activateControl());
            confirm();
            assertTrue("Draft still visible after discard", device.wait(Until.gone(By.text(draft)), UI_TIMEOUT_MS));
            awaitText(app.getString(R.string.sms_format_revision, 1, app.getString(R.string.support_active)));
        }
    }

    @Test public void withdrawnUserMustExplicitlyRestoreConsentBeforeFreshSignIn() {
        org.junit.Assume.assumeTrue("Requires an isolated consent fixture",
                "true".equals(InstrumentationRegistry.getArguments().getString("finoraConsentFixture")));
        String identity = UUID.randomUUID().toString().replace("-", "");
        try (var screen = ActivityScenario.launch(LoginActivity.class)) {
            signInNewUser(identity);
            tab(R.string.more_tab);
            clickText(R.string.settings_title);
            awaitActivity(lk.finora.app.ui.settings.SettingsActivity.class);
            clickText(R.string.settings_withdraw);
            onView(withText(R.string.settings_withdraw_action)).inRoot(isDialog()).perform(activateControl());
            awaitActivity(LoginActivity.class);
            enter(R.id.email, "t51-" + identity + "@example.test");
            enter(R.id.password, "Test-" + identity + "-9");
            clickId(R.id.sign_in);
            awaitText(app.getString(R.string.consent_recover_title));
            onView(withText(R.string.consent_continue)).inRoot(isDialog()).perform(reveal())
                    .check(matches(not(isEnabled())));
            onView(withId(android.R.id.button2)).inRoot(isDialog()).perform(activateControl());
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> LocaleHelper.apply("SI"));
            var configuration = new android.content.res.Configuration(app.getResources().getConfiguration());
            configuration.setLocale(java.util.Locale.forLanguageTag("si"));
            var sinhala = app.createConfigurationContext(configuration);
            awaitText(sinhala.getString(R.string.sign_in));
            enter(R.id.email, "t51-" + identity + "@example.test");
            enter(R.id.password, "Test-" + identity + "-9");
            clickId(R.id.sign_in);
            awaitText(sinhala.getString(R.string.consent_recover_title));
            onView(withText(R.string.consent_recover_title)).inRoot(isDialog()).check(unclippedConsentLabel());
            onView(withText(R.string.consent_continue)).inRoot(isDialog()).perform(reveal())
                    .check(matches(not(isEnabled())));
            onView(withText(R.string.register_consent)).inRoot(isDialog()).perform(reveal(), activateControl());
            onView(withText(R.string.consent_continue)).inRoot(isDialog()).perform(reveal(), activateControl());
            awaitText(sinhala.getString(R.string.consent_restored));
            onView(withText(R.string.consent_restored)).perform(reveal()).check(unclippedConsentLabel());
            awaitActivity(LoginActivity.class);
            enter(R.id.password, "Test-" + identity + "-9");
            clickId(R.id.sign_in);
            awaitActivity(lk.finora.app.ui.main.MainActivity.class);
            tab(R.string.more_tab);
            clickText(R.string.settings_title);
            awaitActivity(lk.finora.app.ui.settings.SettingsActivity.class);
            clickText(R.string.settings_delete);
            onView(withId(android.R.id.message)).inRoot(isDialog())
                    .check(matches(withText(R.string.settings_delete_confirm))).check(unclippedConsentLabel());
            onView(withId(android.R.id.button2)).inRoot(isDialog()).perform(activateControl());
        }
    }

    private static androidx.test.espresso.ViewAssertion unclippedConsentLabel() {
        return (view, failure) -> {
            if (failure != null) throw failure;
            assertTrue(isDisplayed().matches(view));
            var label = (android.widget.TextView) view;
            var layout = label.getLayout();
            assertNotNull(layout);
            assertTrue(layout.getHeight() <= label.getHeight() - label.getCompoundPaddingTop()
                    - label.getCompoundPaddingBottom());
            for (int line = 0; line < layout.getLineCount(); line++) {
                assertEquals(0, layout.getEllipsisCount(line));
                assertTrue(layout.getLineMax(line) <= layout.getWidth() + 1f);
            }
        };
    }

    @Test public void adminEditsValidatesPublishesActivatesAndRollsBackNsbDraft() {
        org.junit.Assume.assumeTrue("Requires a disposable ADMIN bootstrap",
                "true".equals(InstrumentationRegistry.getArguments().getString("finoraAdminFixture")));
        try (var screen = ActivityScenario.launch(LoginActivity.class)) {
            signInAdmin("delivery-admin@example.test", "Synthetic9-delivery-admin");
            clickText(R.string.sms_diagnostic_admin);
            awaitButton(R.string.sms_format_draft);
            clickText(R.string.sms_format_draft);
            typeFixture(onView(withHint(R.string.sms_format_revision_number)).inRoot(isDialog()), "991");
            confirm();
            String draft = app.getString(R.string.sms_format_revision, 991, app.getString(R.string.support_draft_state));
            awaitText(draft);
            formatRevisionAction(R.string.records_edit, draft);
            awaitActivity(lk.finora.app.ui.support.FormatSampleActivity.class);
            assertTrue("Draft could not be loaded", device.wait(
                    Until.hasObject(By.text(java.util.regex.Pattern.compile(java.util.regex.Pattern.quote(
                            app.getString(R.string.records_save)), java.util.regex.Pattern.CASE_INSENSITIVE))
                            .enabled(true)), UI_TIMEOUT_MS));
            clickText(R.string.records_save);
            awaitText(draft);
            formatRevisionAction(R.string.sms_format_validate_approved, draft);
            confirm();
            awaitText(app.getString(R.string.sms_format_fixture_result, 3, app.getString(R.string.sms_format_sample_matched)));
            formatRevisionAction(R.string.sms_format_publish, draft);
            confirm();
            String published = app.getString(R.string.sms_format_revision, 991, app.getString(R.string.sms_format_published));
            awaitText(published);
            formatRevisionAction(R.string.sms_format_activate, published);
            confirm();
            String active = app.getString(R.string.sms_format_revision, 991, app.getString(R.string.support_active));
            awaitText(active);
            String prior = app.getString(R.string.sms_format_revision, 1, app.getString(R.string.sms_format_published));
            formatRevisionAction(R.string.sms_format_activate, prior);
            confirm();
            awaitText(app.getString(R.string.sms_format_revision, 1, app.getString(R.string.support_active)));
        }
    }

    private void formatRevisionAction(int label, String revision) {
        onView(withContentDescription(app.getString(label) + ". " + revision)).perform(reveal(), activateControl());
    }

    @Test public void registrationRequiresBothConsentCheckboxesInEachLanguage() {
        try (var screen = ActivityScenario.launch(RegisterActivity.class)) {
            checkConsentGate();
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> LocaleHelper.apply("SI"));
            var sinhala = new android.content.res.Configuration(app.getResources().getConfiguration());
            sinhala.setLocale(java.util.Locale.forLanguageTag("si"));
            // T69.2: the taller consent card can leave the heading above the restored scroll position.
            awaitShown(app.createConfigurationContext(sinhala).getString(R.string.register_consent_heading));
            checkConsentGate();
        }
    }

    private static void checkConsentGate() {
        for (int field : new int[]{R.id.register_email, R.id.register_name, R.id.register_password,
                R.id.register_language, R.id.register_consent_heading, R.id.register_over18, R.id.register_consent}) {
            onView(withId(field)).perform(reveal()).check(matches(isDisplayed()));
        }
        onView(withText(R.string.register_consent_records)).perform(reveal()).check(matches(isDisplayed()));
        onView(withId(R.id.register_submit)).check(matches(not(isEnabled())));
        clickId(R.id.register_over18);
        onView(withId(R.id.register_submit)).check(matches(not(isEnabled())));
        clickId(R.id.register_consent);
        onView(withId(R.id.register_submit)).check(matches(isEnabled()));
        clickId(R.id.register_over18);
        onView(withId(R.id.register_submit)).check(matches(not(isEnabled())));
        clickId(R.id.register_consent);
    }

    @Test public void savingsGoalProgressSurvivesRetryAndLoginReplacement() throws Exception {
        var list = lk.finora.app.ui.goals.GoalListActivity.class;
        var detail = lk.finora.app.ui.goals.GoalDetailActivity.class;
        var form = lk.finora.app.ui.goals.GoalFormActivity.class;
        String language = InstrumentationRegistry.getArguments().getString("finoraSmsLanguage", "EN")
                .toLowerCase(java.util.Locale.ROOT);
        String owner = UUID.randomUUID().toString().replace("-", "");
        String name = "Synthetic reserve goal";
        try (var login = ActivityScenario.launch(LoginActivity.class)) {
            signInNewUser(owner);
            var reads = new AtomicInteger();
            try (var transport = new PlanningTransportFixture(sessions, chain -> {
                var request = chain.request();
                if ("GET".equals(request.method()) && "/api/v1/goals".equals(request.url().encodedPath())
                        && reads.incrementAndGet() == 1) {
                    throw new IOException("Synthetic goal connection failure");
                }
                return chain.proceed(request);
            })) {
                openGoalList();
                awaitButton(R.string.records_retry);
                clickId(R.id.records_retry);
                awaitText(app.getString(R.string.records_empty));
                assertEquals(2, reads.get());
                pressBack();
                awaitActivity(MainActivity.class);
            }
            openGoalList();
            clickId(R.id.records_add);
            awaitActivity(form);
            enter(R.id.form_name, name);
            enter(R.id.goal_target, "0.00");
            clickId(R.id.records_save);
            awaitShown(app.getString(R.string.budget_limit_invalid));
            enter(R.id.goal_target, "100.07");
            clickId(R.id.records_save);
            awaitActivity(list);
            awaitGoalProgress("0.00", "100.07", "100.07", 0);
            clickId(R.id.goal_open);
            awaitActivity(detail);
            clickId(R.id.goal_edit);
            awaitActivity(form);
            onView(withId(R.id.goal_target)).check(matches(withText("100.07")));
            enter(R.id.goal_target, "120.19");
            clickId(R.id.records_save);
            awaitActivity(detail);
            awaitGoalProgress("0.00", "120.19", "120.19", 0);
            enter(R.id.contribution_amount, "0.00");
            clickId(R.id.contribution_add);
            awaitShown(app.getString(R.string.budget_limit_invalid));
            enter(R.id.contribution_amount, "48.13");
            clickId(R.id.contribution_add);
            awaitGoalProgress("48.13", "120.19", "72.06", 40);
            enter(R.id.contribution_amount, "72.07");
            clickId(R.id.contribution_add);
            awaitGoalProgress("120.20", "120.19", "0.00", 100);
            var completed = new org.json.JSONArray(readFixtureApi("goals")).getJSONObject(0);
            assertEquals("DONE", completed.getString("status"));
            removeGoalContribution("72.07");
            awaitGoalProgress("48.13", "120.19", "72.06", 40);
            var problems = new java.util.ArrayList<String>();
            checkScreenText(detail, language, 1.3f, problems);
            pressBack();
            awaitActivity(list);
            checkScreenText(list, language, 1.3f, problems);
            assertTrue(String.join("\n", problems), problems.isEmpty());
            pressBack();
            awaitActivity(MainActivity.class);
            tab(R.string.home_tab);
            String progress = app.getString(R.string.goal_progress_text, "48.13", "120.19", "72.06", 40);
            onView(withContentDescription(name + ", " + progress)).perform(reveal()).check(matches(isDisplayed()));
            signOut();
            signInNewUser(UUID.randomUUID().toString().replace("-", ""));
            openGoalList();
            awaitText(app.getString(R.string.records_empty));
            pressBack();
            awaitActivity(MainActivity.class);
            signOut();
            enter(R.id.email, "t51-" + owner + "@example.test");
            enter(R.id.password, "Test-" + owner + "-9");
            clickId(R.id.sign_in);
            awaitActivity(MainActivity.class);
            openGoalList();
            awaitGoalProgress("48.13", "120.19", "72.06", 40);
            clickId(R.id.goal_open);
            awaitActivity(detail);
            clickId(R.id.goal_delete);
            confirm();
            awaitActivity(list);
            awaitText(app.getString(R.string.records_empty));
            assertEquals(0, new org.json.JSONArray(readFixtureApi("goals")).length());
        }
    }

    private static void openGoalList() {
        tab(R.string.plan_tab);
        clickText(R.string.goal_list_title);
        awaitActivity(lk.finora.app.ui.goals.GoalListActivity.class);
    }

    private void awaitGoalProgress(String saved, String target, String remaining, int percent) {
        await(By.descContains(app.getString(R.string.goal_progress_text, saved, target, remaining, percent)));
    }

    private void removeGoalContribution(String amount) {
        String contribution = app.getString(R.string.goal_contribution_row, "", amount).trim();
        await(By.descContains(contribution));
        onView(allOf(withId(R.id.record_remove), withContentDescription(containsString(contribution))))
                .perform(reveal(), activateControl());
        confirm();
    }

    @Test public void budgetCrudSurvivesRetryAndLoginReplacement() throws Exception {
        var list = lk.finora.app.ui.budgets.BudgetListActivity.class;
        var form = lk.finora.app.ui.budgets.BudgetFormActivity.class;
        var month = java.time.YearMonth.now(java.time.ZoneId.of("Asia/Colombo"));
        String language = InstrumentationRegistry.getArguments().getString("finoraSmsLanguage", "EN")
                .toLowerCase(java.util.Locale.ROOT);
        String owner = UUID.randomUUID().toString().replace("-", "");
        try (var login = ActivityScenario.launch(LoginActivity.class)) {
            signInNewUser(owner);
            var categories = new org.json.JSONArray(readFixtureApi("categories"));
            String category = "Food";
            if ("si".equals(language)) {
                long foodId = categoryFixtureId(categories, category);
                for (int i = 0; i < categories.length(); i++) {
                    var row = categories.getJSONObject(i);
                    if (row.getLong("id") == foodId) category = row.getString("nameSi");
                }
            }
            var loads = new AtomicInteger();
            try (var transport = new PlanningTransportFixture(sessions, chain -> {
                var request = chain.request();
                if ("GET".equals(request.method()) && "/api/v1/budgets".equals(request.url().encodedPath())
                        && loads.incrementAndGet() == 1) {
                    throw new IOException("Synthetic budget connection failure");
                }
                return chain.proceed(request);
            })) {
                openBudgetList();
                awaitButton(R.string.records_retry);
                clickId(R.id.records_retry);
                awaitText(app.getString(R.string.records_empty));
                assertEquals(2, loads.get());
                clickId(R.id.records_add);
                awaitActivity(form);
                select(R.id.form_kind, category);
                enter(R.id.budget_limit, "0.00");
                clickId(R.id.records_save);
                awaitShown(app.getString(R.string.budget_limit_invalid));
                enter(R.id.budget_limit, "100.07");
                clickId(R.id.records_save);
                String initial = app.getString(R.string.budget_left, "0.00", "100.07", "100.07");
                await(By.desc(category + ". " + initial));
                onView(withContentDescription(category + ". " + initial)).perform(reveal(), activateControl());
                awaitActivity(form);
                onView(withId(R.id.budget_limit)).check(matches(withText("100.07")));
                enter(R.id.budget_limit, "250.19");
                clickId(R.id.records_save);
                await(By.desc(category + ". " + app.getString(R.string.budget_left, "0.00", "250.19", "250.19")));
                clickId(R.id.budget_previous);
                awaitShown(displayMonth(month.minusMonths(1), language));
                awaitText(app.getString(R.string.records_empty));
                clickId(R.id.budget_next);
                await(By.desc(category + ". " + app.getString(R.string.budget_left, "0.00", "250.19", "250.19")));
                var problems = new java.util.ArrayList<String>();
                checkScreenText(list, language, 1.3f, problems);
                assertTrue(String.join("\n", problems), problems.isEmpty());
                pressBack();
                awaitActivity(MainActivity.class);
            }
            tab(R.string.home_tab);
            String details = app.getString(R.string.budget_left, "0.00", "250.19", "250.19");
            onView(withContentDescription(category + ", " + details)).perform(reveal()).check(matches(isDisplayed()));
            signOut();
            signInNewUser(UUID.randomUUID().toString().replace("-", ""));
            openBudgetList();
            awaitText(app.getString(R.string.records_empty));
            pressBack();
            awaitActivity(MainActivity.class);
            signOut();
            enter(R.id.email, "t51-" + owner + "@example.test");
            enter(R.id.password, "Test-" + owner + "-9");
            clickId(R.id.sign_in);
            awaitActivity(MainActivity.class);
            openBudgetList();
            await(By.desc(category + ". " + details));
            onView(withContentDescription(category + ". " + details))
                    .perform(reveal(), androidx.test.espresso.action.ViewActions.longClick());
            confirm();
            awaitText(app.getString(R.string.records_empty));
            assertEquals(0, new org.json.JSONArray(readFixtureApi("budgets?month=" + month)).length());
        }
    }

    private static void openBudgetList() {
        tab(R.string.plan_tab);
        clickText(R.string.budget_list_title);
        awaitActivity(lk.finora.app.ui.budgets.BudgetListActivity.class);
    }

    @Test public void homeScoreOpensExistingMonthAwareDetails() {
        String language = InstrumentationRegistry.getArguments().getString("finoraSmsLanguage", "EN")
                .toLowerCase(java.util.Locale.ROOT);
        var details = lk.finora.app.ui.insights.ScoreDetailsActivity.class;
        var insights = lk.finora.app.ui.insights.InsightsActivity.class;
        var current = java.time.YearMonth.now(java.time.ZoneId.of("Asia/Colombo"));
        try (var screen = ActivityScenario.launch(LoginActivity.class)) {
            signInNewUser(UUID.randomUUID().toString().replace("-", ""));
            awaitActivity(MainActivity.class);
            await(By.desc(app.getString(R.string.dashboard_expense, "0.00")));
            clickId(R.id.dashboard_previous);
            String previous = displayMonth(current.minusMonths(1), language);
            await(By.desc(previous));
            await(By.desc(app.getString(R.string.dashboard_expense, "0.00")));

            onView(withId(R.id.dashboard_score_ring_frame)).perform(reveal(), new ViewAction() {
                @Override public Matcher<View> getConstraints() { return isDisplayed(); }
                @Override public String getDescription() { return "open the Home score card twice in one UI frame"; }
                @Override public void perform(UiController controller, View view) {
                    var card = (View) view.getParent().getParent();
                    assertTrue("Home score card is clickable", card.isClickable());
                    assertTrue(card.isFocusable());
                    assertTrue(card.createAccessibilityNodeInfo().getActionList().stream().anyMatch(action ->
                            action.getId() == android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK
                            && card.getResources().getString(R.string.score_details_title).equals(action.getLabel())));
                    assertTrue(card.performClick());
                    card.performClick();
                }
            });
            awaitActivity(details);
            assertScoreDetailsMonth(current.minusMonths(1), language);
            androidx.test.espresso.Espresso.closeSoftKeyboard();
            pressBack();
            awaitActivity(MainActivity.class);
            await(By.desc(previous));
            onView(withId(R.string.home_tab)).check(matches(isSelected()));
            onView(withId(R.id.dashboard_score_card)).check(matches(isEnabled()));

            tab(R.string.insights_tab);
            clickText(R.string.insight_open);
            awaitActivity(insights);
            var update = By.res(app.getPackageName(), "insights_update").enabled(true);
            onView(withId(R.id.insights_update)).perform(reveal());
            await(update);
            onView(withId(R.id.insights_update)).perform(reveal(), activateControl());
            awaitActivity(details);
            assertScoreDetailsMonth(current, language);
            androidx.test.espresso.Espresso.closeSoftKeyboard();
            pressBack();
            awaitActivity(insights);
            pressBack();
            awaitActivity(MainActivity.class);
            onView(withId(R.string.insights_tab)).check(matches(isSelected()));
        }
    }

    private static String displayMonth(java.time.YearMonth month, String language) {
        return month.format(java.time.format.DateTimeFormatter.ofPattern(
                "LLLL yyyy", java.util.Locale.forLanguageTag(language)));
    }

    private void assertScoreDetailsMonth(java.time.YearMonth month, String language) {
        var problems = new java.util.ArrayList<String>();
        checkScreenText(lk.finora.app.ui.insights.ScoreDetailsActivity.class, language, 1.3f, problems);
        assertTrue(String.join("\n", problems), problems.isEmpty());
        var runner = InstrumentationRegistry.getInstrumentation();
        runner.runOnMainSync(() -> {
            var activity = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                    .stream().filter(lk.finora.app.ui.insights.ScoreDetailsActivity.class::isInstance)
                    .findFirst().orElseThrow();
            assertEquals(month.toString(), activity.getIntent().getStringExtra(
                    lk.finora.app.ui.insights.ScoreDetailsActivity.MONTH));
            var intro = activity.<android.widget.TextView>findViewById(R.id.score_intro);
            assertEquals(activity.getString(R.string.score_details_intro, displayMonth(month, language)),
                    intro.getText().toString());
        });
    }

    @Test public void customCategoriesPersistOnCreatedAndEditedTransactions() throws Exception {
        String identity = UUID.randomUUID().toString().replace("-", "");
        String wallet = "Category fixture wallet";
        String expense = "Custom expense";
        String income = "Custom income";
        try (var screen = ActivityScenario.launch(LoginActivity.class)) {
            signInNewUser(identity);
            tab(R.string.more_tab);
            clickText(R.string.account_list_title);
            awaitId("records_add");
            clickId(R.id.records_add);
            enter(R.id.form_name, wallet);
            enter(R.id.account_balance, "0.00");
            clickId(R.id.records_save);
            awaitText(wallet);
            pressBack();
            awaitActivity(MainActivity.class);
            clickText(R.string.category_list_title);
            awaitActivity(lk.finora.app.ui.categories.CategoryListActivity.class);
            createFixtureCategory(expense, "පරීක්ෂණ වියදම", R.string.category_expense);
            createFixtureCategory(income, "පරීක්ෂණ ආදායම", R.string.category_income);
            var categories = new org.json.JSONArray(readFixtureApi("categories"));
            long expenseId = categoryFixtureId(categories, expense);
            long incomeId = categoryFixtureId(categories, income);
            long foodId = categoryFixtureId(categories, "Food");
            pressBack();
            awaitActivity(MainActivity.class);

            tab(R.string.records_tab);
            createCategorizedTransaction(wallet, R.string.category_expense, expense, income, "12.34", "Fixture debit");
            assertCategoryAssociation(expenseId, "Fixture debit", "12.34", "EXPENSE");
            createCategorizedTransaction(wallet, R.string.category_income, income, expense, "45.67", "Fixture credit");
            assertCategoryAssociation(incomeId, "Fixture credit", "45.67", "INCOME");
            createCategorizedTransaction(wallet, R.string.category_expense, "Food", income, "1.23", "Fixture reassignment");
            assertCategoryAssociation(foodId, "Fixture reassignment", "1.23", "EXPENSE");

            onView(allOf(isClickable(), withContentDescription(containsString("Fixture reassignment"))))
                    .perform(reveal(), activateControl());
            awaitActivity(lk.finora.app.ui.transactions.TransactionFormActivity.class);
            tapTransactionCategory(expense);
            clickId(R.id.form_save);
            awaitActivity(MainActivity.class);
            assertCategoryAssociation(expenseId, "Fixture reassignment", "1.23", "EXPENSE");
            assertTrue(new org.json.JSONObject(readFixtureApi("transactions?categoryId=" + foodId))
                    .getJSONArray("items").length() == 0);

            tab(R.string.home_tab);
            await(By.desc(app.getString(R.string.dashboard_expense, "13.57")));
            await(By.desc(app.getString(R.string.dashboard_income, "45.67")));
            tab(R.string.more_tab);
            clickText(R.string.category_list_title);
            awaitActivity(lk.finora.app.ui.categories.CategoryListActivity.class);
            awaitShown(expense);
            onView(allOf(withId(R.id.category_open), androidx.test.espresso.matcher.ViewMatchers.hasDescendant(withText(expense))))
                    .perform(reveal(), activateControl());
            awaitActivity(lk.finora.app.ui.categories.CategoryFormActivity.class);
            enter(R.id.form_name, "Renamed custom expense");
            clickId(R.id.records_save);
            awaitActivity(lk.finora.app.ui.categories.CategoryListActivity.class);
            awaitShown("Renamed custom expense");
            assertEquals(expenseId, categoryFixtureId(new org.json.JSONArray(readFixtureApi("categories")),
                    "Renamed custom expense"));
            assertCategoryAssociation(expenseId, "Fixture debit", "12.34", "EXPENSE");
            pressBack();
            awaitActivity(MainActivity.class);
            signOut();
            enter(R.id.email, "t51-" + identity + "@example.test");
            enter(R.id.password, "Test-" + identity + "-9");
            clickId(R.id.sign_in);
            awaitActivity(MainActivity.class);
            assertCategoryAssociation(expenseId, "Fixture reassignment", "1.23", "EXPENSE");
            assertCategoryAssociation(incomeId, "Fixture credit", "45.67", "INCOME");
        }
    }

    private void createFixtureCategory(String name, String sinhala, int kind) {
        clickId(R.id.records_add);
        awaitActivity(lk.finora.app.ui.categories.CategoryFormActivity.class);
        enter(R.id.form_name, name);
        enter(R.id.category_name_si, sinhala);
        select(R.id.form_kind, app.getString(kind));
        clickId(R.id.records_save);
        awaitActivity(lk.finora.app.ui.categories.CategoryListActivity.class);
        awaitShown(name);
    }

    private void createCategorizedTransaction(String wallet, int kind, String category, String incompatible,
            String amount, String merchant) {
        clickId(R.id.shell_add_transaction);
        awaitActivity(lk.finora.app.ui.transactions.TransactionFormActivity.class);
        select(R.id.form_account, wallet);
        select(R.id.form_type, app.getString(kind));
        onView(allOf(withText(incompatible), isDescendantOfA(withId(R.id.form_category)))).check(doesNotExist());
        tapTransactionCategory(category);
        enter(R.id.form_amount, amount);
        enter(R.id.form_merchant, merchant);
        clickId(R.id.form_date);
        onView(withId(com.google.android.material.R.id.confirm_button)).inRoot(isDialog()).perform(activateControl());
        clickId(R.id.form_save);
        awaitActivity(MainActivity.class);
    }

    private static void tapTransactionCategory(String label) {
        onView(allOf(withText(label), isDescendantOfA(withId(R.id.form_category))))
                .perform(reveal(), click()).check(matches(isChecked()));
    }

    private static long categoryFixtureId(org.json.JSONArray rows, String name) throws Exception {
        for (int i = 0; i < rows.length(); i++) {
            var row = rows.getJSONObject(i);
            if (name.equals(row.getString("name"))) return row.getLong("id");
        }
        throw new AssertionError("Expected category in owner response: " + name);
    }

    private void assertCategoryAssociation(long category, String merchant, String amount, String kind) throws Exception {
        var rows = new org.json.JSONObject(readFixtureApi("transactions?categoryId=" + category)).getJSONArray("items");
        for (int i = 0; i < rows.length(); i++) {
            var row = rows.getJSONObject(i);
            if (!merchant.equals(row.optString("merchant"))) continue;
            assertEquals(category, row.getLong("categoryId"));
            assertEquals(new java.math.BigDecimal(amount), new java.math.BigDecimal(row.getString("amount")));
            assertEquals(kind, row.getString("type"));
            return;
        }
        fail("Expected owner transaction in category filter: " + merchant);
    }

    private String readFixtureApi(String route) throws IOException {
        var request = new okhttp3.Request.Builder().url(lk.finora.app.BuildConfig.API_BASE_URL + "api/v1/" + route)
                .build();
        try (var response = lk.finora.app.data.api.SessionClient.get(sessions).newCall(request).execute()) {
            assertEquals(200, response.code());
            return response.body().string();
        }
    }

    @Test public void adviceIdentifiesEnglishCoachingAfterLocaleSwitch() throws Exception {
        String coaching = "Keep LKR 1250.75 for needs and bills.";
        String catalogue = "Reported spending exceeds recorded income by LKR 50.25.";
        var responseKind = new java.util.concurrent.atomic.AtomicReference<>("RULE");
        var runner = InstrumentationRegistry.getInstrumentation();
        var advice = lk.finora.app.ui.advice.AdviceActivity.class;
        try (var ignored = ActivityScenario.launch(LoginActivity.class)) {
            signInNewUser(UUID.randomUUID().toString().replace("-", ""));
            try (var transport = new PlanningTransportFixture(sessions, chain -> {
                var url = chain.request().url();
                if (!"/api/v1/advice".equals(url.encodedPath())) return chain.proceed(chain.request());
                assertEquals("V1", url.queryParameter("mode"));
                assertNull(url.queryParameter("language"));
                var month = url.queryParameter("month");
                String source = responseKind.get();
                boolean error = "ERROR".equals(source);
                String body = error ? "" : """
                        {"month":"%1$s","id":7,"source":"%2$s","verified":%3$s,"rating":null,"items":[
                          {"actionId":"SALARY_PLAN","text":"%4$s","numbers":[
                            {"factKey":"PLAN_NEEDS","value":1250.75,"unit":"LKR","period":"%1$s"}]},
                          {"actionId":"REVIEW_SPENDING_DEFICIT","text":"%5$s","numbers":[
                            {"factKey":"SPENDING_DEFICIT","value":50.25,"unit":"LKR","period":"%1$s"}]}]}
                        """.formatted(month, source, "AI".equals(source), coaching, catalogue);
                return new okhttp3.Response.Builder().request(chain.request()).protocol(okhttp3.Protocol.HTTP_1_1)
                        .code(error ? 503 : 200).message("Synthetic advice fixture")
                        .body(okhttp3.ResponseBody.create(body, okhttp3.MediaType.get("application/json"))).build();
            }); var screen = ActivityScenario.launch(advice)) {
                awaitShown(coaching);
                awaitShown(catalogue);
                onView(withId(R.id.advice_banner_text)).check(matches(withText(R.string.advice_rules_help)));

                runner.runOnMainSync(() -> LocaleHelper.apply("SI"));
                assertSinhalaCoaching(coaching, R.string.advice_rules);

                responseKind.set("ERROR");
                clickId(R.id.switch_previous);
                awaitShown(app.getString(R.string.records_failed));
                onView(withId(R.id.advice_banner)).check(matches(not(isDisplayed())));
                responseKind.set("AI");
                clickId(R.id.advice_retry);
                assertSinhalaCoaching(coaching, R.string.advice_verified);

                runner.runOnMainSync(() -> LocaleHelper.apply("EN"));
                var problems = new java.util.ArrayList<String>();
                checkScreenText(advice, "en", 1.3f, problems);
                assertTrue(String.join("\n", problems), problems.isEmpty());
                awaitShown(coaching);
                awaitShown(catalogue);
                onView(withId(R.id.advice_banner_text)).check(matches(withText(R.string.advice_verified_help)));
            }
        } finally {
            runner.runOnMainSync(() -> LocaleHelper.apply("EN"));
        }
    }

    private void assertSinhalaCoaching(String coaching, int banner) {
        var problems = new java.util.ArrayList<String>();
        checkScreenText(lk.finora.app.ui.advice.AdviceActivity.class, "si", 1.3f, problems);
        assertTrue(String.join("\n", problems), problems.isEmpty());
        awaitShown(app.getString(banner));
        var notice = app.getString(R.string.advice_coaching_english_notice);
        onView(withId(R.id.advice_banner_text)).check(matches(withText(containsString(notice))));
        onView(withText(coaching)).check((view, failure) -> {
            if (failure != null) throw failure;
            var text = (android.text.Spanned) ((TextView) view).getText();
            var spans = text.getSpans(0, text.length(), android.text.style.LocaleSpan.class);
            assertEquals(1, spans.length);
            assertEquals(java.util.Locale.ENGLISH, spans[0].getLocale());
            assertEquals(0, text.getSpanStart(spans[0]));
            assertEquals(text.length(), text.getSpanEnd(spans[0]));
        });
        awaitShown(app.getString(R.string.advice_action_deficit, "50.25"));
    }

    @Test public void loginAndShellLoadingStatesRecover() throws Exception {
        var args = InstrumentationRegistry.getArguments();
        String language = args.getString("finoraSmsLanguage", "EN").toLowerCase(java.util.Locale.ROOT);
        String identity = UUID.randomUUID().toString().replace("-", "");
        String email = "t51-" + identity + "@example.test";
        var login = new HeldLoadingRequest();
        var home = new HeldLoadingRequest();
        var records = new HeldLoadingRequest();
        var cancel = new HeldLoadingRequest();
        try (var transport = new PlanningTransportFixture(sessions, chain -> {
            return switch (chain.request().url().encodedPath()) {
                case "/api/v1/auth/login" -> (login.count.get() >= 2 ? cancel : login).respond(chain);
                case "/api/v1/dashboard" -> home.respond(chain);
                case "/api/v1/transactions" -> chain.request().url().queryParameter("from") == null
                        ? records.respond(chain) : chain.proceed(chain.request());
                default -> chain.proceed(chain.request());
            };
        }); var screen = ActivityScenario.launch(LoginActivity.class)) {
            try {
                registerFixtureUser(identity);
                enter(R.id.password, "Test-" + identity + "-9");
                clickId(R.id.sign_in);
                login.awaitRequest();
                var problems = new java.util.ArrayList<String>();
                checkScreenText(LoginActivity.class, language, 1.3f, problems);
                assertTrue(String.join("\n", problems), problems.isEmpty());
                onView(withId(R.id.sign_in)).check((view, failure) -> {
                    if (failure != null) throw failure;
                    var button = (android.widget.TextView) view;
                    assertFalse(button.isEnabled());
                    assertEquals(button.getContext().getString(R.string.signing_in), button.getText().toString());
                    assertEquals(View.ACCESSIBILITY_LIVE_REGION_POLITE, button.getAccessibilityLiveRegion());
                    var icon = button.getCompoundDrawablesRelative()[0];
                    assertNotNull(icon);
                    float gap = button.getCompoundPaddingLeft() + button.getLayout().getLineLeft(0)
                            - button.getPaddingLeft() - icon.getBounds().right;
                    assertTrue("Spinner is adjacent to the login label, gap=" + gap,
                            gap >= 0 && gap <= 16 * button.getResources().getDisplayMetrics().density);
                });
                assertEquals(1, login.count.get());
                login.release.countDown();
                await(By.res(app.getPackageName(), "sign_in").enabled(true));
                onView(withId(R.id.sign_in)).check(matches(withText(R.string.sign_in))).check((view, failure) -> {
                    if (failure != null) throw failure;
                    assertNull(((TextView) view).getCompoundDrawablesRelative()[0]);
                });
                awaitShown(app.getString(R.string.server_error));
                enter(R.id.password, "Test-" + identity + "-9");
                clickId(R.id.sign_in);
                awaitActivity(MainActivity.class);

                home.awaitRequest();
                onView(withId(R.id.dashboard_status)).check(matches(withText(R.string.loading_home)));
                home.release.countDown();
                awaitId("dashboard_retry");
                clickId(R.id.dashboard_retry);
                await(By.desc(app.getString(R.string.dashboard_expense, "0.00")));
                onView(withId(R.id.dashboard_status)).check(matches(not(isDisplayed())));

                tab(R.string.records_tab);
                records.awaitRequest();
                awaitShown(app.getString(R.string.loading_list));
                records.release.countDown();
                awaitShown(app.getString(R.string.records_failed));
                clickId(R.id.records_retry);
                await(By.res(app.getPackageName(), "records_status").text(app.getString(R.string.records_empty)));
                assertEquals(2, login.count.get());
                assertEquals(2, home.count.get());
                assertEquals(2, records.count.get());

                signOut();
                try (var closing = ActivityScenario.launch(LoginActivity.class)) {
                    enter(R.id.email, email);
                    enter(R.id.password, "Test-" + identity + "-9");
                    clickId(R.id.sign_in);
                    cancel.awaitRequest();
                }
                assertTrue("Closing login cancels its active request", cancel.call.get().isCanceled());
                assertNull(sessions.session());
            } finally {
                login.release.countDown();
                home.release.countDown();
                records.release.countDown();
                cancel.release.countDown();
            }
        }
    }

    private static final class HeldLoadingRequest {
        final java.util.concurrent.atomic.AtomicInteger count = new java.util.concurrent.atomic.AtomicInteger();
        final java.util.concurrent.atomic.AtomicReference<okhttp3.Call> call = new java.util.concurrent.atomic.AtomicReference<>();
        final java.util.concurrent.CountDownLatch started = new java.util.concurrent.CountDownLatch(1);
        final java.util.concurrent.CountDownLatch release = new java.util.concurrent.CountDownLatch(1);

        okhttp3.Response respond(okhttp3.Interceptor.Chain chain) throws IOException {
            if (count.incrementAndGet() != 1) return chain.proceed(chain.request());
            call.set(chain.call());
            started.countDown();
            try {
                if (!release.await(45, java.util.concurrent.TimeUnit.SECONDS)) throw new IOException("Fixture timed out");
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new java.io.InterruptedIOException("Fixture interrupted");
            }
            return new okhttp3.Response.Builder().request(chain.request()).protocol(okhttp3.Protocol.HTTP_1_1)
                    .code(503).message("Synthetic unavailable").body(okhttp3.ResponseBody.create("", null)).build();
        }

        void awaitRequest() throws InterruptedException {
            assertTrue("Expected held request", started.await(15, java.util.concurrent.TimeUnit.SECONDS));
        }
    }

    @Test public void loginAndLanguageDialogUseSecureWindows() {
        try (var screen = ActivityScenario.launch(LoginActivity.class)) {
            screen.onActivity(activity -> assertTrue((activity.getWindow().getAttributes().flags
                    & WindowManager.LayoutParams.FLAG_SECURE) != 0));
            onView(allOf(withText(R.string.language_selector), isClickable())).perform(activateControl());
            onView(withText(R.string.language_english)).inRoot(isDialog()).check((view, failure) -> {
                if (failure != null) throw failure;
                var params = (WindowManager.LayoutParams) view.getRootView().getLayoutParams();
                assertTrue((params.flags & WindowManager.LayoutParams.FLAG_SECURE) != 0);
            });
            pressBack();
        }
    }

    @Test public void rapidBudgetWritesAndDelayedDashboardNavigation() throws Exception {
        var month = YearMonth.now(java.time.ZoneId.of("Asia/Colombo"));
        var updates = new AtomicInteger();
        var creates = new AtomicInteger();
        var delayedMonth = new HeldLoadingRequest();
        try (var transport = new PlanningTransportFixture(sessions, chain -> {
            var request = chain.request();
            String path = request.url().encodedPath();
            if ("POST".equals(request.method()) && "/api/v1/budgets".equals(path)) creates.incrementAndGet();
            if ("PUT".equals(request.method()) && path.startsWith("/api/v1/budgets/")
                    && updates.incrementAndGet() == 1) throw new IOException("Synthetic failure before dispatch");
            if ("/api/v1/dashboard".equals(path)
                    && month.minusMonths(1).toString().equals(request.url().queryParameter("month"))) {
                return delayedMonth.respond(chain);
            }
            return chain.proceed(request);
        }); var login = ActivityScenario.launch(LoginActivity.class)) {
            signInNewUser(UUID.randomUUID().toString().replace("-", ""));
            openBudgetList();
            clickId(R.id.records_add);
            select(R.id.form_kind, "Food");
            enter(R.id.budget_limit, "125.19");
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
                var activity = (android.app.Activity) androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
                        .getInstance().getActivitiesInStage(androidx.test.runner.lifecycle.Stage.RESUMED).iterator().next();
                View save = activity.findViewById(R.id.records_save);
                save.performClick();
                save.performClick();
            });
            String initial = "Food. " + app.getString(R.string.budget_left, "0.00", "125.19", "125.19");
            await(By.desc(initial));
            assertEquals(1, creates.get());
            onView(withContentDescription(initial)).perform(reveal(), activateControl());
            enter(R.id.budget_limit, "230.07");
            clickId(R.id.records_save);
            awaitShown(app.getString(R.string.records_failed));
            assertEquals(1, updates.get());
            pressBack();
            await(By.desc(initial));
            onView(withContentDescription(initial)).perform(reveal(), activateControl());
            enter(R.id.budget_limit, "230.07");
            clickId(R.id.records_save);
            String details = app.getString(R.string.budget_left, "0.00", "230.07", "230.07");
            await(By.desc("Food. " + details));
            assertEquals(2, updates.get());
            pressBack();
            tab(R.string.home_tab);
            await(By.desc("Food, " + details));
            clickId(R.id.dashboard_previous);
            delayedMonth.awaitRequest();
            try {
                onView(withId(R.id.dashboard_next)).check(matches(org.hamcrest.Matchers.not(isEnabled())));
                onView(withId(R.id.dashboard_next)).perform(androidx.test.espresso.action.ViewActions.click());
                onView(withId(R.id.dashboard_previous)).perform(androidx.test.espresso.action.ViewActions.click());
                await(By.desc(displayMonth(month.minusMonths(1), "en")));
            } finally {
                delayedMonth.release.countDown();
            }
            awaitButton(R.string.records_retry);
            clickId(R.id.dashboard_next);
            await(By.desc(displayMonth(month, "en")));
            await(By.desc("Food, " + details));
            assertEquals(1, delayedMonth.count.get());
            // Only the opted-in host process-death probe resumes this disposable login.
            keepAccessibilityFixture = "true".equals(InstrumentationRegistry.getArguments()
                    .getString("finoraStageProcessDeath"));
        }
    }

    @Test public void dashboardDiscardsDelayedPriorMonthBudgetResponse() throws Exception {
        var month = YearMonth.now(java.time.ZoneId.of("Asia/Colombo"));
        var prior = new java.util.concurrent.CountDownLatch(1);
        var release = new java.util.concurrent.CountDownLatch(1);
        var current = new AtomicInteger();
        try (var transport = new PlanningTransportFixture(sessions, chain -> {
            var request = chain.request();
            if ("/api/v1/budgets".equals(request.url().encodedPath())) {
                String period = request.url().queryParameter("month");
                if (month.toString().equals(period)) current.incrementAndGet();
                if (month.minusMonths(1).toString().equals(period)) {
                    var response = chain.proceed(request);
                    prior.countDown();
                    try {
                        if (release.await(15, java.util.concurrent.TimeUnit.SECONDS)) return response;
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                    }
                    response.close();
                    throw new IOException("Did not release delayed budget response");
                }
            }
            return chain.proceed(request);
        }); var login = ActivityScenario.launch(LoginActivity.class)) {
            signInNewUser(UUID.randomUUID().toString().replace("-", ""));
            openBudgetList();
            clickId(R.id.records_add);
            select(R.id.form_kind, "Food");
            enter(R.id.budget_limit, "143.27");
            clickId(R.id.records_save);
            String details = app.getString(R.string.budget_left, "0.00", "143.27", "143.27");
            await(By.desc("Food. " + details));
            pressBack();
            tab(R.string.home_tab);
            await(By.desc("Food, " + details));
            clickId(R.id.dashboard_previous);
            try {
                assertTrue(prior.await(15, java.util.concurrent.TimeUnit.SECONDS));
                await(By.res(app.getPackageName(), "dashboard_next").enabled(true));
                int before = current.get();
                clickId(R.id.dashboard_next);
                await(By.desc(displayMonth(month, "en")));
                assertEquals("Current budget request waits for the earlier response", before, current.get());
            } finally {
                release.countDown();
            }
            await(By.desc("Food, " + details));
        }
    }

    @Test public void stageBudgetWriteForProcessDeath() throws Exception {
        org.junit.Assume.assumeTrue("Requires a host recovery assertion",
                "true".equals(InstrumentationRegistry.getArguments().getString("finoraKillDuringWrite")));
        try (var transport = new PlanningTransportFixture(sessions, chain -> {
            var request = chain.request();
            var response = chain.proceed(request);
            if (!"true".equals(InstrumentationRegistry.getArguments().getString("finoraHostKillsBeforeCommit"))
                    && "POST".equals(request.method()) && "/api/v1/budgets".equals(request.url().encodedPath())
                    && response.isSuccessful()) {
                android.os.Process.killProcess(android.os.Process.myPid());
            }
            return response;
        }); var login = ActivityScenario.launch(LoginActivity.class)) {
            signInNewUser(UUID.randomUUID().toString().replace("-", ""));
            openBudgetList();
            clickId(R.id.records_add);
            await(By.res(app.getPackageName(), "records_save").enabled(true));
            select(R.id.form_kind, "Food");
            enter(R.id.budget_limit, "230.07");
            clickId(R.id.records_save);
            awaitText("Expected process termination before delivery");
        }
    }

    @Test public void recordsReconcilesCommittedEditsAndDeletesAfterResponseLoss() throws Exception {
        try (var ignored = ActivityScenario.launch(LoginActivity.class)) {
            signInNewUser(UUID.randomUUID().toString().replace("-", ""));
            tab(R.string.more_tab);
            clickText(R.string.account_list_title);
            awaitId("records_add");
            clickId(R.id.records_add);
            enter(R.id.form_name, "Synthetic recovery wallet");
            enter(R.id.account_balance, "0.00");
            clickId(R.id.records_save);
            awaitText("Synthetic recovery wallet");
            pressBack();
            awaitActivity(MainActivity.class);
            tab(R.string.records_tab);
            clickId(R.id.shell_add_transaction);
            awaitId("form_account");
            select(R.id.form_account, "Synthetic recovery wallet");
            select(R.id.form_type, app.getString(R.string.category_expense));
            select(R.id.form_category, "Food");
            for (String invalid : new String[]{"", "0", "-1", "10000000000000.00", "1.001"}) {
                enter(R.id.form_amount, invalid);
                clickId(R.id.form_save);
                onView(withId(R.id.form_amount_error)).check(matches(isDisplayed()));
            }
            enter(R.id.form_amount, "19.87");
            enter(R.id.form_merchant, "Synthetic delete recovery");
            clickId(R.id.form_date);
            onView(withId(com.google.android.material.R.id.confirm_button)).inRoot(isDialog()).perform(activateControl());
            clickId(R.id.form_save);
            awaitText("Synthetic delete recovery");

            var record = onView(allOf(withContentDescription(containsString("Synthetic delete recovery")),
                    isDescendantOfA(withId(R.id.records_list))));
            record.perform(activateControl());
            awaitActivity(lk.finora.app.ui.transactions.TransactionFormActivity.class);
            onView(withId(R.id.form_amount)).check(matches(withText("19.87")));
            var updates = new java.util.concurrent.atomic.AtomicInteger();
            var savedEdit = new AtomicBoolean();
            try (var fault = new PlanningTransportFixture(sessions, chain -> {
                var request = chain.request();
                if (!"PUT".equals(request.method())
                        || !request.url().encodedPath().startsWith("/api/v1/transactions/")) {
                    return chain.proceed(request);
                }
                updates.incrementAndGet();
                try (var response = chain.proceed(request)) {
                    savedEdit.set(response.isSuccessful());
                }
                throw new IOException("Synthetic response loss after transaction edit");
            })) {
                enter(R.id.form_amount, "20.06");
                clickId(R.id.form_save);
                awaitShown(app.getString(R.string.records_failed));
                assertTrue(savedEdit.get());
                pressBack();
                awaitActivity(MainActivity.class);
                await(By.descContains(app.getString(R.string.dashboard_expense, "20.06")));
                assertEquals(1, updates.get());
            }

            var deletes = new java.util.concurrent.atomic.AtomicInteger();
            var committed = new AtomicBoolean();
            try (var fault = new PlanningTransportFixture(sessions, chain -> {
                var request = chain.request();
                if (!"DELETE".equals(request.method())
                        || !request.url().encodedPath().startsWith("/api/v1/transactions/")) {
                    return chain.proceed(request);
                }
                deletes.incrementAndGet();
                try (var response = chain.proceed(request)) {
                    committed.set(response.code() == 204);
                }
                throw new IOException("Synthetic response loss after transaction delete");
            })) {
                record.perform(androidx.test.espresso.action.ViewActions.longClick());
                confirm();
                awaitId("records_retry");
                assertTrue(committed.get());
                assertEquals(1, deletes.get());
                clickId(R.id.records_retry);
                awaitText(app.getString(R.string.records_empty));
                assertEquals("Read retry must never replay the delete", 1, deletes.get());
            }
            tab(R.string.home_tab);
            await(By.desc(app.getString(R.string.dashboard_expense, "0.00")));
        }
    }

    @Test public void registerLoginAndManageFinancialRecordsWithSmsDenied() {
        String identity = UUID.randomUUID().toString().replace("-", "");
        try (var ignored = ActivityScenario.launch(LoginActivity.class)) {
            signInNewUser(identity);
            tab(R.string.more_tab);
            clickText(R.string.finance_help);
            onView(withText(R.string.faq_title)).check(matches(isDisplayed()));
            onView(withText(R.string.faq_login)).check(matches(isDisplayed()));
            pressBack();
            awaitActivity(MainActivity.class);
            clickText(R.string.account_list_title);
            awaitId("records_add");
            clickId(R.id.records_add);
            enter(R.id.form_name, "Synthetic wallet");
            enter(R.id.account_balance, "0.00");
            clickId(R.id.records_save);
            awaitActivity(lk.finora.app.ui.accounts.AccountListActivity.class);
            awaitText("Synthetic wallet");
            pressBack();
            awaitActivity(MainActivity.class);

            tab(R.string.records_tab);
            clickId(R.id.shell_add_transaction);
            awaitId("form_account");
            select(R.id.form_account, "Synthetic wallet");
            select(R.id.form_type, app.getString(R.string.category_expense));
            select(R.id.form_category, "Food");
            enter(R.id.form_amount, "12.34");
            enter(R.id.form_merchant, MERCHANT);
            clickId(R.id.form_date);
            onView(withId(com.google.android.material.R.id.confirm_button)).inRoot(isDialog()).perform(activateControl());
            clickId(R.id.form_save);
            await(By.desc(app.getString(R.string.records_tab)));
            tab(R.string.home_tab);
            await(By.desc(app.getString(R.string.dashboard_expense, "12.34")));

            tab(R.string.plan_tab);
            clickText(R.string.budget_list_title);
            awaitActivity(lk.finora.app.ui.budgets.BudgetListActivity.class);
            awaitText(app.getString(R.string.records_empty));
            clickId(R.id.records_add);
            awaitActivity(lk.finora.app.ui.budgets.BudgetFormActivity.class);
            select(R.id.form_kind, "Food");
            enter(R.id.budget_limit, "100.00");
            clickId(R.id.records_save);
            await(By.desc("Food. " + app.getString(R.string.budget_left, "12.34", "100.00", "87.66")));
            pressBack();
            awaitActivity(MainActivity.class);

            tab(R.string.records_tab);
            await(By.descContains(MERCHANT));
            var record = onView(allOf(withContentDescription(containsString(MERCHANT)),
                    isDescendantOfA(withId(R.id.records_list))));
            record.perform(activateControl());
            awaitActivity(lk.finora.app.ui.transactions.TransactionFormActivity.class);
            awaitId("form_amount");
            enter(R.id.form_amount, "15.17");
            clickId(R.id.form_save);
            await(By.textContains("15.17"));
            record.perform(androidx.test.espresso.action.ViewActions.longClick());
            onView(withId(android.R.id.button1)).inRoot(isDialog()).perform(activateControl());
            awaitText(app.getString(R.string.records_empty));
            openImport(R.string.sms_access_title);
            onView(withText(R.string.sms_manual_entry)).perform(reveal()).check(matches(isDisplayed()));
            clickText(R.string.sms_no_thanks);
            assertEquals(PackageManager.PERMISSION_DENIED, app.checkSelfPermission(Manifest.permission.READ_SMS));
            await(By.desc(app.getString(R.string.records_tab)));
        }
    }

    @Test public void dailyGuideAndGoalSimulationFromPlanUseTheSignedInOwner() throws Exception {
        org.junit.Assume.assumeTrue("Planning integration requires the acceptance APK",
                isAcceptancePackage());
        String identity = UUID.randomUUID().toString().replace("-", "");
        var today = java.time.LocalDate.now(java.time.ZoneId.of("Asia/Colombo"));
        try (var ignored = ActivityScenario.launch(LoginActivity.class)) {
            signInNewUser(identity);
            tab(R.string.plan_tab);
            clickText(R.string.planning_guide);
            clickText(R.string.planning_calculate);
            awaitText(app.getString(R.string.planning_date_missing));
            typeFixture(onView(withHint(R.string.planning_funds)), "55000.00");
            typeFixture(onView(withHint(R.string.planning_savings)), "5000.00");
            typeFixture(onView(withHint(R.string.planning_arrears)), "3000.00");
            // D68: the next income date comes from the calendar, which opens at tomorrow (one spending day).
            clickId(R.id.planning_income_date);
            onView(withId(com.google.android.material.R.id.confirm_button)).inRoot(isDialog()).perform(activateControl());
            clickText(R.string.planning_calculate);
            await(By.descContains(app.getString(R.string.planning_tracked, "0.00", 0)));
            device.setOrientationLeft();
            awaitActivity(lk.finora.app.ui.planning.PlanningActivity.class);
            onView(withHint(R.string.planning_funds)).check(matches(withText("55000.00")));
            device.setOrientationNatural();
            awaitActivity(lk.finora.app.ui.planning.PlanningActivity.class);
            clickText(R.string.planning_confirm_bills);
            onView(withId(android.R.id.button1)).inRoot(isDialog()).perform(activateControl());
            await(By.descContains(app.getString(R.string.planning_allowance, "47000.00", 1)));
            pressBack();
            awaitActivity(MainActivity.class);

            clickText(R.string.goal_list_title);
            awaitId("records_add");
            clickId(R.id.records_add);
            enter(R.id.form_name, "Synthetic emergency reserve");
            enter(R.id.goal_target, "120000.00");
            clickId(R.id.goal_deadline_date);
            onView(withId(com.google.android.material.R.id.confirm_button)).inRoot(isDialog()).perform(activateControl());
            clickId(R.id.records_save);
            awaitActivity(lk.finora.app.ui.goals.GoalListActivity.class);
            awaitText("Synthetic emergency reserve");
            pressBack();
            awaitActivity(MainActivity.class);

            clickText(R.string.planning_simulator);
            awaitText("Synthetic emergency reserve");
            typeFixture(onView(withHint(R.string.planning_baseline)), "25000.00");
            clickId(R.id.planning_less);
            typeFixture(onView(withHint(R.string.planning_adjustment)), "5000.00");
            clickText(R.string.planning_calculate);
            await(By.descContains(app.getString(R.string.planning_monthly, "20000.00")));
            await(By.descContains(app.getString(R.string.planning_finish,
                    java.time.YearMonth.from(today).plusMonths(6).atEndOfMonth().toString(), 6)));
            device.setOrientationLeft();
            awaitActivity(lk.finora.app.ui.planning.PlanningActivity.class);
            onView(withHint(R.string.planning_adjustment)).check(matches(withText("5000.00")));
            onView(withId(R.id.planning_less)).check(matches(isChecked()));
            device.setOrientationNatural();
            awaitActivity(lk.finora.app.ui.planning.PlanningActivity.class);
            await(By.descContains(app.getString(R.string.planning_monthly, "20000.00")));
            typeFixture(onView(withHint(R.string.planning_adjustment)), "25000.00");
            clickText(R.string.planning_calculate);
            await(By.textContains(app.getString(R.string.planning_no_capacity)));
            pressBack();
            awaitActivity(MainActivity.class);
            signOut();

            signInNewUser(UUID.randomUUID().toString().replace("-", ""));
            tab(R.string.plan_tab);
            clickText(R.string.planning_simulator);
            awaitText(app.getString(R.string.planning_no_goals));
            assertFalse(device.hasObject(By.text("Synthetic emergency reserve")));
        } finally {
            device.setOrientationNatural();
        }
    }

    @Test public void rotatingDuringSimulationKeepsRestoredCutControlsLocked() throws Exception {
        var responded = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var completed = new AtomicBoolean();
        try (var login = ActivityScenario.launch(LoginActivity.class)) {
            signInNewUser(UUID.randomUUID().toString().replace("-", ""));
            seedPlanningGoal(true);
            try (var transport = new PlanningTransportFixture(sessions, chain -> {
                var request = chain.request();
                var response = chain.proceed(request);
                if (!"POST".equals(request.method()) || !"/api/v1/simulate".equals(request.url().encodedPath())) {
                    return response;
                }
                responded.countDown();
                try {
                    if (!release.await(8, TimeUnit.SECONDS)) throw new IOException("Simulation fixture timed out");
                    completed.set(response.isSuccessful());
                    return response;
                } catch (InterruptedException interrupted) {
                    response.close();
                    Thread.currentThread().interrupt();
                    throw new IOException("Simulation fixture interrupted", interrupted);
                } catch (IOException failure) {
                    response.close();
                    throw failure;
                }
            }); var planning = ActivityScenario.<PlanningActivity>launch(PlanningActivity.simulation(app))) {
                awaitText("Synthetic planning reserve");
                typeFixture(onView(withHint(R.string.planning_baseline)), "25000.00");
                clickId(R.id.planning_less);
                typeFixture(onView(withHint(R.string.planning_adjustment)), "5000.00");
                clickText(R.string.planning_add_cut);
                onView(withContentDescription(R.string.planning_category))
                        .perform(selectSpinnerItem("Food"));
                typeFixture(onView(withHint(R.string.planning_reduction)), "1500.00");
                var original = new AtomicReference<PlanningActivity>();
                planning.onActivity(original::set);
                clickText(R.string.planning_calculate);
                try {
                    assertTrue("Real simulation response reached the hold", responded.await(4, TimeUnit.SECONDS));
                    device.setOrientationLeft();
                    var recreated = new AtomicBoolean();
                    long deadline = SystemClock.elapsedRealtime() + 3000;
                    do {
                        planning.onActivity(current -> recreated.set(current != original.get()
                                && current.getResources().getConfiguration().orientation
                                == android.content.res.Configuration.ORIENTATION_LANDSCAPE));
                        if (!recreated.get()) SystemClock.sleep(25);
                    } while (!recreated.get() && SystemClock.elapsedRealtime() < deadline);
                    assertTrue("Rotation must recreate the landscape screen", recreated.get());
                    onView(withHint(R.string.planning_baseline)).check(matches(allOf(withText("25000.00"), not(isEnabled()))));
                    onView(withHint(R.string.planning_adjustment)).check(matches(allOf(withText("5000.00"), not(isEnabled()))));
                    onView(withId(R.id.planning_less)).check(matches(allOf(isChecked(), not(isEnabled()))));
                    onView(withContentDescription(R.string.planning_goal)).check(matches(not(isEnabled())));
                    onView(withContentDescription(R.string.planning_category)).check(matches(not(isEnabled())));
                    onView(withHint(R.string.planning_reduction)).check(matches(allOf(withText("1500.00"), not(isEnabled()))));
                    onView(withContentDescription(R.string.planning_remove_cut)).check(matches(not(isEnabled())));
                    onView(withText(R.string.planning_add_cut)).check(matches(not(isEnabled())));
                    onView(withText(R.string.planning_calculate)).check(matches(not(isEnabled())));
                    assertFalse(completed.get());
                } finally {
                    release.countDown();
                }
                onView(withHint(R.string.planning_reduction)).perform(new ViewAction() {
                    @Override public Matcher<View> getConstraints() { return isAssignableFrom(EditText.class); }
                    @Override public String getDescription() { return "wait for the held calculation to complete"; }
                    @Override public void perform(UiController controller, View view) {
                        long deadline = SystemClock.elapsedRealtime() + 3000;
                        while (!view.isEnabled() && SystemClock.elapsedRealtime() < deadline) {
                            controller.loopMainThreadForAtLeast(25);
                        }
                        assertTrue("Cut amount becomes editable after completion", view.isEnabled());
                    }
                });
                assertTrue(completed.get());
                onView(withHint(R.string.planning_reduction)).check(matches(isEnabled()));
                onView(withContentDescription(R.string.planning_category)).check(matches(isEnabled()));
                onView(withContentDescription(R.string.planning_remove_cut)).check(matches(isEnabled()));
                device.setOrientationNatural();
                await(By.descContains(app.getString(R.string.planning_monthly, "21500.00")));
            }
        } finally {
            release.countDown();
            device.setOrientationNatural();
        }
    }

    @Test public void editingAfterInitialChoiceFailureKeepsRetryAvailable() throws Exception {
        var loads = new AtomicInteger();
        try (var login = ActivityScenario.launch(LoginActivity.class)) {
            signInNewUser(UUID.randomUUID().toString().replace("-", ""));
            seedPlanningGoal(false);
            try (var transport = new PlanningTransportFixture(sessions, chain -> {
                var request = chain.request();
                if ("GET".equals(request.method()) && "/api/v1/categories".equals(request.url().encodedPath())
                        && loads.incrementAndGet() == 1) {
                    return new Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
                            .code(503).message("Synthetic choice load failure")
                            .body(ResponseBody.create("", null)).build();
                }
                return chain.proceed(request);
            }); var planning = ActivityScenario.<PlanningActivity>launch(PlanningActivity.simulation(app))) {
                awaitButton(R.string.records_retry);
                typeFixture(onView(withHint(R.string.planning_baseline)), "17500.00");
                onView(withText(R.string.records_retry)).perform(reveal()).check(matches(isEnabled()));
                assertEquals("Editing never automatically retries choice loading", 1, loads.get());
                clickText(R.string.records_retry);
                awaitText("Synthetic planning reserve");
                assertEquals(2, loads.get());
                onView(withHint(R.string.planning_baseline)).check(matches(withText("17500.00")));
                onView(withText(R.string.planning_calculate)).check(matches(isEnabled()));
            }
        }
    }

    private void seedPlanningGoal(boolean withPastExpense) throws IOException {
        var requests = AccountRepository.ProtectedRequests.currentUser();
        assertNotNull("Synthetic owner must be signed in", requests);
        var goalRepo = new GoalRepository(requests);
        var colombo = ZoneId.of("Asia/Colombo");
        try (var response = goalRepo.create(new GoalDto.Write("Synthetic planning reserve", new BigDecimal("120000.00"),
                LocalDate.now(colombo).plusMonths(8).toString(), false)).execute()) {
            GoalRepository.readGoal(response);
        }
        if (!withPastExpense) return;
        AccountDto wallet;
        try (var response = new AccountRepository(requests)
                .create(new AccountDto.Write("Synthetic planning wallet", "CASH", BigDecimal.ZERO)).execute()) {
            wallet = AccountRepository.read(response, AccountDto.class);
        }
        long food;
        try (var response = new CategoryRepository(requests).list().execute()) {
            food = CategoryRepository.rows(response).stream().filter(c -> "Food".equals(c.name()) && "EXPENSE".equals(c.kind()))
                    .findFirst().orElseThrow().id();
        }
        var date = YearMonth.now(colombo).minusMonths(1).atDay(5);
        try (var response = new TransactionRepository(requests).create(new TransactionRepository.Edit(wallet.id(), food,
                "EXPENSE", new BigDecimal("6500.00"), date.toString(), null, null)).execute()) {
            TransactionRepository.readRow(response);
        }
    }

    @Test public void senderlessTransferRequiresDateAndConfirmationAndDeduplicates() throws Exception {
        String message = "Transfer Credit Rs 400.00 To A/C No XXXXXXXXX034. Balance available Rs 10501.29"
                + " - Thank you for banking with BOC";
        verifySenderlessSave(message, "400.00", "400.00", true, null);
    }

    @Test public void senderlessDebitKeepsDateAndExcludesFeeBeforeConfirmation() throws Exception {
        var day = java.time.LocalDate.now(java.time.ZoneId.of("Asia/Colombo"));
        verifySenderlessSave("Fictional Bank: Transfer debit Rs. 12,500.50 from A/C XX7890 on " + day
                + ". Fee Rs. 25.00. Available balance Rs. 40,000.00.", "12500.50", "12,500.50", false, day);
    }

    @Test public void smsSaveDisclosureFitsInBothLanguages() {
        var args = InstrumentationRegistry.getArguments();
        org.junit.Assume.assumeTrue("Explicit isolated disclosure check only",
                isTextFitTarget(args) && "true".equals(args.getString("finoraSmsDisclosure")));
        try (var ignored = ActivityScenario.launch(LoginActivity.class)) {
            chooseTestLanguage("en");
            signInNewUser(UUID.randomUUID().toString().replace("-", ""));
            checkSmsSaveDisclosure("en");
            tab(R.string.more_tab);
            clickText(R.string.language_selector);
            dialogChoice(app.getString(R.string.language_sinhala));
            var sinhala = new android.content.res.Configuration(app.getResources().getConfiguration());
            sinhala.setLocale(java.util.Locale.forLanguageTag("si"));
            await(By.desc(app.createConfigurationContext(sinhala).getString(R.string.more_tab)));
            checkSmsSaveDisclosure("si");
        }
    }

    private void checkSmsSaveDisclosure(String language) {
        var access = lk.finora.app.ui.sms.SmsAccessActivity.class;
        var paste = lk.finora.app.ui.sms.PasteSmsActivity.class;
        var problems = new java.util.ArrayList<String>();
        openImport(R.string.sms_access_title);
        awaitActivity(access);
        onView(withText(R.string.sms_point_choose)).perform(reveal()).check(matches(isDisplayed()));
        checkScreenText(access, language, 1.3f, problems);
        clickId(R.id.sms_paste_entry_action);
        awaitActivity(paste);
        enter(R.id.sms_paste_input, "Dear Sir/Madam, Your A/C XX1234 has been debited by Rs. 7472.00"
                + " (Just Pay Transaction @17:28 25/11/2026).Thank You.");
        clickId(R.id.sms_analyze_action);
        awaitShown(app.getString(R.string.sms_details_note));
        checkScreenText(paste, language, 1.3f, problems);
        assertTrue(String.join("\n", problems), problems.isEmpty());
        pressBack();
        awaitActivity(access);
        pressBack();
        awaitActivity(MainActivity.class);
    }

    @Test public void greetingPastePrefillsExactAndPartialNotices() {
        try (var ignored = ActivityScenario.launch(LoginActivity.class)) {
            signInNewUser(UUID.randomUUID().toString().replace("-", ""));
            tab(R.string.records_tab);
            openImport(R.string.sms_access_title);
            clickId(R.id.sms_paste_entry_action);
            awaitActivity(lk.finora.app.ui.sms.PasteSmsActivity.class);
            for (String mask : new String[]{"XX1234", "123-4567****89"}) {
                enter(R.id.sms_paste_input, "Dear Sir/Madam, Your A/C " + mask + " has been debited by Rs. 7472.00"
                        + " (Just Pay Transaction @17:28 25/11/2026).Thank You.");
                clickId(R.id.sms_analyze_action);
                await(By.desc(app.getString(R.string.sms_extracted_record, "7472.00", "2026-11-25",
                        app.getString(R.string.sms_direction_debit))));
            }
            enter(R.id.sms_paste_input, "Dear Sir/Madam, Your A/C 123-4567****89 has been Credited by Rs. 3300.67"
                    + "(Trf Credit/Claim @12:19 25/11/2026).[Av_Bal: Rs. 4426.81 at SMS generated]");
            clickId(R.id.sms_analyze_action);
            await(By.desc(app.getString(R.string.sms_extracted_record, "3300.67", "2026-11-25",
                    app.getString(R.string.sms_direction_credit))));
            enter(R.id.sms_paste_input, "Your account AB 1234 **** 89 has been credited by LKR 31.08."
                    + " Avail Bal Rs 310.50.");
            clickId(R.id.sms_analyze_action);
            await(By.desc(app.getString(R.string.sms_extracted_record, "31.08",
                    app.getString(R.string.transaction_choose_date), app.getString(R.string.sms_direction_credit))));
        }
    }

    @Test public void balanceTrailerCreditPreservesDateAndKeepsMessageDetailsLocal() throws Exception {
        var day = java.time.LocalDate.now(java.time.ZoneId.of("Asia/Colombo")).minusDays(1);
        var date = day.format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/uuuu", java.util.Locale.ROOT));
        String message = "Dear Sir/Madam, Your A/C 123-4567****89 has been Credited by Rs. 3300.67"
                + "(Trf Credit/Claim @12:19 " + date + ").[Av_Bal: Rs. 4426.81 at SMS generated]";
        var submissions = new AtomicInteger();
        try (var transport = new PlanningTransportFixture(sessions, chain -> {
            var request = chain.request();
            if ("/api/v1/transactions/batch".equals(request.url().encodedPath())) {
                var buffer = new okio.Buffer();
                request.body().writeTo(buffer);
                String payload = buffer.readUtf8();
                assertFalse(payload.contains("Dear Sir/Madam"));
                assertFalse(payload.contains("123-4567"));
                assertFalse(payload.contains("****89"));
                assertFalse(payload.contains("Trf Credit/Claim"));
                assertFalse(payload.contains("12:19"));
                assertFalse(payload.contains("4426.81"));
                submissions.incrementAndGet();
            }
            return chain.proceed(request);
        })) {
            verifySenderlessSave(message, "3300.67", "3,300.67", true, day);
            assertEquals(2, submissions.get());
        }
    }

    private void verifySenderlessSave(String message, String amount, String dashboardAmount, boolean income,
                                     java.time.LocalDate parsedDate) throws Exception {
        String wallet = "Synthetic transfer wallet";
        var today = java.time.LocalDate.now(java.time.ZoneId.of("Asia/Colombo"));
        var date = parsedDate == null ? today : parsedDate;
        try (var ignored = ActivityScenario.launch(LoginActivity.class)) {
            signInNewUser(UUID.randomUUID().toString().replace("-", ""));
            tab(R.string.more_tab);
            clickText(R.string.account_list_title);
            awaitId("records_add");
            clickId(R.id.records_add);
            enter(R.id.form_name, wallet);
            enter(R.id.account_balance, "0.00");
            clickId(R.id.records_save);
            awaitText(wallet);
            pressBack();
            awaitActivity(MainActivity.class);
            tab(R.string.records_tab);
            openImport(R.string.sms_access_title);
            clickId(R.id.sms_paste_entry_action);
            awaitActivity(lk.finora.app.ui.sms.PasteSmsActivity.class);
            for (int attempt = 0; attempt < 2; attempt++) {
                enter(R.id.sms_paste_input, message);
                clickId(R.id.sms_analyze_action);
                await(By.desc(app.getString(R.string.sms_extracted_record, amount,
                        parsedDate != null ? date.toString() : app.getString(R.string.transaction_choose_date),
                        app.getString(income ? R.string.sms_direction_credit : R.string.sms_direction_debit))));
                clickId(R.id.sms_paste_preview);
                awaitText(app.getString(R.string.sms_review_intro));
                if (parsedDate == null) {
                    onView(withId(android.R.id.button1)).inRoot(isDialog()).check(matches(not(isEnabled())));
                    onView(withId(R.id.review_edit)).inRoot(isDialog()).perform(reveal(), activateControl());
                    confirm();
                }
                onView(withId(R.id.review_account)).inRoot(isDialog()).perform(new ViewAction() {
                    @Override public Matcher<View> getConstraints() { return isAssignableFrom(android.widget.Spinner.class); }
                    @Override public String getDescription() { return "select the disposable transfer account"; }
                    @Override public void perform(UiController controller, View view) {
                        var picker = (android.widget.Spinner) view;
                        assertEquals(wallet, picker.getItemAtPosition(1));
                        picker.setSelection(1);
                    }
                });
                int before = new org.json.JSONObject(readFixtureApi("transactions")).getJSONArray("items").length();
                assertEquals(attempt, before);
                confirm();
                awaitButton(R.string.sms_batch_save);
                assertEquals(before, new org.json.JSONObject(readFixtureApi("transactions")).getJSONArray("items").length());
                confirm();
                await(By.textContains(app.getString(R.string.sms_batch_saved, attempt == 0 ? 1 : 0)));
                confirm();
            }
            var items = new org.json.JSONObject(readFixtureApi("transactions")).getJSONArray("items");
            assertEquals(1, items.length());
            var item = items.getJSONObject(0);
            assertEquals(income ? "INCOME" : "EXPENSE", item.getString("type"));
            assertEquals(0, new java.math.BigDecimal(amount).compareTo(new java.math.BigDecimal(item.getString("amount"))));
            assertEquals(date.toString(), item.getString("txnDate"));
            assertTrue(item.isNull("merchant"));
            pressBack();
            pressBack();
            awaitActivity(MainActivity.class);
            tab(R.string.home_tab);
            if (today.getMonth() != date.getMonth()) clickId(R.id.dashboard_previous);
            await(By.desc(app.getString(income ? R.string.dashboard_income : R.string.dashboard_expense, dashboardAmount)));
        }
    }

    @Test public void syntheticPasteFeedsInsightsAndPlanningSupportsSinhala() {
        org.junit.Assume.assumeTrue("Integrated journey requires the acceptance APK",
                isAcceptancePackage());
        var runner = InstrumentationRegistry.getInstrumentation();
        var clipboard = app.getSystemService(ClipboardManager.class);
        var today = java.time.LocalDate.now(java.time.ZoneId.of("Asia/Colombo"));
        String account = "Synthetic salary wallet";
        try (var ignored = ActivityScenario.launch(LoginActivity.class)) {
            signInNewUser(UUID.randomUUID().toString().replace("-", ""));
            tab(R.string.more_tab);
            clickText(R.string.account_list_title);
            awaitId("records_add");
            clickId(R.id.records_add);
            enter(R.id.form_name, account);
            enter(R.id.account_balance, "0.00");
            clickId(R.id.records_save);
            awaitText(account);
            pressBack();
            awaitActivity(MainActivity.class);

            tab(R.string.records_tab);
            clickId(R.id.shell_add_transaction);
            select(R.id.form_account, account);
            select(R.id.form_type, app.getString(R.string.category_income));
            enter(R.id.form_amount, "85000.00");
            clickId(R.id.form_date);
            onView(withId(com.google.android.material.R.id.confirm_button)).inRoot(isDialog()).perform(activateControl());
            clickId(R.id.form_save);
            awaitActivity(MainActivity.class);

            openImport(R.string.sms_access_title);
            awaitActivity(lk.finora.app.ui.sms.SmsAccessActivity.class);
            clickId(R.id.sms_paste_entry_action);
            awaitActivity(lk.finora.app.ui.sms.PasteSmsActivity.class);
            awaitId("sms_paste_action");
            String sms = "Dear MR TEST USER,LKR 1,250.75 Debited from your A/c XXXXXXXX0000 on "
                    + today.format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/uuuu", java.util.Locale.ROOT))
                    + " at 14:27.AvlBal LKR 25,000.00. @ TEST SUPERMARKET. ATM POS Transaction."
                    + "Thank you for banking with us.Call Centre 1972.";
            runner.runOnMainSync(() -> clipboard.setPrimaryClip(ClipData.newPlainText("Synthetic NSB fixture", sms)));
            clickId(R.id.sms_paste_action);
            clickId(R.id.sms_analyze_action);
            String extracted = app.getString(R.string.sms_extracted_record, "1250.75", today.toString(),
                    app.getString(R.string.sms_direction_debit))
                    + "\n" + app.getString(R.string.sms_extracted_merchant, "TEST SUPERMARKET");
            await(By.desc(extracted));
            clickId(R.id.sms_paste_preview);
            awaitText(app.getString(R.string.sms_review_intro));
            onView(new org.hamcrest.TypeSafeMatcher<View>() {
                @Override protected boolean matchesSafely(View view) {
                    return view instanceof android.widget.Spinner && view.getId() == R.id.review_account;
                }
                @Override public void describeTo(org.hamcrest.Description description) {
                    description.appendText("SMS preview account selector");
                }
            }).inRoot(isDialog()).perform(new ViewAction() {
                @Override public Matcher<View> getConstraints() { return isAssignableFrom(android.widget.Spinner.class); }
                @Override public String getDescription() { return "select the disposable wallet"; }
                @Override public void perform(UiController controller, View view) {
                    var picker = (android.widget.Spinner) view;
                    assertEquals(account, picker.getItemAtPosition(1));
                    picker.setSelection(1);
                }
            });
            onView(withId(android.R.id.button1)).inRoot(isDialog()).perform(activateControl());
            awaitButton(R.string.sms_batch_save);
            onView(withId(android.R.id.button1)).inRoot(isDialog()).perform(activateControl());
            await(By.textContains(app.getString(R.string.sms_batch_saved, 1)));
            onView(withId(android.R.id.button1)).inRoot(isDialog()).perform(activateControl());
            pressBack();
            pressBack();
            awaitActivity(MainActivity.class);

            tab(R.string.home_tab);
            await(By.desc(app.getString(R.string.dashboard_income, "85,000.00")));
            await(By.desc(app.getString(R.string.dashboard_expense, "1,250.75")));
            tab(R.string.insights_tab);
            clickText(R.string.insight_open);
            awaitShown(app.getString(R.string.score_spending_within));
            pressBack();
            awaitActivity(MainActivity.class);
            clickText(R.string.advice_title);
            awaitShown(app.getString(R.string.advice_rules));
            pressBack();
            awaitActivity(MainActivity.class);

            var config = new android.content.res.Configuration(app.getResources().getConfiguration());
            config.setLocale(java.util.Locale.forLanguageTag("si"));
            var sinhala = app.createConfigurationContext(config);
            tab(R.string.more_tab);
            clickId(R.id.more_language);
            dialogChoice(sinhala.getString(R.string.language_sinhala));
            await(By.desc(sinhala.getString(R.string.plan_tab)));
            awaitActivity(MainActivity.class);
            onView(withId(R.string.plan_tab))
                    .perform(activateControl());
            clickId(R.id.plan_guide);
            onView(withHint(sinhala.getString(R.string.planning_funds))).perform(reveal()).check(matches(isDisplayed()));
            clickId(R.id.planning_info);
            onView(withText(org.hamcrest.Matchers.containsString(sinhala.getString(R.string.planning_guide_assumptions)))).inRoot(isDialog())
                    .check(matches(isDisplayed()));
            onView(withId(android.R.id.button1)).inRoot(isDialog()).perform(activateControl());
            pressBack();
            awaitActivity(MainActivity.class);
            clickId(R.id.plan_simulator);
            awaitText(sinhala.getString(R.string.planning_no_goals));
        } finally {
            runner.runOnMainSync(() -> {
                clipboard.clearPrimaryClip();
                LocaleHelper.apply("EN");
            });
        }
    }

    @Test public void smsRefusalKeepsEveryFallbackReachable() {
        try (var ignored = ActivityScenario.launch(LoginActivity.class)) {
            signInNewUser(UUID.randomUUID().toString().replace("-", ""));
            tab(R.string.records_tab);
            openImport(R.string.sms_access_title);
            awaitActivity(lk.finora.app.ui.sms.SmsAccessActivity.class);
            onView(withText(R.string.sms_point_phone)).perform(reveal()).check(matches(isDisplayed()));
            assertEquals(PackageManager.PERMISSION_DENIED, app.checkSelfPermission(Manifest.permission.READ_SMS));

            clickId(R.id.sms_paste_entry_action);
            awaitActivity(lk.finora.app.ui.sms.PasteSmsActivity.class);
            pressBack();
            awaitActivity(lk.finora.app.ui.sms.SmsAccessActivity.class);

            clickId(R.id.sms_csv_import_action);
            awaitActivity(lk.finora.app.ui.importer.CsvImportActivity.class);
            pressBack();
            awaitActivity(lk.finora.app.ui.sms.SmsAccessActivity.class);

            clickId(R.id.sms_manual_entry_action);
            awaitActivity(lk.finora.app.ui.transactions.TransactionFormActivity.class);
            pressBack();
            awaitActivity(lk.finora.app.ui.sms.SmsAccessActivity.class);

            clickId(R.id.sms_no_thanks_action);
            awaitActivity(MainActivity.class);
            assertEquals(PackageManager.PERMISSION_DENIED, app.checkSelfPermission(Manifest.permission.READ_SMS));
        }
    }

    @Test public void smsRuntimeDenialThenGrantUpdatesScanAvailability() {
        var arguments = InstrumentationRegistry.getArguments();
        // Android kills the app on permission revocation. Run this method alone on a disposable AVD.
        org.junit.Assume.assumeTrue("Permission changes require a standalone disposable-emulator run",
                "true".equals(arguments.getString("finoraIsolatedEmulator"))
                        && "true".equals(arguments.getString("finoraSmsPermissionMutation")));
        try (var ignored = ActivityScenario.launch(LoginActivity.class)) {
            signInNewUser(UUID.randomUUID().toString().replace("-", ""));
            tab(R.string.records_tab);
            openImport(R.string.sms_access_title);
            awaitActivity(lk.finora.app.ui.sms.SmsAccessActivity.class);

            clickId(R.id.sms_allow);
            clickSmsPermissionChoice("deny");
            awaitText(app.getString(R.string.sms_access_denied));
            assertEquals(PackageManager.PERMISSION_DENIED, app.checkSelfPermission(Manifest.permission.READ_SMS));
            assertFalse(device.hasObject(By.res(app.getPackageName(), "sms_scan")));

            clickId(R.id.sms_allow);
            clickSmsPermissionChoice("allow");
            awaitText(app.getString(R.string.sms_access_granted));
            assertEquals(PackageManager.PERMISSION_GRANTED, app.checkSelfPermission(Manifest.permission.READ_SMS));
            onView(withId(R.id.sms_scan)).perform(reveal()).check(matches(isDisplayed()));
        }
    }

    @Test public void smsPermanentDenialRecoversThroughAppSettings() {
        var arguments = InstrumentationRegistry.getArguments();
        org.junit.Assume.assumeTrue("Permission changes require a standalone disposable-emulator run",
                "true".equals(arguments.getString("finoraIsolatedEmulator"))
                        && "true".equals(arguments.getString("finoraSmsPermissionMutation")));
        try (var ignored = ActivityScenario.launch(LoginActivity.class)) {
            signInNewUser(UUID.randomUUID().toString().replace("-", ""));
            tab(R.string.records_tab);
            openImport(R.string.sms_access_title);
            awaitActivity(lk.finora.app.ui.sms.SmsAccessActivity.class);
            for (int attempt = 0; attempt < 2; attempt++) {
                clickId(R.id.sms_allow);
                clickSmsPermissionChoice("deny(?:_and_dont_ask_again)?");
                awaitText(app.getString(attempt == 0 ? R.string.sms_access_denied : R.string.sms_permission_settings));
            }
            assertEquals(PackageManager.PERMISSION_DENIED, app.checkSelfPermission(Manifest.permission.READ_SMS));
            clickId(R.id.sms_settings);
            clickSystemText("Permissions");
            clickSystemText("SMS");
            clickSystemText("Allow");

            for (int back = 0; back < 3; back++) device.pressBack();
            awaitActivity(lk.finora.app.ui.sms.SmsAccessActivity.class);
            awaitText(app.getString(R.string.sms_access_granted));
            assertEquals(PackageManager.PERMISSION_GRANTED, app.checkSelfPermission(Manifest.permission.READ_SMS));
            onView(withId(R.id.sms_scan)).perform(reveal()).check(matches(isDisplayed()));
        }
    }

    private void clickSystemText(String text) {
        var control = device.wait(Until.findObject(By.text(text)), UI_TIMEOUT_MS);
        assertNotNull("Expected Android Settings control: " + text, control);
        control.click();
    }

    private void clickSmsPermissionChoice(String choice) {
        var selector = By.res(java.util.regex.Pattern.compile(
                "(?:com\\.android|com\\.google\\.android)\\.permissioncontroller:id/permission_"
                        + choice + "_button"));
        var button = device.wait(Until.findObject(selector), UI_TIMEOUT_MS);
        assertNotNull("Expected SMS permission dialog choice: " + choice, button);
        button.click();
    }

    @Test public void manualSmsImportKeepsDuplicateIdentityAcrossFieldChanges() throws Exception {
        var runner = InstrumentationRegistry.getInstrumentation();
        var clipboard = app.getSystemService(ClipboardManager.class);
        String account = "Synthetic savings wallet for the SMS review";
        var today = java.time.LocalDate.now(java.time.ZoneId.of("Asia/Colombo"));
        var chosen = today.minusDays(1);
        try (var ignored = ActivityScenario.launch(LoginActivity.class)) {
            signInNewUser(UUID.randomUUID().toString().replace("-", ""));
            tab(R.string.more_tab);
            clickText(R.string.account_list_title);
            awaitId("records_add");
            clickId(R.id.records_add);
            enter(R.id.form_name, account);
            enter(R.id.account_balance, "0.00");
            clickId(R.id.records_save);
            awaitText(account);
            pressBack();
            awaitActivity(MainActivity.class);
            tab(R.string.records_tab);
            openImport(R.string.sms_access_title);
            awaitActivity(lk.finora.app.ui.sms.SmsAccessActivity.class);
            clickId(R.id.sms_paste_entry_action);
            awaitActivity(lk.finora.app.ui.sms.PasteSmsActivity.class);

            runner.runOnMainSync(() -> clipboard.setPrimaryClip(ClipData.newPlainText(
                    "Synthetic fixture", "Synthetic transfer notice\nTransaction 1250.75; balance 20000.00")));
            clickId(R.id.sms_paste_action);
            clickId(R.id.sms_analyze_action);
            awaitId("sms_manual_review_action");
            clickId(R.id.sms_manual_review_action);
            awaitText(app.getString(R.string.sms_manual_review_guidance));
            onView(withId(android.R.id.button2)).inRoot(isDialog()).perform(activateControl());

            var requests = new java.util.concurrent.atomic.AtomicInteger();
            var firstPayload = new java.util.concurrent.atomic.AtomicReference<okio.ByteString>();
            try (var fault = new PlanningTransportFixture(sessions, chain -> {
                if (!"/api/v1/transactions/batch".equals(chain.request().url().encodedPath())) {
                    return chain.proceed(chain.request());
                }
                var body = new okio.Buffer();
                chain.request().body().writeTo(body);
                var payload = body.readByteString();
                if (requests.incrementAndGet() == 1) {
                    firstPayload.set(payload);
                    try (var committed = chain.proceed(chain.request())) {
                        assertTrue("Isolated server accepted initial batch", committed.isSuccessful());
                    }
                    throw new IOException("Synthetic response loss after commit");
                }
                assertTrue("Explicit retry must use the exact frozen payload", payload.equals(firstPayload.get()));
                return chain.proceed(chain.request());
            })) {
                saveManualSms(account, "1250.75", 0, requests, chosen);
                assertEquals("One submission and one explicit retry", 2, requests.get());
            }
            var transactions = new org.json.JSONObject(readFixtureApi("transactions")).getJSONArray("items");
            assertEquals(1, transactions.length());
            assertEquals("Explicit date survives review, save and retry",
                    chosen.toString(), transactions.getJSONObject(0).getString("txnDate"));
            clickId(R.id.sms_analyze_action);
            awaitId("sms_manual_review_action");
            saveManualSms(account, "1251.75", 0);

            pressBack();
            pressBack();
            awaitActivity(MainActivity.class);
            tab(R.string.home_tab);
            if (chosen.getMonth() != today.getMonth()) clickId(R.id.dashboard_previous);
            await(By.desc(app.getString(R.string.dashboard_expense, "1,250.75")));
        } finally {
            runner.runOnMainSync(clipboard::clearPrimaryClip);
        }
    }

    private void saveManualSms(String account, String amount, int saved) {
        saveManualSms(account, amount, saved, null, null);
    }

    private void saveManualSms(String account, String amount, int saved,
                               java.util.concurrent.atomic.AtomicInteger interruptedRequests,
                               java.time.LocalDate chosen) {
        clickId(R.id.sms_manual_review_action);
        awaitText(app.getString(R.string.sms_manual_review_guidance));
        onView(withContentDescription(R.string.transaction_type)).inRoot(isDialog())
                .perform(selectSpinnerItem(app.getString(R.string.category_expense)));
        typeFixture(onView(withHint(R.string.transaction_amount)).inRoot(isDialog()), amount);
        onView(withText(R.string.transaction_choose_date)).inRoot(isDialog()).perform(reveal(), activateControl());
        if (chosen != null) {
            onView(isAssignableFrom(android.widget.DatePicker.class)).inRoot(isDialog()).perform(new ViewAction() {
                @Override public Matcher<View> getConstraints() { return isAssignableFrom(android.widget.DatePicker.class); }
                @Override public String getDescription() { return "select a date different from the picker default"; }
                @Override public void perform(UiController controller, View view) {
                    ((android.widget.DatePicker) view).updateDate(chosen.getYear(), chosen.getMonthValue() - 1,
                            chosen.getDayOfMonth());
                }
            });
        }
        onView(withId(android.R.id.button1)).inRoot(isDialog()).perform(activateControl());
        onView(withId(android.R.id.button1)).inRoot(isDialog()).perform(activateControl());
        awaitText(app.getString(R.string.sms_manual_entered));
        if (chosen != null) {
            String expected = lk.finora.app.ui.sms.ImportRows.date(app, chosen);
            onView(withText(expected)).inRoot(isDialog()).check(matches(isDisplayed()));
        }
        onView(withId(R.id.review_account)).inRoot(isDialog()).perform(selectSpinnerItem(account));
        onView(withId(R.id.review_account)).inRoot(isDialog()).perform(reveal()).check((view, failure) -> {
            if (failure != null) throw failure;
            var selected = (android.widget.TextView) ((android.widget.Spinner) view).getSelectedView();
            assertEquals(account, selected.getText().toString());
            var problems = new java.util.ArrayList<String>();
            assertTrue(checkVisibleText(selected, "SMS account selection", problems) > 0);
            assertTrue(String.join("\n", problems), problems.isEmpty());
        });
        onView(withId(android.R.id.button1)).inRoot(isDialog()).perform(activateControl());
        awaitButton(R.string.sms_batch_save);
        onView(withId(android.R.id.button1)).inRoot(isDialog()).perform(activateControl());
        if (interruptedRequests != null) {
            awaitButton(R.string.sms_batch_retry);
            assertEquals("Uncertain save must wait for user action", 1, interruptedRequests.get());
            onView(withId(android.R.id.button1)).inRoot(isDialog()).perform(activateControl());
        }
        await(By.textContains(app.getString(R.string.sms_batch_saved, saved)));
        onView(withId(android.R.id.button1)).inRoot(isDialog()).perform(activateControl());
    }

    @Test public void billsCurrentBuildRoundTrip() throws Exception {
        var list = lk.finora.app.ui.bills.BillListActivity.class;
        var form = lk.finora.app.ui.bills.BillFormActivity.class;
        var runner = InstrumentationRegistry.getInstrumentation();
        String name = "Synthetic rent";
        var month = java.time.YearMonth.now(java.time.ZoneId.of("Asia/Colombo"));
        try (var ignored = ActivityScenario.launch(LoginActivity.class)) {
            signInNewUser(UUID.randomUUID().toString().replace("-", ""));
            selectBillsTestLanguage("en");
            var problems = new java.util.ArrayList<String>();
            tab(R.string.home_tab);
            await(By.desc(app.getString(R.string.dashboard_expense, "0.00")));
            tab(R.string.plan_tab);
            clickText(R.string.bill_list_title);
            awaitActivity(list);
            awaitText(app.getString(R.string.records_empty));
            clickId(R.id.records_add);
            awaitActivity(form);
            enter(R.id.form_name, name);
            enter(R.id.bill_amount, "0.00");
            clickId(R.id.records_save);
            awaitShown(app.getString(R.string.budget_limit_invalid));
            enter(R.id.bill_amount, "1499.99");
            onView(withContentDescription(app.getString(R.string.bill_day_number, 31)))
                    .perform(reveal(), click());
            clickId(R.id.records_save);
            awaitActivity(list);
            var dateFormat = java.time.format.DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.MEDIUM)
                    .withLocale(java.util.Locale.getDefault());
            await(By.desc(name + ". " + app.getString(R.string.bill_details, "1499.99",
                    month.atEndOfMonth().format(dateFormat))));
            String paid = app.getString(R.string.bill_paid_named, name);
            onView(withContentDescription(paid)).perform(reveal(), activateControl());
            await(By.desc(app.getString(R.string.bill_summary, "1499.99", "1499.99", "0.00")));
            onView(withContentDescription(paid)).check(matches(isChecked()));
            onView(withContentDescription(paid)).perform(reveal(), activateControl());
            await(By.desc(app.getString(R.string.bill_summary, "1499.99", "0.00", "1499.99")));
            assertTrue(String.join("\n", problems), problems.isEmpty());

            pressBack();
            awaitActivity(MainActivity.class);
            selectBillsTestLanguage("si");
            tab(R.string.plan_tab);
            clickText(R.string.bill_list_title);
            checkScreenText(list, "si", 1.3f, problems);
            assertTrue(String.join("\n", problems), problems.isEmpty());
            onView(withContentDescription(startsWith(name + ". "))).perform(reveal(), activateControl());
            awaitActivity(form);
            await(By.res(app.getPackageName(), "bill_amount").enabled(true));
            onView(withId(R.id.bill_amount)).check(matches(withText("1499.99")));
            enter(R.id.form_name, "Synthetic edited rent");
            enter(R.id.bill_amount, "1500.01");
            clickId(R.id.records_save);
            awaitActivity(list);
            await(By.desc(app.getString(R.string.bill_summary, "1500.01", "0.00", "1500.01")));
            pressBack();
            awaitActivity(MainActivity.class);
            tab(R.string.home_tab);
            await(By.desc(app.getString(R.string.dashboard_expense, "0.00")));
            tab(R.string.plan_tab);
            clickText(R.string.bill_list_title);
            awaitActivity(list);
            await(By.desc(app.getString(R.string.bill_summary, "1500.01", "0.00", "1500.01")));
            onView(withContentDescription(startsWith("Synthetic edited rent. ")))
                    .perform(reveal(), androidx.test.espresso.action.ViewActions.longClick());
            onView(withId(android.R.id.button1)).inRoot(isDialog()).perform(activateControl());
            awaitText(app.getString(R.string.records_empty));
        } finally {
            runner.runOnMainSync(() -> LocaleHelper.apply("EN"));
        }
    }

    private void selectBillsTestLanguage(String language) {
        var settings = lk.finora.app.ui.settings.SettingsActivity.class;
        tab(R.string.more_tab);
        clickText(R.string.settings_title);
        awaitActivity(settings);
        String option = "si".equals(language) ? "settings_language_si" : "settings_language_en";
        int optionId = "si".equals(language) ? R.id.settings_language_si : R.id.settings_language_en;
        onView(withId(optionId)).perform(reveal());
        await(By.res(app.getPackageName(), option).enabled(true));
        if (!device.findObject(By.res(app.getPackageName(), option)).isChecked()) {
            clickId(optionId);
        }
        var problems = new java.util.ArrayList<String>();
        checkScreenText(settings, language, 1.3f, problems, R.id.profile_email);
        assertTrue(String.join("\n", problems), problems.isEmpty());
        pressBack();
        awaitActivity(MainActivity.class);
    }

    @Test public void sinhalaPasswordSignOutNoteFitsAtLargeText() {
        var arguments = InstrumentationRegistry.getArguments();
        org.junit.Assume.assumeTrue("Explicit isolated Change Password note check only",
                isTextFitTarget(arguments) && "true".equals(arguments.getString("finoraCheckPasswordNote")));
        try (var ignored = ActivityScenario.launch(LoginActivity.class)) {
            signInNewUser(UUID.randomUUID().toString().replace("-", ""));
            tab(R.string.more_tab);
            clickText(R.string.settings_title);
            awaitActivity(lk.finora.app.ui.settings.SettingsActivity.class);
            clickId(R.id.settings_change_password);
            awaitActivity(lk.finora.app.ui.settings.ChangePasswordActivity.class);
            onView(withText(R.string.password_signout_note)).perform(reveal()).check((view, error) -> {
                if (error != null) throw error;
                assertTrue(isDisplayingAtLeast(100).matches(view));
                var config = view.getResources().getConfiguration();
                assertEquals("si", config.getLocales().get(0).getLanguage());
                assertEquals(1.3f, config.fontScale, 0.01f);
                int night = "yes".equals(arguments.getString("finoraExpectedNightMode"))
                        ? android.content.res.Configuration.UI_MODE_NIGHT_YES
                        : android.content.res.Configuration.UI_MODE_NIGHT_NO;
                assertEquals(night, config.uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK);
                var note = (TextView) view;
                var layout = note.getLayout();
                assertNotNull(layout);
                assertTrue(layout.getHeight() <= note.getHeight()
                        - note.getCompoundPaddingTop() - note.getCompoundPaddingBottom() + 1);
                assertEquals(note.length(), layout.getLineEnd(layout.getLineCount() - 1));
                for (int line = 0; line < layout.getLineCount(); line++) {
                    assertEquals(0, layout.getEllipsisCount(line));
                    assertTrue(layout.getLineMax(line) <= layout.getWidth() + 1f);
                }
            });
        }
    }

    @Test public void editProfileFitsInBothLanguages() {
        var arguments = InstrumentationRegistry.getArguments();
        org.junit.Assume.assumeTrue("Explicit isolated Edit Profile layout check only",
                isTextFitTarget(arguments) && "true".equals(arguments.getString("finoraCheckEditProfile")));
        String identity = UUID.randomUUID().toString().replace("-", "");
        try (var ignored = ActivityScenario.launch(LoginActivity.class)) {
            chooseTestLanguage("en");
            signInNewUser(identity);
            checkEditProfileText("en", identity);
            clickText(R.string.language_selector);
            dialogChoice(app.getString(R.string.language_sinhala));
            checkEditProfileText("si", identity);
        }
    }

    private void checkEditProfileText(String language, String identity) {
        var profile = lk.finora.app.ui.settings.EditProfileActivity.class;
        var settings = lk.finora.app.ui.settings.SettingsActivity.class;
        tab(R.string.more_tab);
        clickText(R.string.settings_title);
        awaitActivity(settings);
        clickId(R.id.settings_edit_profile);
        awaitActivity(profile);
        await(By.res(app.getPackageName(), "profile_name_input").enabled(true));
        onView(withId(R.id.profile_email_input)).check(matches(withText("t51-" + identity + "@example.test")));
        var problems = new java.util.ArrayList<String>();
        checkScreenText(profile, language, 1.3f, problems);
        onView(withId(R.id.profile_heading)).check((view, failure) -> {
            if (failure != null) throw failure;
            var params = (WindowManager.LayoutParams) view.getRootView().getLayoutParams();
            assertTrue((params.flags & WindowManager.LayoutParams.FLAG_SECURE) != 0);
        });
        enter(R.id.profile_email_input, "candidate-" + identity + "@example.test");
        onView(withId(R.id.profile_password_input)).perform(reveal()).check(matches(isDisplayed()));
        onView(withId(R.id.profile_password_input)).check((view, failure) -> {
            if (failure != null) throw failure;
            assertTrue(((EditText) view).getTransformationMethod()
                    instanceof android.text.method.PasswordTransformationMethod);
        });
        checkScreenText(profile, language, 1.3f, problems);
        onView(withId(R.id.records_save)).check(matches(isDisplayed()));
        assertTrue(String.join("\n", problems), problems.isEmpty());
        pressBack();
        awaitActivity(settings);
        pressBack();
        awaitActivity(MainActivity.class);
    }

    @Test public void settingsLanguagePatchPreservesEditedProfile() throws Exception {
        String identity = UUID.randomUUID().toString().replace("-", "");
        String email = "t51-" + identity + "@example.test";
        String renamed = "Synthetic updated profile";
        var settings = lk.finora.app.ui.settings.SettingsActivity.class;
        var editProfile = lk.finora.app.ui.settings.EditProfileActivity.class;
        try (var ignored = ActivityScenario.launch(LoginActivity.class)) {
            signInNewUser(identity);
            tab(R.string.more_tab);
            clickText(R.string.settings_title);
            awaitActivity(settings);
            clickId(R.id.settings_edit_profile);
            awaitActivity(editProfile);
            await(By.res(app.getPackageName(), "profile_name_input").enabled(true));
            onView(withId(R.id.profile_email_input)).check(matches(withText(email)));
            var original = readSignedInProfile();
            String initialLanguage = original.getString("language");
            enter(R.id.profile_name_input, "");
            clickId(R.id.records_save);
            awaitShown(app.getString(R.string.register_name_invalid));
            assertEquals(original.getString("fullName"), readSignedInProfile().getString("fullName"));
            enter(R.id.profile_name_input, renamed);
            String newerLanguage = "SI".equals(initialLanguage) ? "EN" : "SI";
            var secondClient = new okhttp3.OkHttpClient.Builder().retryOnConnectionFailure(false).build();
            String secondToken = signInProfileFixture(secondClient, email, "Test-" + identity + "-9");
            updateLanguageFromSecondSession(secondClient, secondToken, newerLanguage);
            var saves = new AtomicInteger();
            var retryStarted = new java.util.concurrent.CountDownLatch(1);
            try (var transport = new PlanningTransportFixture(sessions, chain -> {
                var request = chain.request();
                if (!"/api/v1/me/name".equals(request.url().encodedPath())) return chain.proceed(request);
                assertEquals("PATCH", request.method());
                var body = new okio.Buffer();
                request.body().writeTo(body);
                var fields = com.google.gson.JsonParser.parseString(body.readUtf8()).getAsJsonObject();
                assertEquals(1, fields.size());
                assertEquals(renamed, fields.get("fullName").getAsString());
                if (saves.incrementAndGet() == 1) throw new IOException("Synthetic name save connection failure");
                retryStarted.countDown();
                return chain.proceed(request);
            })) {
                clickId(R.id.records_save);
                awaitShown(app.getString(R.string.records_failed));
                assertEquals(1, saves.get());
                onView(withId(R.id.profile_name_input)).check(matches(withText(renamed)));
                assertEquals(original.getString("fullName"), readSignedInProfile().getString("fullName"));
                var overlappingWrite = new java.util.concurrent.FutureTask<Void>(() -> {
                    assertTrue(retryStarted.await(10, java.util.concurrent.TimeUnit.SECONDS));
                    updateLanguageFromSecondSession(secondClient, secondToken, newerLanguage);
                    return null;
                });
                new Thread(overlappingWrite, "test-profile-language-write").start();
                clickId(R.id.records_save);
                awaitShown(app.getString(R.string.profile_saved));
                overlappingWrite.get(15, java.util.concurrent.TimeUnit.SECONDS);
                assertEquals(2, saves.get());
            }
            var baseline = readSignedInProfile();
            assertEquals(renamed, baseline.getString("fullName"));
            assertEquals(email, baseline.getString("email"));
            assertEquals(newerLanguage, baseline.getString("language"));
            assertEquals(original.getString("consentVersion"), baseline.getString("consentVersion"));
            assertTrue(sameProfileAlerts(original, baseline));
            pressBack();
            awaitActivity(settings);

            String[] changes = "SI".equals(initialLanguage) ? new String[]{"EN", "SI"}
                    : new String[]{"SI", "EN", "SI"};
            for (String selected : changes) {
                int option = "SI".equals(selected) ? R.id.settings_language_si : R.id.settings_language_en;
                onView(withId(option)).perform(reveal());
                await(By.res(app.getPackageName(), "SI".equals(selected)
                        ? "settings_language_si" : "settings_language_en").enabled(true));
                clickId(option);
                var problems = new java.util.ArrayList<String>();
                checkScreenText(settings, selected.toLowerCase(java.util.Locale.ROOT), 1.3f, problems,
                        R.id.profile_email);
                assertTrue(String.join("\n", problems), problems.isEmpty());
                var saved = readSignedInProfile();
                assertEquals(selected, saved.getString("language"));
                for (String key : new String[]{"fullName", "email", "consentVersion"}) {
                    assertEquals(baseline.getString(key), saved.getString(key));
                }
                assertTrue(sameProfileAlerts(baseline, saved));
            }

            clearSession();
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
                LocaleHelper.apply("EN");
                app.startActivity(new android.content.Intent(app, LoginActivity.class)
                        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK
                                | android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK));
            });
            awaitActivity(LoginActivity.class);
            enter(R.id.email, email);
            enter(R.id.password, "Test-" + identity + "-9");
            clickId(R.id.sign_in);
            var problems = new java.util.ArrayList<String>();
            checkScreenText(MainActivity.class, "si", 1.3f, problems, R.id.profile_email);
            assertTrue(String.join("\n", problems), problems.isEmpty());
            tab(R.string.more_tab);
            clickText(R.string.settings_title);
            awaitActivity(settings);
            onView(withId(R.id.settings_language_si)).check(matches(isChecked()));
            clickId(R.id.settings_edit_profile);
            awaitActivity(editProfile);
            await(By.res(app.getPackageName(), "profile_name_input").enabled(true));
            onView(withId(R.id.profile_name_input)).check(matches(withText(renamed)));
            onView(withId(R.id.profile_email_input)).check(matches(withText(email)));
        } finally {
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> LocaleHelper.apply("EN"));
        }
    }

    private org.json.JSONObject readSignedInProfile() throws Exception {
        var request = new okhttp3.Request.Builder().url(lk.finora.app.BuildConfig.API_BASE_URL + "api/v1/me")
                .build();
        try (var response = lk.finora.app.data.api.SessionClient.get(sessions).newCall(request).execute()) {
            assertEquals(200, response.code());
            return new org.json.JSONObject(response.body().string());
        }
    }

    private static String signInProfileFixture(okhttp3.OkHttpClient client, String email, String password)
            throws Exception {
        String origin = lk.finora.app.BuildConfig.API_BASE_URL;
        var type = okhttp3.MediaType.get("application/json");
        var credentials = new org.json.JSONObject().put("email", email).put("password", password);
        var login = new okhttp3.Request.Builder().url(origin + "api/v1/auth/login")
                .post(okhttp3.RequestBody.create(credentials.toString(), type)).build();
        try (var response = client.newCall(login).execute()) {
            assertEquals(200, response.code());
            return new org.json.JSONObject(response.body().string()).getString("accessToken");
        }
    }

    private static void updateLanguageFromSecondSession(okhttp3.OkHttpClient client, String token, String language)
            throws Exception {
        var update = new okhttp3.Request.Builder().url(lk.finora.app.BuildConfig.API_BASE_URL + "api/v1/me")
                .header("Authorization", "Bearer " + token)
                .patch(okhttp3.RequestBody.create(new org.json.JSONObject().put("language", language).toString(),
                        okhttp3.MediaType.get("application/json")))
                .build();
        try (var response = client.newCall(update).execute()) {
            assertEquals(200, response.code());
        }
    }

    private static boolean sameProfileAlerts(org.json.JSONObject baseline, org.json.JSONObject saved)
            throws org.json.JSONException {
        var before = baseline.getJSONObject("alerts");
        var after = saved.getJSONObject("alerts");
        if (before.length() != after.length()) return false;
        var keys = before.keys();
        while (keys.hasNext()) {
            String key = keys.next();
            if (!before.get(key).equals(after.get(key))) return false;
        }
        return true;
    }

    @Test public void authenticatedChangePasswordUsesExistingSecurityContract() throws Exception {
        var args = InstrumentationRegistry.getArguments();
        String locale = args.getString("finoraSmsLanguage", "EN").toLowerCase(java.util.Locale.ROOT);
        String identity = UUID.randomUUID().toString().replace("-", "");
        String oldPassword = "Test-" + identity + "-9";
        String newPassword = "Changed-" + identity + "-8";
        try (var ignored = ActivityScenario.launch(LoginActivity.class)) {
            signInNewUser(identity);
            tab(R.string.more_tab);
            clickText(R.string.settings_title);
            awaitActivity(lk.finora.app.ui.settings.SettingsActivity.class);
            clickId(R.id.settings_change_password);
            awaitActivity(lk.finora.app.ui.settings.ChangePasswordActivity.class);

            var problems = new java.util.ArrayList<String>();
            checkScreenText(lk.finora.app.ui.settings.ChangePasswordActivity.class, locale, 1.3f, problems);
            assertTrue(String.join("\n", problems), problems.isEmpty());
            onView(withId(R.id.password_heading)).check((view, failure) -> {
                if (failure != null) throw failure;
                assertTrue(androidx.core.view.ViewCompat.isAccessibilityHeading(view));
                var params = (WindowManager.LayoutParams) view.getRootView().getLayoutParams();
                assertTrue((params.flags & WindowManager.LayoutParams.FLAG_SECURE) != 0);
            });
            for (int field : new int[]{R.id.password_current_input, R.id.password_new_input,
                    R.id.password_repeat_input}) {
                onView(withId(field)).check((view, failure) -> {
                    if (failure != null) throw failure;
                    var input = (EditText) view;
                    assertTrue(input.isFocusable() && !input.isSaveEnabled());
                    assertEquals(View.IMPORTANT_FOR_AUTOFILL_NO, input.getImportantForAutofill());
                    assertTrue(input.getTransformationMethod() instanceof android.text.method.PasswordTransformationMethod);
                });
                onView(withLabelFor(field)).check(matches(isDisplayed()));
            }
            if (!"true".equals(args.getString("finoraPasswordSubmit"))) return;

            clickId(R.id.records_save);
            awaitShown(app.getString(R.string.password_current_needed));
            enter(R.id.password_current_input, oldPassword);
            enter(R.id.password_new_input, "short1");
            clickId(R.id.records_save);
            onView(withId(R.id.password_new_input)).check((view, failure) -> {
                if (failure != null) throw failure;
                var outline = (com.google.android.material.textfield.TextInputLayout) view.getParent().getParent();
                assertEquals(app.getString(R.string.register_password_rule), String.valueOf(outline.getError()));
            });
            enter(R.id.password_current_input, "Wrong-Synthetic9");
            enter(R.id.password_new_input, newPassword);
            enter(R.id.password_repeat_input, newPassword);
            clickId(R.id.records_save);
            awaitShown(app.getString(R.string.profile_wrong_password));
            onView(withId(R.id.password_current_input)).check(matches(withText("")));
            enter(R.id.password_current_input, oldPassword);

            if ("true".equals(args.getString("finoraPasswordDropResponse"))) {
                var requests = new java.util.concurrent.atomic.AtomicInteger();
                var committed = new AtomicBoolean();
                try (var fault = new PlanningTransportFixture(sessions, chain -> {
                    if (!"/api/v1/me/password".equals(chain.request().url().encodedPath())) {
                        return chain.proceed(chain.request());
                    }
                    requests.incrementAndGet();
                    try (var response = chain.proceed(chain.request())) {
                        committed.set(response.code() == 204);
                    }
                    throw new IOException("Synthetic response loss after password change");
                })) {
                    clickId(R.id.records_save);
                    onView(withId(R.id.records_status)).check(matches(isDisplayed()));
                    await(By.res(app.getPackageName(), "records_save").enabled(true));
                    assertTrue("Server committed before the simulated response loss", committed.get());
                    assertEquals("Password mutation was not replayed", 1, requests.get());
                    clearSession();
                    InstrumentationRegistry.getInstrumentation().runOnMainSync(() ->
                            app.startActivity(new android.content.Intent(app, LoginActivity.class)
                                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK
                                            | android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK)));
                }
            } else {
                clickId(R.id.records_save);
            }
            awaitActivity(LoginActivity.class);
            assertNull(sessions.session());
            enter(R.id.email, "t51-" + identity + "@example.test");
            enter(R.id.password, oldPassword);
            clickId(R.id.sign_in);
            awaitShown(app.getString(R.string.invalid_credentials));
            enter(R.id.password, newPassword);
            clickId(R.id.sign_in);
            awaitActivity(MainActivity.class);
        }
    }

    private static Matcher<View> withLabelFor(int field) {
        return new org.hamcrest.TypeSafeMatcher<>() {
            @Override protected boolean matchesSafely(View view) { return view.getLabelFor() == field; }
            @Override public void describeTo(org.hamcrest.Description description) {
                description.appendText("explicit password field label");
            }
        };
    }

    @Test public void editableSmsInputRejectsUnknownAndOversizedText() throws Exception {
        var runner = InstrumentationRegistry.getInstrumentation();
        var clipboard = app.getSystemService(ClipboardManager.class);
        try (var ignored = ActivityScenario.launch(LoginActivity.class)) {
            signInNewUser(UUID.randomUUID().toString().replace("-", ""));
            tab(R.string.records_tab);
            openImport(R.string.sms_access_title);
            awaitActivity(lk.finora.app.ui.sms.SmsAccessActivity.class);
            clickId(R.id.sms_paste_entry_action);
            awaitActivity(lk.finora.app.ui.sms.PasteSmsActivity.class);
            clickId(R.id.sms_analyze_action);
            awaitText(app.getString(R.string.sms_input_empty));
            var args = InstrumentationRegistry.getArguments();
            String language = args.getString("finoraSmsLanguage", "EN").toLowerCase(java.util.Locale.ROOT);
            float scale = Float.parseFloat(args.getString("finoraExpectedFontScale", "1.3"));
            var problems = new java.util.ArrayList<String>();
            checkScreenText(lk.finora.app.ui.sms.PasteSmsActivity.class, language, scale, problems);
            assertTrue(String.join("\n", problems), problems.isEmpty());
            onView(withId(R.id.sms_paste_input)).check((view, failure) -> {
                if (failure != null) throw failure;
                assertTrue(view.isFocusable());
                assertNotNull(((EditText) view).getHint());
            });
            String fixturePackage = runner.getContext().getPackageName();
            assertNotEquals(app.getPackageName(), fixturePackage);
            device.executeShellCommand("am start -W -n " + fixturePackage + "/"
                    + ClipboardFixtureActivity.class.getName());
            var source = device.wait(Until.findObject(By.pkg(fixturePackage).text(ClipboardFixtureActivity.COPY)),
                    UI_TIMEOUT_MS);
            assertNotNull("Clipboard source in separate APK", source);
            source.click();
            awaitActivity(lk.finora.app.ui.sms.PasteSmsActivity.class);
            String unknown = ClipboardFixtureActivity.MESSAGE;
            onView(withId(R.id.sms_paste_input)).perform(reveal(), new ViewAction() {
                @Override public Matcher<View> getConstraints() { return isAssignableFrom(EditText.class); }
                @Override public String getDescription() { return "use the standard Android paste command"; }
                @Override public void perform(UiController controller, View view) {
                    assertTrue(((EditText) view).onTextContextMenuItem(android.R.id.paste));
                    controller.loopMainThreadUntilIdle();
                }
            });
            onView(withId(R.id.sms_paste_input)).check(matches(withText(unknown))).check((view, failure) -> {
                if (failure != null) throw failure;
                var params = (WindowManager.LayoutParams) view.getRootView().getLayoutParams();
                assertTrue((params.flags & WindowManager.LayoutParams.FLAG_SECURE) != 0);
            });
            clickId(R.id.sms_analyze_action);
            await(By.textContains(app.getString(R.string.sms_needs_review)));
            onView(withId(R.id.sms_paste_preview)).check(matches(not(isDisplayed())));
            onView(withId(R.id.sms_paste_input)).check(matches(withText(unknown)));
            runner.runOnMainSync(() -> clipboard.setPrimaryClip(
                    ClipData.newPlainText("Oversize synthetic fixture", "x".repeat(2049))));
            clickId(R.id.sms_paste_action);
            awaitText(app.getString(R.string.sms_input_too_large));
            onView(withId(R.id.sms_paste_input)).check(matches(withText(unknown)));
            runner.runOnMainSync(() -> clipboard.setPrimaryClip(
                    ClipData.newPlainText("Synthetic fixture", "Synthetic login code. Never share this code.")));
            clickId(R.id.sms_paste_action);
            clickId(R.id.sms_analyze_action);
            await(By.textContains(app.getString(R.string.sms_needs_review)));
            onView(withId(R.id.sms_paste_preview)).check(matches(not(isDisplayed())));
        } finally {
            runner.runOnMainSync(clipboard::clearPrimaryClip);
        }
    }

    @Test public void diagnosticRequiresConfirmationAfterCancel() {
        String identity = UUID.randomUUID().toString().replace("-", "");
        try (var ignored = ActivityScenario.launch(LoginActivity.class)) {
            signInNewUser(identity);
            if ("SI".equals(InstrumentationRegistry.getArguments().getString("finoraDiagnosticLocale"))) {
                clickText(R.string.language_selector);
                dialogChoice(app.getString(R.string.language_sinhala));
                var sinhala = new android.content.res.Configuration(app.getResources().getConfiguration());
                sinhala.setLocale(java.util.Locale.forLanguageTag("si"));
                await(By.desc(app.createConfigurationContext(sinhala).getString(R.string.records_tab)));
            }
            tab(R.string.records_tab);
            openImport(R.string.sms_access_title);
            clickText(R.string.sms_paste);
            awaitId("sms_paste_action");
            var instrumentation = InstrumentationRegistry.getInstrumentation();
            instrumentation.runOnMainSync(() -> app.getSystemService(ClipboardManager.class)
                    .setPrimaryClip(ClipData.newPlainText("Test message", "Synthetic diagnostic fixture")));
            try {
                onView(withId(R.id.sms_paste_action)).perform(reveal(), activateControl());
                onView(withId(R.id.sms_analyze_action)).perform(reveal(), activateControl());
                awaitText(app.getString(R.string.sms_report_problem));
                onView(withId(R.id.sms_diagnostic_report)).perform(reveal(), activateControl());
                onView(withId(android.R.id.message)).inRoot(isDialog()).check(matches(withText(
                        app.getString(R.string.sms_report_preview, app.getString(R.string.sms_diagnostic_unknown),
                                "FORMAT_UNRECOGNIZED"))));
                onView(withId(android.R.id.message)).inRoot(isDialog()).check((view, failure) -> {
                    if (failure != null) throw failure;
                    var message = (android.widget.TextView) view;
                    var layout = message.getLayout();
                    assertNotNull(layout);
                    assertTrue(layout.getHeight() <= message.getHeight() - message.getCompoundPaddingTop()
                            - message.getCompoundPaddingBottom());
                    for (int line = 0; line < layout.getLineCount(); line++) {
                        assertEquals(0, layout.getEllipsisCount(line));
                        assertTrue(layout.getLineMax(line) <= layout.getWidth() + 1f);
                    }
                });
                onView(withId(android.R.id.button2)).inRoot(isDialog()).perform(activateControl());
                onView(withId(R.id.sms_diagnostic_report)).check(matches(isEnabled()));
                onView(withId(R.id.sms_diagnostic_report)).perform(reveal(), activateControl());
                onView(withId(android.R.id.button1)).inRoot(isDialog()).perform(activateControl());
                awaitText(app.getString(R.string.sms_report_sent));
            } finally {
                instrumentation.runOnMainSync(() -> {
                    var clipboard = app.getSystemService(ClipboardManager.class);
                    if (Build.VERSION.SDK_INT >= 28) clipboard.clearPrimaryClip();
                    else clipboard.setPrimaryClip(ClipData.newPlainText("", ""));
                });
            }
            pressBack();
            awaitActivity(lk.finora.app.ui.sms.SmsAccessActivity.class);
        }
    }

    @Test public void populatedSupportReplyFitsInBothLanguages() {
        var args = InstrumentationRegistry.getArguments();
        org.junit.Assume.assumeTrue("Requires the disposable populated support fixture",
                isTextFitTarget(args) && "true".equals(args.getString("finoraPopulatedSupport")));
        try (var ignored = ActivityScenario.launch(LoginActivity.class)) {
            chooseTestLanguage("en");
            enter(R.id.email, "reply-owner@example.test");
            enter(R.id.password, "Synthetic9-reply-owner");
            clickId(R.id.sign_in);
            awaitActivity(MainActivity.class);
            checkPopulatedSupportReply("en");
            clickText(R.string.language_selector);
            dialogChoice(app.getString(R.string.language_sinhala));
            var sinhala = new android.content.res.Configuration(app.getResources().getConfiguration());
            sinhala.setLocale(java.util.Locale.forLanguageTag("si"));
            await(By.desc(app.createConfigurationContext(sinhala).getString(R.string.more_tab)));
            awaitActivity(MainActivity.class);
            checkPopulatedSupportReply("si");
        }
    }

    private void checkPopulatedSupportReply(String language) {
        var screen = lk.finora.app.ui.support.SupportActivity.class;
        tab(R.string.more_tab);
        clickText(R.string.support_tickets);
        awaitActivity(screen);
        awaitText(app.getString(R.string.support_sign_in));
        clickText(R.string.support_sign_in);
        // T79: a request card opens the chat screen.
        var chat = lk.finora.app.ui.support.SupportChatActivity.class;
        awaitActivity(chat);
        String english = "Check your connection and try signing in again.";
        String sinhala = "ඔබේ අන්තර්ජාල සම්බන්ධතාව පරීක්ෂා කර නැවත පිවිසීමට උත්සාහ කරන්න.";
        awaitText(english);
        onView(withId(R.id.chat_reload)).check(matches(withContentDescription(R.string.support_reload)))
                .check(matches(isDisplayed())).perform(activateControl());
        await(By.res(app.getPackageName(), "chat_reload").enabled(true));
        onView(withText(english)).perform(reveal()).check(matches(isDisplayed()));
        onView(withText(sinhala)).perform(reveal()).check(matches(isDisplayed()));
        var problems = new java.util.ArrayList<String>();
        checkScreenText(chat, language, 1.3f, problems);
        assertTrue(String.join("\n", problems), problems.isEmpty());
        pressBack();
        awaitText(app.getString(R.string.support_sign_in));
        pressBack();
        awaitActivity(MainActivity.class);
    }

    @Test public void staffFlagsDiagnosticAndAdminClosesIt() {
        org.junit.Assume.assumeTrue("Requires disposable diagnostic fixtures",
                "true".equals(InstrumentationRegistry.getArguments().getString("finoraDiagnosticFixtures")));
        try (var ignored = ActivityScenario.launch(LoginActivity.class)) {
            signInStaff(REVIEWER, SUPPORT_FIXTURE_PASSWORD);
            clickText(R.string.sms_diagnostic_queue);
            awaitButton(R.string.sms_diagnostic_flag);
            onView(withText(R.string.sms_diagnostic_ack)).check(doesNotExist());
            onView(withText(R.string.sms_format_draft)).check(doesNotExist());
            clickText(R.string.sms_diagnostic_flag);
            confirm();
            awaitActivity(lk.finora.app.ui.support.DiagnosticQueueActivity.class);
            awaitButton(R.string.sms_diagnostic_flag);
            pressBack();
            awaitActivity(lk.finora.app.ui.staff.StaffHomeActivity.class);
            signOut();

            signInAdmin("delivery-admin@example.test", "Synthetic9-delivery-admin");
            clickText(R.string.sms_diagnostic_admin);
            awaitButton(R.string.sms_format_sample_check);
            clickText(R.string.sms_diagnostic_ack);
            confirm();
            // Wait for the queue to reload. clickText reveals actions below the format cards.
            awaitButton(R.string.sms_format_sample_check);
            clickText(R.string.sms_diagnostic_close);
            confirm();
            awaitButton(R.string.sms_format_sample_check);
            onView(withText(R.string.staff_diag_no_flags)).check(matches(isAssignableFrom(android.widget.TextView.class)));
            onView(withText(R.string.sms_diagnostic_ack)).check(doesNotExist());
            onView(withText(R.string.sms_diagnostic_close)).check(doesNotExist());
        }
    }

    @Test public void claimedTicketIsHiddenAfterStaffSessionReplacement() {
        org.junit.Assume.assumeTrue("Requires disposable STAFF fixtures",
                "true".equals(InstrumentationRegistry.getArguments().getString("finoraSupportFixtures")));
        try (var ignored = ActivityScenario.launch(LoginActivity.class)) {
            signInNewUser(UUID.randomUUID().toString().replace("-", ""));
            tab(R.string.more_tab);
            clickText(R.string.support_tickets);
            awaitButton(R.string.support_create);
            clickText(R.string.support_create);
            awaitActivity(lk.finora.app.ui.support.SupportNewActivity.class);
            clickText(R.string.support_sign_in);
            clickText(R.string.support_send);
            awaitActivity(lk.finora.app.ui.support.SupportActivity.class);
            await(By.descContains(app.getString(R.string.support_sign_in) + " · "));
            pressBack();
            awaitActivity(MainActivity.class);
            signOut();

            signInStaff(DRAFTER, SUPPORT_FIXTURE_PASSWORD);
            clickText(R.string.support_tickets);
            awaitButton(R.string.support_claim);
            onView(withText(R.string.support_chat_open)).check(doesNotExist());
            clickText(R.string.support_claim);
            confirm();
            awaitButton(R.string.support_chat_open);
            pressBack();
            awaitActivity(lk.finora.app.ui.staff.StaffHomeActivity.class);
            signOut();
            assertNull(sessions.session());

            signInStaff(REVIEWER, SUPPORT_FIXTURE_PASSWORD);
            clickText(R.string.support_tickets);
            awaitText(app.getString(R.string.staff_none_assigned));
            onView(withContentDescription(org.hamcrest.Matchers.containsString(
                    app.getString(R.string.support_sign_in) + " · "))).check(doesNotExist());
            onView(withText(R.string.support_chat_open)).check(doesNotExist());
            onView(withText(R.string.support_claim)).check(doesNotExist());
        }
    }

    @Test public void approvedBilingualReplySurvivesCatalogRetirement() {
        org.junit.Assume.assumeTrue("Requires the isolated acceptance database with two disposable staff accounts",
                "true".equals(InstrumentationRegistry.getArguments().getString("finoraSupportFixtures")));
        String identity = UUID.randomUUID().toString().replace("-", "");
        String englishReply = "Check your connection and try signing in again.";
        String sinhalaReply = "ඔබේ අන්තර්ජාල සම්බන්ධතාව පරීක්ෂා කර නැවත පිවිසීමට උත්සාහ කරන්න.";
        try (var ignored = ActivityScenario.launch(LoginActivity.class)) {
            signInNewUser(identity);
            tab(R.string.more_tab);
            clickText(R.string.support_tickets);
            awaitActivity(lk.finora.app.ui.support.SupportActivity.class);
            awaitButton(R.string.support_create);
            onView(withText(R.string.support_catalog)).check(doesNotExist());
            clickText(R.string.support_create);
            awaitActivity(lk.finora.app.ui.support.SupportNewActivity.class);
            clickText(R.string.support_sign_in);
            awaitText("I need help signing in.");
            clickText(R.string.support_send);
            awaitActivity(lk.finora.app.ui.support.SupportActivity.class);
            await(By.descContains(app.getString(R.string.support_sign_in) + " · "
                    + app.getString(R.string.sms_diagnostic_open)));
            pressBack();
            awaitActivity(MainActivity.class);
            signOut();

            signInStaff(DRAFTER, SUPPORT_FIXTURE_PASSWORD);
            openCatalog();
            clickText(R.string.support_draft);
            dialogChoice(app.getString(R.string.support_sign_in));
            confirm();
            awaitButton(R.string.support_approve);
            clickText(R.string.support_approve);
            confirm();
            awaitText(app.getString(R.string.records_missing));
            pressBack();
            awaitActivity(lk.finora.app.ui.staff.StaffHomeActivity.class);
            signOut();

            signInStaff(REVIEWER, SUPPORT_FIXTURE_PASSWORD);
            openCatalog();
            clickText(R.string.support_approve);
            confirm();
            await(By.descContains(app.getString(R.string.support_sign_in) + " · "
                    + app.getString(R.string.support_active)));
            pressBack();
            awaitActivity(lk.finora.app.ui.staff.StaffHomeActivity.class);
            clickText(R.string.support_tickets);
            awaitActivity(lk.finora.app.ui.support.SupportActivity.class);
            awaitButton(R.string.support_claim);
            clickText(R.string.support_claim);
            confirm();
            awaitButton(R.string.support_chat_open);
            sendReply(englishReply);
            sendReply(sinhalaReply);
            pressBack();
            awaitActivity(lk.finora.app.ui.staff.StaffHomeActivity.class);
            clickText(R.string.support_catalog);
            awaitActivity(lk.finora.app.ui.support.SupportActivity.class);
            awaitButton(R.string.support_retire);
            clickText(R.string.support_retire);
            confirm();
            await(By.descContains(app.getString(R.string.support_sign_in) + " · "
                    + app.getString(R.string.support_retired)));
            clickText(R.string.support_draft);
            dialogChoice(app.getString(R.string.support_sign_in));
            confirm();
            await(By.descContains(app.getString(R.string.support_sign_in) + " · "
                    + app.getString(R.string.support_draft_state)));
            await(By.descContains(app.getString(R.string.support_sign_in) + " · "
                    + app.getString(R.string.support_retired)));
            pressBack();
            awaitActivity(lk.finora.app.ui.staff.StaffHomeActivity.class);
            signOut();

            enter(R.id.email, "t51-" + identity + "@example.test");
            enter(R.id.password, "Test-" + identity + "-9");
            clickId(R.id.sign_in);
            awaitActivity(MainActivity.class);
            tab(R.string.more_tab);
            clickText(R.string.support_tickets);
            await(By.descContains(app.getString(R.string.support_sign_in) + " · "));
            clickText(R.string.support_sign_in);
            awaitActivity(lk.finora.app.ui.support.SupportChatActivity.class);
            awaitText(englishReply);
            awaitText(sinhalaReply);
        }
    }

    private void openCatalog() {
        // T70.2: Staff home opens Saved replies directly.
        clickText(R.string.support_catalog);
        awaitActivity(lk.finora.app.ui.support.SupportActivity.class);
        awaitButton(R.string.support_draft);
    }

    private void sendReply(String text) {
        // T70.3: one screen with reply tiles, a language toggle and the exact text, instead of three dialogs.
        // T79: it opens from the chat's "Saved reply" button.
        clickText(R.string.support_chat_open);
        awaitActivity(lk.finora.app.ui.support.SupportChatActivity.class);
        clickId(R.id.chat_saved_reply);
        awaitActivity(lk.finora.app.ui.support.StaffReplyActivity.class);
        awaitText(app.getString(R.string.support_sign_in));
        clickText(R.string.support_sign_in);
        if (text.codePoints().anyMatch(point -> Character.UnicodeScript.of(point) == Character.UnicodeScript.SINHALA)) {
            clickId(R.id.staff_reply_si);
        }
        awaitText(text);
        clickId(R.id.staff_reply_send);
        awaitActivity(lk.finora.app.ui.support.SupportChatActivity.class);
        awaitText(text);
        pressBack();
        awaitActivity(lk.finora.app.ui.support.SupportActivity.class);
        awaitButton(R.string.support_chat_open);
    }

    private void signInStaff(String email, String password) {
        enter(R.id.email, email);
        enter(R.id.password, password);
        clickId(R.id.sign_in);
        awaitActivity(lk.finora.app.ui.staff.StaffHomeActivity.class);
    }

    private void signOut() {
        // The user shell keeps sign-out in its More tab (T62); Admin and Staff homes show it directly.
        if (onUserShell()) tab(R.string.more_tab);
        clickText(R.string.sign_out);
        awaitActivity(LoginActivity.class);
    }

    private static void confirm() {
        onView(withId(android.R.id.button1)).inRoot(isDialog()).perform(activateControl());
    }

    private static void dialogChoice(String label) {
        onView(isAssignableFrom(android.widget.ListView.class)).inRoot(isDialog()).perform(new ViewAction() {
            @Override public Matcher<View> getConstraints() { return isAssignableFrom(android.widget.ListView.class); }
            @Override public String getDescription() { return "select the visible dialog option"; }
            @Override public void perform(UiController controller, View view) {
                var list = (android.widget.ListView) view;
                for (int index = 0; index < list.getCount(); index++) {
                    if (label.equals(String.valueOf(list.getItemAtPosition(index)))) {
                        list.performItemClick(list.getChildAt(index - list.getFirstVisiblePosition()), index,
                                list.getItemIdAtPosition(index));
                        controller.loopMainThreadUntilIdle();
                        return;
                    }
                }
                fail("Expected dialog option is unavailable");
            }
        });
    }

    private void signInNewUser(String identity) {
        registerFixtureUser(identity);
        enter(R.id.password, "Test-" + identity + "-9");
        clickId(R.id.sign_in);
        await(By.desc(app.getString(R.string.more_tab)));
    }

    private void registerFixtureUser(String identity) {
        onView(withId(R.id.create_account)).perform(reveal(), activateControl());
        awaitActivity(RegisterActivity.class);
        enter(R.id.register_email, "t51-" + identity + "@example.test");
        enter(R.id.register_name, "Synthetic UI user");
        enter(R.id.register_password, "Test-" + identity + "-9");
        onView(withId(R.id.register_over18)).perform(reveal(), activateControl()).check(matches(isChecked()));
        onView(withId(R.id.register_consent)).perform(reveal(), activateControl()).check(matches(isChecked()));
        onView(withId(R.id.register_submit)).perform(reveal(), activateControl());
        awaitActivity(LoginActivity.class);
        onView(withId(R.id.email)).check(matches(withText("t51-" + identity + "@example.test")));
    }

    private void awaitId(String id) { await(By.res(app.getPackageName(), id)); }

    private static void awaitActivity(Class<? extends android.app.Activity> expected) {
        var instrumentation = InstrumentationRegistry.getInstrumentation();
        var resumed = new AtomicBoolean();
        long deadline = SystemClock.elapsedRealtime() + UI_TIMEOUT_MS;
        do {
            instrumentation.runOnMainSync(() -> resumed.set(ActivityLifecycleMonitorRegistry.getInstance()
                    .getActivitiesInStage(Stage.RESUMED).stream()
                    .anyMatch(activity -> expected.isInstance(activity) && activity.hasWindowFocus())));
            if (resumed.get()) return;
            SystemClock.sleep(100);
        } while (SystemClock.elapsedRealtime() < deadline);
        fail("Expected resumed activity: " + expected.getSimpleName());
    }

    private void expandActions(String row) {
        await(By.descContains(row));
        onView(allOf(withId(R.id.record_actions), withContentDescription(containsString(row))))
                .perform(reveal(), activateControl());
    }

    private void awaitText(String text) { await(By.text(text)); }
    /** T71: waits for a card whose header reads this description, scrolling it into view (long category lists). */
    private static void awaitDescriptionShown(String description) {
        long deadline = SystemClock.elapsedRealtime() + UI_TIMEOUT_MS;
        while (true) {
            try {
                onView(withContentDescription(description)).perform(reveal()).check(matches(isDisplayed()));
                return;
            } catch (RuntimeException | AssertionError missing) {
                if (SystemClock.elapsedRealtime() > deadline) throw missing;
                SystemClock.sleep(200);
            }
        }
    }
    /** Waits for a text view, scrolling it into view first (landscape lists can push rows below the fold). */
    private static void awaitShown(String text) {
        long deadline = SystemClock.elapsedRealtime() + UI_TIMEOUT_MS;
        while (true) {
            try {
                onView(withText(text)).perform(reveal()).check(matches(isDisplayed()));
                return;
            } catch (RuntimeException | AssertionError missing) {
                if (SystemClock.elapsedRealtime() > deadline) throw missing;
                SystemClock.sleep(200);
            }
        }
    }
    private void awaitButton(int label) {
        await(By.text(java.util.regex.Pattern.compile(java.util.regex.Pattern.quote(app.getString(label)),
                java.util.regex.Pattern.CASE_INSENSITIVE | java.util.regex.Pattern.UNICODE_CASE)));
    }
    private void await(BySelector selector) {
        assertTrue("Expected FINORA screen state did not appear", device.wait(Until.hasObject(selector), UI_TIMEOUT_MS));
    }

    private static boolean onUserShell() {
        var found = new java.util.concurrent.atomic.AtomicBoolean();
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> found.set(
                ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED).stream()
                        .anyMatch(MainActivity.class::isInstance)));
        return found.get();
    }

    /** T62/D65: CSV import and SMS access open from the Records header's import button. */
    private static void openImport(int label) {
        tab(R.string.records_tab);
        clickId(R.id.records_import);
        dialogChoice(InstrumentationRegistry.getInstrumentation().getTargetContext().getString(label));
    }

    private static void tab(int label) {
        onView(withId(label)).perform(activateControl());
    }

    private static void clickText(int label) {
        onView(SettingsRowMatchers.control(label)).perform(reveal(), activateControl());
    }

    private static void clickId(int id) {
        onView(withId(id)).perform(reveal(), activateControl());
    }

    private static ViewAction activateControl() {
        return new ViewAction() {
            @Override public Matcher<View> getConstraints() {
                return allOf(isEnabled(), isClickable());
            }
            @Override public String getDescription() { return "activate the view's click action"; }
            @Override public void perform(UiController controller, View view) {
                view.performClick();
            }
        };
    }

    private static void select(int id, String label) {
        onView(withId(id)).perform(reveal(), selectFormChoice(label));
    }

    private static ViewAction selectFormChoice(String label) {
        return new ViewAction() {
            @Override public Matcher<View> getConstraints() { return isEnabled(); }
            @Override public String getDescription() { return "select the synthetic fixture choice"; }
            @Override public void perform(UiController controller, View view) {
                if (view instanceof lk.finora.app.ui.FormChoices choices) {
                    long deadline = SystemClock.elapsedRealtime() + UI_TIMEOUT_MS;
                    do {
                        for (int i = 0; i < choices.getChildCount(); i++) {
                            var chip = (com.google.android.material.chip.Chip) choices.getChildAt(i);
                            if (label.contentEquals(chip.getText())) {
                                chip.performClick();
                                controller.loopMainThreadUntilIdle();
                                return;
                            }
                        }
                        controller.loopMainThreadForAtLeast(50);
                    } while (SystemClock.elapsedRealtime() < deadline);
                    fail("Expected synthetic fixture chip is unavailable");
                } else {
                    selectSpinnerItem(label).perform(controller, view);
                }
            }
        };
    }

    private static ViewAction selectSpinnerItem(String label) {
        return new ViewAction() {
            @Override public Matcher<View> getConstraints() {
                return allOf(isAssignableFrom(android.widget.Spinner.class), isEnabled());
            }
            @Override public String getDescription() { return "select the synthetic fixture choice"; }
            @Override public void perform(UiController controller, View view) {
                var spinner = (android.widget.Spinner) view;
                long deadline = SystemClock.elapsedRealtime() + UI_TIMEOUT_MS;
                do {
                    for (int i = 0; i < spinner.getCount(); i++) {
                        if (label.equals(String.valueOf(spinner.getItemAtPosition(i)))) {
                            spinner.setSelection(i);
                            controller.loopMainThreadUntilIdle();
                            return;
                        }
                    }
                    controller.loopMainThreadForAtLeast(50);
                } while (SystemClock.elapsedRealtime() < deadline);
                fail("Expected synthetic fixture choice is unavailable");
            }
        };
    }

    private static void enter(int id, String value) {
        typeFixture(onView(withId(id)), value);
    }

    private static ViewAction reveal() {
        return new ViewAction() {
            @Override public Matcher<View> getConstraints() { return isAssignableFrom(View.class); }
            @Override public String getDescription() { return "show the form control"; }
            @Override public void perform(UiController controller, View view) {
                if (isDisplayingAtLeast(90).matches(view)) return;
                for (var parent = view.getParent(); parent != null; parent = parent.getParent()) {
                    if (parent instanceof ScrollView scroll) {
                        Rect bounds = new Rect(0, 0, view.getWidth(), view.getHeight());
                        scroll.offsetDescendantRectToMyCoords(view, bounds);
                        scroll.scrollTo(scroll.getScrollX(), bounds.centerY() - scroll.getHeight() / 2);
                        controller.loopMainThreadUntilIdle();
                        break;
                    }
                }
                assertTrue("The form control could not be brought into view", isDisplayed().matches(view));
            }
        };
    }
}
