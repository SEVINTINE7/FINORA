package lk.finora.api.advice.rules;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Date;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import lk.finora.api.advice.ai.CoachingInputs;
import lk.finora.api.advice.ai.CoachingInputs.Bucket;

/** Aggregate-only reads for D58 coaching. Every query is scoped to the caller's user id. */
@Repository
public class CoachingQueries {
    private static final BigDecimal THREE = new BigDecimal("3");
    private final JdbcTemplate jdbc;

    public CoachingQueries(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    public CoachingInputs load(long userId, YearMonth month, Long goalId) {
        LocalDate from = month.atDay(1);
        LocalDate to = month.atEndOfMonth();
        LocalDate priorFrom = month.minusMonths(3).atDay(1);
        LocalDate priorTo = from.minusDays(1);
        // Custom category names can hold personal text, so they are grouped as "Other want" / "Other need".
        List<Row> rows = jdbc.query("""
                SELECT x.label, x.kind,
                       SUM(CASE WHEN x.txn_date BETWEEN ? AND ? THEN x.amount ELSE 0 END) AS spend,
                       SUM(CASE WHEN x.txn_date BETWEEN ? AND ? THEN x.amount ELSE 0 END) AS prior
                FROM (SELECT CASE
                                  WHEN c.user_id IS NULL AND c.need_or_want = 'WANT'
                                       AND BINARY c.name IN ('Food delivery','Shopping','Entertainment') THEN c.name
                                  WHEN c.user_id IS NULL AND c.need_or_want = 'NEED'
                                       AND BINARY c.name IN ('Food','Transport','Rent','Utilities','Mobile/Internet',
                                                            'Health','Education','Loan payment') THEN c.name
                                  WHEN c.need_or_want = 'WANT' THEN 'Other want' ELSE 'Other need' END AS label,
                             c.need_or_want AS kind, t.txn_date, t.amount
                      FROM transactions t JOIN categories c ON c.id = t.category_id
                      WHERE t.user_id = ? AND t.type = 'EXPENSE' AND c.need_or_want IS NOT NULL
                        AND t.txn_date BETWEEN ? AND ?) x
                GROUP BY x.label, x.kind
                """, (rs, n) -> new Row(rs.getString("label"), rs.getString("kind"),
                rs.getBigDecimal("spend").setScale(2, RoundingMode.UNNECESSARY),
                rs.getBigDecimal("prior").setScale(2, RoundingMode.UNNECESSARY)),
                Date.valueOf(from), Date.valueOf(to), Date.valueOf(priorFrom), Date.valueOf(priorTo),
                userId, Date.valueOf(priorFrom), Date.valueOf(to));
        List<Bucket> wants = top(rows, "WANT", 3);
        List<Bucket> needs = top(rows, "NEED", 2);

        BigDecimal[] timing = jdbc.queryForObject("""
                SELECT COALESCE(SUM(CASE WHEN DAY(t.txn_date) <= 10 THEN t.amount END), 0) AS early,
                       COALESCE(SUM(CASE WHEN DAY(t.txn_date) BETWEEN 11 AND 20 THEN t.amount END), 0) AS middle,
                       COALESCE(SUM(CASE WHEN DAY(t.txn_date) >= 21 THEN t.amount END), 0) AS late
                FROM transactions t LEFT JOIN categories c ON c.id = t.category_id
                WHERE t.user_id = ? AND t.type = 'EXPENSE' AND t.txn_date BETWEEN ? AND ?
                  AND NOT (c.id IS NOT NULL AND c.user_id IS NULL AND c.semantic_code <=> 'SAVINGS')
                """, (rs, n) -> new BigDecimal[] {money(rs.getBigDecimal("early")), money(rs.getBigDecimal("middle")),
                money(rs.getBigDecimal("late"))}, userId, Date.valueOf(from), Date.valueOf(to));

        CoachingInputs.Goal goal = goalId == null ? null : jdbc.query("""
                SELECT g.target_amount, g.target_date,
                       COALESCE((SELECT SUM(amount) FROM goal_contributions WHERE goal_id = g.id AND contrib_date <= ?), 0) AS saved,
                       COALESCE((SELECT SUM(amount) FROM goal_contributions WHERE goal_id = g.id
                                 AND contrib_date BETWEEN ? AND ?), 0) AS recent
                FROM goals g WHERE g.id = ? AND g.user_id = ?
                """, (rs, n) -> new CoachingInputs.Goal(money(rs.getBigDecimal("target_amount")),
                money(rs.getBigDecimal("saved")), money(rs.getBigDecimal("recent")),
                rs.getDate("target_date") == null ? null : rs.getDate("target_date").toLocalDate()),
                Date.valueOf(to), Date.valueOf(month.minusMonths(2).atDay(1)), Date.valueOf(to), goalId, userId)
                .stream().findFirst().orElse(null);
        return new CoachingInputs(wants, needs, timing[0], timing[1], timing[2], goal);
    }

    /**
     * T80: aggregates for the period from the 1st to {@code through}. History months are the three months before
     * with at least ten transactions; their amounts cover the same days (1 to the cut-off day) unless "full".
     */
    public CoachingInputs loadV2(long userId, YearMonth month, Long goalId, LocalDate through, boolean checkIn) {
        LocalDate from = month.atDay(1);
        LocalDate to = through;
        int cutoff = checkIn ? through.getDayOfMonth() : 31;
        LocalDate priorFrom = month.minusMonths(3).atDay(1);
        LocalDate priorTo = from.minusDays(1);

        int[] counts = jdbc.queryForObject("""
                SELECT COUNT(*) AS n, COUNT(DISTINCT txn_date) AS d FROM transactions
                WHERE user_id = ? AND txn_date BETWEEN ? AND ?
                """, (rs, n) -> new int[] {rs.getInt("n"), rs.getInt("d")}, userId, Date.valueOf(from), Date.valueOf(to));
        List<String> history = jdbc.query("""
                SELECT DATE_FORMAT(txn_date, '%Y-%m') AS ym FROM transactions
                WHERE user_id = ? AND txn_date BETWEEN ? AND ?
                GROUP BY DATE_FORMAT(txn_date, '%Y-%m') HAVING COUNT(*) >= 10 ORDER BY ym
                """, (rs, n) -> rs.getString("ym"), userId, Date.valueOf(priorFrom), Date.valueOf(priorTo));

        // Per label and month: spend up to the cut-off day and the full month. Custom names stay grouped.
        List<MonthRow> rows = jdbc.query("""
                SELECT x.label, x.kind, x.ym, MAX(x.builtin_id) AS builtin_id,
                       SUM(CASE WHEN DAY(x.txn_date) <= ? THEN x.amount ELSE 0 END) AS to_day,
                       SUM(x.amount) AS full_month
                FROM (SELECT CASE
                                  WHEN c.user_id IS NULL AND c.need_or_want = 'WANT'
                                       AND BINARY c.name IN ('Food delivery','Shopping','Entertainment') THEN c.name
                                  WHEN c.user_id IS NULL AND c.need_or_want = 'NEED'
                                       AND BINARY c.name IN ('Food','Transport','Rent','Utilities','Mobile/Internet',
                                                            'Health','Education','Loan payment') THEN c.name
                                  WHEN c.need_or_want = 'WANT' THEN 'Other want' ELSE 'Other need' END AS label,
                             CASE WHEN c.user_id IS NULL THEN c.id END AS builtin_id,
                             c.need_or_want AS kind, DATE_FORMAT(t.txn_date, '%Y-%m') AS ym, t.txn_date, t.amount
                      FROM transactions t JOIN categories c ON c.id = t.category_id
                      WHERE t.user_id = ? AND t.type = 'EXPENSE' AND c.need_or_want IS NOT NULL
                        AND (t.txn_date BETWEEN ? AND ? OR t.txn_date BETWEEN ? AND ?)) x
                GROUP BY x.label, x.kind, x.ym
                """, (rs, n) -> new MonthRow(rs.getString("label"), rs.getString("kind"), rs.getString("ym"),
                rs.getObject("builtin_id", Long.class), money(rs.getBigDecimal("to_day")),
                money(rs.getBigDecimal("full_month"))),
                cutoff, userId, Date.valueOf(from), Date.valueOf(to), Date.valueOf(priorFrom), Date.valueOf(priorTo));

        String current = month.toString();
        Map<String, BucketBuilder> buckets = new HashMap<>();
        for (MonthRow r : rows) {
            BucketBuilder b = buckets.computeIfAbsent(r.kind + "|" + r.label, k -> new BucketBuilder(r.label, r.kind));
            if (current.equals(r.ym)) b.spend = b.spend.add(r.toDay);
            else if (history.contains(r.ym)) {
                b.toDay.merge(r.ym, r.toDay, BigDecimal::add);
                b.full.merge(r.ym, r.full, BigDecimal::add);
            }
            // Only a named built-in category can get a budget button; the "Other" groups never do.
            if (r.builtinId != null && !r.label.equals("Other want") && !r.label.equals("Other need")) b.id = r.builtinId;
        }
        List<BigDecimal> needsFull = new ArrayList<>();
        List<BigDecimal> needsAfter = new ArrayList<>();
        List<BigDecimal> wantsToDay = new ArrayList<>();
        for (String ym : history) {
            BigDecimal nf = ZERO, nt = ZERO, wt = ZERO;
            for (BucketBuilder b : buckets.values()) {
                if ("NEED".equals(b.kind)) {
                    nf = nf.add(b.full.getOrDefault(ym, ZERO));
                    nt = nt.add(b.toDay.getOrDefault(ym, ZERO));
                } else {
                    wt = wt.add(b.toDay.getOrDefault(ym, ZERO));
                }
            }
            needsFull.add(nf);
            needsAfter.add(nf.subtract(nt));
            wantsToDay.add(wt);
        }
        List<Bucket> wants = topV2(buckets, "WANT", 3, history);
        List<Bucket> needs = topV2(buckets, "NEED", 2, history);

        BigDecimal[] timing = jdbc.queryForObject("""
                SELECT COALESCE(SUM(CASE WHEN DAY(t.txn_date) <= 10 THEN t.amount END), 0) AS early,
                       COALESCE(SUM(CASE WHEN DAY(t.txn_date) BETWEEN 11 AND 20 THEN t.amount END), 0) AS middle,
                       COALESCE(SUM(CASE WHEN DAY(t.txn_date) >= 21 THEN t.amount END), 0) AS late
                FROM transactions t LEFT JOIN categories c ON c.id = t.category_id
                WHERE t.user_id = ? AND t.type = 'EXPENSE' AND t.txn_date BETWEEN ? AND ?
                  AND NOT (c.id IS NOT NULL AND c.user_id IS NULL AND c.semantic_code <=> 'SAVINGS')
                """, (rs, n) -> new BigDecimal[] {money(rs.getBigDecimal("early")), money(rs.getBigDecimal("middle")),
                money(rs.getBigDecimal("late"))}, userId, Date.valueOf(from), Date.valueOf(to));

        CoachingInputs.Goal goal = goalId == null ? null : jdbc.query("""
                SELECT g.target_amount, g.target_date,
                       COALESCE((SELECT SUM(amount) FROM goal_contributions WHERE goal_id = g.id AND contrib_date <= ?), 0) AS saved,
                       COALESCE((SELECT SUM(amount) FROM goal_contributions WHERE goal_id = g.id
                                 AND contrib_date BETWEEN ? AND ?), 0) AS recent
                FROM goals g WHERE g.id = ? AND g.user_id = ?
                """, (rs, n) -> new CoachingInputs.Goal(money(rs.getBigDecimal("target_amount")),
                money(rs.getBigDecimal("saved")), money(rs.getBigDecimal("recent")),
                rs.getDate("target_date") == null ? null : rs.getDate("target_date").toLocalDate()),
                Date.valueOf(to), Date.valueOf(month.minusMonths(2).atDay(1)), Date.valueOf(to), goalId, userId)
                .stream().findFirst().orElse(null);

        // Savings streak: consecutive completed months (the advice month itself only once it has ended).
        YearMonth last = checkIn ? month.minusMonths(1) : month;
        List<String> saved = jdbc.query("""
                SELECT DATE_FORMAT(t.txn_date, '%Y-%m') AS ym FROM transactions t JOIN categories c ON c.id = t.category_id
                WHERE t.user_id = ? AND t.type = 'EXPENSE' AND c.user_id IS NULL AND c.semantic_code = 'SAVINGS'
                  AND t.txn_date BETWEEN ? AND ?
                GROUP BY DATE_FORMAT(t.txn_date, '%Y-%m') HAVING SUM(t.amount) > 0
                """, (rs, n) -> rs.getString("ym"), userId, Date.valueOf(last.minusMonths(11).atDay(1)),
                Date.valueOf(last.atEndOfMonth()));
        int streak = 0;
        for (YearMonth ym = last; saved.contains(ym.toString()) && streak < 12; ym = ym.minusMonths(1)) streak++;

        return new CoachingInputs(wants, needs, timing[0], timing[1], timing[2], goal,
                new CoachingInputs.History(counts[0], counts[1], needsFull, needsAfter, wantsToDay, streak));
    }

    private static List<Bucket> topV2(Map<String, BucketBuilder> buckets, String kind, int limit, List<String> history) {
        return buckets.values().stream().filter(b -> kind.equals(b.kind) && b.spend.signum() > 0)
                .sorted(Comparator.comparing((BucketBuilder b) -> b.spend).reversed().thenComparing(b -> b.label))
                .limit(limit)
                .map(b -> {
                    if (history.isEmpty()) return new Bucket(b.label, b.spend, null, b.id, null, null);
                    BigDecimal sum = ZERO, fullSum = ZERO, lowest = null;
                    for (String ym : history) {
                        BigDecimal v = b.toDay.getOrDefault(ym, ZERO);
                        sum = sum.add(v);
                        fullSum = fullSum.add(b.full.getOrDefault(ym, ZERO));
                        lowest = lowest == null ? v : lowest.min(v);
                    }
                    BigDecimal n = BigDecimal.valueOf(history.size());
                    return new Bucket(b.label, b.spend, sum.divide(n, 2, RoundingMode.HALF_UP), b.id, lowest,
                            fullSum.divide(n, 2, RoundingMode.HALF_UP));
                })
                .toList();
    }

    private static final BigDecimal ZERO = new BigDecimal("0.00");

    private static final class BucketBuilder {
        final String label;
        final String kind;
        Long id;
        BigDecimal spend = ZERO;
        final Map<String, BigDecimal> toDay = new HashMap<>();
        final Map<String, BigDecimal> full = new HashMap<>();
        BucketBuilder(String label, String kind) { this.label = label; this.kind = kind; }
    }

    private record MonthRow(String label, String kind, String ym, Long builtinId, BigDecimal toDay, BigDecimal full) {}

    private static List<Bucket> top(List<Row> rows, String kind, int limit) {
        return rows.stream().filter(r -> kind.equals(r.kind) && r.spend.signum() > 0)
                .sorted(Comparator.comparing((Row r) -> r.spend).reversed().thenComparing(r -> r.label))
                .limit(limit)
                .map(r -> new Bucket(r.label, r.spend, r.prior.divide(THREE, 2, RoundingMode.HALF_UP)))
                .toList();
    }

    private static BigDecimal money(BigDecimal value) { return value.setScale(2, RoundingMode.HALF_UP); }

    private record Row(String label, String kind, BigDecimal spend, BigDecimal prior) {}
}
