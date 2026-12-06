package lk.finora.app.ui.advice;

import android.content.res.ColorStateList;
import android.os.Bundle;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.LocaleSpan;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.view.ViewCompat;
import androidx.lifecycle.ViewModel;
import androidx.lifecycle.ViewModelProvider;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.Chip;

import java.io.IOException;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import lk.finora.app.R;
import lk.finora.app.data.api.GoalDto;
import lk.finora.app.data.repo.AccountRepository;
import lk.finora.app.data.repo.GoalRepository;
import lk.finora.app.data.repo.MonthlyRepository;
import lk.finora.app.data.repo.MonthlyRepository.Advice;
import lk.finora.app.data.repo.MonthlyRepository.Rating;
import lk.finora.app.databinding.ActivityAdviceBinding;
import lk.finora.app.databinding.ItemAdviceBinding;
import lk.finora.app.ui.Money;
import lk.finora.app.ui.SecureActivity;
import lk.finora.app.ui.accounts.AccountListActivity;
import lk.finora.app.ui.accounts.AccountListViewModel.Work;
import lk.finora.app.ui.common.LoadingView;

/**
 * T66.2/D65/D70 Advice: banner, goal chips, one card per item with its checked figures, 1–5 rating. T80.7: opens
 * on the last completed month; the focus card and its pre-fill button come first, other items under "More tips".
 * T80.9/D87: a completed month can be refreshed up to 3 times (the current month explains why not), replaced versions
 * stay readable under "Earlier advice", and each section or the whole advice can be copied as plain text.
 */
public final class AdviceActivity extends SecureActivity {
    /** T66.2: the month to open (yyyy-MM), e.g. from Insights; T80.7 defaults to the last completed month. */
    public static final String MONTH = "lk.finora.app.ADVICE_MONTH";
    private Model model;
    private ActivityAdviceBinding view;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        model = new ViewModelProvider(this).get(Model.class);
        if (!AccountListActivity.verify(this, model.work)) return;
        if (!model.opened) {
            model.opened = true;
            String extra = getIntent().getStringExtra(MONTH);
            if (extra != null) {
                YearMonth requested = YearMonth.parse(extra);
                if (!requested.isAfter(YearMonth.now(ZoneId.of("Asia/Colombo")))) model.month = requested;
            }
        }
        getWindow().setBackgroundDrawableResource(R.color.finora_surface);
        view = ActivityAdviceBinding.inflate(getLayoutInflater());
        setContentView(view.getRoot());
        ViewCompat.setAccessibilityHeading(view.adviceHeading, true);
        ViewCompat.setAccessibilityHeading(view.adviceBannerTitle, true);
        ViewCompat.setAccessibilityHeading(view.adviceRatingPrompt, true);
        view.adviceSwitch.switchPrevious.setOnClickListener(ignored -> model.shift(-1));
        view.adviceSwitch.switchNext.setOnClickListener(ignored -> model.shift(1));
        view.adviceRetry.setOnClickListener(ignored -> model.load());
        view.adviceSubmit.setOnClickListener(ignored -> model.rate());
        view.adviceMore.setOnClickListener(ignored -> { model.tipsOpen = !model.tipsOpen; render(); });
        view.adviceFocusAction.setOnClickListener(ignored -> openFocusAction());
        view.adviceCopyAll.setOnClickListener(ignored -> copyAll());
        view.adviceRefresh.setOnClickListener(ignored -> confirmRefresh());
        view.adviceEarlier.setOnClickListener(ignored -> model.toggleEarlier());
        for (int value = 1; value <= 5; value++) {
            var button = new MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
            button.setId(View.generateViewId());
            button.setText(String.valueOf(value));
            button.setTextSize(17);
            button.setMinHeight(dp(52));
            button.setContentDescription(getString(R.string.advice_rating_option, Integer.toString(value)));
            view.adviceRating.addView(button, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        }
        view.adviceRating.addOnButtonCheckedListener((group, id, checked) -> {
            if (!checked) {
                if (group.getCheckedButtonId() == View.NO_ID && !model.work.busy()) model.selected = 0;
            } else {
                model.selected = group.indexOfChild(group.findViewById(id)) + 1;
            }
            view.adviceSubmit.setEnabled(model.selected > 0 && !model.work.busy());
            markRating();
        });
        model.work.changes.observe(this, ignored -> render());
    }

