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

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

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
import in.mohammad.ramiz.confess.ui.auth.GoogleAuth;
import in.mohammad.ramiz.confess.core.DeepLink;
import in.mohammad.ramiz.confess.ui.base.Router;

/**
 * Splash + router. No UI of its own: the system splash (ink + logo) stays up
 * while we decide where to go.
 *
 *   copy not signed by us (release) → blocking notice, nothing else runs
 *   server not answering 200 on /ready → Maintenance (skipped when the phone is offline)
 *   refreshable session              → (unlock | home); the network layer refreshes tokens
 *   old-style session (older app)    → quiet Google re-sign-in to get a refreshable one
 *                                      (falls back to the current token while it's valid)
 *   no session                       → Welcome
 *
 * The splash plays Letty's opening (splash_letty_anim) and, on the way out, zooms her into
 * the app ({@link #playOut}).
 *
 * Slow start (still deciding {@link #SLOW_MS} after launch): the splash cross-fades into
 * "Loading your experience" with two steps, your internet first, then our server, so a slow
 * network never looks like a frozen app ({@link #showLoading}). A quick start never shows it.
 */
public class LauncherActivity extends AppCompatActivity {

    /** Set by MaintenanceActivity once the server is back, so we don't ask twice. */
    public static final String EXTRA_SERVER_OK = "server_ok";

    /** Never keep the splash longer than this, whatever the network does. */
    private static final long MAX_WAIT_MS = 8_000;

    /** Long enough for Letty's splash animation (splash_letty_anim, 1000 ms) to finish on a fresh launch. */
    private static final long MIN_SPLASH_MS = 1050;

    /** Still deciding this long after launch → show what we're waiting on instead of a still splash. */
    private static final long SLOW_MS = 1500;

    /** The server step says "still trying" after this long. */
    private static final long STILL_TRYING_MS = 4_000;

    /** Below this (Android's estimate of the download speed), call the connection slow. */
    private static final int SLOW_KBPS = 1_500;

    /** "Loading your experience" is on screen (the system splash has gone). */
    private boolean loadingShown = false;
    @Nullable private in.mohammad.ramiz.confess.databinding.ActivityLaunchLoadingBinding loading;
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
            else finishWith(Router::toMaintenance);
        });
    }

    // ── Slow start: "Loading your experience" ─────────────────────────────

    /** Still waiting → let the splash go and show the two steps: internet, then server. */
    private void showLoading() {
        if (decided || loadingShown || isFinishing() || isDestroyed()) return;
        loadingShown = true;
        loading = in.mohammad.ramiz.confess.databinding.ActivityLaunchLoadingBinding.inflate(getLayoutInflater());
        setContentView(loading.getRoot());
        loading.getRoot().setAlpha(0f);
        loading.getRoot().animate().alpha(1f).setDuration(260).start();
        leaving = true;                                   // the splash fades out over it (playOut)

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
            loading.stepServer.animate().alpha(1f).setDuration(200).start();
            if (serverDone) {                             // answered already; still signing in
                serverStep(serverUp);
                return;
            }
            loading.serverIcon.setVisibility(android.view.View.INVISIBLE);
            loading.serverSpin.setVisibility(android.view.View.VISIBLE);
            loading.serverState.setText(R.string.launch_server_working);
            handler.postDelayed(() -> {
                if (loading != null && !serverDone) loading.serverState.setText(R.string.launch_server_still);
            }, STILL_TRYING_MS);
        }, 450);
    }

    private void serverStep(boolean up) {
        if (loading == null) return;
        loading.stepServer.setAlpha(1f);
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
            finishWith(Router::toWelcome);
            return;
        }
        if (session.isRefreshable()) {
            refreshProfileQuietly();
            finishWith(Router::toApp);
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
                        finishWith(Router::toApp);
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
            finishWith(Router::toApp);
        } else {
            SessionManager.get().clear();
            finishWith(Router::toWelcome);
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
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.tampered_title)
                .setMessage(R.string.tampered_body)
                .setCancelable(false)
                .setPositiveButton(R.string.tampered_action, (d, w) -> {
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

    private interface Destination {
        void go(AppCompatActivity from);
    }

    private void finishWith(Destination destination) {
        if (decided) return;
        decided = true;
        handler.removeCallbacksAndMessages(null);
        if (loadingShown) {
            // The splash is already gone: let the ✓ register for a beat, then go.
            pending = destination;
            handler.postDelayed(this::go, 350);
            return;
        }
        long wait = Math.max(0, holdSplashUntil - SystemClock.uptimeMillis());
        pending = destination;
        handler.postDelayed(() -> {
            leaving = true;                              // → playOut, which then goes
            handler.postDelayed(this::go, 1500);         // in case the exit animation never comes
        }, wait);
    }

    /**
     * The splash leaves: Letty dips, then zooms toward you and fades as the dark curtain lifts —
     * straight into the app (whose background is the same ink, so nothing flashes).
     */
    private void playOut(@NonNull androidx.core.splashscreen.SplashScreenViewProvider provider) {
        final android.view.View screen;
        try {
            screen = provider.getView();
        } catch (RuntimeException e) {
            leaveSplash(provider);
            return;
        }
        final android.view.View icon = splashIcon(provider);
        if (loadingShown) {                               // slow start: cross-fade into the loading screen
            screen.animate().alpha(0f).setDuration(260).withEndAction(() -> {
                try {
                    provider.remove();
                } catch (RuntimeException ignored) {
                    // already gone
                }
            }).start();
            return;
        }
        if (!android.animation.ValueAnimator.areAnimatorsEnabled() || pending == null) {
            leaveSplash(provider);
            return;
        }
        if (icon != null) {
            icon.animate().scaleX(0.9f).scaleY(0.9f).setDuration(110)
                    .setInterpolator(new android.view.animation.DecelerateInterpolator())
                    .withEndAction(() -> icon.animate().scaleX(2.6f).scaleY(2.6f).alpha(0f).setDuration(340)
                            .setInterpolator(new android.view.animation.AccelerateInterpolator(1.4f)).start())
                    .start();
        }
        screen.animate().alpha(0f).setStartDelay(220).setDuration(260)
                .withEndAction(() -> leaveSplash(provider)).start();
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
        go();
    }

    private void go() {
        if (gone || pending == null) return;
        gone = true;
        handler.removeCallbacksAndMessages(null);
        pending.go(this);                                // Router fades into the next screen
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        if (googleCancel != null) googleCancel.cancel();
        if (statusCheck != null) statusCheck.cancel();
        super.onDestroy();
    }
}
