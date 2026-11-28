package lk.finora.app.ui.common;

import android.animation.ValueAnimator;
import android.content.res.ColorStateList;
import android.graphics.drawable.Drawable;
import android.widget.TextView;

import androidx.core.view.ViewCompat;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.progressindicator.CircularProgressIndicatorSpec;
import com.google.android.material.progressindicator.IndeterminateDrawable;

/**
 * T73/D67 a progress indicator inside a button (Sign in): the button keeps its place, shows a small spinner and
 * the working text, and is disabled. With system animations off the spinner is left out and only the text changes.
 * Works for MaterialButton (as its icon) and for plain buttons (as the start drawable; the Finora theme inflates
 * {@code <Button>} as AppCompatButton).
 */
public final class LoadingButton {
    private LoadingButton() {}

    public static void set(TextView button, boolean busy, int idleText, int busyText) {
        // TalkBack hears the working text once; switching back to the idle text is not announced.
        ViewCompat.setAccessibilityLiveRegion(button, busy
                ? ViewCompat.ACCESSIBILITY_LIVE_REGION_POLITE : ViewCompat.ACCESSIBILITY_LIVE_REGION_NONE);
        button.setText(busy ? busyText : idleText);
        boolean spin = busy && ValueAnimator.areAnimatorsEnabled();
        if (spin == (current(button) != null)) return;
        if (!spin) {
            if (button instanceof MaterialButton material) material.setIcon(null);
            else button.setCompoundDrawablesRelative(null, null, null, null);
            return;
        }
        int size = Math.round(20 * button.getResources().getDisplayMetrics().density);
        var spec = new CircularProgressIndicatorSpec(button.getContext(), null, 0,
                com.google.android.material.R.style.Widget_Material3_CircularProgressIndicator_ExtraSmall);
        ColorStateList ink = button.getTextColors();
        // The button is disabled while busy, so the spinner takes the disabled text colour.
        spec.indicatorColors = new int[]{ink.getColorForState(
                new int[]{-android.R.attr.state_enabled}, ink.getDefaultColor())};
        spec.trackColor = 0;
        var spinner = IndeterminateDrawable.createCircularDrawable(button.getContext(), spec);
        spinner.setBounds(0, 0, size, size);
        if (button instanceof MaterialButton material) {
            material.setIcon(spinner);
            material.setIconTint(null);
            material.setIconSize(size);
            material.setIconGravity(MaterialButton.ICON_GRAVITY_TEXT_START);
        } else {
            button.setCompoundDrawablesRelative(spinner, null, null, null);
            button.setCompoundDrawablePadding(Math.round(10 * button.getResources().getDisplayMetrics().density));
        }
        // The drawable stays hidden until told to show; this starts its spin.
        spinner.setVisible(true, true);
    }

    private static Drawable current(TextView button) {
        Drawable drawable = button instanceof MaterialButton material ? material.getIcon()
                : button.getCompoundDrawablesRelative()[0];
        return drawable instanceof IndeterminateDrawable ? drawable : null;
    }
}