    @Override protected void onResume() {
        super.onResume();
        if (!isFinishing() && AccountListActivity.verify(this, model.work) && !model.reconcile) model.load();
    }

    private Locale locale() { return getResources().getConfiguration().getLocales().get(0); }

    private void render() {
        if (!AccountListActivity.verify(this, model.work)) return;
        boolean busy = model.work.busy();
        view.adviceSwitch.switchLabel.setText(model.month.format(DateTimeFormatter.ofPattern("LLLL yyyy", locale())));
        view.adviceSwitch.getRoot().setVisibility(model.reconcile ? View.GONE : View.VISIBLE);
        view.adviceSwitch.switchPrevious.setEnabled(!busy && model.month.minusMonths(1).getYear() >= 1000);
        view.adviceSwitch.switchNext.setEnabled(!busy
                && model.month.isBefore(YearMonth.now(ZoneId.of("Asia/Colombo"))));
        // T73/D67: while advice is being prepared the shared loader shows staged messages (no amounts). The API
        // answers with rule-based advice when the LLM times out or fails the number check (rule 3), and that
        // result replaces the loader directly. Submitting a rating keeps the short status line.
        boolean preparing = busy && model.result == null && !model.reconcile;
        LoadingView.in(view.adviceLoading.getRoot()).set(preparing, LoadingView.Mode.INDICATOR,
                R.string.loading_advice_totals, R.string.loading_advice_check);
        int message = busy ? (preparing ? 0 : R.string.records_loading) : model.work.error;
        view.adviceStatus.setText(message == 0 ? "" : getString(message));
        view.adviceStatus.setVisibility(message == 0 ? View.GONE : View.VISIBLE);
        view.adviceRetry.setText(model.reconcile ? R.string.advice_check_rating : R.string.records_retry);
        view.adviceRetry.setVisibility(!busy && model.work.error != 0 ? View.VISIBLE : View.GONE);
        renderGoalPicker();

        view.adviceItems.removeAllViews();
        view.adviceFocus.removeAllViews();
        boolean ready = !model.reconcile && !busy && model.result != null;
        boolean any = ready && !model.result.items().isEmpty();
        view.adviceEmpty.setVisibility(ready && !any ? View.VISIBLE : View.GONE);
        if (ready && AdviceRules.none(model.result) && model.result.checkInFrom() != null) {
            view.adviceEmpty.setText(getString(R.string.advice_month_ongoing, dayLabel(model.result.checkInFrom())));
        } else {
            view.adviceEmpty.setText(R.string.advice_empty);
        }
        view.adviceBanner.setVisibility(any ? View.VISIBLE : View.GONE);
        view.adviceRatingCard.setVisibility(any ? View.VISIBLE : View.GONE);
        view.adviceFocusHeading.setVisibility(any ? View.VISIBLE : View.GONE);
        view.adviceFocusAction.setVisibility(View.GONE);
        view.adviceMore.setVisibility(View.GONE);
        view.adviceItems.setVisibility(View.GONE);
        view.adviceDataThrough.setVisibility(any && model.result.dataThrough() != null ? View.VISIBLE : View.GONE);
        view.adviceCopyAll.setVisibility(any ? View.VISIBLE : View.GONE);
        view.adviceCopyAll.setEnabled(!busy);
        renderRefresh(ready, any, busy);
        if (!any) return;
        boolean verified = model.result.verified();
        view.adviceBannerTitle.setText(verified ? R.string.advice_verified : R.string.advice_rules);
        String help = getString(verified ? R.string.advice_verified_help : R.string.advice_rules_help);
        boolean englishCoaching = "si".equals(locale().getLanguage())
                && model.result.items().stream().anyMatch(item -> AdviceRules.section(item.actionId()) != 0);
        view.adviceBannerText.setText(englishCoaching
                ? help + "\n\n" + getString(R.string.advice_coaching_english_notice) : help);
        view.adviceBannerIcon.setImageResource(verified ? R.drawable.finora_ic_shield : R.drawable.finora_ic_info);
        view.adviceBanner.setCardBackgroundColor(getColor(verified ? R.color.finora_success_surface : R.color.finora_neutral_surface));
        view.adviceBannerTitle.setTextColor(getColor(verified ? R.color.finora_green : R.color.finora_ink));
        view.adviceBannerIcon.setImageTintList(ColorStateList.valueOf(getColor(verified ? R.color.finora_green : R.color.finora_muted)));
        showItem(AdviceRules.focusItem(model.result), view.adviceFocus);
        var button = AdviceRules.button(model.result);
        if (button != null) {
            view.adviceFocusAction.setText("SET_BUDGET".equals(button.type()) ? getString(R.string.advice_button_budget)
                    : getString(R.string.advice_button_goal, Money.rupees(this, button.amount())));
            view.adviceFocusAction.setEnabled(!busy);
            view.adviceFocusAction.setVisibility(View.VISIBLE);
        }
        var tips = AdviceRules.tips(model.result);
        if (!tips.isEmpty()) {
            view.adviceMore.setVisibility(View.VISIBLE);
            view.adviceMore.setText(model.tipsOpen ? R.string.advice_fewer_tips : R.string.advice_more_tips);
            view.adviceItems.setVisibility(model.tipsOpen ? View.VISIBLE : View.GONE);
            for (var item : tips) showItem(item, view.adviceItems);
        }
        if (model.result.dataThrough() != null) {
            view.adviceDataThrough.setText(getString(R.string.advice_based_on, dayLabel(model.result.dataThrough())));
        }
        renderRating();
    }

