package lk.finora.app.ui.admin;

import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import androidx.appcompat.app.AlertDialog;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton;
import com.google.android.material.textfield.TextInputLayout;
import java.util.List;
import lk.finora.app.R;
import lk.finora.app.ui.CategoryIcons;
import lk.finora.app.ui.ScreenControls;
import lk.finora.app.data.repo.AccountRepository;
import lk.finora.app.data.repo.AdminDirectoryRepository;
import lk.finora.app.data.repo.AdminDirectoryRepository.Category;
import lk.finora.app.data.repo.AdminDirectoryRepository.User;
import lk.finora.app.data.repo.StaffProvisioningRepository;
import lk.finora.app.ui.SecureActivity;
import lk.finora.app.ui.accounts.AccountListViewModel.Work;
import lk.finora.app.ui.support.StaffCards;

/**
 * T71 Admin directory: users (search), admins (Create admin button), staff (Create staff button, T72) or default
 * categories (Add button) as cards with
 * an icon + word status chip. Every change still goes through a confirm dialog. Each card's header reads
 * "name · email/Sinhala name · status" to TalkBack, and each action reads "action. name · …".
 */
public final class AdminDirectoryActivity extends SecureActivity {
    static final String CATEGORIES = "categories";
    static final String ADMINS = "admins";
    static final String STAFF = "staff";
    private static final String QUERY = "query";
    private static final String[] REASONS = {"SECURITY", "POLICY", "SUPPORT", "RESTORED"};
    private static final int[] REASON_LABELS = {R.string.admin_reason_security, R.string.admin_reason_policy,
            R.string.admin_reason_support, R.string.admin_reason_restored};
    private Work work;
    private AdminDirectoryRepository repository;
    private StaffProvisioningRepository staffRepository;
    private StaffCards cards;
    private EditText search;
    private ExtendedFloatingActionButton add;
    private AlertDialog dialog;
    private boolean categories;
    private boolean admins;
    private boolean staff;
    private List<AdminDirectoryRepository.Admin> adminRows = List.of();
    private List<User> users = List.of();
    private List<StaffProvisioningRepository.Staff> staffRows = List.of();
    private List<Category> defaults = List.of();

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        admins = getIntent().getBooleanExtra(ADMINS, false);
        categories = getIntent().getBooleanExtra(CATEGORIES, false);
        staff = getIntent().getBooleanExtra(STAFF, false);
        work = new Work(AccountRepository.ProtectedRequests.currentAdmin(), () -> {
            users = List.of();
            defaults = List.of();
            adminRows = List.of();
            staffRows = List.of();
        });
        if (!work.isCurrent()) { finish(); return; }
        repository = new AdminDirectoryRepository(work.requests);
        staffRepository = new StaffProvisioningRepository(work.requests);
        setContentView(R.layout.activity_staff_list);
        cards = new StaffCards(this);
        int heading = admins ? R.string.admin_manage_admins : staff ? R.string.staff_manage
                : categories ? R.string.admin_default_categories : R.string.admin_manage_users;
        int note = admins ? R.string.admin_admins_note : staff ? R.string.admin_staff_note
                : categories ? R.string.admin_categories_note : R.string.admin_users_note;
        StaffCards.frame(this, heading, getString(note), categories ? R.drawable.finora_ic_info : R.drawable.finora_ic_shield);
        setTitle(heading);
        findViewById(R.id.staff_list_reload).setOnClickListener(view -> load());
        findViewById(R.id.staff_list_retry).setOnClickListener(view -> load());
        add = findViewById(R.id.staff_list_fab);
        if (!categories && !admins && !staff) {
            LinearLayout searchRow = findViewById(R.id.staff_list_search_row);
            searchRow.setVisibility(View.VISIBLE);
            if (largeText()) stackSearchAtLargeText(searchRow);
            ((TextInputLayout) findViewById(R.id.staff_list_search_box)).setHint(R.string.admin_user_search);
            search = findViewById(R.id.staff_list_search);
            search.setText(state == null ? "" : state.getString(QUERY, ""));
            search.setOnEditorActionListener((view, action, event) -> {
                if (action != EditorInfo.IME_ACTION_SEARCH) return false;
                load();
                return true;
            });
            MaterialButton go = findViewById(R.id.staff_list_search_go);
            go.setText(R.string.admin_search);
            go.setOnClickListener(view -> load());
        } else {
            add.setText(admins ? R.string.admin_create_admin : staff ? R.string.staff_create : R.string.records_add);
            if (staff && largeText()) {
                var size = add.getLayoutParams();
                size.height = getResources().getDimensionPixelSize(R.dimen.finora_large_staff_action_height);
                add.setLayoutParams(size);
            }
            add.setOnClickListener(view -> { if (categories) editCategory(null); else createAccount(); });
        }
        work.changes.observe(this, ignored -> render());
    }

    @Override protected void onStart() { super.onStart(); if (!isFinishing()) load(); }

    @Override protected void onSaveInstanceState(Bundle state) {
        if (search != null) state.putString(QUERY, text(search));
        super.onSaveInstanceState(state);
    }

    private void load() {
        if (admins) {
            work.run(repository::admins, response -> List.of(AccountRepository.read(response,
                    AdminDirectoryRepository.Admin[].class)), data -> adminRows = data, false);
        } else if (staff) {
            work.run(staffRepository::list, response -> List.of(AccountRepository.read(response,
                    StaffProvisioningRepository.Staff[].class)), data -> staffRows = data, false);
        } else if (categories) {
            work.run(repository::categories, response -> List.of(AccountRepository.read(response, Category[].class)),
                    data -> defaults = data, false);
        } else {
            String query = text(search);
            work.run(() -> repository.users(query), response -> List.of(AccountRepository.read(response, User[].class)),
                    data -> users = data, false);
        }
    }

    private void render() {
        if (!work.isCurrent()) {
            if (dialog != null) dialog.dismiss();
            finish();
            return;
        }
        cards.clear();
        boolean busy = work.busy();
        StaffCards.status(this, busy, work.error, 0);
        boolean ready = !busy && work.error == 0;
        add.setVisibility(ready && (admins || staff || categories) ? View.VISIBLE : View.GONE);
        if (!ready) return;
        if (admins) renderAdmins();
        else if (staff) renderStaff();
        else if (categories) renderCategories();
        else renderUsers();
    }

    private void renderAdmins() {
        if (adminRows.isEmpty()) cards.line(getString(R.string.records_empty));
        for (var admin : adminRows) {
            boolean enabled = admin.enabled();
            String summary = admin.fullName() + " · " + admin.email() + " · "
                    + getString(enabled ? R.string.support_active : R.string.admin_inactive);
            View card = cards.card(R.drawable.finora_ic_shield, enabled ? StaffCards.Tone.ACCENT : StaffCards.Tone.NEUTRAL,
                    admin.fullName(), admin.email(), summary);
            StaffCards.chip(card, enabled ? "ACTIVE" : "DISABLED");
            int action = enabled ? R.string.admin_disable_user : R.string.admin_enable_user;
            cards.action(card, action, enabled ? R.drawable.finora_ic_pause : R.drawable.finora_ic_check, !enabled,
                    summary, () -> changeAdmin(admin, action));
        }
    }

    /** T72: STAFF accounts are created ACTIVE with a password and can be disabled or enabled again. */
    private void renderStaff() {
        if (staffRows.isEmpty()) cards.line(getString(R.string.records_empty));
        for (var member : staffRows) {
            boolean active = "ACTIVE".equals(member.status());
            String summary = member.fullName() + " · " + member.email() + " · "
                    + getString(active ? R.string.support_active : R.string.admin_inactive);
            View card = cards.card(R.drawable.finora_ic_key, active ? StaffCards.Tone.ACCENT : StaffCards.Tone.NEUTRAL,
                    member.fullName(), member.email(), summary);
            StaffCards.chip(card, active ? "ACTIVE" : "DISABLED");
            int action = active ? R.string.staff_disable : R.string.staff_enable;
            cards.action(card, action, active ? R.drawable.finora_ic_pause : R.drawable.finora_ic_check, !active,
                    summary, () -> changeStaff(member, action, !active));
        }
    }

    private void changeStaff(StaffProvisioningRepository.Staff member, int action, boolean enable) {
        if (!work.isCurrent()) return;
        dialog = showSecure(new AlertDialog.Builder(this).setTitle(action).setMessage(member.email())
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(android.R.string.ok, (prompt, which) ->
                        work.run(() -> staffRepository.setEnabled(member.id(), enable),
                                Work::empty, ignored -> load(), false)).create());
    }

    private void renderUsers() {
        if (users.isEmpty()) cards.line(getString(R.string.records_empty));
        for (var user : users) {
            boolean active = "ACTIVE".equals(user.status());
            String summary = user.name() + " · " + user.email() + " · "
                    + getString(active ? R.string.support_active : R.string.admin_inactive);
            View card = cards.card(R.drawable.finora_ic_person, active ? StaffCards.Tone.ACCENT : StaffCards.Tone.NEUTRAL,
                    user.name(), user.email(), summary);
            StaffCards.chip(card, active ? "ACTIVE" : "DISABLED");
            if (largeText()) StaffCards.stack(card);
            int action = active ? R.string.admin_disable_user : R.string.admin_enable_user;
            cards.action(card, action, active ? R.drawable.finora_ic_pause : R.drawable.finora_ic_check, !active,
                    summary, () -> confirmStatus(user, action, active));
            if (active) cards.action(card, R.string.admin_make_staff, R.drawable.finora_ic_key, false, summary,
                    () -> confirmPromotion(user));
        }
    }

    /** Active defaults first, each with Edit and Remove; removed ones below without actions (D55 keeps the row). */
    private void renderCategories() {
        if (defaults.isEmpty()) { cards.line(getString(R.string.records_empty)); return; }
        for (boolean active : new boolean[]{true, false}) {
            boolean headed = false;
            for (var category : defaults) {
                if (category.active() != active) continue;
                if (!headed) {
                    cards.section(getString(active ? R.string.support_active : R.string.admin_inactive));
                    headed = true;
                }
                boolean income = "INCOME".equals(category.kind());
                String summary = category.name() + " · " + category.nameSi() + " · "
                        + getString(active ? R.string.support_active : R.string.admin_inactive);
                String detail = category.nameSi() + " · "
                        + getString(income ? R.string.admin_income_kind : R.string.admin_expense_kind);
                View card = cards.card(CategoryIcons.forCategory(category.name(), income),
                        active ? StaffCards.Tone.ACCENT : StaffCards.Tone.NEUTRAL, category.name(), detail, summary);
                StaffCards.chip(card, active ? "ACTIVE" : "DISABLED");
                if (!active) continue;
                if (largeText()) StaffCards.stack(card);
                cards.action(card, R.string.records_edit, R.drawable.finora_ic_edit, false, summary,
                        () -> editCategory(category));
                cards.action(card, R.string.records_remove, R.drawable.finora_ic_delete, false, summary,
                        () -> confirmRemove(category, summary));
            }
        }
    }

    private void confirmPromotion(User user) {
        if (!work.isCurrent()) return;
        var form = column();
        var warning = ScreenControls.text(this);
        warning.setText(getString(R.string.admin_promote_warning, user.email()));
        form.addView(warning);
        var approval = field(R.string.admin_promote_confirmation, "");
        ScreenControls.addField(form, approval);
        dialog = showSecure(new AlertDialog.Builder(this).setTitle(R.string.admin_make_staff).setView(form)
                .setNegativeButton(android.R.string.cancel, null).setPositiveButton(android.R.string.ok, null).create());
        dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE).setOnClickListener(view -> {
            String confirmation = text(approval);
            if (!"DELETE_FINANCIAL_DATA".equals(confirmation)) {
                approval.setError(getString(R.string.records_invalid));
                return;
            }
            work.run(() -> repository.promote(user.id(), confirmation), Work::empty, ignored -> load(), false);
            dialog.dismiss();
        });
    }

    private void changeAdmin(AdminDirectoryRepository.Admin admin, int action) {
        if (!work.isCurrent()) return;
        dialog = showSecure(new AlertDialog.Builder(this).setTitle(action).setMessage(admin.email())
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(android.R.string.ok, (prompt, which) ->
                        work.run(() -> repository.setAdminEnabled(admin.id(), !admin.enabled()),
                                Work::empty, ignored -> load(), false)).create());
    }

    /** Create admin (T59) or create staff (T72): the same form, D09 password rule, password + confirm. */
    private void createAccount() {
        if (!work.isCurrent()) return;
        var form = column();
        var address = field(R.string.admin_new_email, "");
        address.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        var name = field(R.string.admin_new_name, "");
        var password = field(R.string.admin_new_password, "");
        var repeated = field(R.string.admin_confirm_password, "");
        for (var secret : new EditText[]{password, repeated}) {
            secret.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
            secret.setSaveEnabled(false);
        }
        for (var input : new EditText[]{address, name, password, repeated}) ScreenControls.addField(form, input);
        var show = new androidx.appcompat.widget.AppCompatCheckBox(this);
        show.setText(R.string.login_show_password);
        show.setOnCheckedChangeListener((button, visible) -> {
            for (var secret : new EditText[]{password, repeated}) {
                secret.setTransformationMethod(visible ? null : android.text.method.PasswordTransformationMethod.getInstance());
                secret.setSelection(secret.length());
            }
        });
        form.addView(show);
        var scroll = new ScrollView(this);
        scroll.addView(form);
        dialog = showSecure(new AlertDialog.Builder(this).setTitle(staff ? R.string.staff_create : R.string.admin_create_admin).setView(scroll)
                .setNegativeButton(android.R.string.cancel, null).setPositiveButton(android.R.string.ok, null).create());
        dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE).setOnClickListener(view -> {
            String email = text(address);
            String fullName = text(name);
            String pass = password.getText().toString();
            if (!android.util.Patterns.EMAIL_ADDRESS.matcher(email).matches() || email.length() > 254) {
                address.setError(getString(R.string.invalid_email)); return;
            }
            if (fullName.isBlank() || fullName.length() > 100) { name.setError(getString(R.string.records_invalid)); return; }
            if (!pass.matches("^(?=.*[A-Za-z])(?=.*[0-9]).{8,72}$")
                    || pass.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 72) {
                password.setError(getString(R.string.admin_password_rule)); return;
            }
            if (!pass.contentEquals(repeated.getText())) {
                repeated.setError(getString(R.string.admin_password_mismatch)); return;
            }
            password.setText("");
            repeated.setText("");
            work.run(() -> staff ? staffRepository.create(email, fullName, pass)
                    : repository.createAdmin(email, fullName, pass), Work::empty, ignored -> load(), true);
            dialog.dismiss();
        });
    }

    private void confirmStatus(User user, int action, boolean disable) {
        if (!work.isCurrent()) return;
        var reasons = new CharSequence[REASON_LABELS.length];
        for (int index = 0; index < reasons.length; index++) reasons[index] = getString(REASON_LABELS[index]);
        var form = column();
        var target = ScreenControls.text(this);
        target.setText(user.email());
        form.addView(target);
        var reason = new android.widget.Spinner(this);
        reason.setContentDescription(getString(R.string.admin_status_reason));
        reason.setAdapter(new android.widget.ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, reasons));
        form.addView(reason);
        dialog = showSecure(new AlertDialog.Builder(this).setTitle(action).setView(form)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(android.R.string.ok, (prompt, which) -> {
                    String selected = REASONS[reason.getSelectedItemPosition()];
                    work.run(() -> repository.changeStatus(user.id(), disable ? "DISABLED" : "ACTIVE", selected),
                            Work::empty, ignored -> load(), false);
                }).create());
    }

    private void editCategory(Category category) {
        if (!work.isCurrent()) return;
        var form = column();
        var english = field(R.string.admin_category_name_en, category == null ? "" : category.name());
        var sinhala = field(R.string.admin_category_name_si, category == null ? "" : category.nameSi());
        ScreenControls.addField(form, english);
        ScreenControls.addField(form, sinhala);
        var kind = new android.widget.Spinner(this);
        if (category == null) {
            kind.setContentDescription(getString(R.string.admin_category_kind));
            kind.setAdapter(new android.widget.ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item,
                    new String[]{getString(R.string.admin_income_kind), getString(R.string.admin_expense_kind)}));
            form.addView(kind);
        }
        dialog = showSecure(new AlertDialog.Builder(this)
                .setTitle(category == null ? R.string.records_add : R.string.records_edit).setView(form)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(android.R.string.ok, null).create());
        dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE).setOnClickListener(view -> {
            String name = text(english);
            String nameSi = text(sinhala);
            if (name.isEmpty() || name.length() > 60) { english.setError(getString(R.string.records_invalid)); return; }
            if (nameSi.isEmpty() || nameSi.length() > 60) { sinhala.setError(getString(R.string.records_invalid)); return; }
            String value = kind.getSelectedItemPosition() == 0 ? "INCOME" : "EXPENSE";
            work.run(() -> repository.saveCategory(category == null ? null : category.id(), name, nameSi, value),
                    Work::empty, ignored -> load(), category == null);
            dialog.dismiss();
        });
    }

    private void confirmRemove(Category category, String summary) {
        if (!work.isCurrent()) return;
        dialog = showSecure(new AlertDialog.Builder(this).setTitle(R.string.records_remove).setMessage(summary)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(android.R.string.ok, (prompt, which) ->
                        work.run(() -> repository.removeCategory(category.id()), Work::empty, ignored -> load(), false))
                .create());
    }

    /** Two actions side by side break words at large font sizes, so they go one per line there. */
    private void stackSearchAtLargeText(LinearLayout row) {
        row.setOrientation(LinearLayout.VERTICAL);
        row.setGravity(Gravity.END);

        View box = findViewById(R.id.staff_list_search_box);
        box.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        View button = findViewById(R.id.staff_list_search_go);
        var params = (LinearLayout.LayoutParams) button.getLayoutParams();
        params.topMargin = params.getMarginStart();
        params.setMarginStart(0);
        button.setLayoutParams(params);
    }

    private boolean largeText() { return getResources().getConfiguration().fontScale > 1.15f; }

    private LinearLayout column() {
        var layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    private EditText field(int hint, String value) {
        var field = ScreenControls.field(this);
        field.setHint(hint);
        field.setText(value);
        field.setSingleLine(true);
        return field;
    }

    private static String text(EditText field) { return field.getText().toString().trim(); }

    @Override protected void onDestroy() {
        if (dialog != null) dialog.dismiss();
        if (work != null) work.close();
        super.onDestroy();
    }
}
