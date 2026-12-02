package lk.finora.app.ui.support;

import java.io.IOException;
import androidx.lifecycle.ViewModel;
import lk.finora.app.R;
import lk.finora.app.data.repo.AccountRepository;
import lk.finora.app.data.repo.AccountRepository.HttpFailure;
import lk.finora.app.data.repo.AccountRepository.ProtectedRequests;
import lk.finora.app.data.repo.SupportRepository;
import lk.finora.app.data.repo.SupportRepository.Thread;
import lk.finora.app.ui.accounts.AccountListViewModel.Work;

/**
 * T79/D84 one support request as a chat, for the USER who sent it or the STAFF member who claimed it.
 * Send errors are kept apart from load errors so an automatic refresh never hides why a message was refused.
 */
public final class SupportChatViewModel extends ViewModel {
    private final ProtectedRequests staffRequests = ProtectedRequests.currentStaff();
    final boolean staff = staffRequests != null;
    long ticket;
    Thread thread;
    /** Why the last send failed (string resource), or 0. */
    int sendError;
    /** Set when a send succeeded, so the screen clears the text box once. */
    boolean sent;
    final Work work = new Work(staff ? staffRequests : ProtectedRequests.currentUser(), () -> {
        thread = null;
        sendError = 0;
    });
    private final SupportRepository repository = new SupportRepository(work.requests);

    void open(long id) {
        if (ticket == id && thread != null) return;
        ticket = id;
        load();
    }

    void load() {
        if (ticket < 1) return;
        work.run(() -> repository.thread(staff, ticket), response -> {
            var value = AccountRepository.read(response, Thread.class);
            if (value == null || value.id() != ticket || value.status() == null || value.messages() == null) {
                throw new IOException("Invalid support thread");
            }
            for (var message : value.messages()) {
                if (message == null || message.body() == null
                        || !("USER".equals(message.author()) || "STAFF".equals(message.author()))) {
                    throw new IOException("Invalid support message");
                }
            }
            return value;
        }, value -> thread = value, false);
    }

    void send(String text) {
        if (ticket < 1 || text.trim().isEmpty()) return;
        sendError = 0;
        work.run(() -> repository.message(staff, ticket, text.trim()), Work::empty, ignored -> {
            sent = true;
            // Load right away; the busy flag has to clear first, so post the reload.
            new android.os.Handler(android.os.Looper.getMainLooper()).post(this::load);
        }, false, failure -> sendError = sendMessage(failure));
    }

    void close() {
        if (!staff || ticket < 1) return;
        work.run(() -> repository.close(ticket), Work::empty,
                ignored -> new android.os.Handler(android.os.Looper.getMainLooper()).post(this::load), false);
    }

    boolean closed() { return thread != null && "CLOSED".equals(thread.status()); }

    /** USER: any time until closed. STAFF: only while the request is in progress. */
    boolean canWrite() {
        return thread != null && (staff ? "IN_PROGRESS".equals(thread.status()) : !closed());
    }

    static int sendMessage(Exception failure) {
        if (failure instanceof HttpFailure http) {
            if ("SENSITIVE_TEXT".equals(http.code)) return R.string.support_chat_sensitive;
            if (http.status == 409) return R.string.support_chat_full;
            if (http.status == 404) return R.string.support_chat_unavailable;
            if (http.status == 400) return R.string.support_chat_invalid;
        }
        return R.string.support_chat_failed;
    }

    @Override protected void onCleared() { work.close(); }
}
