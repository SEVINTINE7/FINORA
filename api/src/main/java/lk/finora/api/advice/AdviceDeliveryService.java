package lk.finora.api.advice;

import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import lk.finora.api.advice.AdviceDeliveryRepository.Delivered;
import lk.finora.api.advice.AdviceDeliveryRepository.Kind;
import lk.finora.api.common.error.ApiException;
import lk.finora.api.security.CurrentUser;

@Service
public class AdviceDeliveryService {
    /** T80.1: the current month's check-in is available from this day (Asia/Colombo). */
    static final int CHECK_IN_DAY = 15;
    /** T80.9/D87: refreshes per user and completed month, shared across focus goals. */
    static final int REFRESH_LIMIT = 3;
    private final AdviceDeliveryRepository deliveries;
    private final AdvicePipelineService pipeline;
    private final Clock clock;

    @Autowired
    public AdviceDeliveryService(AdviceDeliveryRepository deliveries, AdvicePipelineService pipeline) {
        this(deliveries, pipeline, Clock.system(ZoneId.of("Asia/Colombo")));
    }

    /** Tests pass a fixed clock to reach the check-in and NONE cases. */
    AdviceDeliveryService(AdviceDeliveryRepository deliveries, AdvicePipelineService pipeline, Clock clock) {
        this.deliveries = deliveries;
        this.pipeline = pipeline;
        this.clock = clock;
    }

    public Delivered get(String month, String mode) {
        return get(month, mode, null);
    }

    /**
     * D58: advice is stored once per month and focus goal (null = no goal). T80.1: a completed month gets MONTHLY
     * advice; the current month gets one CHECKIN from the 15th, and NONE before it (and for future months).
     */
    public Delivered get(String month, String mode, Long goalId) {
        long owner = checked(month, mode, goalId);
        YearMonth period = YearMonth.parse(month);
        LocalDate today = today();
        YearMonth current = YearMonth.from(today);
        Kind kind;
        LocalDate through;
        if (period.isBefore(current)) {
            kind = Kind.MONTHLY;
            through = period.atEndOfMonth();
        } else if (period.equals(current) && today.getDayOfMonth() >= CHECK_IN_DAY) {
            kind = Kind.CHECKIN;
            through = today;
        } else {
            return Delivered.none(month, period.atDay(CHECK_IN_DAY));
        }
        Delivered delivered = deliveries.find(owner, month, goalId, kind)
                .orElseGet(() -> generate(owner, month, goalId, kind, through));
        return kind == Kind.MONTHLY ? withRefresh(owner, month, goalId, delivered) : delivered;
    }

    private long checked(String month, String mode, Long goalId) {
        if (month == null || !month.matches("[1-9][0-9]{3}-(0[1-9]|1[0-2])"))
            throw ApiException.badRequest("month must be YYYY-MM with a year from 1000 to 9999");
        if (!"V1".equals(mode)) throw ApiException.badRequest("mode must be V1");
        long owner = CurrentUser.id();
        if (goalId != null && (goalId < 1 || !deliveries.ownsGoal(owner, goalId))) throw ApiException.notFound("Goal not found");
        return owner;
    }

    private LocalDate today() { return LocalDate.now(clock.withZone(ZoneId.of("Asia/Colombo"))); }

    /** Only stored advice can be refreshed, so an empty reply carries no counter. */
    private Delivered withRefresh(long owner, String month, Long goalId, Delivered delivered) {
        if (delivered.id() == null) return delivered;
        return delivered.withRefresh(Math.max(0, REFRESH_LIMIT - deliveries.refreshesUsed(owner, month)),
                deliveries.earlierCount(owner, month, goalId));
    }

