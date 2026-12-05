package lk.finora.app.ui.advice;

import androidx.lifecycle.ViewModel;

import java.time.LocalDate;
import java.time.ZoneId;

import lk.finora.app.data.repo.AccountRepository;
import lk.finora.app.data.repo.MonthlyRepository;
import lk.finora.app.ui.accounts.AccountListViewModel.Work;

/**
 * T80.9/D87 Home pop-up "Your November advice is ready": asked once per Home screen; the server decides (once per
 * user and month, only when last month has records) and is told as soon as the pop-up is shown.
 */
public final class AdviceNoticeModel extends ViewModel {
    final Work work = new Work(() -> { pending = null; });
    private final MonthlyRepository repository = work.requests == null ? null : new MonthlyRepository(work.requests);
    private boolean asked;
    /** The month to announce (yyyy-MM), until the pop-up has been shown. */
    private String pending;

    public Work work() { return work; }

    /** Asks the server once; a failure just means no pop-up this time. */
    public void check() {
        if (asked || repository == null || work.busy()) return;
        asked = true;
        work.run(repository::notice, response -> AccountRepository.read(response, MonthlyRepository.Notice.class),
                notice -> pending = AdviceRules.showNotice(notice, LocalDate.now(ZoneId.of("Asia/Colombo")))
                        ? notice.month() : null, false, ignored -> work.error = 0);
    }

    /** The month to show now, or null. Taking it marks it shown on the server. */
    public String take() {
        String month = pending;
        if (month == null || work.busy()) return null;
        pending = null;
        markShown(month);
        return month;
    }

    /** Opening last month's advice from the push counts as seeing the notice. */
    public void markShown(String month) {
        asked = true;
        if (repository == null || work.busy()) return;
        work.run(() -> repository.noticeShown(month), Work::empty, ignored -> {}, false, ignored -> work.error = 0);
    }

    @Override protected void onCleared() { work.close(); }
}
