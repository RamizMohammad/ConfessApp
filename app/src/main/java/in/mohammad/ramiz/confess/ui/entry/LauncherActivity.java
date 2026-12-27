package in.mohammad.ramiz.confess.ui.entry;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.splashscreen.SplashScreen;


import in.mohammad.ramiz.confess.BuildConfig;
import in.mohammad.ramiz.confess.R;

import in.mohammad.ramiz.confess.data.api.ApiCallback;
import in.mohammad.ramiz.confess.data.api.ApiException;
import in.mohammad.ramiz.confess.data.api.ServerStatus;
import in.mohammad.ramiz.confess.data.model.Me;
import in.mohammad.ramiz.confess.data.repo.AuthRepository;
import in.mohammad.ramiz.confess.data.repo.UserRepository;
import in.mohammad.ramiz.confess.data.security.AppSignature;
import in.mohammad.ramiz.confess.data.session.SessionManager;
import in.mohammad.ramiz.confess.databinding.ActivityLaunchBinding;
import in.mohammad.ramiz.confess.ui.auth.GoogleAuth;
import in.mohammad.ramiz.confess.core.DeepLink;
import in.mohammad.ramiz.confess.ui.base.Router;
import in.mohammad.ramiz.confess.ui.components.ConfessDialog;
import in.mohammad.ramiz.confess.ui.components.DuskView;
import in.mohammad.ramiz.confess.ui.components.SealOpening;
import in.mohammad.ramiz.confess.ui.util.Motion;

/**
 * Splash + router: the system splash (ink + the seal) stays up while we decide where to go.
 *
 *   copy not signed by us (release) → blocking notice, nothing else runs
 *   server not answering 200 on /ready → Maintenance (skipped when the phone is offline)
 *   refreshable session              → (unlock | home); the network layer refreshes tokens
 *   old-style session (older app)    → quiet Google re-sign-in to get a refreshable one
 *                                      (falls back to the current token while it's valid)
 *   no session                       → Welcome
 *
 * The splash presses the Confess seal into warm wax (splash_seal_anim). The page that opens then draws that same
 * picture over itself first and goes on from there ({@link SealOpening}): Home opens out of the seal, which falls into
 * the dock; with a password it lands on their card; the first time it rises and becomes the evening sun. Opened from a
 * push there is no opening.
 *
 * Slow start (still deciding {@link #SLOW_MS} after launch): the seal rises here, over the evening, and a card says where
 * we are: your internet first, then our server, so a slow network never looks like a frozen app
 * ({@link #showLoading}). A quick start never shows it.
 */
public class LauncherActivity extends AppCompatActivity {

    /** Set by MaintenanceActivity once the server is back, so we don't ask twice. */
    public static final String EXTRA_SERVER_OK = "server_ok";

    /** Never keep the splash longer than this, whatever the network does. */
    private static final long MAX_WAIT_MS = 8_000;

    /** Long enough for the splash's animation (splash_seal_anim, 1000 ms) to finish on a fresh launch. */
    private static final long MIN_SPLASH_MS = 1050;

    /** Still deciding this long after launch → show what we're waiting on instead of a still splash. */
    private static final long SLOW_MS = 1500;

    /** The server step says "still trying" after this long. */
    private static final long STILL_TRYING_MS = 4_000;

    /** Below this (Android's estimate of the download speed), call the connection slow. */
    private static final int SLOW_KBPS = 1_500;

    /** The card of a slow start is on screen (the system splash has gone). */
    private boolean loadingShown = false;
    /** The evening under the splash of a slow start. */
    @Nullable private ActivityLaunchBinding page;
    /** The same, while its card is up. */
    @Nullable private ActivityLaunchBinding loading;
    /** The seal is on its way up into it. */
    private boolean landing = false;
    /** The next page goes on from the splash's picture. */
    private boolean handed = false;
    private boolean serverDone = false;
    private boolean serverUp = false;

    private boolean decided = false;
    /** The splash stays up until we actually leave, so it never uncovers this empty screen. */
    private boolean leaving = false;
    private long holdSplashUntil = 0;
    private final Handler handler = new Handler(Looper.getMainLooper());
    @Nullable private CancellationSignal googleCancel;
    @Nullable private ServerStatus.Check statusCheck;
    /** Where to go once the splash has played its way out. */
    @Nullable private Destination pending;
    private boolean gone = false;

