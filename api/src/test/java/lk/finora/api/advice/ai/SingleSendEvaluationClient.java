package lk.finora.api.advice.ai;

import java.util.List;

/** Adapts the real provider envelope and transport to the T54 one-send policy. */
public final class SingleSendEvaluationClient implements LlmClient {
    private final JsonHttpLlmClient delegate;

    public SingleSendEvaluationClient(GeminiClient delegate) {
        this.delegate = delegate;
    }

    public SingleSendEvaluationClient(GroqClient delegate) {
        this.delegate = delegate;
    }

    @Override
    public String provider() {
        return delegate.provider();
    }

    @Override
    public Result generate(FactSheet facts, List<AdviceItem> eligibleActions) {
        return delegate.generateOnce(facts, eligibleActions);
    }
}
