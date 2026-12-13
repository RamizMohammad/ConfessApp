package in.mohammad.ramiz.confess.ui.map;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/** Map moods (server 4.9): the keys the server accepts, and how the app shows them. */
public final class MapMoods {

    private MapMoods() { }

    public static final String[] KEYS = {"chai", "music", "study", "sleepy", "happy", "sad",
            "heartbroken", "lonely", "venting", "party", "love", "travel"};
    private static final String[] EMOJI = {"☕", "🎧", "📚", "😴", "😊", "🥺", "💔", "🌙", "😤", "🎉", "💛", "✈️"};
    private static final String[] LABEL = {"Chai time", "Vibing", "Studying", "Sleepy", "Happy", "Low",
            "Heartbroken", "Lonely", "Venting", "Party", "In love", "Travelling"};

    @Nullable
    public static String emoji(@Nullable String key) {
        int i = index(key);
        return i < 0 ? null : EMOJI[i];
    }

    @NonNull
    public static String label(@Nullable String key) {
        int i = index(key);
        return i < 0 ? "" : LABEL[i];
    }

    private static int index(@Nullable String key) {
        if (key == null) return -1;
        for (int i = 0; i < KEYS.length; i++) if (KEYS[i].equals(key)) return i;
        return -1;
    }
}
