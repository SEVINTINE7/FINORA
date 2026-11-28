package lk.finora.app.ui.admin;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.lifecycle.ViewModelProvider;

import lk.finora.app.R;
import lk.finora.app.data.repo.AccountRepository;
import lk.finora.app.data.repo.StaffProvisioningRepository;
import lk.finora.app.data.repo.StaffProvisioningRepository.AdminCounts;
import lk.finora.app.databinding.PanelAdminHomeBinding;
import lk.finora.app.ui.accounts.AccountListViewModel.Work;
import lk.finora.app.ui.auth.ProtectedHomeActivity;
import lk.finora.app.ui.settings.SettingsRows;
import lk.finora.app.ui.staff.StaffAccessActivity;
import lk.finora.app.ui.support.DiagnosticQueueActivity;
import lk.finora.app.util.LocaleHelper;

/**
 * T71 Admin home: the five ADMIN counts in a navy header, then People rows (users, staff access, admins), App content
 * rows (default categories, SMS diagnostics and formats), Account rows (Language, Sign out) and the rule 4 note.
 */
public final class AdminHomeActivity extends ProtectedHomeActivity {
    private Work countsWork;
    private AdminCounts counts;
    private View language;
    private Button logout;

    @Override protected String requiredRole() { return "ADMIN"; }
    @Override protected int titleResource() { return R.string.home_admin; }
    @Override protected boolean showPlaceholder() { return false; }

    @Override protected void placeAccountControls(LinearLayout layout, View language, Button logout) {
        // The Account rows trigger the shell's language picker and sign-out button.
        this.language = language;
        this.logout = logout;
    }

    @Override protected void addNavigation(LinearLayout layout, TextView title, Bundle state) {
        getWindow().setBackgroundDrawableResource(R.drawable.finora_staff_window);
        WindowCompat.getInsetsController(getWindow(), layout)
                .setAppearanceLightNavigationBars(getResources().getBoolean(R.bool.finora_light_bars));
        layout.setPadding(0, 0, 0, 0);
        layout.setBackground(null);
        title.setVisibility(View.GONE);
        setTitle(R.string.home_admin);

        var home = PanelAdminHomeBinding.inflate(getLayoutInflater(), layout, false);
        layout.addView(home.getRoot(), new LinearLayout.LayoutParams(-1, 0, 1));
        for (View heading : new View[]{home.adminTitle, home.adminPeopleHeading, home.adminContentHeading,
                home.adminAccountHeading}) {
            ViewCompat.setAccessibilityHeading(heading, true);
        }

        View users = home.adminUsers.getRoot();
        View staff = home.adminStaff.getRoot();
        View admins = home.adminAdmins.getRoot();
        View categories = home.adminCategories.getRoot();
        View diagnostics = home.adminDiagnostics.getRoot();
        View languageRow = home.adminLanguage.getRoot();
        View signOut = home.adminSignOut.getRoot();
        SettingsRows.bind(users, R.drawable.finora_ic_person, R.string.admin_manage_users,
                R.string.admin_users_text, SettingsRows.Tone.ACCENT);
        SettingsRows.bind(staff, R.drawable.finora_ic_key, R.string.staff_manage,
                R.string.admin_staff_text, SettingsRows.Tone.ACCENT);
        SettingsRows.bind(admins, R.drawable.finora_ic_shield, R.string.admin_manage_admins,
                R.string.admin_admins_text, SettingsRows.Tone.ACCENT);
        SettingsRows.bind(categories, R.drawable.finora_ic_cat_other, R.string.admin_default_categories,
                R.string.admin_categories_text, SettingsRows.Tone.ACCENT);
        SettingsRows.bind(diagnostics, R.drawable.finora_ic_trend, R.string.sms_diagnostic_admin,
                R.string.admin_diagnostics_text, SettingsRows.Tone.ACCENT);
        SettingsRows.bind(languageRow, R.drawable.finora_ic_language, R.string.language_selector,
                0, SettingsRows.Tone.NEUTRAL);
        SettingsRows.bind(signOut, R.drawable.finora_ic_sign_out, R.string.sign_out, 0, SettingsRows.Tone.DANGER);

        users.setOnClickListener(view -> openDirectory(false, false));
        admins.setOnClickListener(view -> openDirectory(true, false));
        categories.setOnClickListener(view -> openDirectory(false, true));
        staff.setOnClickListener(view -> startActivity(new Intent(this, StaffAccessActivity.class)
                .putExtra(StaffAccessActivity.ADMINISTRATION, true)));
        diagnostics.setOnClickListener(view -> startActivity(new Intent(this, DiagnosticQueueActivity.class)));
        languageRow.setOnClickListener(view -> { if (language != null) language.performClick(); });
        signOut.setOnClickListener(view -> { if (logout != null) logout.performClick(); });

        var languageState = new ViewModelProvider(this).get(LocaleHelper.ProfileLanguage.class);
        languageState.state().observe(this, selection -> {
            SettingsRows.subtitle(languageRow, getString(selection.busy ? R.string.language_syncing
                    : "SI".equals(selection.language) ? R.string.language_sinhala : R.string.language_english));
            SettingsRows.enable(languageRow, !selection.busy);
        });

        countsWork = new Work(AccountRepository.ProtectedRequests.currentAdmin(), () -> counts = null);
        home.adminCountsRetry.setOnClickListener(view -> loadCounts());
        countsWork.changes.observe(this, ignored -> renderCounts(home));
    }

