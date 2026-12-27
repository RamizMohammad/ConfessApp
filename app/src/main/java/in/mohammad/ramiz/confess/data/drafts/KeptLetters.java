package in.mohammad.ramiz.confess.data.drafts;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import in.mohammad.ramiz.confess.data.security.SecureStore;

/**
 * Letters that are only for me. They never leave this phone: kept per account, encrypted with the Keystore
 * (SecureStore), left out of backups. Newest first. Gone when they're burned, with the account, or with the app.
 */
public final class KeptLetters {

    private static final Gson GSON = new Gson();
    private static volatile KeptLetters instance;

    public static final class Kept {
        public final String id, text;
        @Nullable public final String mood, letterTo;
        public final long at;

        Kept(String id, String text, @Nullable String mood, @Nullable String letterTo, long at) {
            this.id = id;
            this.text = text;
            this.mood = mood;
            this.letterTo = letterTo;
            this.at = at;
        }
    }

    private final SecureStore store;

    private KeptLetters(Context c) {
        store = new SecureStore(c.getApplicationContext(), "confess_kept_v1");
    }

    public static KeptLetters get(@NonNull Context c) {
        if (instance == null) {
            synchronized (KeptLetters.class) {
                if (instance == null) instance = new KeptLetters(c);
            }
        }
        return instance;
    }

    @NonNull
    public synchronized List<Kept> list(@Nullable String userId) {
        String json = userId == null ? null : store.get(key(userId));
        if (json == null) return new ArrayList<>();
        try {
            List<Kept> l = GSON.fromJson(json, new TypeToken<List<Kept>>() { }.getType());
            return l == null ? new ArrayList<>() : new ArrayList<>(l);
        } catch (Exception e) {
            return new ArrayList<>();
        }
    }

    /** @return false when it couldn't be put away: the words must stay where they are */
    public synchronized boolean keep(@Nullable String userId, @NonNull String text, @Nullable String mood, @Nullable String letterTo) {
        if (userId == null) return false;
        List<Kept> l = list(userId);
        l.add(0, new Kept(UUID.randomUUID().toString(), text, mood, letterTo, System.currentTimeMillis()));
        return store.put(key(userId), GSON.toJson(l));
    }

    public synchronized void burn(@Nullable String userId, @NonNull String id) {
        if (userId == null) return;
        List<Kept> l = list(userId);
        l.removeIf(k -> k.id.equals(id));
        store.put(key(userId), l.isEmpty() ? null : GSON.toJson(l));
    }

    /** Account deleted. */
    public synchronized void clearAll(@Nullable String userId) {
        if (userId != null) store.put(key(userId), null);
    }

    private static String key(String userId) {
        return "kept_" + userId;
    }
}
