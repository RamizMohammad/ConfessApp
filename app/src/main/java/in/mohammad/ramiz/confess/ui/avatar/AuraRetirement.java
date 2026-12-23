package in.mohammad.ramiz.confess.ui.avatar;

import android.app.Activity;

import androidx.annotation.NonNull;

import com.google.gson.JsonObject;

import java.security.SecureRandom;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.data.session.SessionManager;
import in.mohammad.ramiz.confess.data.api.ApiCallback;
import in.mohammad.ramiz.confess.data.api.ApiException;
import in.mohammad.ramiz.confess.data.model.Me;
import in.mohammad.ramiz.confess.data.repo.UserRepository;
import in.mohammad.ramiz.confess.ui.components.Aura;
import in.mohammad.ramiz.confess.ui.components.AvatarSpec;
import in.mohammad.ramiz.confess.ui.components.ConfessDialog;
import in.mohammad.ramiz.confess.ui.nav.Nav;

/**
 * Auras were retired in 6.3. The first time someone still on one opens the updated app, they get
 * a random illustrated avatar (saved to their account right away, so everyone sees it) and a
 * small note with "Keep it" / "Make it yours".
 *
 * People who haven't updated keep their aura until they do; every app still draws auras for them.
 * Nothing here runs again once the account has a designed avatar or a photo. If saving fails
 * (offline), it simply tries again on the next visit to Home.
 */
public final class AuraRetirement {

    private static boolean running;

    private AuraRetirement() { }

    /** From HomeActivity.onResume. Cheap when there's nothing to do. */
    public static void check(@NonNull Activity activity) {
        Me me = SessionManager.get().cachedMe();
        if (running || me == null || Aura.fromId(me.avatar) == null) return;
        running = true;
        String fresh = AvatarSpec.random(new SecureRandom()).encode();
        UserRepository users = new UserRepository();
        users.updateAvatar(fresh, new ApiCallback<JsonObject>() {
            @Override
            public void onSuccess(JsonObject data) {
                users.me(new ApiCallback<Me>() {                      // refresh the cached profile
                    @Override public void onSuccess(Me m) { done(activity, fresh); }
                    @Override public void onError(ApiException e) { done(activity, fresh); }
                });
            }

            @Override
            public void onError(ApiException e) {
                running = false;                                      // try again next time
            }
        });
    }

    private static void done(@NonNull Activity activity, @NonNull String avatar) {
        running = false;
        if (activity.isFinishing() || activity.isDestroyed()) return;
        ConfessDialog.with(activity)
                .avatar(avatar)
                .title(R.string.aura_retired_title)
                .body(R.string.aura_retired_body)
                .primary(R.string.aura_retired_edit, d -> {
                    d.dismiss();
                    Nav.editProfile(activity);
                })
                .secondary(R.string.aura_retired_keep, null)
                .show();
    }
}
