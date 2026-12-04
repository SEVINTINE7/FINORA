package lk.finora.api.advice;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import lk.finora.api.account.FinanceWriteLock;
import lk.finora.api.advice.ai.AdviceItem;
import lk.finora.api.advice.rules.CoachPlanner;
import lk.finora.api.common.error.ApiException;
import tools.jackson.databind.json.JsonMapper;

@Repository
public class AdviceDeliveryRepository {
    /** T80: MONTHLY (completed month), CHECKIN (current month from the 15th) or NONE (nothing yet). */
    public enum Kind { MONTHLY, CHECKIN, NONE }

    /**
     * T80.1 adds kind, dataThrough (records up to this date), checkInFrom (only for NONE) and focus. The D41/D58
     * fields are unchanged for older apps.
     */
    public record Delivered(String month, Long id, String source, boolean verified, List<AdviceItem> items,
                            Integer rating, Kind kind, LocalDate dataThrough, LocalDate checkInFrom,
                            CoachPlanner.Focus focus) {
        public Delivered(String month, Long id, String source, boolean verified, List<AdviceItem> items, Integer rating) {
            this(month, id, source, verified, items, rating, Kind.MONTHLY, null, null, null);
        }

        static Delivered none(String month, LocalDate checkInFrom) {
            return new Delivered(month, null, "RULE", false, List.of(), null, Kind.NONE, null, checkInFrom, null);
        }
    }
    private record StoredItem(String actionId, String text, List<StoredFact> numbers) {}
    private record StoredFact(String factKey, String value, String unit, String period) {}
    private final JdbcTemplate jdbc;
    private final JsonMapper json;
    private final FinanceWriteLock lock;

    public AdviceDeliveryRepository(JdbcTemplate jdbc, JsonMapper json, FinanceWriteLock lock) {
        this.jdbc = jdbc;
        this.json = json;
        this.lock = lock;
    }

    public Optional<Delivered> find(long owner, String month) { return find(owner, month, null); }

