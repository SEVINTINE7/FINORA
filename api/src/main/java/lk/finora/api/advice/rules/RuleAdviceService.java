package lk.finora.api.advice.rules;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lk.finora.api.advice.ai.AdviceItem;
import lk.finora.api.advice.ai.FactSheet;
import lk.finora.api.advice.ai.FactSheetFactory;
import lk.finora.api.analytics.MetricsService;
import lk.finora.api.score.ScoreService;

/** Server-only orchestration for T27/T30. No public endpoint or network access in this task. */
@Service
public class RuleAdviceService {
    private final MetricsService metrics;
    private final ScoreService scores;
    private final CoachingQueries coaching;
    public RuleAdviceService(MetricsService metrics, ScoreService scores, CoachingQueries coaching) {
        this.metrics = metrics; this.scores = scores; this.coaching = coaching;
    }

    @Transactional(readOnly = true)
    public FactSheet facts(Long userId, String month) {
        return facts(userId, month, null);
    }

    /** D58: goalId is the caller's own focus goal (ownership checked by the caller) or null. */
    @Transactional(readOnly = true)
    public FactSheet facts(Long userId, String month, Long goalId) {
        var score = scores.forMonth(userId, month); // validates the month before parsing below
        YearMonth period = YearMonth.parse(month);
        return FactSheetFactory.from(metrics.forMonth(userId, period), score, coaching.load(userId, period, goalId));
    }

    /**
     * T80: the coach plan for a completed month ({@code through} = its last day) or the current month's check-in
     * ({@code through} = today). goalId must already be verified as the caller's goal.
     */
    @Transactional(readOnly = true)
    public CoachPlanner.Plan plan(Long userId, String month, Long goalId, LocalDate through, boolean checkIn) {
        var score = scores.forMonth(userId, month); // validates the month before parsing below
        YearMonth period = YearMonth.parse(month);
        if (!YearMonth.from(through).equals(period)) throw new IllegalArgumentException("through must be in the month");
        var coached = FactSheetFactory.coach(metrics.forMonth(userId, period), score,
                coaching.loadV2(userId, period, goalId, through, checkIn), through, checkIn);
        return CoachPlanner.plan(coached, goalId);
    }

    @Transactional(readOnly = true)
    public List<AdviceItem> forMonth(Long userId, String month) {
        return RuleAdviceEngine.generate(facts(userId, month));
    }
}