    @Override
    protected void attachBaseContext(android.content.Context newBase) {
        // Live theme colours from the first screen (data/theme).
        super.attachBaseContext(in.mohammad.ramiz.confess.ui.theme.ThemeContext.wrap(newBase));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        SplashScreen splash = SplashScreen.installSplashScreen(this);
        super.onCreate(savedInstanceState);
        in.mohammad.ramiz.confess.ui.util.EdgeInsets.edgeToEdge(this);
        splash.setKeepOnScreenCondition(() -> !leaving);
        splash.setOnExitAnimationListener(this::playOut);
        if (savedInstanceState == null) holdSplashUntil = SystemClock.uptimeMillis() + MIN_SPLASH_MS;
        DeepLink.capture(getIntent());            // tapped a push → open that confession once in

        if (!BuildConfig.DEBUG && !AppSignature.isGenuine(this)) {
            decided = true;
            leaving = true;
            showTampered();
            return;
        }

        // Ask the server first; the splash stays up meanwhile (ServerStatus times out in seconds).
        if (getIntent().getBooleanExtra(EXTRA_SERVER_OK, false) || ServerStatus.isDeviceOffline(this)) {
            route();
            return;
        }
        if (savedInstanceState == null) handler.postDelayed(this::showLoading, SLOW_MS);
        statusCheck = ServerStatus.check(up -> {
            statusCheck = null;
            if (isFinishing() || isDestroyed()) return;
            serverDone = true;
            serverUp = up;
            if (loading != null) serverStep(up);
            if (up) route();
            else finishWith(Destination.MAINTENANCE);
        });
    }

    // ── Slow start ───────────────────────────────────────────────────────

    /** Still waiting → let the splash go and show the two steps: internet, then server. */
    private void showLoading() {
        if (decided || loadingShown || isFinishing() || isDestroyed()) return;
        loadingShown = true;
        loading = evening(DuskView.SLOW);
        android.view.View card = loading.slow;
        card.setVisibility(android.view.View.VISIBLE);
        card.setAlpha(0f);
        card.setTranslationY(48 * getResources().getDisplayMetrics().density);
        card.animate().alpha(1f).translationY(0f).setStartDelay(Motion.enabled() ? 420 : 0).setDuration(360).setInterpolator(Motion.ARRIVE).start();
        leaving = true;                                   // → playOut: the seal rises over it

        // 1 · your internet (Android already knows: validated or not, and roughly how fast).
        handler.postDelayed(() -> {
            if (loading == null) return;
            loading.internetSpin.setVisibility(android.view.View.GONE);
            loading.internetIcon.setVisibility(android.view.View.VISIBLE);
            int quality = internetQuality();
            int color = quality == NET_OK ? R.color.sage : R.color.amber;
            loading.internetIcon.setImageTintList(android.content.res.ColorStateList.valueOf(
                    androidx.core.content.ContextCompat.getColor(this, color)));
            loading.internetState.setText(quality == NET_OK ? R.string.launch_internet_ok
                    : quality == NET_SLOW ? R.string.launch_internet_slow : R.string.launch_internet_unverified);

            // 2 · our server (the check has been running since launch).
            if (serverDone) {                             // answered already; still signing in
                serverStep(serverUp);
                return;
            }
            handler.postDelayed(() -> {
                if (loading != null && !serverDone) loading.serverState.setText(R.string.launch_server_still);
            }, STILL_TRYING_MS);
        }, 450);
    }

    private void serverStep(boolean up) {
        if (loading == null) return;
        loading.serverSpin.setVisibility(android.view.View.GONE);
        loading.serverIcon.setVisibility(android.view.View.VISIBLE);
        if (up) {
            loading.serverIcon.setImageTintList(android.content.res.ColorStateList.valueOf(
                    androidx.core.content.ContextCompat.getColor(this, R.color.sage)));
            loading.serverState.setText(R.string.launch_server_ok);
        }
    }

