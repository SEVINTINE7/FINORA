package lk.finora.app.ui.support;

import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.text.format.DateUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.appcompat.app.AlertDialog;
import androidx.core.view.ViewCompat;
import androidx.lifecycle.ViewModelProvider;
import lk.finora.app.R;
import lk.finora.app.data.repo.SupportRepository.Message;
import lk.finora.app.data.repo.SupportRepository.Topic;
import lk.finora.app.ui.SecureActivity;

/**
 * T79/D84 support request chat for the USER who sent it and the STAFF member who claimed it. Refreshes every
 * 10 seconds while on screen; a push tells the user when staff reply. Closed requests are read-only (D84).
 */
public final class SupportChatActivity extends SecureActivity {
    public static final String TICKET = "ticket";
    private static final long REFRESH_MS = 10_000;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable refresh = new Runnable() {
        @Override public void run() {
            if (model.work.isCurrent() && !model.work.busy()) model.load();
            handler.postDelayed(this, REFRESH_MS);
        }
    };
    private SupportChatViewModel model;
    private EditText input;
    private int shownMessages = -1;
    private boolean resumedOnce;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        model = new ViewModelProvider(this).get(SupportChatViewModel.class);
        long ticket = getIntent().getLongExtra(TICKET, 0);
        if (!model.work.isCurrent() || ticket < 1) {
            finish();
            return;
        }
        getWindow().setBackgroundDrawableResource(R.color.finora_surface);
        setContentView(R.layout.activity_support_chat);
        ViewCompat.setAccessibilityHeading(findViewById(R.id.chat_heading), true);
        input = findViewById(R.id.chat_input);
        input.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable text) {
                if (model.sendError != 0) {
                    model.sendError = 0;
                }
                render();
            }
        });
        findViewById(R.id.chat_send).setOnClickListener(view -> {
            if (model.work.busy() || !model.canWrite()) return;
            model.send(input.getText().toString());
        });
        findViewById(R.id.chat_reload).setOnClickListener(view -> model.load());
        findViewById(R.id.chat_retry).setOnClickListener(view -> model.load());
        findViewById(R.id.chat_staff_actions).setVisibility(model.staff ? View.VISIBLE : View.GONE);
        findViewById(R.id.chat_saved_reply).setOnClickListener(view -> {
            if (model.thread == null || !model.canWrite()) return;
            startActivity(new Intent(this, StaffReplyActivity.class)
                    .putExtra(StaffReplyActivity.TICKET, model.ticket)
                    .putExtra(StaffReplyActivity.SUBJECT, model.thread.subject()));
        });
        findViewById(R.id.chat_close).setOnClickListener(view -> confirmClose());
        model.work.changes.observe(this, ignored -> render());
        model.open(ticket);
        render();
    }

    @Override protected void onResume() {
        super.onResume();
        // Back from a saved reply, or from the background: show what changed.
        if (resumedOnce && model.work.isCurrent() && !model.work.busy()) model.load();
        resumedOnce = true;
        handler.postDelayed(refresh, REFRESH_MS);
    }

    @Override protected void onPause() {
        handler.removeCallbacks(refresh);
        super.onPause();
    }

    private void confirmClose() {
        if (!model.staff || model.work.busy() || model.thread == null) return;
        showSecure(new AlertDialog.Builder(this).setTitle(R.string.support_close)
                .setMessage(R.string.support_chat_close_confirm)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.support_close, (dialog, which) -> {
                    if (model.work.isCurrent()) model.close();
                }).create());
    }

    private void render() {
        if (!model.work.isCurrent()) {
            finish();
            return;
        }
        boolean busy = model.work.busy();
        if (model.sent) {
            model.sent = false;
            input.setText("");
        }
        var thread = model.thread;
        TextView heading = findViewById(R.id.chat_heading);
        TextView number = findViewById(R.id.chat_number);
        TextView chip = findViewById(R.id.chat_status);
        number.setText(getString(R.string.support_request_number, model.ticket));
        if (thread != null) {
            heading.setText(title(thread.subject()));
            chip.setVisibility(View.VISIBLE);
            chip.setText(SupportRows.stateLabel(thread.status()));
            SupportRows.status(chip, thread.status());
        }
        TextView loadStatus = findViewById(R.id.chat_load_status);
        boolean firstLoad = busy && thread == null;
        int message = firstLoad ? R.string.records_loading : thread == null ? model.work.error : 0;
        loadStatus.setText(message == 0 ? "" : getString(message));
        loadStatus.setVisibility(message == 0 ? View.GONE : View.VISIBLE);
        findViewById(R.id.chat_retry).setVisibility(!busy && thread == null && model.work.error != 0
                ? View.VISIBLE : View.GONE);
        if (thread != null) renderMessages(thread.messages());

        boolean writable = model.canWrite();
        findViewById(R.id.chat_composer).setVisibility(writable ? View.VISIBLE : View.GONE);
        TextView closedNote = findViewById(R.id.chat_closed_note);
        int note = thread == null || writable ? 0 : model.closed() ? R.string.support_chat_closed_note
                : R.string.support_chat_wait_claim;
        closedNote.setText(note == 0 ? "" : getString(note));
        closedNote.setVisibility(note == 0 ? View.GONE : View.VISIBLE);
        findViewById(R.id.chat_saved_reply).setEnabled(writable && !busy);
        findViewById(R.id.chat_close).setEnabled(model.staff && writable && !busy);
        findViewById(R.id.chat_staff_actions).setVisibility(model.staff && writable ? View.VISIBLE : View.GONE);
        findViewById(R.id.chat_reload).setEnabled(!busy);
        findViewById(R.id.chat_send).setEnabled(writable && !busy && !input.getText().toString().trim().isEmpty());
        input.setEnabled(writable);
        TextView sendError = findViewById(R.id.chat_send_error);
        sendError.setText(model.sendError == 0 ? "" : getString(model.sendError));
        sendError.setVisibility(model.sendError == 0 ? View.GONE : View.VISIBLE);
    }

    private String title(String subject) {
        Topic topic = Topic.matching(subject);
        if (topic != null) return topic.label(this);
        return subject == null || subject.isEmpty() ? getString(R.string.support_tickets) : subject;
    }

    private void renderMessages(java.util.List<Message> messages) {
        LinearLayout list = findViewById(R.id.chat_messages);
        list.removeAllViews();
        int pad = Math.round(14 * getResources().getDisplayMetrics().density);
        for (Message message : messages) {
            boolean mine = model.staff == "STAFF".equals(message.author());
            int sender = mine ? R.string.support_chat_you
                    : model.staff ? R.string.support_chat_user : R.string.support_team;
            String when = message.sentAt() > 0 ? DateUtils.formatDateTime(this, message.sentAt(),
                    DateUtils.FORMAT_SHOW_DATE | DateUtils.FORMAT_SHOW_TIME | DateUtils.FORMAT_ABBREV_MONTH) : "";
            var label = new TextView(this);
            label.setText(when.isEmpty() ? getString(sender) : getString(sender) + " · " + when);
            label.setTextAppearance(R.style.FinoraText_Caption);
            label.setTextColor(getColor(R.color.finora_muted));
            label.setTypeface(label.getTypeface(), Typeface.BOLD);
            label.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            var labelParams = new LinearLayout.LayoutParams(-2, -2);
            labelParams.topMargin = pad;
            labelParams.gravity = mine ? Gravity.END : Gravity.START;
            labelParams.setMarginStart(pad / 2);
            labelParams.setMarginEnd(pad / 2);
            list.addView(label, labelParams);
            var bubble = new TextView(this);
            bubble.setText(message.body());
            bubble.setTextIsSelectable(false);
            if (mine) {
                bubble.setBackgroundResource(R.drawable.finora_bubble_sent);
                bubble.setTextColor(getColor(R.color.finora_action_ink));
                bubble.setTextSize(14);
            } else {
                bubble.setTextAppearance(R.style.FinoraText_Body);
                bubble.setBackgroundResource(R.drawable.finora_bubble_reply);
            }
            bubble.setPadding(pad, pad * 6 / 7, pad, pad * 6 / 7);
            bubble.setContentDescription(getString(sender) + ", " + when + ": " + message.body());
            var bubbleParams = new LinearLayout.LayoutParams(-2, -2);
            bubbleParams.topMargin = pad / 4;
            bubbleParams.gravity = mine ? Gravity.END : Gravity.START;
            if (mine) bubbleParams.setMarginStart(pad * 3);
            else bubbleParams.setMarginEnd(pad * 3);
            list.addView(bubble, bubbleParams);
        }
        if (messages.size() != shownMessages) {
            // New messages: keep the latest in view.
            shownMessages = messages.size();
            View scroll = findViewById(R.id.chat_scroll);
            scroll.post(() -> ((android.widget.ScrollView) scroll).fullScroll(View.FOCUS_DOWN));
        }
    }
}