    private void openDirectory(boolean admins, boolean categories) {
        startActivity(new Intent(this, AdminDirectoryActivity.class)
                .putExtra(AdminDirectoryActivity.ADMINS, admins)
                .putExtra(AdminDirectoryActivity.CATEGORIES, categories));
    }

    private void renderCounts(PanelAdminHomeBinding home) {
        boolean current = countsWork.isCurrent();
        boolean busy = countsWork.busy();
        int error = current && !busy ? countsWork.error : 0;
        AdminCounts known = current && !busy && error == 0 ? counts : null;
        String none = getString(R.string.staff_count_none);
        TextView[] tiles = {home.adminCountActive, home.adminCountDisabled, home.adminCountStaff,
                home.adminCountRequests, home.adminCountFormats};
        Long[] values = known == null ? null : new Long[]{known.activeUsers(), known.disabledUsers(), known.staff(),
                known.openTickets(), known.activeFormats()};
        for (int index = 0; index < tiles.length; index++) {
            tiles[index].setText(values == null ? none : String.valueOf(values[index]));
        }
        home.adminCounts.setContentDescription(known != null ? getString(R.string.admin_stats_counts,
                known.activeUsers(), known.disabledUsers(), known.staff(), known.openTickets(), known.activeFormats())
                : getString(busy ? R.string.records_loading : R.string.admin_home_subtitle));
        home.adminCountsProblem.setVisibility(error != 0 ? View.VISIBLE : View.GONE);
        if (error != 0) home.adminCountsState.setText(error);
    }

    @Override protected void onResume() { super.onResume(); loadCounts(); }

    private void loadCounts() {
        if (countsWork == null || isFinishing()) return;
        var repository = new StaffProvisioningRepository(countsWork.requests);
        countsWork.run(repository::counts, response -> {
            var data = AccountRepository.read(response, AdminCounts.class);
            for (Long count : new Long[]{data.activeUsers(), data.disabledUsers(), data.staff(),
                    data.openTickets(), data.activeFormats()}) {
                if (count == null || count < 0) throw new java.io.IOException("Invalid ADMIN counts");
            }
            return data;
        }, data -> counts = data, false);
    }

    @Override protected void onDestroy() {
        if (countsWork != null) countsWork.close();
        super.onDestroy();
    }
}