    private static final int NET_OK = 0, NET_SLOW = 1, NET_UNVERIFIED = 2;

    /** Validated by Android and not crawling → OK; slow estimate → SLOW; not validated → UNVERIFIED. */
    private int internetQuality() {
        android.net.ConnectivityManager cm = getSystemService(android.net.ConnectivityManager.class);
        android.net.Network n = cm == null ? null : cm.getActiveNetwork();
        android.net.NetworkCapabilities caps = n == null ? null : cm.getNetworkCapabilities(n);
        if (caps == null) return NET_UNVERIFIED;
        if (!caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED)) return NET_UNVERIFIED;
        int kbps = caps.getLinkDownstreamBandwidthKbps();
        return kbps > 0 && kbps < SLOW_KBPS ? NET_SLOW : NET_OK;
    }

    /** Server is fine (or we're offline): decide where the user goes. */
    private void route() {
        SessionManager session = SessionManager.get();
        if (!session.isSignedIn() && !session.needsUpgrade()) {
            session.clear();
            finishWith(Destination.WELCOME);
            return;
        }
        if (session.isRefreshable()) {
            if (!session.needsUnlock()) refreshProfileQuietly();     // the unlock page asks by itself, once it stands still
            finishWith(Destination.APP);
            return;
        }

        // Old-style session from an earlier version: upgrade with a quiet Google re-sign-in.
        handler.postDelayed(this::fallback, MAX_WAIT_MS);
        googleCancel = GoogleAuth.silent(this, new GoogleAuth.Callback() {
            @Override
            public void onIdToken(@NonNull String idToken) {
                new AuthRepository().login(idToken, new ApiCallback<Me>() {
                    @Override
                    public void onSuccess(Me me) {
                        finishWith(Destination.APP);
                    }

                    @Override
                    public void onError(ApiException error) {
                        fallback();
                    }
                });
            }

            @Override
            public void onCancelled() {
                fallback();
            }

            @Override
            public void onFailed(@NonNull String reason) {
                fallback();
            }
        });
    }

    /** Couldn't refresh: keep going if the old token still works, else start over. */
    private void fallback() {
        if (SessionManager.get().isSignedIn()) {
            finishWith(Destination.APP);
        } else {
            SessionManager.get().clear();
            finishWith(Destination.WELCOME);
        }
    }

    private void refreshProfileQuietly() {
        new UserRepository().me(new ApiCallback<Me>() {
            @Override public void onSuccess(Me data) { }    // cached by the repository
            @Override public void onError(ApiException error) { }
        });
    }

    /** Re-signed APK: no sign-in, no network — just say so and point to the real app. */
    private void showTampered() {
        ConfessDialog.with(this)
                .icon(R.drawable.ic_alert)
                .title(R.string.tampered_title)
                .body(R.string.tampered_body)
                .cancelable(false)
                .single()
                .primary(R.string.tampered_action, d -> {
                    d.dismiss();
                    try {
                        startActivity(new Intent(Intent.ACTION_VIEW,
                                Uri.parse("https://play.google.com/store/apps/details?id=" + getPackageName())));
                    } catch (Exception ignored) {
                        // no browser / store
                    }
                    finishAndRemoveTask();
                })
                .show();
    }

    private enum Destination {
        WELCOME, APP, MAINTENANCE;

        void go(@NonNull AppCompatActivity from, boolean landed) {
            switch (this) {
                case WELCOME: Router.toWelcome(from, landed); break;
                case MAINTENANCE: Router.toMaintenance(from, landed); break;
                default: Router.toApp(from, landed); break;
            }
        }

        /** How the evening stands on that page, or null for Home, which isn't in it. */
        @Nullable
        DuskView.Look look() {
            switch (this) {
                case WELCOME: return DuskView.WELCOME;
                case MAINTENANCE: return DuskView.BREAK;
                default: return SessionManager.get().needsUnlock() ? DuskView.COMING_BACK : null;
            }
        }
    }

    /** Put the evening under the splash. */
    @NonNull
    private ActivityLaunchBinding evening(@NonNull DuskView.Look at) {
        if (page != null) return page;
        ActivityLaunchBinding p = ActivityLaunchBinding.inflate(getLayoutInflater());
        page = p;
        setContentView(p.getRoot());
        p.dusk.set(at);
        int edge = ((android.view.ViewGroup.MarginLayoutParams) p.slow.getLayoutParams()).bottomMargin;
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(p.slow, (v, all) -> {
            android.view.ViewGroup.MarginLayoutParams lp = (android.view.ViewGroup.MarginLayoutParams) v.getLayoutParams();
            lp.bottomMargin = edge + all.getInsets(androidx.core.view.WindowInsetsCompat.Type.navigationBars()).bottom;
            v.setLayoutParams(lp);
            return all;
        });
        return p;
    }

    private void finishWith(Destination destination) {
        if (decided) return;
        decided = true;
        handler.removeCallbacksAndMessages(null);
        pending = destination;
        if (loadingShown) {
            // The splash is already gone: let the ✓ register for a beat, then go.
            handler.postDelayed(this::afterSlow, landing ? 1100 : 350);
            return;
        }
        long wait = Math.max(0, holdSplashUntil - SystemClock.uptimeMillis());
        handler.postDelayed(() -> {
            leaving = true;                              // → playOut, which then goes
            handler.postDelayed(this::go, 2200);         // in case the exit animation never comes
        }, wait);
    }

    /** After a slow start: the card goes down, and the evening moves on to where the next page has it. */
    private void afterSlow() {
        DuskView.Look look = pending == null ? null : pending.look();
        if (page == null || look == null || !Motion.enabled()) {
            go();
            return;
        }
        page.slow.animate().cancel();
        page.slow.animate().alpha(0f).translationY(page.slow.getHeight() * .4f).setStartDelay(0).setDuration(220).setInterpolator(Motion.LEAVE).start();
        page.dusk.go(look, 600);
        handler.postDelayed(this::go, 640);
    }

    /**
     * The splash is done. It stays as it is until the next page has drawn the same picture ({@link SealOpening}). On a
     * slow start that page is this one: the seal goes up as the sun, and the card comes.
     */
    private void playOut(@NonNull androidx.core.splashscreen.SplashScreenViewProvider provider) {
        android.view.View screen = null;
        try {
            screen = provider.getView();
        } catch (RuntimeException ignored) {
            // nothing to hand over
        }
        android.view.View icon = splashIcon(provider);
        boolean plays = Motion.enabled() && screen != null && icon != null && icon.getWidth() > 0;
        if (loadingShown && page != null) {
            if (plays) SealOpening.hand(screen, icon);
            SealOpening seal = plays ? SealOpening.take(this) : null;
            if (seal == null) {
                leaveSplash(provider);
                return;
            }
            landing = true;
            seal.sun(page.dusk, DuskView.SLOW, () -> leaveSplash(provider), () -> landing = false);
            return;
        }
        if (pending == null) {
            leaveSplash(provider);
            return;
        }
        if (plays && !DeepLink.waiting()) {
            SealOpening.hand(screen, icon);
            handed = true;
        }
        go();                                            // the splash stands there until the next page covers it
    }

    /**
     * Opened from a notification (Android 13+), the system splash often has no icon, and the
     * library's getIconView() then throws instead of returning null — that was the crash on tap.
     */
    @Nullable
    private static android.view.View splashIcon(@NonNull androidx.core.splashscreen.SplashScreenViewProvider provider) {
        try {
            return provider.getIconView();
        } catch (RuntimeException noIcon) {
            return null;
        }
    }

    private void leaveSplash(@NonNull androidx.core.splashscreen.SplashScreenViewProvider provider) {
        try {
            provider.remove();
        } catch (RuntimeException ignored) {
            // already gone
        }
        if (!loadingShown) go();                         // after a slow start, afterSlow() goes
    }

    private void go() {
        if (gone || pending == null) return;
        gone = true;
        handler.removeCallbacksAndMessages(null);
        pending.go(this, handed || page != null && pending.look() != null);
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        if (googleCancel != null) googleCancel.cancel();
        if (statusCheck != null) statusCheck.cancel();
        super.onDestroy();
    }
}
