package lk.finora.app.ui.common;

import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.os.SystemClock;
import android.view.View;
import android.widget.TextView;

import androidx.core.view.ViewCompat;

import lk.finora.app.R;

/**
 * T73/D67 the one shared loading view (layout {@code view_loading}). Call {@link #show} on every render while work
 * is running and {@link #hide} once it ends; repeated calls keep the running timers, so renders never restart it.
 * It appears only after 300 ms, adds "Still working…" after 5 s, steps through staged messages, stays still when
 * system animations are off and lets TalkBack announce the first message once. Lists use {@link Mode#SKELETON}.
 * Messages are fixed string resources: they never contain amounts.
 */
public final class LoadingView {
    public enum Mode { INDICATOR, SKELETON }

    private final View root;
    private final View shape;
    private final View indicator;
    private final View still;
    private final TextView message;
    private final View stillWorking;
    private final View skeleton;
    private final Runnable tick = this::tick;
    private ObjectAnimator pulse;
    private int[] stages = new int[0];
    private Mode mode = Mode.INDICATOR;
    private long started = -1;
    private boolean announced;

    private LoadingView(View root) {
        this.root = root;
        shape = root.findViewById(R.id.loading_shape);
        indicator = root.findViewById(R.id.loading_indicator);
        still = root.findViewById(R.id.loading_still);
        message = root.findViewById(R.id.loading_message);
        stillWorking = root.findViewById(R.id.loading_still_working);
        skeleton = root.findViewById(R.id.loading_skeleton);
    }

    /** The loading view kept on an included {@code view_loading} root, so static helpers reuse the same timers. */
    public static LoadingView in(View root) {
        Object kept = root.getTag(R.id.loading_controller);
        if (kept instanceof LoadingView view) return view;
        var view = new LoadingView(root);
        root.setTag(R.id.loading_controller, view);
        return view;
    }

    public boolean running() { return started >= 0; }

    /** Shows (after the delay) or keeps showing; {@code messages} are shown in turn, the last one stays. */
    public void show(Mode mode, int... messages) {
        if (messages.length == 0) messages = new int[]{R.string.records_loading};
        boolean changed = this.mode != mode || !java.util.Arrays.equals(stages, messages);
        this.mode = mode;
        stages = messages.clone();
        if (!running()) {
            started = SystemClock.uptimeMillis();
            announced = false;
            ViewCompat.setAccessibilityLiveRegion(message, ViewCompat.ACCESSIBILITY_LIVE_REGION_POLITE);
            tick();
        } else if (changed) {
            root.removeCallbacks(tick);
            tick();
        }
    }

    /** Shows or hides in one call, for render methods. */
    public void set(boolean busy, Mode mode, int... messages) {
        if (busy) show(mode, messages);
        else hide();
    }

    public void hide() {
        root.removeCallbacks(tick);
        started = -1;
        stopPulse();
        root.setVisibility(View.GONE);
    }

    private void tick() {
        if (!running()) return;
        long elapsed = SystemClock.uptimeMillis() - started;
        var state = LoadingPlan.at(elapsed, stages.length);
        if (state.visible()) render(state);
        else root.setVisibility(View.GONE);
        long next = LoadingPlan.next(elapsed, stages.length);
        if (next >= 0) root.postDelayed(tick, next - elapsed);
    }

    private void render(LoadingPlan.State state) {
        boolean moving = ValueAnimator.areAnimatorsEnabled();
        boolean list = mode == Mode.SKELETON;
        shape.setVisibility(list ? View.GONE : View.VISIBLE);
        indicator.setVisibility(!list && moving ? View.VISIBLE : View.GONE);
        still.setVisibility(!list && !moving ? View.VISIBLE : View.GONE);
        skeleton.setVisibility(list ? View.VISIBLE : View.GONE);
        message.setGravity(list ? android.view.Gravity.START : android.view.Gravity.CENTER_HORIZONTAL);
        stillWorking.setVisibility(state.stillWorking() ? View.VISIBLE : View.GONE);
        if (announced) {
            // TalkBack heard the first message; later stages are on screen only.
            ViewCompat.setAccessibilityLiveRegion(message, ViewCompat.ACCESSIBILITY_LIVE_REGION_NONE);
        }
        message.setText(stages[state.stage()]);
        root.setVisibility(View.VISIBLE);
        announced = true;
        if (list && moving) startPulse();
        else stopPulse();
    }

    private void startPulse() {
        if (pulse != null) return;
        pulse = ObjectAnimator.ofFloat(skeleton, View.ALPHA, 1f, 0.55f);
        pulse.setDuration(900);
        pulse.setRepeatMode(ValueAnimator.REVERSE);
        pulse.setRepeatCount(ValueAnimator.INFINITE);
        pulse.start();
    }

    private void stopPulse() {
        if (pulse != null) pulse.cancel();
        pulse = null;
        skeleton.setAlpha(1f);
    }
}
