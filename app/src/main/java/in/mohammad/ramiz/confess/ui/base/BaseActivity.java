package in.mohammad.ramiz.confess.ui.base;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.WindowManager;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.LockPrefs;
import in.mohammad.ramiz.confess.data.session.SessionEvents;
import in.mohammad.ramiz.confess.data.session.SessionManager;
import in.mohammad.ramiz.confess.ui.entry.LauncherActivity;
import in.mohammad.ramiz.confess.ui.unlock.UnlockActivity;
import in.mohammad.ramiz.confess.data.theme.ThemeTokens;
import in.mohammad.ramiz.confess.ui.theme.Recolor;
import in.mohammad.ramiz.confess.ui.theme.ThemeContext;
import in.mohammad.ramiz.confess.ui.theme.ThemeInflaterFactory;
import in.mohammad.ramiz.confess.ui.util.EdgeInsets;

/**
 * Every screen extends this: edge-to-edge dark bars, and — for screens that
 * need a session — a jump back to the launcher when the server says the
 * session has ended (401).
 *
 * Live themes (data/theme): colours and a few texts follow the theme that's live when the screen
 * is created — set in code through {@link ThemeContext}, set in XML through
 * {@link ThemeInflaterFactory}. A screen keeps the look it opened with; screens that return
 * {@link #recreateOnThemeChange()} true redraw when they come back after the theme changed.
 */
public abstract class BaseActivity extends AppCompatActivity {

    /** The theme this screen was drawn with ("" = built-in). */
    private String themeStamp = "";
    /** Whether it was drawn super dark (a change redraws every screen when it comes back, not only Home). */
    private boolean drawnSuperDark;

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(ThemeContext.wrap(newBase));
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        ThemeInflaterFactory.install(this);         // before super: AppCompat keeps a factory that's already there
        themeStamp = ThemeTokens.stamp();
        drawnSuperDark = ThemeTokens.superDark();
        super.onCreate(savedInstanceState);
        Recolor.drawable(getWindow().getDecorView().getBackground() == null ? null
                : getWindow().getDecorView().getBackground().mutate());
        EdgeInsets.edgeToEdge(this);
        ThemeSwitch.attach(this);                   // mid super-dark switch: the night-sky scene finishes over this one
        applySecureFlag();                          // before the first frame (recents thumbnail)
        if (requiresSession()) {
            SessionEvents.expiredEvents().observe(this, event -> {
                if (event != null && event.consume() != null) {
                    Toast.makeText(this, R.string.error_session, Toast.LENGTH_LONG).show();
                    Intent i = new Intent(this, LauncherActivity.class)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                    startActivity(i);
                }
            });
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        applySecureFlag();
        in.mohammad.ramiz.confess.ui.feed.UndoDelete.resumed(this, toastBar());     // deleted on the page before
    }

    /** What a toast sits on top of here (Home: the bottom bar). */
    @Nullable
    public android.view.View toastBar() {
        return null;
    }

    /** Settings → Private screen. Re-applied on resume so a change reaches every open screen. */
    protected void applySecureFlag() {
        if (LockPrefs.secureScreen(this)) {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        } else {
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);
        }
    }

    @Override
    protected void onRestart() {
        super.onRestart();
        if (drawnSuperDark != ThemeTokens.superDark()) recreate();               // the reader switched it
        else if (recreateOnThemeChange() && !themeStamp.equals(ThemeTokens.stamp())) recreate();
    }

    /** Home returns true: back in front after a theme started / ended, it redraws with the new look. */
    protected boolean recreateOnThemeChange() {
        return false;
    }

    @Override
    protected void onStart() {
        super.onStart();
        // Re-lock after a long background (AppLock): cover this screen with the unlock screen.
        if (requiresSession() && !(this instanceof UnlockActivity) && SessionManager.get().needsUnlock()) {
            startActivity(new Intent(this, UnlockActivity.class)
                    .putExtra(UnlockActivity.EXTRA_RELOCK, true)
                    .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT));
            overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
        }
    }

    /** Screens shown before sign-in (welcome, guidelines, onboarding) return false. */
    protected boolean requiresSession() {
        return true;
    }
}
