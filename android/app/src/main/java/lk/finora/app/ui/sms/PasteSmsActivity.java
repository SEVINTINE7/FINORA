package lk.finora.app.ui.sms;

import android.content.ClipboardManager;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.EditText;
import android.widget.Button;
import android.widget.TextView;

import androidx.core.view.ViewCompat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import lk.finora.app.R;
import lk.finora.app.ui.SecureActivity;
import lk.finora.app.data.local.TokenStore;
import lk.finora.app.data.repo.SmsDiagnosticRepository.Code;
import lk.finora.app.sms.SmsParseResult;

public final class PasteSmsActivity extends SecureActivity {
    private static final int MAX_INPUT_BYTES = 2048;
    private final SmsLocalTask task = new SmsLocalTask();
    private final Runnable sessionChanged = () -> runOnUiThread(this::verifySession);
    private TokenStore store;
    private Object loginIdentity;
    private TextView result;
    private Button paste;
    private Button analyze;
    private Button manual;
    private String manualHash;
    private EditText input;
    private boolean analyzing;
    private Button previewButton;
    private SmsTransactionPreview preview;
    private SmsReportAction report;
    private android.view.View found;
    private android.widget.LinearLayout fields;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        store = TokenStore.current();
        var session = store == null ? null : store.verifiedSession();
        if (session == null || !"USER".equals(session.role)) {
            finish();
            return;
        }
        loginIdentity = session.loginIdentity();
        getWindow().setBackgroundDrawableResource(R.color.finora_surface);
        setContentView(R.layout.activity_paste_sms);
        ViewCompat.setAccessibilityHeading(findViewById(R.id.sms_paste_title), true);
        ViewCompat.setAccessibilityHeading(findViewById(R.id.sms_paste_found_heading), true);
        android.widget.LinearLayout steps = findViewById(R.id.sms_paste_steps);
        ImportRows.step(this, steps, 1, R.string.sms_paste_step_1);
        ImportRows.step(this, steps, 2, R.string.sms_paste_step_2);
        ImportRows.step(this, steps, 3, R.string.sms_paste_step_3);
        found = findViewById(R.id.sms_paste_found);
        fields = findViewById(R.id.sms_paste_fields);
        result = findViewById(R.id.sms_paste_result);
        SmsAccessActivity.showWhenText(result);
        paste = findViewById(R.id.sms_paste_action);
        analyze = findViewById(R.id.sms_analyze_action);
        manual = findViewById(R.id.sms_manual_review_action);
        manual.setOnClickListener(view -> {
            if (verifySession() && manualHash != null) preview.openManual(manualHash);
        });
        input = findViewById(R.id.sms_paste_input);
        input.setFilters(new android.text.InputFilter[]{(source, start, end, dest, dstart, dend) -> {
            if (end - start + dest.length() - (dend - dstart) > MAX_INPUT_BYTES) {
                input.post(() -> { if (verifySession() && input.isShown()) setInputTooLarge(); });
                // Reject the insertion without truncating it or deleting a selected range.
                return dest.subSequence(dstart, dend);
            }
            return null;
        }});
        input.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence text, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence text, int start, int before, int count) {
                resetAnalysis();
            }
            @Override public void afterTextChanged(Editable text) {}
        });
        preview = new SmsTransactionPreview(this, store, loginIdentity, "PASTE");
        previewButton = findViewById(R.id.sms_paste_preview);
        previewButton.setOnClickListener(view -> { if (verifySession()) preview.open(); });
        if (preview.hasPending()) previewButton.setVisibility(android.view.View.VISIBLE);
        paste.setOnClickListener(view -> paste());
        analyze.setOnClickListener(view -> analyze());
        report = new SmsReportAction(this, findViewById(R.id.sms_diagnostic_report), this::verifySession, result::setText);
    }

    @Override protected void onStart() {
        super.onStart();
        if (verifySession()) store.addSessionListener(sessionChanged);
    }

    @Override protected void onResume() {
        super.onResume();
        if (verifySession() && preview.hasPending()) previewButton.setVisibility(View.VISIBLE);
    }

    @Override protected void onStop() {
        clear(isChangingConfigurations());
        if (loginIdentity != null) store.removeSessionListener(sessionChanged);
        super.onStop();
    }

    @Override protected void onDestroy() {
        task.close();
        if (preview != null) preview.close(isChangingConfigurations());
        super.onDestroy();
    }

    private boolean verifySession() {
        if (isFinishing() || loginIdentity == null) return false;
        var current = store.verifiedSession();
        if (current != null && current.loginIdentity() == loginIdentity && "USER".equals(current.role)) return true;
        clear();
        finish();
        return false;
    }

    private void paste() {
        if (!verifySession()) return;
        if (preview.hasPending()) {
            preview.open();
            return;
        }
        var clipboard = getSystemService(ClipboardManager.class);
        CharSequence message;
        try {
            var clip = clipboard == null ? null : clipboard.getPrimaryClip();
            if (clip == null || clip.getItemCount() != 1) {
                result.setText(R.string.sms_paste_plain_text);
                return;
            }
            message = clip.getItemAt(0).getText();
        } catch (SecurityException unavailable) {
            result.setText(R.string.sms_paste_plain_text);
            return;
        }
        if (message == null || message.length() == 0) {
            result.setText(R.string.sms_paste_plain_text);
            return;
        }
        if (message.length() > MAX_INPUT_BYTES
                || message.toString().getBytes(StandardCharsets.UTF_8).length > MAX_INPUT_BYTES) {
            setInputTooLarge();
            return;
        }
        input.setText(message.toString());
        input.setSelection(input.length());
    }

    private void analyze() {
        if (!verifySession()) return;
        if (preview.hasPending()) {
            preview.open();
            return;
        }
        if (analyzing) {
            resetAnalysis();
            return;
        }
        String raw = input.getText().toString();
        resetAnalysis();
        if (raw.isBlank()) {
            result.setText(R.string.sms_input_empty);
            return;
        }
        if (raw.getBytes(StandardCharsets.UTF_8).length > MAX_INPUT_BYTES) {
            setInputTooLarge();
            return;
        }
        var session = store.verifiedSession();
        if (session == null || session.loginIdentity() != loginIdentity) return;
        String access = session.access;
        analyzing = true;
        analyze.setText(android.R.string.cancel);
        result.setText(R.string.records_loading);
        task.start((signal, cancelled) -> {
            try {
                var parser = SmsLocalResults.load(this, store, loginIdentity, signal, cancelled);
                var analysis = SmsPasteInput.analyze(parser, raw, cancelled);
                if (analysis.rejected()) return new PasteResult(getString(R.string.sms_non_transaction), null, null, null, null);
                if (parser.approvedSenderIds().isEmpty()) {
                    return new PasteResult(getString(R.string.sms_no_formats) + "\n"
                            + getString(R.string.sms_needs_review), null, Code.FORMAT_UNAVAILABLE, sourceHash(access, raw), null);
                }
                var parsed = analysis.result();
                String transferHash = null;
                if (analysis.usesSourceHash()) {
                    transferHash = cancelled.getAsBoolean() ? null : sourceHash(access, raw);
                    if (transferHash == null) return new PasteResult(getString(R.string.sms_scan_failed), null, null, null, null);
                }
                return new PasteResult(parsed instanceof SmsParseResult.Parsed ? ""
                        : getString(R.string.sms_input_review, SmsLocalResults.text(this, parsed)),
                        parsed instanceof SmsParseResult.Parsed value ? value : null,
                        parsed instanceof SmsParseResult.ManualReview review ? Code.from(review) : null,
                        parsed instanceof SmsParseResult.ManualReview review && !cancelled.getAsBoolean()
                                && review.reason() != SmsParseResult.Reason.INPUT_TOO_LARGE
                                ? sourceHash(access, raw) : null, transferHash);
            } catch (IOException invalidBundle) {
                return new PasteResult(getString(R.string.sms_scan_failed), null, null, null, null);
            }
        }, text -> {
            if (!verifySession()) return;
            result.setText(text.label());
            report.set(text.code());
            manualHash = text.manualHash();
            manual.setVisibility(manualHash == null ? View.GONE : View.VISIBLE);
            if (text.parsed() != null) {
                showFields(text.parsed());
                if (text.transferHash() == null) preview.replace(java.util.List.of(text.parsed()));
                else preview.replaceSenderless(text.parsed(), text.transferHash());
                previewButton.setText(getResources().getQuantityString(R.plurals.sms_review_count, 1, 1));
                previewButton.setVisibility(android.view.View.VISIBLE);
            }
            finishAnalysis();
        }, () -> {
            if (!verifySession()) return;
            result.setText(R.string.sms_scan_failed);
            finishAnalysis();
        });
    }

    private void setInputTooLarge() {
        resetAnalysis();
        result.setText(R.string.sms_input_too_large);
    }

    private void finishAnalysis() {
        analyzing = false;
        analyze.setText(R.string.sms_analyze);
    }

    private void resetAnalysis() {
        task.cancel();
        finishAnalysis();
        manualHash = null;
        manual.setVisibility(View.GONE);
        if (report != null) report.reset();
        if (preview != null && !preview.hasPending()) {
            preview.clear();
            previewButton.setVisibility(View.GONE);
        }
        showFields(null);
        result.setText("");
    }

    /** T67/D71: the parsed fields as Amount/Date/Type/Merchant rows; spoken as the same one-line summary. */
    private void showFields(SmsParseResult.Parsed parsed) {
        fields.removeAllViews();
        found.setVisibility(parsed == null ? android.view.View.GONE : android.view.View.VISIBLE);
        if (parsed == null) {
            findViewById(R.id.sms_paste_fields_card).setContentDescription(null);
            return;
        }
        ImportRows.field(this, fields, R.string.sms_field_amount, lk.finora.app.ui.Money.rupees(this, parsed.amount()));
        ImportRows.field(this, fields, R.string.sms_field_date, ImportRows.date(this, parsed.date()));
        ImportRows.field(this, fields, R.string.sms_field_type, getString(ImportRows.income(parsed)
                ? R.string.sms_type_income : R.string.sms_type_expense));
        ImportRows.field(this, fields, R.string.sms_field_merchant, parsed.merchant() == null
                ? getString(R.string.sms_field_none) : parsed.merchant());
        findViewById(R.id.sms_paste_fields_card).setContentDescription(SmsLocalResults.text(this, parsed));
    }

    private String sourceHash(String access, String raw) {
        try {
            return SmsSourceFingerprint.forSession(access, raw);
        } catch (java.security.GeneralSecurityException | IOException | RuntimeException unavailable) {
            return null;
        }
    }

    private record PasteResult(String label, SmsParseResult.Parsed parsed, Code code, String manualHash,
                               String transferHash) {}

    private void clear() { clear(false); }

    private void clear(boolean changingConfiguration) {
        if (input != null) input.getText().clear();
        manualHash = null;
        if (manual != null) manual.setVisibility(View.GONE);
        if (report != null) report.reset();
        if (preview != null) preview.stop(changingConfiguration);
        if (previewButton != null) previewButton.setVisibility(android.view.View.GONE);
        if (found != null) showFields(null);
        task.cancel();
        if (result != null) result.setText("");
        if (analyze != null) finishAnalysis();
    }
}
