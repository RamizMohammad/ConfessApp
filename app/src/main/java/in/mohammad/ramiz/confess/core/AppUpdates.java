package in.mohammad.ramiz.confess.core;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.os.Bundle;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.material.snackbar.Snackbar;
import com.google.android.play.core.appupdate.AppUpdateInfo;
import com.google.android.play.core.appupdate.AppUpdateManager;
import com.google.android.play.core.appupdate.AppUpdateManagerFactory;
import com.google.android.play.core.appupdate.AppUpdateOptions;
import com.google.android.play.core.install.InstallState;
import com.google.android.play.core.install.InstallStateUpdatedListener;
import com.google.android.play.core.install.model.AppUpdateType;
import com.google.android.play.core.install.model.InstallStatus;
import com.google.android.play.core.install.model.UpdateAvailability;

import java.lang.ref.WeakReference;

import in.mohammad.ramiz.confess.BuildConfig;
import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.ui.components.ConfessDialog;
import in.mohammad.ramiz.confess.ui.components.Note;

/**
 * App updates through Google Play (in-app updates API), inline by default:
 *
 *   Normal update   "A new Confess is here" → Update now → Play downloads it in the background
 *                   while you keep using Confess (flexible update). A small bar shows the
 *                   download (%), then "The update is ready · Restart" on whatever screen you're on.
 *   Required update the server's minimum version (GET /ready → minVersionCode, ANDROID_MIN_VERSION_CODE)
 *                   is above this one, or the release has in-app update priority ≥ 4: a popup
 *                   without "Later" → Play's full-screen (immediate) update. Asked again every
 *                   time Home comes back until it's done.
 *
 *   {@link #maybePrompt}  Home, on open (normal updates: once per run)
 *   {@link #onHomeResume} Home, every resume: a finished download, an update left half-way, a required one
 *   {@link #checkNow}     Settings → Check for updates
 *
 * Only works for copies installed from Google Play — elsewhere Play reports nothing
 * (debug / sideloaded builds).
 */
public final class AppUpdates {

    /** Play's in-app update priority (0–5, set per release with the Play Developer API) that makes an update required. */
    private static final int REQUIRED_PRIORITY = 4;
    private static final String PREFS = "app_updates";
    private static final String K_MIN = "min_version_code";

    /** Once per app run (process): a cold start on an old version asks again. */
    private static boolean askedThisRun;
    /** RateApp stays away from a run that already showed the update popup. */
    private static boolean shownThisRun;
    /** A required-update popup is on screen (so resumes don't stack another). */
    private static boolean requiredShowing;

    @Nullable private static Context app;
    @Nullable private static AppUpdateManager manager;
    /** The screen on top, for the download / restart bar. */
    @Nullable private static WeakReference<Activity> current;
    @Nullable private static Snackbar bar;
    /** The screen {@link #bar} sits on. */
    @Nullable private static WeakReference<Activity> barOwner;
    /** A background download finished: offer Restart on every screen until it's used. */
    private static boolean downloaded;
    private static boolean listening;
    private static int lastPercent = -1;

    private AppUpdates() { }

