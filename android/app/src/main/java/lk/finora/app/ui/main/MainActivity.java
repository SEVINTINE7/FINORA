package lk.finora.app.ui.main;

import android.content.Intent;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.view.Gravity;
import android.view.Menu;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.lifecycle.ViewModelProvider;

import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton;
import com.google.android.material.navigation.NavigationBarView;

import lk.finora.app.R;
import lk.finora.app.ui.FinancialDatePicker;
import lk.finora.app.ui.accounts.AccountListActivity;
import lk.finora.app.ui.advice.AdviceActivity;
import lk.finora.app.ui.auth.ProtectedHomeActivity;
import lk.finora.app.ui.bills.BillListActivity;
import lk.finora.app.ui.budgets.BudgetListActivity;
import lk.finora.app.ui.categories.CategoryListActivity;
import lk.finora.app.ui.dashboard.DashboardPanel;
import lk.finora.app.ui.dashboard.DashboardViewModel;
import lk.finora.app.ui.goals.GoalListActivity;
import lk.finora.app.ui.help.FaqActivity;
import lk.finora.app.ui.history.HistoryActivity;
import lk.finora.app.ui.insights.InsightsActivity;
import lk.finora.app.ui.planning.PlanningActivity;
import lk.finora.app.databinding.PanelInsightsBinding;
import lk.finora.app.databinding.PanelMoreBinding;
import lk.finora.app.databinding.PanelPlanBinding;
import lk.finora.app.ui.settings.ProfileViewModel;
import lk.finora.app.ui.settings.SettingsActivity;
import lk.finora.app.ui.settings.SettingsRows;
import lk.finora.app.ui.transactions.TransactionFormActivity;
import lk.finora.app.ui.transactions.TransactionListPanel;
import lk.finora.app.ui.transactions.TransactionViewModel;

public final class MainActivity extends ProtectedHomeActivity {
    private static final String DESTINATION = "destination";
    private static final int[] LABELS = {R.string.home_tab, R.string.records_tab,
            R.string.plan_tab, R.string.insights_tab, R.string.more_tab};
    private static final int[] ICONS = {R.drawable.finora_nav_home, R.drawable.finora_nav_records,
            R.drawable.finora_nav_plan, R.drawable.finora_nav_insights, R.drawable.finora_nav_more};
    private int destination;
    private DashboardViewModel dashboard;
    private ProfileViewModel profile;
    private TransactionListPanel records;
    private BottomNavigationView navigation;
    private View language;
    private Button logout;
    private boolean resumedOnce;
    @Override protected String requiredRole() { return "USER"; }
    @Override protected int titleResource() { return R.string.home_user; }
    @Override protected boolean showPlaceholder() { return false; }

    @Override
    protected void addNavigation(LinearLayout layout, TextView title, Bundle state) {
        View moreActions = bindMore();
        View planActions = bindPlan();
        View insightActions = bindInsights();

        // T34.5: alert channel + push token (no-op until Firebase is configured, D57)
        lk.finora.app.notifications.AlertNotifications.createChannel(this);
        lk.finora.app.notifications.PushRegistration.register(getApplicationContext());
        bindAdviceNotice(state);
        int margin = getResources().getDimensionPixelSize(R.dimen.finora_screen_margin);
        title.setPadding(margin, margin, margin, 0);
        ((LinearLayout.LayoutParams) title.getLayoutParams()).gravity = Gravity.START;
        dashboard = new ViewModelProvider(this).get(DashboardViewModel.class);
        DashboardPanel homePanel = new DashboardPanel(this, dashboard);
        View home = homePanel.view();
        records = new TransactionListPanel(this, new ViewModelProvider(this).get(TransactionViewModel.class),
                false, () -> {});
        View recordsView = records.view();
        ScrollView actions = new ScrollView(this);
        LinearLayout tabs = new LinearLayout(this);
        tabs.setOrientation(LinearLayout.VERTICAL);
        tabs.setPadding(margin, margin / 2, margin, margin);
        actions.addView(tabs);
        for (View section : new View[]{moreActions, planActions, insightActions}) {
            tabs.addView(section);
        }

        FrameLayout stack = new FrameLayout(this);
        stack.addView(home, new FrameLayout.LayoutParams(-1, -1));
        stack.addView(recordsView, new FrameLayout.LayoutParams(-1, -1));
        stack.addView(actions, new FrameLayout.LayoutParams(-1, -1));
        ExtendedFloatingActionButton addTransaction = new ExtendedFloatingActionButton(this);
        addTransaction.setId(R.id.shell_add_transaction);
        addTransaction.setText(R.string.shell_add);
        addTransaction.setIconResource(R.drawable.finora_ic_add);
        addTransaction.setContentDescription(getString(R.string.transaction_open_manual));
        addTransaction.setBackgroundTintList(ColorStateList.valueOf(getColor(R.color.finora_green)));
        addTransaction.setTextColor(getColor(R.color.finora_action_ink));
        addTransaction.setIconTint(ColorStateList.valueOf(getColor(R.color.finora_action_ink)));
        addTransaction.setOnClickListener(view -> startActivity(new Intent(this, TransactionFormActivity.class)));
        FrameLayout.LayoutParams actionParams = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.END);
        actionParams.setMargins(margin, margin, margin, margin);
        stack.addView(addTransaction, actionParams);
        layout.addView(stack, 1, new LinearLayout.LayoutParams(-1, 0, 1));

