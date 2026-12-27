package in.mohammad.ramiz.confess.ui.stories;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;

/**
 * How the stories on Home stand: as lamps on a rope from one side of the screen to the other, or simply beside each
 * other in the sky. The reader's choice, on this phone (Settings → Stories on Home, {@link StoryLookSheet}).
 */
public final class StoryLook {

    private static final String PREFS = "story_look", K_ROPE = "rope";

    private StoryLook() { }

    public static boolean rope(@NonNull Context c) {
        return prefs(c).getBoolean(K_ROPE, true);
    }

    static void setRope(@NonNull Context c, boolean on) {
        prefs(c).edit().putBoolean(K_ROPE, on).apply();
    }

    private static SharedPreferences prefs(@NonNull Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