    /**
     * T80.9/D87: completed month → "Refresh advice (n of 3 left)" and earlier versions; current month → a short
     * note that refreshing opens when the month ends.
     */
    private void renderRefresh(boolean ready, boolean any, boolean busy) {
        boolean monthly = ready && any && AdviceRules.refreshable(model.result);
        boolean checkIn = ready && any && AdviceRules.checkIn(model.result);
        int left = monthly ? model.result.refreshesLeft() : 0;
        view.adviceRefresh.setVisibility(monthly ? View.VISIBLE : View.GONE);
        if (monthly) {
            view.adviceRefresh.setText(left > 0
                    ? getResources().getQuantityString(R.plurals.advice_refresh, left, left, AdviceRules.REFRESH_LIMIT)
                    : getString(R.string.advice_refresh_limit));
            view.adviceRefresh.setEnabled(left > 0 && !busy);
        }
        int note = checkIn ? R.string.advice_checkin_note : monthly && left > 0 ? R.string.advice_refresh_help : 0;
        view.adviceRefreshNote.setVisibility(note == 0 ? View.GONE : View.VISIBLE);
        if (note != 0) view.adviceRefreshNote.setText(note);

        int earlier = monthly && model.result.earlierCount() != null ? model.result.earlierCount() : 0;
        view.adviceEarlier.setVisibility(earlier > 0 ? View.VISIBLE : View.GONE);
        view.adviceEarlier.setText(model.earlierOpen ? getString(R.string.advice_earlier_hide)
                : getString(R.string.advice_earlier_show, earlier));
        view.adviceEarlier.setEnabled(!busy);
        view.adviceEarlierList.removeAllViews();
        boolean list = earlier > 0 && model.earlierOpen && model.earlier != null;
        view.adviceEarlierList.setVisibility(list ? View.VISIBLE : View.GONE);
        if (!list) return;
        for (var version : model.earlier) {
            var label = earlierLabel(getString(R.string.advice_earlier_made, localDay(version.createdAt()),
                    localDay(version.replacedAt())));
            label.setPadding(0, dp(12), 0, version.rating() == null ? dp(6) : 0);
            ViewCompat.setAccessibilityHeading(label, true);
            view.adviceEarlierList.addView(label);
            if (version.rating() != null) {
                var rated = earlierLabel(getString(R.string.advice_earlier_rated, version.rating().toString()));
                rated.setPadding(0, 0, 0, dp(6));
                view.adviceEarlierList.addView(rated);
            }
            for (var item : version.items()) showItem(item, view.adviceEarlierList);
        }
    }

    private TextView earlierLabel(String text) {
        var label = new TextView(this);
        label.setText(text);
        label.setTextSize(13);
        label.setTextColor(getColor(R.color.finora_muted));
        return label;
    }

    private void confirmRefresh() {
        if (model.work.busy() || !AdviceRules.refreshable(model.result) || model.result.refreshesLeft() <= 0) return;
        new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                .setTitle(R.string.advice_refresh_confirm_title)
                .setMessage(getResources().getQuantityString(R.plurals.advice_refresh_confirm,
                        model.result.refreshesLeft(), monthLabel(), model.result.refreshesLeft()))
                .setNegativeButton(R.string.advice_refresh_cancel, null)
                .setPositiveButton(R.string.advice_refresh_go, (dialog, which) -> model.refresh())
                .show();
    }

