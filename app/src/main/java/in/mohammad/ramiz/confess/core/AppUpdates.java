package in.mohammad.ramiz.confess.core;

import android.app.Activity;
import android.view.View;

import androidx.annotation.NonNull;

import com.google.android.material.snackbar.Snackbar;
import com.google.android.play.core.appupdate.AppUpdateInfo;
import com.google.android.play.core.appupdate.AppUpdateManager;
import com.google.android.play.core.appupdate.AppUpdateManagerFactory;
import com.google.android.play.core.appupdate.AppUpdateOptions;
import com.google.android.play.core.install.InstallStateUpdatedListener;
import com.google.android.play.core.install.model.AppUpdateType;
import com.google.android.play.core.install.model.InstallStatus;
import com.google.android.play.core.install.model.UpdateAvailability;

import in.mohammad.ramiz.confess.BuildConfig;
import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.ui.components.ConfessDialog;

/**
 * App updates through Google Play (in-app updates API):
 *
 *   {@link #maybePrompt}  Home, every time the app is opened on an old version: a Confess popup
 *                         "A new Confess is here" → Update now (Play's update screen) · Later
 *   {@link #checkNow}     Settings → Check for updates: the same, or "You're on the latest version"
 *
 * Prefers Play's full-screen (immediate) update; when Play only allows the background (flexible)
 * one, it downloads while you keep going and then offers "Restart". Only works for copies installed
 * from Google Play — elsewhere Play reports nothing (debug / sideloaded builds).
 */
public final class AppUpdates {

    /** Once per app run (process): a cold start on an old version asks again. */
    private static boolean askedThisRun;
    /** RateApp stays away from a run that already showed the update popup. */
    private static boolean shownThisRun;

    private AppUpdates() { }

    public static boolean shownThisRun() {
        return shownThisRun;
    }

    /** Home: an old version → the popup (once per run). An update left half-way is picked up again. */
    public static void maybePrompt(@NonNull Activity a) {
        AppUpdateManager m = AppUpdateManagerFactory.create(a);
        m.getAppUpdateInfo().addOnSuccessListener(info -> {
            if (a.isFinishing() || a.isDestroyed()) return;
            if (info.updateAvailability() == UpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS) {
                start(a, m, info);                                   // left the update screen mid-way
                return;
            }
            if (info.installStatus() == InstallStatus.DOWNLOADED) {
                offerRestart(a, m);                                  // a background update finished
                return;
            }
            if (askedThisRun || !available(info)) return;
            askedThisRun = true;
            shownThisRun = true;
            popup(a, m, info);
        });
    }

    /** Settings → Check for updates. {@code anchor}: where the "latest" / "not from Play" message shows. */
    public static void checkNow(@NonNull Activity a, @NonNull View anchor) {
        Snackbar.make(anchor, R.string.update_checking, Snackbar.LENGTH_SHORT).show();
        AppUpdateManager m = AppUpdateManagerFactory.create(a);
        m.getAppUpdateInfo()
                .addOnSuccessListener(info -> {
                    if (a.isFinishing() || a.isDestroyed()) return;
                    if (available(info)) popup(a, m, info);
                    else Snackbar.make(anchor, R.string.update_latest, Snackbar.LENGTH_SHORT).show();
                })
                .addOnFailureListener(e -> {
                    if (a.isFinishing() || a.isDestroyed()) return;
                    Snackbar.make(anchor, R.string.update_not_play, Snackbar.LENGTH_LONG).show();
                });
    }

    private static boolean available(@NonNull AppUpdateInfo info) {
        return info.updateAvailability() == UpdateAvailability.UPDATE_AVAILABLE
                && info.availableVersionCode() > BuildConfig.VERSION_CODE
                && (info.isUpdateTypeAllowed(AppUpdateType.IMMEDIATE) || info.isUpdateTypeAllowed(AppUpdateType.FLEXIBLE));
    }

    private static void popup(@NonNull Activity a, @NonNull AppUpdateManager m, @NonNull AppUpdateInfo info) {
        ConfessDialog.with(a)
                .icon(R.drawable.ic_arrow_up)
                .title(R.string.update_title)
                .body(R.string.update_body)
                .primary(R.string.update_now, d -> {
                    d.dismiss();
                    start(a, m, info);
                })
                .secondary(R.string.update_later, null)
                .show();
    }

    private static void start(@NonNull Activity a, @NonNull AppUpdateManager m, @NonNull AppUpdateInfo info) {
        if (info.isUpdateTypeAllowed(AppUpdateType.IMMEDIATE)) {
            m.startUpdateFlow(info, a, AppUpdateOptions.newBuilder(AppUpdateType.IMMEDIATE).build());
            return;
        }
        // Background download: tell them when it's ready to install.
        InstallStateUpdatedListener[] holder = new InstallStateUpdatedListener[1];
        holder[0] = state -> {
            if (state.installStatus() == InstallStatus.DOWNLOADED) {
                m.unregisterListener(holder[0]);
                offerRestart(a, m);
            } else if (state.installStatus() == InstallStatus.FAILED || state.installStatus() == InstallStatus.CANCELED) {
                m.unregisterListener(holder[0]);
            }
        };
        m.registerListener(holder[0]);
        m.startUpdateFlow(info, a, AppUpdateOptions.newBuilder(AppUpdateType.FLEXIBLE).build());
    }

    private static void offerRestart(@NonNull Activity a, @NonNull AppUpdateManager m) {
        if (a.isFinishing() || a.isDestroyed()) return;
        View root = a.findViewById(android.R.id.content);
        if (root == null) return;
        Snackbar.make(root, R.string.update_downloaded, Snackbar.LENGTH_INDEFINITE)
                .setAction(R.string.update_restart, v -> m.completeUpdate())
                .show();
    }
}