        navigation = new BottomNavigationView(this);
        homePanel.onOpenRecords(() -> navigation.setSelectedItemId(LABELS[1]));
        navigation.setId(R.id.shell_navigation);
        navigation.setBackgroundColor(getColor(R.color.finora_nav_surface));
        navigation.setElevation(getResources().getDisplayMetrics().density * 8);
        navigation.setLabelVisibilityMode(NavigationBarView.LABEL_VISIBILITY_LABELED);
        navigation.setItemHorizontalTranslationEnabled(false);
        navigation.setLabelFontScalingEnabled(true);
        navigation.setLabelMaxLines(2);
        navigation.setItemActiveIndicatorEnabled(true);
        navigation.setItemActiveIndicatorColor(ColorStateList.valueOf(getColor(R.color.finora_mint)));
        int[][] states = {{android.R.attr.state_checked}, {}};
        navigation.setItemIconTintList(new ColorStateList(states,
                new int[]{getColor(R.color.finora_navy), getColor(R.color.finora_muted)}));
        navigation.setItemTextColor(new ColorStateList(states,
                new int[]{getColor(R.color.finora_ink), getColor(R.color.finora_muted)}));
        for (int index = 0; index < LABELS.length; index++) {
            int label = LABELS[index];
            navigation.getMenu().add(0, label, Menu.NONE, label).setIcon(ICONS[index])
                    .setContentDescription(getString(label));
        }
        navigation.setOnItemSelectedListener(item -> {
            int selected = 0;
            while (LABELS[selected] != item.getItemId()) selected++;
            int former = destination;
            destination = selected;
            int tab = LABELS[destination];
            boolean panel = destination == 0 || tab == R.string.records_tab;
            home.setVisibility(destination == 0 ? View.VISIBLE : View.GONE);
            recordsView.setVisibility(tab == R.string.records_tab ? View.VISIBLE : View.GONE);
            actions.setVisibility(panel ? View.GONE : View.VISIBLE);
            title.setVisibility(panel ? View.GONE : View.VISIBLE);
            title.setText(destination == 0 ? titleResource() : tab);
            moreActions.setVisibility(tab == R.string.more_tab ? View.VISIBLE : View.GONE);
            planActions.setVisibility(tab == R.string.plan_tab ? View.VISIBLE : View.GONE);
            insightActions.setVisibility(tab == R.string.insights_tab ? View.VISIBLE : View.GONE);
            addTransaction.setVisibility(panel ? View.VISIBLE : View.GONE);
            if (tab == R.string.more_tab && former != destination) profile.load();
            if (destination == 0 && former > 0) dashboard.refresh();
            if (tab == R.string.records_tab && former != destination) records.show();
            return true;
        });
        int restored = state == null ? 0 : state.getInt(DESTINATION);
        if (restored < 0 || restored >= LABELS.length) restored = 0;
        // Run the listener for the restored tab even when it is already the menu's selected item.
        destination = -1;
        navigation.setSelectedItemId(LABELS[restored]);
        if (destination == -1) destination = restored;
        layout.addView(navigation, new LinearLayout.LayoutParams(-1, -2));
    }

    @Override protected boolean lightShell() { return true; }

    @Override protected void placeAccountControls(LinearLayout layout, View language, Button logout) {
        // Language and sign-out live in the More tab (T62).
        this.language = language;
        this.logout = logout;
    }

    @Override protected void onCreate(Bundle state) {
        FinancialDatePicker.protect(this);
        super.onCreate(state);
    }

    @Override protected void onResume() {
        super.onResume();
        if (dashboard != null && destination == 0) dashboard.refresh();
        // A name or email changed in Settings shows on the card when the More tab is visible again.
        if (profile != null && destination == LABELS.length - 1 && resumedOnce) profile.load();
        // Rows added from the form or edited elsewhere appear when returning to the Records tab.
        if (records != null && destination == 1 && resumedOnce) records.show();
        resumedOnce = true;
    }

    /**
     * T80.9/D87: the ADVICE_READY notification opens last month's advice (and counts as seeing the notice);
     * otherwise the first Home of a new month shows "Your November advice is ready" once.
     */
    private void bindAdviceNotice(Bundle state) {
        var notice = new ViewModelProvider(this).get(lk.finora.app.ui.advice.AdviceNoticeModel.class);
        String fromAlert = getIntent().getStringExtra(lk.finora.app.ui.auth.SessionNavigation.OPEN_ADVICE);
        if (state == null && fromAlert != null && fromAlert.matches("[1-9][0-9]{3}-(0[1-9]|1[0-2])")) {
            getIntent().removeExtra(lk.finora.app.ui.auth.SessionNavigation.OPEN_ADVICE);
            notice.markShown(fromAlert);
            startActivity(new Intent(this, AdviceActivity.class).putExtra(AdviceActivity.MONTH, fromAlert));
        } else {
            notice.check();
        }
        notice.work().changes.observe(this, ignored -> {
            String month = notice.take();
            if (month == null || isFinishing()) return;
            String name = java.time.YearMonth.parse(month).format(java.time.format.DateTimeFormatter.ofPattern("LLLL",
                    getResources().getConfiguration().getLocales().get(0)));
            new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                    .setTitle(getString(R.string.advice_ready_title, name))
                    .setMessage(getString(R.string.advice_ready_text, name))
                    .setNegativeButton(R.string.advice_ready_later, null)
                    .setPositiveButton(R.string.advice_ready_view, (dialog, which) -> startActivity(
                            new Intent(this, AdviceActivity.class).putExtra(AdviceActivity.MONTH, month)))
                    .show();
        });
    }

    /** T68.2/D72 More tab: profile card and grouped rows; Language and Sign out reuse the shell's controls. */
    private View bindMore() {
        profile = new ViewModelProvider(this).get(ProfileViewModel.class);
        var more = PanelMoreBinding.inflate(getLayoutInflater());
        View card = more.moreProfile.getRoot();
        card.findViewById(R.id.profile_chevron).setVisibility(View.VISIBLE);
        card.setOnClickListener(view -> startActivity(new Intent(this, SettingsActivity.class)));
        for (TextView heading : new TextView[]{more.moreMoneyHeading, more.moreReportsHeading,
                more.moreHelpHeading, more.moreAccountHeading}) {
            androidx.core.view.ViewCompat.setAccessibilityHeading(heading, true);
        }
        SettingsRows.bind(more.moreAccounts.getRoot(), R.drawable.finora_ic_bank, R.string.account_list_title,
                R.string.more_accounts_text, SettingsRows.Tone.ACCENT);
        SettingsRows.bind(more.moreCategories.getRoot(), R.drawable.finora_ic_cat_other,
                R.string.category_list_title, R.string.more_categories_text, SettingsRows.Tone.ACCENT);
        SettingsRows.bind(more.moreHistory.getRoot(), R.drawable.finora_ic_clock, R.string.history_title,
                R.string.more_history_text, SettingsRows.Tone.ACCENT);
        SettingsRows.bind(more.moreHelp.getRoot(), R.drawable.finora_ic_info, R.string.finance_help,
                R.string.more_help_text, SettingsRows.Tone.NEUTRAL);
        SettingsRows.bind(more.moreSupport.getRoot(), R.drawable.finora_ic_mail, R.string.support_tickets,
                R.string.more_support_text, SettingsRows.Tone.NEUTRAL);
        SettingsRows.bind(more.moreSettings.getRoot(), R.drawable.finora_ic_settings, R.string.settings_title,
                R.string.more_settings_text, SettingsRows.Tone.NEUTRAL);
        SettingsRows.bind(more.moreLanguage.getRoot(), R.drawable.finora_ic_language, R.string.language_selector,
                0, SettingsRows.Tone.NEUTRAL);
        SettingsRows.bind(more.moreSignOut.getRoot(), R.drawable.finora_ic_sign_out, R.string.sign_out,
                0, SettingsRows.Tone.DANGER);
        open(more.moreAccounts.getRoot(), AccountListActivity.class);
        open(more.moreCategories.getRoot(), CategoryListActivity.class);
        open(more.moreSettings.getRoot(), SettingsActivity.class);
        bindFocusReturningRoute(more.moreHistory.getRoot(), R.string.history_title, HistoryActivity.class);
        bindFocusReturningRoute(more.moreHelp.getRoot(), R.string.finance_help, FaqActivity.class);
        bindFocusReturningRoute(more.moreSupport.getRoot(), R.string.support_tickets,
                lk.finora.app.ui.support.SupportActivity.class);
        // The shell built the language picker and sign-out button (placeAccountControls); the rows trigger them.
        View languageRow = more.moreLanguage.getRoot();
        languageRow.setOnClickListener(view -> { if (language != null) language.performClick(); });
        more.moreSignOut.getRoot().setOnClickListener(view -> { if (logout != null) logout.performClick(); });
        var languageState = new ViewModelProvider(this).get(lk.finora.app.util.LocaleHelper.ProfileLanguage.class);
        languageState.state().observe(this, selection -> {
            SettingsRows.subtitle(languageRow, getString(selection.busy ? R.string.language_syncing
                    : "SI".equals(selection.language) ? R.string.language_sinhala : R.string.language_english));
            SettingsRows.enable(languageRow, !selection.busy);
        });
        profile.work.changes.observe(this, ignored -> {
            SettingsRows.profile(card, profile.details);
            card.setContentDescription(getString(R.string.profile_open_settings,
                    ((TextView) card.findViewById(R.id.profile_name)).getText()));
        });
        return more.getRoot();
    }

    private void open(View row, Class<?> screen) {
        row.setOnClickListener(view -> startActivity(new Intent(this, screen)));
    }

    /** T75 Plan tab: grouped rows in the More-tab style; each row opens the same screen as the old button. */
    private View bindPlan() {
        var plan = PanelPlanBinding.inflate(getLayoutInflater());
        headings(plan.planLimitsHeading, plan.planSavingHeading, plan.planToolsHeading);
        SettingsRows.bind(plan.planBudgets.getRoot(), R.drawable.finora_ic_wallet, R.string.budget_list_title,
                R.string.plan_budgets_text, SettingsRows.Tone.ACCENT);
        SettingsRows.bind(plan.planBills.getRoot(), R.drawable.finora_ic_bill, R.string.bill_list_title,
                R.string.plan_bills_text, SettingsRows.Tone.ACCENT);
        SettingsRows.bind(plan.planGoals.getRoot(), R.drawable.finora_ic_target, R.string.goal_list_title,
                R.string.plan_goals_text, SettingsRows.Tone.ACCENT);
        SettingsRows.bind(plan.planGuide.getRoot(), R.drawable.finora_ic_calendar, R.string.planning_guide,
                R.string.plan_guide_text, SettingsRows.Tone.ACCENT);
        SettingsRows.bind(plan.planSimulator.getRoot(), R.drawable.finora_ic_trend, R.string.planning_simulator,
                R.string.plan_simulator_text, SettingsRows.Tone.ACCENT);
        open(plan.planBudgets.getRoot(), BudgetListActivity.class);
        open(plan.planBills.getRoot(), BillListActivity.class);
        open(plan.planGoals.getRoot(), GoalListActivity.class);
        open(plan.planGuide.getRoot(), PlanningActivity.class);
        plan.planSimulator.getRoot().setOnClickListener(view -> startActivity(PlanningActivity.simulation(this)));
        return plan.getRoot();
    }

    /** T75 Insights tab: Insights and Advice rows; Advice keeps its focus-returning route. */
    private View bindInsights() {
        var insights = PanelInsightsBinding.inflate(getLayoutInflater());
        headings(insights.insightsTabMoneyHeading, insights.insightsTabAdviceHeading);
        SettingsRows.bind(insights.insightsTabOpen.getRoot(), R.drawable.finora_nav_insights, R.string.insight_open,
                R.string.insights_open_text, SettingsRows.Tone.ACCENT);
        SettingsRows.bind(insights.insightsTabAdvice.getRoot(), R.drawable.finora_ic_star, R.string.advice_title,
                R.string.insights_advice_text, SettingsRows.Tone.ACCENT);
        open(insights.insightsTabOpen.getRoot(), InsightsActivity.class);
        bindFocusReturningRoute(insights.insightsTabAdvice.getRoot(), R.string.advice_title, AdviceActivity.class);
        return insights.getRoot();
    }

    private static void headings(TextView... headings) {
        for (TextView heading : headings) androidx.core.view.ViewCompat.setAccessibilityHeading(heading, true);
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        state.putInt(DESTINATION, destination);
        super.onSaveInstanceState(state);
    }
}