    /**
     * T80.9/D87: replaces a completed month's advice with newly generated advice. The current month (check-in or
     * NONE) and future months cannot be refreshed. A refresh counts only when new advice is stored; the old
     * version stays readable through {@link #earlier}.
     */
    public Delivered refresh(String month, String mode, Long goalId) {
        long owner = checked(month, mode, goalId);
        YearMonth period = YearMonth.parse(month);
        if (!period.isBefore(YearMonth.from(today())))
            throw ApiException.badRequest("Only advice for a month that has ended can be refreshed");
        var current = deliveries.find(owner, month, goalId, Kind.MONTHLY);
        // Nothing stored yet: this is the first delivery, which is free.
        if (current.isEmpty()) return get(month, mode, goalId);
        if (deliveries.refreshesUsed(owner, month) >= REFRESH_LIMIT) throw refreshLimit();
        String token = UUID.randomUUID().toString();
        if (!deliveries.claimRefresh(owner, month, goalId, token)) throw generationInProgress();
        try {
            LocalDate through = period.atEndOfMonth();
            var result = pipeline.coach(month, goalId, through, false);
            if (result.advice().isEmpty()) return withRefresh(owner, month, goalId, current.get());
            if (!("AI".equals(result.source()) && result.verified()
                    || "RULE".equals(result.source()) && !result.verified())) {
                throw new IllegalStateException("Unexpected advice verification result");
            }
            Delivered replaced = deliveries.replace(owner, month, goalId, current.get().id(), through, token, result,
                    REFRESH_LIMIT);
            return withRefresh(owner, month, goalId, replaced);
        } finally {
            deliveries.releaseGeneration(owner, month, goalId, Kind.MONTHLY, token);
        }
    }

    /** T80.9/D87: earlier (replaced) versions of a completed month's advice for this focus goal, newest first. */
    public List<AdviceDeliveryRepository.Earlier> earlier(String month, String mode, Long goalId) {
        long owner = checked(month, mode, goalId);
        return deliveries.earlier(owner, month, goalId);
    }

    /** D87 Home pop-up: last month, and whether its "advice is ready" notice should be shown now. */
    public record Notice(String month, boolean show) {}

    public Notice notice() {
        long owner = CurrentUser.id();
        YearMonth last = YearMonth.from(today()).minusMonths(1);
        boolean show = !last.toString().equals(deliveries.noticeMonth(owner))
                && deliveries.hasTransactions(owner, last.atDay(1), last.atEndOfMonth());
        return new Notice(last.toString(), show);
    }

    /** Marks the notice shown; only last month is accepted, so an old app cannot rewind it. */
    public void noticeShown(String month) {
        String last = YearMonth.from(today()).minusMonths(1).toString();
        if (!last.equals(month)) throw ApiException.badRequest("month must be last month (" + last + ")");
        deliveries.markNotice(CurrentUser.id(), month);
    }

    private Delivered generate(long owner, String month, Long goalId, Kind kind, LocalDate through) {
        String token = UUID.randomUUID().toString();
        if (!deliveries.claimGeneration(owner, month, goalId, kind, token)) {
            return deliveries.find(owner, month, goalId, kind).orElseThrow(AdviceDeliveryService::generationInProgress);
        }
        try {
            // The lease is committed before contacting a provider. No database lock spans the call.
            var result = pipeline.coach(month, goalId, through, kind == Kind.CHECKIN);
            if (result.advice().isEmpty()) {
                return deliveries.find(owner, month, goalId, kind).orElseGet(() ->
                        new Delivered(month, null, "RULE", false, List.of(), null, kind, through, null, null));
            }
            if (!("AI".equals(result.source()) && result.verified()
                    || "RULE".equals(result.source()) && !result.verified())) {
                throw new IllegalStateException("Unexpected advice verification result");
            }
            return deliveries.publish(owner, month, goalId, kind, through, token, result);
        } finally {
            deliveries.releaseGeneration(owner, month, goalId, kind, token);
        }
    }

    static ApiException refreshLimit() {
        return new ApiException("ADVICE_REFRESH_LIMIT", HttpStatus.CONFLICT,
                "All " + REFRESH_LIMIT + " refreshes for this month have been used");
    }

    static ApiException generationInProgress() {
        return new ApiException("ADVICE_PENDING", HttpStatus.SERVICE_UNAVAILABLE,
                "Advice is being prepared. Retry shortly.");
    }

    public void rate(long id, int value) {
        if (id < 1 || value < 1 || value > 5) throw ApiException.badRequest("Invalid advice ID or rating");
        deliveries.rate(CurrentUser.id(), id, value);
    }
}
