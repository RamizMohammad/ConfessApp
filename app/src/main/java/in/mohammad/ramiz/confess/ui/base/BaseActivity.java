package in.mohammad.ramiz.confess.ui.base;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.LockPrefs;
import in.mohammad.ramiz.confess.data.session.SessionEvents;
import in.mohammad.ramiz.confess.data.session.SessionManager;
import in.mohammad.ramiz.confess.ui.components.Say;
import in.mohammad.ramiz.confess.ui.entry.LauncherActivity;
import in.mohammad.ramiz.confess.ui.nav.Nav;
import in.mohammad.ramiz.confess.ui.nav.Tap;
import in.mohammad.ramiz.confess.ui.nav.Travel;
import in.mohammad.ramiz.confess.ui.nav.Unfold;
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
 *
 * How it opens and closes (design page "Changing pages"): from the side unless told otherwise
 * (Animation.Confess.Screen); {@link #arrives} for a page a face or a cover travels to, {@link #makes}
 * for a page that opens out of a button, a fade when a push or a link opened it.
 */
public abstract class BaseActivity extends AppCompatActivity {

    /** The theme this screen was drawn with ("" = built-in). */
    private String themeStamp = "";
    /** Whether it was drawn super dark (a change redraws every screen when it comes back, not only Home). */
    private boolean drawnSuperDark;
    /** The light it was drawn with (the banner editor can change it for every page). */
    private long drawnLight;

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(ThemeContext.wrap(newBase));
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        ThemeInflaterFactory.install(this);         // before super: AppCompat keeps a factory that's already there
        themeStamp = ThemeTokens.stamp();
        drawnSuperDark = ThemeTokens.superDark();
        drawnLight = ThemeTokens.pageLight();
        super.onCreate(savedInstanceState);
        Recolor.drawable(getWindow().getDecorView().getBackground() == null ? null
                : getWindow().getDecorView().getBackground().mutate());
        EdgeInsets.edgeToEdge(this);
        ThemeSwitch.attach(this);                   // mid super-dark switch: the night-sky scene finishes over this one
        applySecureFlag();                          // before the first frame (recents thumbnail)
        quiet = getIntent() != null && getIntent().getBooleanExtra(Nav.EXTRA_QUIET, false);
        if (quiet && android.os.Build.VERSION.SDK_INT >= 34) {
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, R.anim.quiet_out);
        }
        if (requiresSession()) {
            SessionEvents.expiredEvents().observe(this, event -> {
                if (event != null && event.consume() != null) {
                    Say.bad(this, R.string.error_session);
                    Intent i = new Intent(this, LauncherActivity.class)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                    startActivity(i);
                    overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
                }
            });
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        applySecureFlag();
        Tap.Row back = cameFrom;
        cameFrom = null;
        if (back != null) back.glow();
    }

    // ── Opening and closing ──────────────────────────────────────────────────

    /** Opened by a push or a link: nothing on screen to come from, so it fades both ways. */
    private boolean quiet;
    @Nullable private Travel travel;
    /** This page opens out of a button (or rises, when there was none). */
    private boolean makes, folding, away;
    @Nullable private Unfold unfold;
    /** The row that opened the page over this one. */
    @Nullable private Tap.Row cameFrom;

    /**
     * Right after setContentView, on a page a face or a cover can travel to.
     * @return what was tapped, to show at once; null when it was opened some other way
     */
    @Nullable
    protected final Travel.Carried arrives(@Nullable Bundle state, @NonNull Travel.Target target) {
        travel = Travel.land(this, state == null, target);
        return travel == null ? null : travel.carried;
    }

    /** Right after setContentView, on a page where something is made (its theme: Theme.Confess.Story). */
    protected final void makes(@Nullable Bundle state, @NonNull View root) {
        makes = true;
        Unfold u = Unfold.take();
        if (state != null || u == null) return;
        unfold = u;
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override public void handleOnBackPressed() { finish(); }
        });
        u.open(this, root);
    }

    /** It is about to leave in a way of its own: don't close back into the button. */
    protected final void leavesItsOwnWay() {
        if (unfold != null) unfold.drop();
        unfold = null;
    }

    @Override
    protected void onDestroy() {
        leavesItsOwnWay();                                  // closed some other way: the page behind comes forward again
        super.onDestroy();
    }

    /** It hands over to the page it has just opened: that one does the moving. */
    protected final void movesOn() {
        leavesItsOwnWay();
        makes = false;
    }

    /** On its way out, though the phone doesn't know it yet: a word said now belongs on the page behind (Say). */
    public final boolean leaving() {
        return away || isFinishing();
    }

    @Override
    public void finish() {
        if (folding) return;
        away = true;
        if (travel != null) {
            Travel t = travel;
            travel = null;
            if (t.back()) {
                supportFinishAfterTransition();             // comes back here when it has landed
                return;
            }
        }
        if (unfold != null) {
            Unfold u = unfold;
            unfold = null;
            if (u.close(this, () -> {
                folding = false;
                makes = false;
                finish();
                overridePendingTransition(0, 0);
            })) {
                folding = true;
                return;
            }
            u.drop();
        }
        super.finish();
        if (makes) overridePendingTransition(R.anim.stay, R.anim.slide_down_out);
        else if (quiet && android.os.Build.VERSION.SDK_INT < 34) overridePendingTransition(0, R.anim.quiet_out);
    }

    @Override
    public void startActivityForResult(@NonNull Intent intent, int requestCode, @Nullable Bundle options) {
        cameFrom = options == null ? Tap.row(this) : null;
        super.startActivityForResult(intent, requestCode, options);
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent e) {
        Tap.note(this, e);
        return super.dispatchTouchEvent(e);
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
        if (drawnSuperDark != ThemeTokens.superDark() || drawnLight != ThemeTokens.pageLight()) recreate();   // the reader switched it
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