    private String monthLabel() {
        return model.month.format(DateTimeFormatter.ofPattern("LLLL yyyy", locale()));
    }

    /** T80.9/D87: the advice exactly as shown (headings and text in the app language), as plain text. */
    private void copyAll() {
        if (model.result == null || model.result.items().isEmpty()) return;
        var sections = new java.util.ArrayList<String[]>();
        var focus = AdviceRules.focusItem(model.result);
        if (focus != null) sections.add(section(focus));
        for (var item : AdviceRules.tips(model.result)) sections.add(section(item));
        copy(AdviceRules.copyText(getString(R.string.advice_copy_title, monthLabel()), sections));
    }

    private String[] section(MonthlyRepository.Item item) {
        int heading = AdviceRules.section(item.actionId());
        return new String[] {getString(heading != 0 ? heading : R.string.advice_next_step), shownText(item)};
    }

    private void copy(String text) {
        var clipboard = getSystemService(android.content.ClipboardManager.class);
        clipboard.setPrimaryClip(android.content.ClipData.newPlainText(getString(R.string.advice_copy_all), text));
        // Android 13+ shows its own "copied" confirmation.
        if (android.os.Build.VERSION.SDK_INT < 33) {
            android.widget.Toast.makeText(this, R.string.advice_copied, android.widget.Toast.LENGTH_SHORT).show();
        }
    }

    /** A server UTC date-time ("2026-12-05T16:34:25.123") as the local day, e.g. "5 December 2026". */
    private String localDay(String utc) {
        try {
            return java.time.LocalDateTime.parse(utc).atZone(java.time.ZoneOffset.UTC)
                    .withZoneSameInstant(ZoneId.systemDefault())
                    .format(DateTimeFormatter.ofPattern("d MMMM yyyy", locale()));
        } catch (RuntimeException invalid) {
            return utc;
        }
    }

    /** "15 December 2026" in the app language. */
    private String dayLabel(String isoDate) {
        try {
            return java.time.LocalDate.parse(isoDate).format(DateTimeFormatter.ofPattern("d MMMM yyyy", locale()));
        } catch (java.time.format.DateTimeParseException invalid) {
            return isoDate;
        }
    }

    /** T80.7: open the budget or goal form pre-filled. Nothing is saved until the user confirms there. */
    private void openFocusAction() {
        var button = AdviceRules.button(model.result);
        if (button == null || model.work.busy()) return;
        String amount = AdviceRules.formAmount(button.amount());
        if ("SET_BUDGET".equals(button.type())) {
            startActivity(lk.finora.app.ui.budgets.BudgetFormActivity.prefilled(this,
                    YearMonth.now(ZoneId.of("Asia/Colombo")), button.categoryId(), amount));
        } else {
            startActivity(lk.finora.app.ui.goals.GoalDetailActivity.contribute(this, button.goalId(), amount));
        }
    }

