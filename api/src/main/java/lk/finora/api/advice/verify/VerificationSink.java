package lk.finora.api.advice.verify;

/** Stores only a bounded outcome, never rejected text. */
public interface VerificationSink {
    void record(Long userId, String month, String provider, boolean verified, AdviceVerifier.Reason reason);

    /** T80.6: one failed section (its action id) inside an accepted or rejected reply. */
    default void recordSection(Long userId, String month, String provider, String section, AdviceVerifier.Reason reason) {
        record(userId, month, provider, false, reason);
    }
}
