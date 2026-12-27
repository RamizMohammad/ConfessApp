package in.mohammad.ramiz.confess.ui.base;

import android.app.Activity;
import android.content.Intent;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.data.session.SessionManager;
import in.mohammad.ramiz.confess.ui.entry.LauncherActivity;
import in.mohammad.ramiz.confess.ui.entry.MaintenanceActivity;
import in.mohammad.ramiz.confess.ui.entry.WelcomeActivity;
import in.mohammad.ramiz.confess.ui.home.HomeActivity;
import in.mohammad.ramiz.confess.ui.unlock.UnlockActivity;

/** Where to go once we know who the user is. One place, so every entry path agrees. */
public final class Router {

    private Router() { }

    /** Signed in → unlock screen (if the account has a password lock) or home. */
    public static void toApp(Activity from) {
        Class<?> target = SessionManager.get().needsUnlock() ? UnlockActivity.class : HomeActivity.class;
        go(from, target);
    }

    public static void toWelcome(Activity from) {
        go(from, WelcomeActivity.class);
    }

    /** Server didn't answer GET /ready with a 200. */
    public static void toMaintenance(Activity from) {
        go(from, MaintenanceActivity.class);
    }

    /** @param landed the splash already stands in the next page's evening: nothing moves, it just goes on there */
    public static void toApp(Activity from, boolean landed) {
        toApp(from);
        if (landed) from.overridePendingTransition(0, 0);
    }

    public static void toWelcome(Activity from, boolean landed) {
        toWelcome(from);
        if (landed) from.overridePendingTransition(0, 0);
    }

    public static void toMaintenance(Activity from, boolean landed) {
        toMaintenance(from);
        if (landed) from.overridePendingTransition(0, 0);
    }

    /**
     * The page we leave stays on screen until the first picture of the next one is ready. For that it has to be
     * started plainly: with NEW_TASK, Android puts an empty window in the app's colour in between, and the
     * evening went dark for a quarter of a second. Only with other pages under this one is the task cleared.
     */
    private static void go(Activity from, Class<?> target) {
        Intent i = new Intent(from, target);
        if (!from.isTaskRoot()) i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        if (target == HomeActivity.class && !(from instanceof LauncherActivity)) i.putExtra(HomeActivity.EXTRA_ARRIVED, true);
        from.startActivity(i);
        // Unlocked, signed in or joined: the light comes on. Everything else (the splash, signing out) just fades.
        if (target == HomeActivity.class && !(from instanceof LauncherActivity)) {
            from.overridePendingTransition(R.anim.light_in, R.anim.light_out);
        } else {
            from.overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
        }
        from.finish();
    }
}