    private void showItem(MonthlyRepository.Item item, ViewGroup parent) {
        var card = ItemAdviceBinding.inflate(getLayoutInflater(), parent, false);
        int section = AdviceRules.section(item.actionId());
        card.adviceItemTitle.setText(section != 0 ? section : R.string.advice_next_step);
        ViewCompat.setAccessibilityHeading(card.adviceItemTitle, true);
        if (section != 0 && "si".equals(locale().getLanguage())) {
            // D58 coaching prose is server-owned English. Mark its language for speech without rewriting it.
            var coaching = new SpannableString(item.text());
            coaching.setSpan(new LocaleSpan(Locale.ENGLISH), 0, coaching.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            card.adviceItemText.setText(coaching);
        } else {
            card.adviceItemText.setText(shownText(item));
        }
        String[] copied = section(item);
        card.adviceCopy.setContentDescription(getString(R.string.advice_copy_section) + ": " + copied[0]);
        card.adviceCopy.setOnClickListener(ignored -> copy(copied[0] + "\n" + copied[1]));
        card.adviceIcon.setImageResource(AdviceRules.icon(item.actionId()));
        int[][] tones = {
                {R.color.finora_success_surface, R.color.finora_green},
                {R.color.finora_warn_fill, R.color.finora_warn_ink},
                {R.color.finora_neutral_surface, R.color.finora_chart_2},
                {R.color.finora_neutral_surface, R.color.finora_muted}};
        int[] tone = tones[AdviceRules.tone(item.actionId())];
        card.adviceIcon.setBackgroundTintList(ColorStateList.valueOf(getColor(tone[0])));
        card.adviceIcon.setImageTintList(ColorStateList.valueOf(getColor(tone[1])));
        var figures = AdviceRules.distinct(item.numbers());
        card.adviceFigures.setVisibility(figures.isEmpty() ? View.GONE : View.VISIBLE);
        for (var fact : figures) card.adviceFigures.addView(figure(fact));
        parent.addView(card.getRoot());
    }

    private TextView figure(MonthlyRepository.Fact fact) {
        var label = new TextView(this);
        String value = AdviceRules.plain(fact.value());
        int unit = AdviceRules.unitLabel(fact.unit());
        label.setText(unit == 0 ? Money.rupees(this, fact.value()) : getString(unit, value));
        label.setTextSize(13);
        label.setTypeface(null, android.graphics.Typeface.BOLD);
        label.setTextColor(getColor(R.color.finora_ink));
        label.setGravity(Gravity.CENTER_VERTICAL);
        label.setMinHeight(dp(28));
        label.setPadding(dp(8), 0, dp(8), 0);
        var shape = new android.graphics.drawable.GradientDrawable();
        shape.setCornerRadius(dp(8));
        shape.setColor(getColor(R.color.finora_surface));
        shape.setStroke(dp(1), getColor(R.color.finora_card_line));
        label.setBackground(shape);
        return label;
    }

    private void renderRating() {
        Integer rated = model.result.rating();
        boolean open = rated == null;
        view.adviceRating.setVisibility(open ? View.VISIBLE : View.GONE);
        view.adviceRatingScale.setVisibility(open ? View.VISIBLE : View.GONE);
        view.adviceSubmit.setVisibility(open ? View.VISIBLE : View.GONE);
        view.adviceRated.setVisibility(open ? View.GONE : View.VISIBLE);
        if (!open) {
            view.adviceRated.setText(getString(R.string.advice_rated, rated.toString()));
            return;
        }
        int want = model.selected;
        if (want > 0) view.adviceRating.check(view.adviceRating.getChildAt(want - 1).getId());
        else view.adviceRating.clearChecked();
        model.selected = want;
        for (int i = 0; i < view.adviceRating.getChildCount(); i++) {
            view.adviceRating.getChildAt(i).setEnabled(!model.work.busy());
        }
        view.adviceSubmit.setEnabled(model.selected > 0 && !model.work.busy());
    }

    /** The chosen rating shows a tick as well as its fill, so the choice never relies on colour alone. */
    private void markRating() {
        for (int i = 0; i < view.adviceRating.getChildCount(); i++) {
            var button = (MaterialButton) view.adviceRating.getChildAt(i);
            button.setIconResource(button.isChecked() ? R.drawable.finora_ic_tick : 0);
            button.setIconPadding(dp(2));
            button.setIconGravity(MaterialButton.ICON_GRAVITY_TEXT_START);
        }
    }

    /** D58/T80 coaching sections and their headings; other action ids are fixed catalogue items. */
    static final Map<String, Integer> SECTIONS = Map.of(
            "GOAL_PLAN", R.string.advice_section_goal, "CUT_WANTS", R.string.advice_section_wants,
            "NEEDS_BEHAVIOUR", R.string.advice_section_needs, "SPENDING_PATTERN", R.string.advice_section_pattern,
            "SALARY_PLAN", R.string.advice_section_salary, "WIN", R.string.advice_section_win,
            "MONTH_OVERVIEW", R.string.advice_section_overview);

    private void renderGoalPicker() {
        boolean show = model.goals != null && !model.goals.isEmpty();
        view.adviceGoalLabel.setVisibility(show ? View.VISIBLE : View.GONE);
        view.adviceGoals.setVisibility(show ? View.VISIBLE : View.GONE);
        view.adviceGoals.removeAllViews();
        if (!show) return;
        for (GoalDto goal : model.goals) goalChip(goal.name(), goal.id());
        goalChip(getString(R.string.advice_goal_none), null);
    }

    private void goalChip(String text, Long id) {
        var chip = (Chip) getLayoutInflater().inflate(R.layout.item_choice_chip, view.adviceGoals, false);
        chip.setId(View.generateViewId());
        chip.setText(text);
        view.adviceGoals.addView(chip);
        chip.setChecked(java.util.Objects.equals(id, model.goalId));
        chip.setEnabled(!model.work.busy() && !model.reconcile);
        chip.setOnClickListener(ignored -> model.selectGoal(id));
    }

    /** The text shown for an item: coaching prose as sent, catalogue items in the app language. */
    private String shownText(MonthlyRepository.Item item) {
        return AdviceRules.section(item.actionId()) != 0 ? item.text() : adviceText(item);
    }

    private String adviceText(MonthlyRepository.Item item) {
        if (!"si".equals(locale().getLanguage())) return item.text();
        int v2 = AdviceRules.localCatalogue(item);
        if (v2 != 0) {
            Object[] values = new Object[item.numbers().size()];
            for (int i = 0; i < values.length; i++) {
                var fact = item.numbers().get(i);
                if (!model.month.toString().equals(fact.period())) return item.text();
                values[i] = "LKR".equals(fact.unit()) ? fact.value().toPlainString() : AdviceRules.plain(fact.value());
            }
            return getString(v2, values);
        }
        return switch (item.actionId()) {
            case "REVIEW_SPENDING_DEFICIT" -> localText(item, R.string.advice_action_deficit, "SPENDING_DEFICIT");
            case "REVIEW_HIGH_WANTS" -> localText(item, R.string.advice_action_wants, "WANTS", "WANTS_REFERENCE");
            case "REVIEW_UNMARKED_LOAN_BILLS" -> localText(item, R.string.advice_action_loan, "UNMARKED_LOAN_BILLS");
            case "BUILD_EMERGENCY_BUFFER" -> localText(item, R.string.advice_action_reserve,
                    "EMERGENCY_RESERVE", "EMERGENCY_NEXT_TARGET");
            case "REVIEW_GOAL_PROGRESS" -> localText(item, R.string.advice_action_goal, "GOAL_REMAINING");
            case "SAVE_WITHIN_AVAILABLE_HEADROOM" -> localText(item, R.string.advice_action_savings, "AFFORDABLE_SAVINGS");
            default -> item.text();
        };
    }

    private String localText(MonthlyRepository.Item item, int label, String... keys) {
        if (item.numbers().size() != keys.length) return item.text();
        Object[] amounts = new Object[keys.length];
        for (int i = 0; i < keys.length; i++) {
            var fact = item.numbers().get(i);
            if (!keys[i].equals(fact.factKey()) || !"LKR".equals(fact.unit())
                    || !model.month.toString().equals(fact.period())) return item.text();
            amounts[i] = fact.value().toPlainString();
        }
        return getString(label, amounts);
    }

    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }

