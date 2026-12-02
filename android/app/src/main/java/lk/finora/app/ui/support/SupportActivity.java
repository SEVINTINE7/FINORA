package lk.finora.app.ui.support;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.appcompat.app.AlertDialog;
import androidx.core.view.ViewCompat;
import androidx.lifecycle.ViewModelProvider;
import lk.finora.app.R;
import lk.finora.app.data.repo.SupportRepository.Revision;
import lk.finora.app.data.repo.SupportRepository.Ticket;
import lk.finora.app.data.repo.SupportRepository.Topic;
import lk.finora.app.ui.SecureActivity;

public final class SupportActivity extends SecureActivity {
    /** Staff home "Saved replies" opens the catalog directly (T70.2). */
    public static final String CATALOG = "catalog";
    private SupportViewModel model;
    private StaffCards cards;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        model = new ViewModelProvider(this).get(SupportViewModel.class);
        if (!model.work.isCurrent()) {
            finish();
            return;
        }
        if (model.staff) {
            if (state == null && getIntent().getBooleanExtra(CATALOG, false)) model.showCatalog = true;
            bindStaff();
        } else {
            bindUser();
        }
        model.work.changes.observe(this, ignored -> render());
        model.load();
    }

    private void render() {
        if (!model.work.isCurrent()) {
            if (cards != null) cards.clear();
            finish();
            return;
        }
        if (!model.staff) {
            renderUser();
            return;
        }
        boolean busy = model.work.busy();
        StaffCards.status(this, busy, model.work.error, model.notice);
        cards.clear();
        if (busy) return;
        if (model.showCatalog) renderCatalog();
        else renderQueue();
    }

    // ---- T70.3/D72 STAFF screens: request queue and saved replies (catalog) ----

    private void bindStaff() {
        getWindow().setBackgroundDrawableResource(R.color.finora_surface);
        setContentView(R.layout.activity_staff_list);
        cards = new StaffCards(this);
        boolean catalog = model.showCatalog;
        StaffCards.frame(this, catalog ? R.string.support_catalog : R.string.support_tickets,
                getString(catalog ? R.string.staff_catalog_note : R.string.staff_queue_note),
                catalog ? R.drawable.finora_ic_shield : R.drawable.finora_ic_info);
        findViewById(R.id.staff_list_reload).setOnClickListener(view -> model.load());
        findViewById(R.id.staff_list_retry).setOnClickListener(view -> model.load());
        if (catalog) {
            var fab = (com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton)
                    findViewById(R.id.staff_list_fab);
            fab.setText(R.string.support_draft);
            fab.setVisibility(View.VISIBLE);
            fab.setOnClickListener(view -> draftTopic());
        }
    }

    private void renderQueue() {
        var waiting = new java.util.ArrayList<Ticket>();
        var mine = new java.util.ArrayList<Ticket>();
        for (var ticket : model.tickets) {
            if ("OPEN".equals(ticket.status()) && ticket.subject() == null) waiting.add(ticket);
            else mine.add(ticket);
        }
        if (model.work.error != 0 && model.tickets.isEmpty()) return;
        cards.section(getString(R.string.staff_waiting_section, waiting.size()));
        if (waiting.isEmpty()) cards.line(getString(R.string.staff_none_waiting));
        for (var ticket : waiting) {
            String summary = getString(R.string.support_ticket_summary, ticket.id(),
                    getString(R.string.support_tickets), state(ticket.status()));
            View card = cards.card(R.drawable.finora_ic_mail, StaffCards.Tone.ACCENT,
                    getString(R.string.staff_topic_hidden), getString(R.string.support_request_number, ticket.id()),
                    summary);
            StaffCards.chip(card, ticket.status());
            cards.action(card, R.string.support_claim, R.drawable.finora_ic_tick, true, summary,
                    () -> confirm(R.string.support_claim, summary, () -> model.claim(ticket.id())));
        }
        cards.section(getString(R.string.staff_assigned_section, mine.size()));
        if (mine.isEmpty()) cards.line(getString(R.string.staff_none_assigned));
        for (var ticket : mine) {
            var topic = Topic.matching(ticket.subject());
            String name = title(ticket.subject());
            String summary = getString(R.string.support_ticket_summary, ticket.id(), name, state(ticket.status()));
            View card = cards.card(SupportRows.icon(topic), StaffCards.Tone.ACCENT, name,
                    getString(R.string.support_request_number, ticket.id()), summary);
            StaffCards.chip(card, ticket.status());
            if ("IN_PROGRESS".equals(ticket.status())) {
                StaffCards.stack(card);
                cards.action(card, R.string.support_chat_open, R.drawable.finora_ic_mail, true, summary,
                        () -> openChat(ticket.id()));
                cards.action(card, R.string.support_close, R.drawable.finora_ic_check, false, summary,
                        () -> confirm(R.string.support_close, summary, () -> model.close(ticket.id())));
            } else if ("CLOSED".equals(ticket.status())) {
                cards.action(card, R.string.support_chat_view, R.drawable.finora_ic_mail, false, summary,
                        () -> openChat(ticket.id()));
            }
        }
    }

    private void renderCatalog() {
        if (model.work.error != 0 && model.catalog.isEmpty()) return;
        if (model.catalog.isEmpty()) {
            cards.line(getString(R.string.staff_no_saved_replies));
            return;
        }
        String[][] groups = {{"DRAFT"}, {"ACTIVE"}, {"RETIRED"}};
        int[] headings = {R.string.staff_section_draft, R.string.support_active, R.string.support_retired};
        for (int g = 0; g < groups.length; g++) {
            String key = groups[g][0];
            var items = model.catalog.stream().filter(item -> key.equals(item.state()))
                    .collect(java.util.stream.Collectors.toList());
            if (items.isEmpty()) continue;
            cards.section(getString(headings[g]));
            for (Revision revision : items) {
                String name = revision.topic().label(this);
                String copy = revision.english() + "\n\n" + revision.sinhala();
                String summary = name + " · " + state(revision.state());
                View card = cards.card(SupportRows.icon(revision.topic()), StaffCards.Tone.ACCENT, name,
                        getString(R.string.staff_revision_number, revision.id()), summary + "\n" + copy);
                StaffCards.chip(card, revision.state());
                cards.quote(card, revision.english());
                cards.quote(card, revision.sinhala());
                if ("DRAFT".equals(revision.state())) StaffCards.stack(card);
                if ("DRAFT".equals(revision.state())) cards.action(card, R.string.support_approve,
                        R.drawable.finora_ic_check, true, summary,
                        () -> confirm(R.string.support_approve, copy, () -> model.approve(revision.id())));
                if (!"RETIRED".equals(revision.state())) cards.action(card, R.string.support_retire,
                        R.drawable.finora_ic_archive, false, summary,
                        () -> confirm(R.string.support_retire, copy, () -> model.retire(revision.id())));
            }
        }
    }

    /** Draft a saved reply: pick a topic; the server fills the approved English and Sinhala wording. */
    private void draftTopic() {
        if (!model.work.isCurrent() || model.work.busy()) return;
        Topic[] topics = Topic.values();
        String[] names = java.util.Arrays.stream(topics).map(topic -> topic.label(this)).toArray(String[]::new);
        showSecure(new AlertDialog.Builder(this).setTitle(R.string.support_draft).setItems(names, (dialog, which) -> {
            if (!model.work.isCurrent()) return;
            confirm(R.string.support_draft, names[which], () -> model.draft(topics[which]));
        }).create());
    }

    private void confirm(int title, String message, Runnable action) {
        showSecure(new AlertDialog.Builder(this).setTitle(title).setMessage(message)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(android.R.string.ok, (dialog, which) -> {
                    if (model.work.isCurrent()) action.run();
                }).create());
    }

    /** T79: one of the four topics, or the user's own subject for "Something else". */
    private String title(String subject) {
        var topic = Topic.matching(subject);
        if (topic != null) return topic.label(this);
        return subject == null || subject.isEmpty() ? getString(R.string.support_tickets) : subject;
    }

    private void openChat(long ticket) {
        if (!model.work.isCurrent()) return;
        startActivity(new Intent(this, SupportChatActivity.class).putExtra(SupportChatActivity.TICKET, ticket));
    }

    private String state(String key) {
        return getString(SupportRows.stateLabel(key));
    }

    // ---- T68.3/D72 USER screen: request cards and "New support request"; a card opens the chat (T79) ----

    private boolean resumedOnce;

    @Override protected void onResume() {
        super.onResume();
        // A request sent from New support request, or a new reply, shows up when the list comes back.
        if (model != null && resumedOnce && !model.showCatalog && model.work.isCurrent() && !model.work.busy()) {
            model.load();
        }
        resumedOnce = true;
    }

    private void bindUser() {
        getWindow().setBackgroundDrawableResource(R.color.finora_surface);
        setContentView(R.layout.activity_support);
        ViewCompat.setAccessibilityHeading(findViewById(R.id.support_heading), true);
        ViewCompat.setAccessibilityHeading(findViewById(R.id.support_list_title), true);
        findViewById(R.id.support_reload).setOnClickListener(view -> model.load());
        findViewById(R.id.support_retry).setOnClickListener(view -> model.load());
        findViewById(R.id.support_new).setOnClickListener(view ->
                startActivity(new Intent(this, SupportNewActivity.class)));
    }

    private void renderUser() {
        boolean busy = model.work.busy();
        TextView status = findViewById(R.id.support_status);
        int message = busy ? R.string.records_loading : model.work.error != 0 ? model.work.error : model.notice;
        status.setText(message == 0 ? "" : getString(message));
        status.setVisibility(message == 0 ? View.GONE : View.VISIBLE);
        findViewById(R.id.support_retry).setVisibility(!busy && model.work.error != 0 ? View.VISIBLE : View.GONE);
        findViewById(R.id.support_reload).setEnabled(!busy);
        renderTickets(busy);
    }

    private void renderTickets(boolean busy) {
        LinearLayout list = findViewById(R.id.support_list);
        list.removeAllViews();
        for (var ticket : model.tickets) {
            View card = getLayoutInflater().inflate(R.layout.item_support_ticket, list, false);
            bindTicket(card, ticket);
            card.setOnClickListener(view -> openChat(ticket.id()));
            list.addView(card);
        }
        boolean empty = model.tickets.isEmpty() && !busy && model.work.error == 0;
        findViewById(R.id.support_empty).setVisibility(empty ? View.VISIBLE : View.GONE);
    }

    private void bindTicket(View card, Ticket ticket) {
        var topic = Topic.matching(ticket.subject());
        ((ImageView) card.findViewById(R.id.link_icon)).setImageResource(SupportRows.icon(topic));
        String name = title(ticket.subject());
        ((TextView) card.findViewById(R.id.link_title)).setText(name);
        ((TextView) card.findViewById(R.id.link_text)).setText(getString(R.string.support_request_number, ticket.id()));
        SupportRows.status(card.findViewById(R.id.support_ticket_status), ticket.status());
        // TalkBack reads the same one-line summary the list always used.
        card.setContentDescription(getString(R.string.support_ticket_summary, ticket.id(), name, state(ticket.status())));
    }
}
