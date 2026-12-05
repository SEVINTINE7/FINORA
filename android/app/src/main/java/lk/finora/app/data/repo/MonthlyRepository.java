package lk.finora.app.data.repo;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;

import lk.finora.app.BuildConfig;
import lk.finora.app.data.repo.AccountRepository.ProtectedRequests;
import okhttp3.Call;
import okhttp3.HttpUrl;
import okhttp3.Request;

public final class MonthlyRepository {
    private final ProtectedRequests requests;

    public MonthlyRepository(ProtectedRequests requests) { this.requests = requests; }

    static final long ADVICE_TIMEOUT_SECONDS = 65;

    private HttpUrl.Builder path(String path) {
        return requests.origin().newBuilder().addPathSegments("api/v1").addPathSegment(path);
    }

    public Call history(YearMonth from, YearMonth to) {
        return requests.call(new Request.Builder().url(path("history")
                .addQueryParameter("from", from.toString()).addQueryParameter("to", to.toString()).build()).build());
    }

    public Call advice(YearMonth month) { return advice(month, null); }

    /** D58: goalId is the user's selected focus goal, or null for advice without a goal plan. */
    public Call advice(YearMonth month, Long goalId) {
        HttpUrl.Builder url = path("advice").addQueryParameter("month", month.toString())
                .addQueryParameter("mode", BuildConfig.ADVICE_MODE);
        if (goalId != null) url.addQueryParameter("goalId", Long.toString(goalId));
        Call call = requests.call(new Request.Builder().url(url.build()).build());
        // First delivery may try two providers (each up to 2 x 15 s) before the rule fallback (D58).
        call.timeout().timeout(ADVICE_TIMEOUT_SECONDS, java.util.concurrent.TimeUnit.SECONDS);
        return call;
    }

    /** T80.9/D87: regenerates a completed month's advice (3 per month); the reply is the new Advice. */
    public Call refresh(YearMonth month, Long goalId) {
        HttpUrl.Builder url = path("advice").addPathSegment("refresh").addQueryParameter("month", month.toString())
                .addQueryParameter("mode", BuildConfig.ADVICE_MODE);
        if (goalId != null) url.addQueryParameter("goalId", Long.toString(goalId));
        Call call = requests.call(new Request.Builder().url(url.build())
                .post(okhttp3.RequestBody.create(new byte[0])).build());
        call.timeout().timeout(ADVICE_TIMEOUT_SECONDS, java.util.concurrent.TimeUnit.SECONDS);
        return call;
    }

    /** T80.9/D87: replaced versions of the month's advice for this focus goal, newest first. */
    public Call earlier(YearMonth month, Long goalId) {
        HttpUrl.Builder url = path("advice").addPathSegment("earlier").addQueryParameter("month", month.toString())
                .addQueryParameter("mode", BuildConfig.ADVICE_MODE);
        if (goalId != null) url.addQueryParameter("goalId", Long.toString(goalId));
        return requests.call(new Request.Builder().url(url.build()).build());
    }

    /** D87 Home pop-up: {month, show} for last month. */
    public Call notice() {
        return requests.call(new Request.Builder().url(path("advice").addPathSegment("notice").build()).build());
    }

    public Call noticeShown(String month) {
        return requests.call(new Request.Builder().url(path("advice").addPathSegment("notice").build())
                .post(AccountRepository.json(new NoticeShown(month))).build());
    }

    public Call rate(long id, int value) {
        return requests.call(new Request.Builder().url(path("advice").addPathSegment(Long.toString(id))
                .addPathSegment("rating").build()).post(AccountRepository.json(new Rating(value))).build());
    }

    public record Month(String month, BigDecimal income, BigDecimal expense, BigDecimal net, Integer score,
                        List<Pattern> insights, boolean refreshPending, String reconstructedAt) {}
    public record Pattern(String type, Map<String, BigDecimal> facts) {}
    /**
     * T80.1: kind is MONTHLY (completed month), CHECKIN (current month from the 15th) or NONE (checkInFrom says
     * when it arrives); dataThrough is the last date the advice read; focus is the server-chosen first item.
     * Older servers send none of these, so they may be null.
     */
    public record Advice(String month, Long id, String source, boolean verified, List<Item> items, Integer rating,
                         String kind, String dataThrough, String checkInFrom, Focus focus,
                         Integer refreshesLeft, Integer earlierCount) {
        public Advice(String month, Long id, String source, boolean verified, List<Item> items, Integer rating) {
            this(month, id, source, verified, items, rating, null, null, null, null);
        }

        public Advice(String month, Long id, String source, boolean verified, List<Item> items, Integer rating,
                      String kind, String dataThrough, String checkInFrom, Focus focus) {
            this(month, id, source, verified, items, rating, kind, dataThrough, checkInFrom, focus, null, null);
        }

        public Advice withRating(Integer value) {
            return new Advice(month, id, source, verified, items, value, kind, dataThrough, checkInFrom, focus,
                    refreshesLeft, earlierCount);
        }
    }
    /** T80.9/D87: an earlier (replaced) version; createdAt/replacedAt are UTC date-times. Read-only. */
    public record Earlier(Long id, String createdAt, String replacedAt, String source, boolean verified,
                          List<Item> items, Integer rating, String dataThrough, Focus focus) {}
    public record Notice(String month, boolean show) {}
    public record NoticeShown(String month) {}
    /** T80.5 focus card action: SET_BUDGET (categoryId) or GOAL_TRANSFER (goalId); amount is a checked fact. */
    public record Focus(String actionId, Button button) {}
    public record Button(String type, Long categoryId, Long goalId, BigDecimal amount) {}
    public record Item(String actionId, String text, List<Fact> numbers) {}
    public record Fact(String factKey, BigDecimal value, String unit, String period) {}
    public record Rating(Integer rating) {}
}