    public static final class Model extends ViewModel {
        final Work work = new Work(() -> { result = null; selected = 0; reconcile = false; goals = null; goalId = null; });
        private final MonthlyRepository repository = work.requests == null ? null : new MonthlyRepository(work.requests);
        YearMonth month = AdviceRules.defaultMonth(java.time.LocalDate.now(ZoneId.of("Asia/Colombo")));
        /** T80.7: "More tips" starts collapsed for each delivery. */
        boolean tipsOpen;
        private final GoalRepository goalRepository = work.requests == null ? null : new GoalRepository(work.requests);
        Advice result;
        int selected;
        boolean reconcile;
        /** Active goals for the picker (names stay on the phone; only the id is sent). Null until loaded. */
        List<GoalDto> goals;
        Long goalId;
        /** The launch month extra is applied once. */
        boolean opened;
        /** T80.9/D87: earlier versions of this month and goal; null until "Earlier advice" is opened. */
        List<MonthlyRepository.Earlier> earlier;
        boolean earlierOpen;

        void load() {
            if (!work.isCurrent() || work.busy()) return;
            if (goals == null) {
                work.run(goalRepository::list, GoalRepository::rows, rows -> {
                    goals = java.util.Collections.unmodifiableList(rows.stream()
                            .filter(g -> "ACTIVE".equals(g.status()))
                            .collect(java.util.stream.Collectors.toList()));
                    // Default to the goal with the nearest target date; goals without a date come last.
                    goalId = goals.stream().min(java.util.Comparator.comparing(
                            (GoalDto g) -> g.targetDate() == null ? "9999-12-31" : g.targetDate()))
                            .map(GoalDto::id).orElse(null);
                    loadAdvice();
                }, false);
                return;
            }
            loadAdvice();
        }

        void selectGoal(Long id) {
            if (work.busy() || reconcile || java.util.Objects.equals(id, goalId)) return;
            goalId = id;
            selected = 0;
            loadAdvice();
        }