    public boolean ownsGoal(long owner, long goalId) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM goals WHERE id = ? AND user_id = ?", Integer.class, goalId, owner) == 1;
    }

    private static long key(Long goalId) { return goalId == null ? 0L : goalId; }

    public Optional<Delivered> find(long owner, String month, Long goalId) { return find(owner, month, goalId, Kind.MONTHLY); }

    public Optional<Delivered> find(long owner, String month, Long goalId, Kind kind) {
        return jdbc.query("""
                SELECT a.id, a.source, a.verified, a.body, a.data_through,
                       CAST(a.focus AS CHAR CHARACTER SET utf8mb4) AS focus, r.rating
                FROM advice a LEFT JOIN advice_ratings r ON r.advice_id = a.id AND r.user_id = a.user_id
                WHERE a.user_id = ? AND a.month = ? AND a.focus_key = ? AND a.kind = ? AND a.monthly_delivery = TRUE
                """, (row, n) -> new Delivered(month, row.getLong("id"), row.getString("source"),
                row.getBoolean("verified"), List.of(json.readValue(row.getString("body"), AdviceItem[].class)),
                row.getObject("rating", Integer.class), kind,
                row.getDate("data_through") == null ? null : row.getDate("data_through").toLocalDate(), null,
                row.getString("focus") == null ? null : json.readValue(row.getString("focus"), CoachPlanner.Focus.class)),
                owner, month, key(goalId), kind.name()).stream().findFirst();
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public boolean claimGeneration(long owner, String month, String token) { return claimGeneration(owner, month, null, token); }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public boolean claimGeneration(long owner, String month, Long goalId, String token) {
        return claimGeneration(owner, month, goalId, Kind.MONTHLY, token);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public boolean claimGeneration(long owner, String month, Long goalId, Kind kind, String token) {
        lock.acquire(owner);
        if (find(owner, month, goalId, kind).isPresent()) return false;
        jdbc.update("""
                DELETE FROM advice_generation_leases
                WHERE user_id = ? AND month = ? AND focus_key = ? AND kind = ? AND expires_at <= UTC_TIMESTAMP(6)
                """, owner, month, key(goalId), kind.name());
        return jdbc.update("""
                INSERT INTO advice_generation_leases (user_id, month, focus_key, kind, lease_token, expires_at)
                SELECT ?, ?, ?, ?, ?, UTC_TIMESTAMP(6) + INTERVAL 120 SECOND
                WHERE NOT EXISTS (
                    SELECT 1 FROM advice_generation_leases WHERE user_id = ? AND month = ? AND focus_key = ? AND kind = ?
                )
                """, owner, month, key(goalId), kind.name(), token, owner, month, key(goalId), kind.name()) == 1;
    }

    public void releaseGeneration(long owner, String month, String token) { releaseGeneration(owner, month, null, token); }

    public void releaseGeneration(long owner, String month, Long goalId, String token) {
        releaseGeneration(owner, month, goalId, Kind.MONTHLY, token);
    }

    public void releaseGeneration(long owner, String month, Long goalId, Kind kind, String token) {
        jdbc.update("""
                DELETE FROM advice_generation_leases
                WHERE user_id = ? AND month = ? AND focus_key = ? AND kind = ? AND lease_token = ?
                """, owner, month, key(goalId), kind.name(), token);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Delivered publish(long owner, String month, String token, AdvicePipelineService.Delivery candidate) {
        return publish(owner, month, null, token, candidate);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Delivered publish(long owner, String month, Long goalId, String token, AdvicePipelineService.Delivery candidate) {
        return publish(owner, month, goalId, Kind.MONTHLY, null, token, candidate);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Delivered publish(long owner, String month, Long goalId, Kind kind, LocalDate dataThrough, String token,
                             AdvicePipelineService.Delivery candidate) {
        if (kind == Kind.NONE) throw new IllegalArgumentException("NONE is never stored");
        lock.acquire(owner);
        return find(owner, month, goalId, kind).orElseGet(() -> {
            if (jdbc.update("""
                    DELETE FROM advice_generation_leases
                    WHERE user_id = ? AND month = ? AND focus_key = ? AND kind = ? AND lease_token = ?
                      AND expires_at > UTC_TIMESTAMP(6)
                    """, owner, month, key(goalId), kind.name(), token) != 1) {
                throw AdviceDeliveryService.generationInProgress();
            }
            // MySQL JSON can coerce fractional JSON numbers to binary floating point.
            var stored = candidate.advice().stream().map(item -> new StoredItem(item.actionId(), item.text(),
                    item.numbers().stream().map(fact -> new StoredFact(fact.factKey().name(),
                            fact.value().toPlainString(), fact.unit(), fact.period())).toList())).toList();
            String focus = candidate.focus() == null ? null : json.writeValueAsString(storedFocus(candidate.focus()));
            jdbc.update("""
                    INSERT INTO advice (user_id, month, source, mode, body, verified, monthly_delivery, focus_goal_id,
                                        kind, data_through, focus)
                    VALUES (?, ?, ?, 'V1', ?, ?, TRUE, ?, ?, ?, ?)
                    """, owner, month, candidate.source(), json.writeValueAsString(stored), candidate.verified(), goalId,
                    kind.name(), dataThrough == null ? null : java.sql.Date.valueOf(dataThrough), focus);
            return find(owner, month, goalId, kind).orElseThrow();
        });
    }

    /** The button amount is stored as a string for the same JSON precision reason as the items. */
    private record StoredButton(String type, Long categoryId, Long goalId, String amount) {}
    private record StoredFocus(String actionId, StoredButton button) {}

    private static StoredFocus storedFocus(CoachPlanner.Focus focus) {
        var b = focus.button();
        return new StoredFocus(focus.actionId(), b == null ? null
                : new StoredButton(b.type(), b.categoryId(), b.goalId(), b.amount().toPlainString()));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void rate(long owner, long id, int value) {
        lock.acquire(owner);
        try {
            int added = jdbc.update("""
                    INSERT INTO advice_ratings (advice_id, user_id, rating)
                    SELECT id, user_id, ? FROM advice
                    WHERE id = ? AND user_id = ? AND monthly_delivery = TRUE
                    """, value, id, owner);
            if (added == 0) throw ApiException.notFound("Advice not found");
        } catch (DuplicateKeyException e) {
            throw new ApiException("CONFLICT", HttpStatus.CONFLICT, "Advice already rated");
        }
    }
}
