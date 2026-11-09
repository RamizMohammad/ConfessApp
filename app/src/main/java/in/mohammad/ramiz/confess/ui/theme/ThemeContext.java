package in.mohammad.ramiz.confess.ui.theme;

import android.content.Context;
import android.content.ContextWrapper;
import android.content.res.Resources;

import androidx.annotation.NonNull;

/**
 * Wraps a screen's (or service's) base context so its Resources follow the live theme.
 * Used from attachBaseContext in BaseActivity, LauncherActivity and PushService.
 */
public final class ThemeContext extends ContextWrapper {

    private Resources themed;

    private ThemeContext(Context base) {
        super(base);
    }

    @NonNull
    public static Context wrap(@NonNull Context base) {
        return base instanceof ThemeContext ? base : new ThemeContext(base);
    }

    @Override
    public Resources getResources() {
        if (themed == null) themed = new ThemedResources(super.getResources());
        return themed;
    }
}