        private void loadAdvice() {
            if (!work.isCurrent() || work.busy()) return;
            result = null;
            tipsOpen = false;
            earlier = null;
            earlierOpen = false;
            YearMonth forMonth = month;
            Long forGoal = goalId;
            work.run(() -> repository.advice(forMonth, forGoal), response -> decode(response, forMonth),
                    data -> { result = data; reconcile = false; }, false);
        }

        /** T80.9/D87: replaces this month's advice; on failure the current advice stays on screen. */
        void refresh() {
            if (work.busy() || reconcile || !AdviceRules.refreshable(result) || result.refreshesLeft() <= 0) return;
            var previous = result;
            YearMonth forMonth = month;
            Long forGoal = goalId;
            result = null;
            tipsOpen = false;
            earlier = null;
            earlierOpen = false;
            selected = 0;
            work.run(() -> repository.refresh(forMonth, forGoal), response -> decode(response, forMonth),
                    data -> result = data, false, failure -> {
                        result = previous;
                        if (failure instanceof AccountRepository.HttpFailure http && "ADVICE_REFRESH_LIMIT".equals(http.code)) {
                            work.error = R.string.advice_refresh_limit;
                        }
                    });
        }

        void toggleEarlier() {
            if (work.busy() || result == null) return;
            earlierOpen = !earlierOpen;
            if (!earlierOpen || earlier != null) { work.changed(); return; }
            YearMonth forMonth = month;
            Long forGoal = goalId;
            work.run(() -> repository.earlier(forMonth, forGoal), response -> {
                var rows = AccountRepository.read(response, MonthlyRepository.Earlier[].class);
                for (var row : rows) {
                    if (row == null || row.items() == null || row.createdAt() == null || row.replacedAt() == null
                            || row.items().stream().anyMatch(i -> i == null || i.actionId() == null || i.text() == null
                                    || i.numbers() == null)) throw new IOException("Invalid earlier advice");
                }
                return java.util.List.of(rows);
            }, rows -> earlier = rows, false, failure -> earlierOpen = false);
        }

        private static Advice decode(okhttp3.Response response, YearMonth forMonth) throws IOException {
            Advice data = AccountRepository.read(response, Advice.class);
            if (!forMonth.toString().equals(data.month()) || data.items() == null
                    || data.items().size() > 12 || data.rating() != null && !validRating(data.rating())
                    || data.items().isEmpty() && (data.id() != null || data.rating() != null)
                    || "NONE".equals(data.kind()) && !data.items().isEmpty()
                    || data.focus() != null && data.focus().actionId() == null
                    || !data.items().isEmpty() && (data.id() == null || data.id() <= 0)
                    || !(data.verified() && "AI".equals(data.source())
                         || !data.verified() && "RULE".equals(data.source()))) {
                throw new IOException("Invalid advice delivery");
            }
            for (var item : data.items()) {
                if (item == null || item.actionId() == null || item.text() == null || item.numbers() == null
                        || item.numbers().stream().anyMatch(f -> f == null || f.value() == null
                                || f.unit() == null || f.period() == null)) {
                    throw new IOException("Invalid advice item");
                }
            }
            return data;
        }

        void shift(int by) {
            if (work.busy() || reconcile) return;
            YearMonth next = month.plusMonths(by);
            if (next.getYear() < 1000 || next.isAfter(YearMonth.now(ZoneId.of("Asia/Colombo")))) return;
            selected = 0;
            month = next;
            loadAdvice();
        }

        void rate() {
            if (work.busy() || reconcile || result == null || result.id() == null || result.rating() != null
                    || !validRating(selected)) return;
            var previous = result;
            int expected = selected;
            work.run(() -> repository.rate(previous.id(), expected), response -> {
                Rating rating = AccountRepository.read(response, Rating.class);
                if (!Integer.valueOf(expected).equals(rating.rating())) throw new IOException("Invalid rating confirmation");
                return rating;
            }, value -> result = previous.withRating(value.rating()), false, failure -> {
                if (!(failure instanceof AccountRepository.HttpFailure http) || http.status >= 500 || http.status == 409) {
                    reconcile = true;
                    work.error = R.string.advice_rating_uncertain;
                }
            });
        }

        private static boolean validRating(int value) { return value >= 1 && value <= 5; }

        @Override protected void onCleared() { work.close(); }
    }
}
