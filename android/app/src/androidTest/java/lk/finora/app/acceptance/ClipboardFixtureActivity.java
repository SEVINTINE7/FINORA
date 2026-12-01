package lk.finora.app.acceptance;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.os.Bundle;
import android.widget.Button;

/** Runs in the separate test APK's process and copies a fixed synthetic message. */
public final class ClipboardFixtureActivity extends Activity {
    static final String MESSAGE = "Synthetic balance-only notice\nAvailable balance LKR 9,999.99";
    static final String COPY = "Copy synthetic SMS";

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        var button = new Button(this);
        button.setText(COPY);
        button.setOnClickListener(view -> {
            getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("Synthetic fixture", MESSAGE));
            finish();
        });
        setContentView(button);
    }
}
