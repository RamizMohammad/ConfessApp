package in.mohammad.ramiz.confess.core;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.android.installreferrer.api.InstallReferrerClient;
import com.android.installreferrer.api.InstallReferrerStateListener;
import com.android.installreferrer.api.ReferrerDetails;

/**
 * Share with friends: a friend's card links to Google Play with their code in the install referrer
 * ("utm_source=invite&…&invite=CONF-XXXXX"). On the first launch after install we ask Play for it
 * once, keep the code, and sign-up sends it (RegisterRequest.inviteCode) so the friend's "joined"
 * count goes up. Nothing else is read or kept; cleared once an account is made with it.
 */
public final class InviteReferrer {

    private static final String PREFS = "invite_referrer";
    private static final String K_ASKED = "asked";
    private static final String K_CODE = "code";

    private InviteReferrer() { }

    /** ConfessApp.onCreate: ask Play once per install (it answers in the background). */
    public static void fetchOnce(@NonNull Context context) {
        Context app = context.getApplicationContext();
        SharedPreferences p = prefs(app);
        if (p.getBoolean(K_ASKED, false)) return;
        InstallReferrerClient client;
        try {
            client = InstallReferrerClient.newBuilder(app).build();
        } catch (RuntimeException e) {
            return;
        }
        try {
            client.startConnection(new InstallReferrerStateListener() {
                @Override
                public void onInstallReferrerSetupFinished(int code) {
                    try {
                        if (code == InstallReferrerClient.InstallReferrerResponse.OK) {
                            ReferrerDetails d = client.getInstallReferrer();
                            String invite = parse(d.getInstallReferrer());
                            SharedPreferences.Editor e = p.edit().putBoolean(K_ASKED, true);
                            if (invite != null) e.putString(K_CODE, invite);
                            e.apply();
                        } else if (code == InstallReferrerClient.InstallReferrerResponse.FEATURE_NOT_SUPPORTED) {
                            p.edit().putBoolean(K_ASKED, true).apply();      // not from Play: never will be
                        }                                                    // unavailable: try next launch
                    } catch (Exception ignored) {
                    } finally {
                        try { client.endConnection(); } catch (Exception ignored) { }
                    }
                }

                @Override
                public void onInstallReferrerServiceDisconnected() { }
            });
        } catch (RuntimeException ignored) { }
    }

    /** "…&invite=CONF-7KX2Q&…" → "CONF-7KX2Q" (the server re-checks it). */
    @Nullable
    static String parse(@Nullable String referrer) {
        if (referrer == null || referrer.isEmpty()) return null;
        try {
            String v = Uri.parse("https://x/?" + referrer).getQueryParameter("invite");
            if (v == null) return null;
            v = v.trim();
            return v.matches("[A-Za-z0-9-]{4,16}") ? v : null;
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** The code this install came with, until an account is made with it. */
    @Nullable
    public static String pending(@NonNull Context context) {
        return prefs(context).getString(K_CODE, null);
    }

    public static void used(@NonNull Context context) {
        prefs(context).edit().remove(K_CODE).apply();
    }

    @NonNull
    private static SharedPreferences prefs(@NonNull Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