    /** ConfessApp.onCreate: follows the screen on top, so the download bar can move with you. */
    public static void install(@NonNull Application application) {
        app = application.getApplicationContext();
        application.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override public void onActivityResumed(@NonNull Activity a) {
                current = new WeakReference<>(a);
                if (downloaded) offerRestart();
            }
            @Override public void onActivityPaused(@NonNull Activity a) {
                if (current != null && current.get() == a) current = null;   // nothing on top until the next resume
                if (barOwner != null && barOwner.get() == a) {
                    if (bar != null) bar.dismiss();
                    bar = null;
                    barOwner = null;
                }
            }
            @Override public void onActivityCreated(@NonNull Activity a, @Nullable Bundle b) { }
            @Override public void onActivityStarted(@NonNull Activity a) { }
            @Override public void onActivityStopped(@NonNull Activity a) { }
            @Override public void onActivitySaveInstanceState(@NonNull Activity a, @NonNull Bundle b) { }
            @Override public void onActivityDestroyed(@NonNull Activity a) { }
        });
    }

    /** The splash read GET /ready: the oldest version the server still accepts (0 = any). Kept for offline starts. */
    public static void setMinVersionCode(@NonNull Context c, int code) {
        c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putInt(K_MIN, Math.max(0, code)).apply();
    }

    private static int minVersionCode(@NonNull Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(K_MIN, 0);
    }

    public static boolean shownThisRun() {
        return shownThisRun;
    }

    @NonNull
    private static AppUpdateManager manager(@NonNull Context c) {
        if (manager == null) manager = AppUpdateManagerFactory.create(c.getApplicationContext());
        return manager;
    }

    /** Home, on open: an update left half-way is picked up; a new one asks once per run (required ones always). */
    public static void maybePrompt(@NonNull Activity a) {
        check(a, false);
    }

    /** Home, every resume: a finished download → Restart; an immediate update left half-way; a required one. */
    public static void onHomeResume(@NonNull Activity a) {
        check(a, true);
    }

    private static void check(@NonNull Activity a, boolean resumeOnly) {
        AppUpdateManager m = manager(a);
        m.getAppUpdateInfo().addOnSuccessListener(info -> {
            if (a.isFinishing() || a.isDestroyed()) return;
            if (info.updateAvailability() == UpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS
                    && info.isUpdateTypeAllowed(AppUpdateType.IMMEDIATE) && info.installStatus() != InstallStatus.DOWNLOADED
                    && info.installStatus() != InstallStatus.DOWNLOADING && info.installStatus() != InstallStatus.PENDING) {
                startImmediate(a, m, info);                          // left Play's update screen mid-way
                return;
            }
            if (info.installStatus() == InstallStatus.DOWNLOADED) {
                downloaded = true;                                   // a background update finished
                offerRestart();
                return;
            }
            if (info.installStatus() == InstallStatus.DOWNLOADING || info.installStatus() == InstallStatus.PENDING) {
                listen(m);                                           // downloading: show its progress
                return;
            }
            if (!available(info)) return;
            if (required(a, info)) {
                if (!requiredShowing) requiredPopup(a, m, info);
                return;
            }
            if (resumeOnly || askedThisRun) return;
            askedThisRun = true;
            shownThisRun = true;
            popup(a, m, info);
        });
    }

    /** Settings → Check for updates. {@code anchor}: where the "latest" / "not from Play" message shows. */
    public static void checkNow(@NonNull Activity a, @NonNull View anchor) {
        Note.tell(anchor, R.string.update_checking, Snackbar.LENGTH_SHORT).show();
        AppUpdateManager m = manager(a);
        m.getAppUpdateInfo()
                .addOnSuccessListener(info -> {
                    if (a.isFinishing() || a.isDestroyed()) return;
                    if (info.installStatus() == InstallStatus.DOWNLOADED) {
                        downloaded = true;
                        offerRestart();
                    } else if (info.installStatus() == InstallStatus.DOWNLOADING || info.installStatus() == InstallStatus.PENDING) {
                        listen(m);
                        Note.tell(anchor, R.string.update_downloading_start, Snackbar.LENGTH_SHORT).show();
                    } else if (available(info)) {
                        if (required(a, info)) requiredPopup(a, m, info);
                        else popup(a, m, info);
                    } else {
                        Note.tell(anchor, R.string.update_latest, Snackbar.LENGTH_SHORT).show();
                    }
                })
                .addOnFailureListener(e -> {
                    if (a.isFinishing() || a.isDestroyed()) return;
                    Note.bad(anchor, R.string.update_not_play, Snackbar.LENGTH_LONG).show();
                });
    }

    private static boolean available(@NonNull AppUpdateInfo info) {
        return info.updateAvailability() == UpdateAvailability.UPDATE_AVAILABLE
                && info.availableVersionCode() > BuildConfig.VERSION_CODE
                && (info.isUpdateTypeAllowed(AppUpdateType.IMMEDIATE) || info.isUpdateTypeAllowed(AppUpdateType.FLEXIBLE));
    }

    private static boolean required(@NonNull Context c, @NonNull AppUpdateInfo info) {
        return info.isUpdateTypeAllowed(AppUpdateType.IMMEDIATE)
                && (minVersionCode(c) > BuildConfig.VERSION_CODE || info.updatePriority() >= REQUIRED_PRIORITY);
    }

    private static void popup(@NonNull Activity a, @NonNull AppUpdateManager m, @NonNull AppUpdateInfo info) {
        ConfessDialog.with(a)
                .icon(R.drawable.ic_arrow_up)
                .title(R.string.update_title)
                .body(R.string.update_body)
                .primary(R.string.update_now, d -> {
                    d.dismiss();
                    // Inline first: download in the background while they keep using Confess.
                    if (info.isUpdateTypeAllowed(AppUpdateType.FLEXIBLE)) startFlexible(a, m, info);
                    else startImmediate(a, m, info);
                })
                .secondary(R.string.update_later, null)
                .show();
    }

    /** No "Later": this version is too old to keep using. */
    private static void requiredPopup(@NonNull Activity a, @NonNull AppUpdateManager m, @NonNull AppUpdateInfo info) {
        requiredShowing = true;
        shownThisRun = true;
        ConfessDialog.with(a)
                .icon(R.drawable.ic_arrow_up)
                .title(R.string.update_required_title)
                .body(R.string.update_required_body)
                .cancelable(false)
                .single()
                .primary(R.string.update_now, d -> {
                    d.dismiss();
                    requiredShowing = false;
                    startImmediate(a, m, info);
                })
                .show();
    }

    private static void startImmediate(@NonNull Activity a, @NonNull AppUpdateManager m, @NonNull AppUpdateInfo info) {
        try {
            m.startUpdateFlow(info, a, AppUpdateOptions.newBuilder(AppUpdateType.IMMEDIATE).build())
                    .addOnCompleteListener(t -> requiredShowing = false);   // cancelled → Home asks again on resume
        } catch (RuntimeException ignored) {
            requiredShowing = false;
        }
    }

    private static void startFlexible(@NonNull Activity a, @NonNull AppUpdateManager m, @NonNull AppUpdateInfo info) {
        listen(m);
        try {
            m.startUpdateFlow(info, a, AppUpdateOptions.newBuilder(AppUpdateType.FLEXIBLE).build())
                    .addOnSuccessListener(code -> {
                        if (code != null && code == Activity.RESULT_OK) {
                            lastPercent = -1;
                            showBar(R.string.update_downloading_start, null);
                        }
                    });
        } catch (RuntimeException ignored) { }
    }

    // ── Background download: progress, then Restart ─────────────────────

    private static final InstallStateUpdatedListener LISTENER = AppUpdates::onState;

    private static void listen(@NonNull AppUpdateManager m) {
        if (listening) return;
        listening = true;
        m.registerListener(LISTENER);
    }

    private static void stopListening() {
        if (!listening || manager == null) return;
        listening = false;
        manager.unregisterListener(LISTENER);
    }

    private static void onState(@NonNull InstallState state) {
        switch (state.installStatus()) {
            case InstallStatus.DOWNLOADING: {
                long total = state.totalBytesToDownload();
                int pct = total > 0 ? (int) (100 * state.bytesDownloaded() / total) : 0;
                if (pct / 5 != lastPercent / 5) {                     // every 5 %, not every packet
                    lastPercent = pct;
                    Context c = app;
                    if (c != null) showBar(0, c.getString(R.string.update_downloading, pct));
                }
                break;
            }
            case InstallStatus.DOWNLOADED:
                stopListening();
                downloaded = true;
                offerRestart();
                break;
            case InstallStatus.FAILED:
            case InstallStatus.CANCELED:
                stopListening();
                lastPercent = -1;
                if (bar != null) bar.dismiss();
                bar = null;
                barOwner = null;
                if (state.installStatus() == InstallStatus.FAILED) showBar(R.string.update_failed, null);
                break;
            default:
                break;
        }
    }

    private static void offerRestart() {
        Activity a = current == null ? null : current.get();
        if (a == null || a.isFinishing() || a.isDestroyed()) return;
        View root = a.findViewById(android.R.id.content);
        if (root == null) return;
        if (bar != null) bar.dismiss();
        bar = Note.ok(root, R.string.update_downloaded, Snackbar.LENGTH_INDEFINITE)
                .setAction(R.string.update_restart, v -> {
                    downloaded = false;
                    if (manager != null) manager.completeUpdate();   // Play installs and reopens Confess
                });
        barOwner = new WeakReference<>(a);
        anchor(a, bar);
        bar.show();
    }

    /** A short bar on the screen on top (text by id, or ready-made text). Updates in place while shown. */
    private static void showBar(int textRes, @Nullable CharSequence text) {
        Activity a = current == null ? null : current.get();
        if (a == null || a.isFinishing() || a.isDestroyed()) return;
        CharSequence t = text != null ? text : a.getString(textRes);
        if (bar != null && bar.isShown() && barOwner != null && barOwner.get() == a) {
            bar.setText(t);
            return;
        }
        View root = a.findViewById(android.R.id.content);
        if (root == null) return;
        bar = Note.tell(root, t, Snackbar.LENGTH_LONG);
        barOwner = new WeakReference<>(a);
        anchor(a, bar);
        bar.show();
    }

    /** Above the floating bottom bar where there is one. */
    private static void anchor(@NonNull Activity a, @NonNull Snackbar s) {
        View nav = a.findViewById(R.id.bottomBar);
        if (nav != null && nav.isShown()) s.setAnchorView(nav);
    }
}
