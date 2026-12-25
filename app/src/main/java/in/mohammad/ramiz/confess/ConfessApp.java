package in.mohammad.ramiz.confess;

import android.app.Application;
import android.content.Context;

import in.mohammad.ramiz.confess.core.AppLock;
import in.mohammad.ramiz.confess.data.session.SessionManager;

/**
 * Application class — initialises the session layer before any Activity runs.
 */
public class ConfessApp extends Application {

    private static Context appContext;

    @Override
    public void onCreate() {
        super.onCreate();
        appContext = getApplicationContext();
        in.mohammad.ramiz.confess.core.Telemetry.init(this);
        in.mohammad.ramiz.confess.ui.home.NavBar.keepStyleOnUpdate(this);
        in.mohammad.ramiz.confess.ui.hints.DoodleHints.init(this);   // which version this person updated from   // crash reports + performance (the reader's choice)
        in.mohammad.ramiz.confess.core.Analytics.init(this);   // the reader's choice before anything is sent
        in.mohammad.ramiz.confess.data.local.LocalStore.init(this);   // before the session: sign-out wipes it
        SessionManager.init(this);
        AppLock.install(this);
        in.mohammad.ramiz.confess.core.AppUpdates.install(this);
        in.mohammad.ramiz.confess.core.InviteReferrer.fetchOnce(this);   // a friend's share-card code, once per install   // inline update bar follows the screen on top
        // Live themes: the cached theme is live before the first screen; then it checks the server.
        in.mohammad.ramiz.confess.data.theme.SuperDark.init(this);      // before the theme: both are colour layers
        in.mohammad.ramiz.confess.data.theme.AppearanceRepo.init(this);
        in.mohammad.ramiz.confess.core.ShakeLock.install(this);   // shake to lock (Security)
        // Channels exist before the first push: one shown by Android while the app is closed
        // must find its channel (with sound), not fall back to a silent default.
        in.mohammad.ramiz.confess.core.push.Push.ensureChannels(this);
    }

    public static Context getAppContext() {
        return appContext;
    }
}
