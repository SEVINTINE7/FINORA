package lk.finora.app.ui.support;

import android.content.res.ColorStateList;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.view.ViewCompat;
import androidx.core.widget.TextViewCompat;
import androidx.lifecycle.ViewModelProvider;

import lk.finora.app.R;
import lk.finora.app.data.repo.SupportRepository.Topic;
import lk.finora.app.ui.SecureActivity;

/**
 * T68.3/D72 New support request: pick one of four topics, read the exact standard sentence that will be sent,
 * then Send. No confirm dialog (Sevindu, D72): the screen already shows what is sent and nothing else is.
 * T79/D84 adds "Something else": the user writes a subject and message; the server refuses account or card
 * numbers, codes, passwords and SMS text, and the screen says why.
 */
public final class SupportNewActivity extends SecureActivity {
    private static final String CHOSEN = "support_topic";
    private static final String CUSTOM = "CUSTOM";
    private SupportViewModel model;
    private Topic chosen;
    private boolean custom;
    private android.widget.EditText subject;
    private android.widget.EditText body;
    private boolean sending;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        model = new ViewModelProvider(this).get(SupportViewModel.class);
        if (!model.work.isCurrent() || model.staff) {
            finish();
            return;
        }
        getWindow().setBackgroundDrawableResource(R.color.finora_surface);
        setContentView(R.layout.activity_support_new);
        ViewCompat.setAccessibilityHeading(findViewById(R.id.support_new_heading), true);
        ViewCompat.setAccessibilityHeading(findViewById(R.id.support_new_question), true);
        subject = findViewById(R.id.support_custom_subject);
        body = findViewById(R.id.support_custom_body);
        if (state != null && state.getString(CHOSEN) != null) {
            custom = CUSTOM.equals(state.getString(CHOSEN));
            if (!custom) chosen = Topic.valueOf(state.getString(CHOSEN));
        }
        RadioGroup group = findViewById(R.id.support_topics);
        int pad = Math.round(14 * getResources().getDisplayMetrics().density);
        var options = new java.util.ArrayList<Object>(java.util.Arrays.asList(Topic.values()));
        options.add(CUSTOM);
        for (Object option : options) {
            Topic topic = option instanceof Topic value ? value : null;
            var tile = new RadioButton(this);
            tile.setId(View.generateViewId());
            tile.setTag(option);
            tile.setText(topic == null ? getString(R.string.support_custom) : topic.label(this));
            tile.setButtonDrawable(null);
            tile.setBackgroundResource(R.drawable.finora_topic_tile);
            tile.setMinHeight(Math.round(60 * getResources().getDisplayMetrics().density));
            tile.setGravity(Gravity.CENTER_VERTICAL);
            tile.setPadding(pad, pad, pad, pad);
            tile.setTextAppearance(R.style.FinoraText_RowTitle);
            tile.setCompoundDrawablePadding(pad);
            tile.setCompoundDrawablesRelativeWithIntrinsicBounds(SupportRows.icon(topic), 0, 0, 0);
            TextViewCompat.setCompoundDrawableTintList(tile, ColorStateList.valueOf(getColor(R.color.finora_green)));
            var params = new RadioGroup.LayoutParams(-1, -2);
            params.bottomMargin = pad * 4 / 7;
            group.addView(tile, params);
            if (topic == null ? custom : topic == chosen) tile.setChecked(true);
        }
        group.setOnCheckedChangeListener((radio, id) -> {
            View tile = radio.findViewById(id);
            Object tag = tile == null ? null : tile.getTag();
            chosen = tag instanceof Topic value ? value : null;
            custom = CUSTOM.equals(tag);
            model.sendError = 0;
            model.work.error = 0;
            render();
        });
        var watcher = new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(android.text.Editable text) {
                model.sendError = 0;
                model.work.error = 0;
                render();
            }
        };
        subject.addTextChangedListener(watcher);
        body.addTextChangedListener(watcher);
        findViewById(R.id.support_send).setOnClickListener(view -> {
            if (!ready() || model.work.busy() || !model.work.isCurrent()) return;
            sending = true;
            if (custom) model.createCustom(subject.getText().toString().trim(), body.getText().toString().trim());
            else model.create(chosen);
        });
        model.work.changes.observe(this, ignored -> render());
        render();
    }

    private void render() {
        if (!model.work.isCurrent()) {
            finish();
            return;
        }
        boolean busy = model.work.busy();
        if (sending && !busy) {
            sending = false;
            if (model.work.error == 0 && model.sendError == 0) {
                Toast.makeText(this, R.string.support_sent_toast, Toast.LENGTH_SHORT).show();
                finish();
                return;
            }
        }
        TextView preview = findViewById(R.id.support_preview);
        preview.setText(chosen == null ? getString(R.string.support_pick_topic) : chosen.body());
        int topicOnly = custom ? View.GONE : View.VISIBLE;
        preview.setVisibility(topicOnly);
        findViewById(R.id.support_will_send_label).setVisibility(topicOnly);
        findViewById(R.id.support_custom_group).setVisibility(custom ? View.VISIBLE : View.GONE);
        subject.setEnabled(!busy);
        body.setEnabled(!busy);
        RadioGroup group = findViewById(R.id.support_topics);
        for (int i = 0; i < group.getChildCount(); i++) group.getChildAt(i).setEnabled(!busy);
        findViewById(R.id.support_send).setEnabled(ready() && !busy);
        TextView status = findViewById(R.id.records_status);
        int message = busy ? R.string.records_loading : model.sendError != 0 ? model.sendError : model.work.error;
        status.setText(message == 0 ? "" : getString(message));
        status.setVisibility(message == 0 ? View.GONE : View.VISIBLE);
    }

    private boolean ready() {
        if (custom) return !subject.getText().toString().trim().isEmpty() && !body.getText().toString().trim().isEmpty();
        return chosen != null;
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        if (custom) state.putString(CHOSEN, CUSTOM);
        else if (chosen != null) state.putString(CHOSEN, chosen.name());
    }
}
