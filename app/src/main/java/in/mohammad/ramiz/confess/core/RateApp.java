package in.mohammad.ramiz.confess.core;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;

import com.google.android.play.core.review.ReviewManager;
import com.google.android.play.core.review.ReviewManagerFactory;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.Random;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.ui.components.ConfessDialog;

/**
 * "Rate Confess on Google Play" — until the reader has rated, a popup once or twice a day at
 * random moments:
 *
 *   - each day picks its quota at random: 1 or 2 popups
 *   - the first may come any time in the first ~1½ h of using the app that day; after one,
 *     the next waits 3–8 h; each waits a few random seconds after Home opens, and never over
 *     another popup (fingerprint re-setup, guidelines, notifications, the update popup)
 *   - not on the day of install, and never in a run that showed "A new Confess is here"
 *   - "Rate now" → Google Play's in-app review sheet (the Play Store page if that can't open),
 *     and it never asks again. Google doesn't tell apps whether a rating was actually left, so
 *     tapping "Rate now" counts as rated.
 *
 * Settings → Rate Confess always opens the Play Store page (Play's in-app sheet can silently not
 * appear once its own quota is used, which would look broken from a button).
 */
public final class RateApp {

    private static final String PREFS = "rate_app";
    private static final long MIN = 60_000L, HOUR = 60 * MIN, DAY = 24 * HOUR;
    private static final Random RANDOM = new Random();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private RateApp() { }

    public static boolean rated(@NonNull Context c) {
        return prefs(c).getBoolean("rated", false);
    }

    /** Home's onResume: maybe the popup, a little later, if it's due. */
    public static void maybeShow(@NonNull Activity a) {
        SharedPreferences p = prefs(a);
        if (p.getBoolean("rated", false) || AppUpdates.shownThisRun()) return;
        long now = System.currentTimeMillis();
        long first = p.getLong("first_seen", 0);
        if (first == 0) {
            p.edit().putLong("first_seen", now).apply();
            return;                                                   // never on the day of install
        }
        if (now - first < DAY) return;

        String today = new SimpleDateFormat("yyyyMMdd", Locale.ROOT).format(new Date(now));
        if (!today.equals(p.getString("day", ""))) {                  // a new day: new quota, first time soon-ish
            p.edit().putString("day", today)
                    .putInt("quota", 1 + RANDOM.nextInt(2))
                    .putInt("shown", 0)
                    .putLong("next_at", now + (long) (RANDOM.nextDouble() * 90 * MIN))
                    .apply();
        }
        if (p.getInt("shown", 0) >= p.getInt("quota", 1) || now < p.getLong("next_at", 0)) return;
        long delay = 6_000L + RANDOM.nextInt(14_000);                 // 6–20 s after Home opens
        MAIN.postDelayed(() -> tryShow(a, 0), delay);
    }

    private static void tryShow(@NonNull Activity a, int tries) {
        if (a.isFinishing() || a.isDestroyed() || rated(a)) return;
        if (!a.hasWindowFocus()) {                                    // another popup is up: wait our turn
            if (tries < 20) MAIN.postDelayed(() -> tryShow(a, tries + 1), 1500);
            return;
        }
        SharedPreferences p = prefs(a);
        long now = System.currentTimeMillis();
        if (p.getInt("shown", 0) >= p.getInt("quota", 1) || now < p.getLong("next_at", 0)) return;
        p.edit().putInt("shown", p.getInt("shown", 0) + 1)
                .putLong("next_at", now + 3 * HOUR + (long) (RANDOM.nextDouble() * 5 * HOUR))
                .apply();
        ConfessDialog.with(a)
                .icon(R.drawable.ic_star)
                .title(R.string.rate_title)
                .body(R.string.rate_body)
                .primary(R.string.rate_now, d -> {
                    d.dismiss();
                    review(a);
                })
                .secondary(R.string.rate_later, null)
                .show();
    }

    /** Google Play's in-app review sheet; the Play Store page if it can't be opened. */
    public static void review(@NonNull Activity a) {
        markRated(a);
        ReviewManager m = ReviewManagerFactory.create(a);
        m.requestReviewFlow().addOnCompleteListener(task -> {
            if (a.isFinishing() || a.isDestroyed()) return;
            if (task.isSuccessful()) m.launchReviewFlow(a, task.getResult());
            else openStore(a);
        });
    }

    /** Settings → Rate Confess: the app's Play Store page. */
    public static void openStore(@NonNull Activity a) {
        markRated(a);
        String pkg = a.getPackageName();
        try {
            a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=" + pkg))
                    .setPackage("com.android.vending"));
        } catch (ActivityNotFoundException e) {
            a.startActivity(new Intent(Intent.ACTION_VIEW,
                    Uri.parse("https://play.google.com/store/apps/details?id=" + pkg)));
        }
    }

    private static void markRated(@NonNull Context c) {
        prefs(c).edit().putBoolean("rated", true).apply();
    }

    private static SharedPreferences prefs(@NonNull Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
