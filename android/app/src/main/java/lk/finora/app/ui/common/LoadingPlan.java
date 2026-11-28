package lk.finora.app.ui.common;

/**
 * T73/D67 timing for the shared loading view. Nothing shows for the first 300 ms, so fast answers never flash.
 * Staged messages then advance every 2.5 s (the last one stays), and "Still working…" joins after 5 s.
 */
public final class LoadingPlan {
    public static final long SHOW_AFTER_MS = 300;
    public static final long STAGE_MS = 2_500;
    public static final long STILL_AFTER_MS = 5_000;

    private LoadingPlan() {}

    public record State(boolean visible, int stage, boolean stillWorking) {}

    /** The state {@code elapsed} ms after loading started, for a view with {@code stages} messages (at least 1). */
    public static State at(long elapsed, int stages) {
        boolean visible = elapsed >= SHOW_AFTER_MS;
        if (!visible) return new State(false, 0, false);
        int last = Math.max(1, stages) - 1;
        int stage = (int) Math.min(last, (elapsed - SHOW_AFTER_MS) / STAGE_MS);
        return new State(true, stage, elapsed >= STILL_AFTER_MS);
    }

    /** The next elapsed time after {@code elapsed} at which {@link #at} changes, or -1 when it no longer changes. */
    public static long next(long elapsed, int stages) {
        long best = -1;
        int count = Math.max(1, stages);
        for (int stage = 0; stage < count; stage++) best = earliest(best, elapsed, SHOW_AFTER_MS + stage * STAGE_MS);
        return earliest(best, elapsed, STILL_AFTER_MS);
    }

    private static long earliest(long best, long elapsed, long candidate) {
        if (candidate <= elapsed) return best;
        return best < 0 ? candidate : Math.min(best, candidate);
    }
}
