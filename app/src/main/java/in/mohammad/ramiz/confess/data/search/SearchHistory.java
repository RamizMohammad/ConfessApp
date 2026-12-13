package in.mohammad.ramiz.confess.data.search;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;

import in.mohammad.ramiz.confess.data.model.Me;
import in.mohammad.ramiz.confess.data.model.UserSummary;
import in.mohammad.ramiz.confess.data.session.SessionManager;

/**
 * Recent searches, Instagram-style: people you opened from search and words you searched for,
 * newest first (up to {@link #MAX}). Kept only on this phone — a private prefs file that the app's
 * backup rules already keep out of cloud backup and device transfer — per account, and wiped on
 * sign-out. Never sent to the server.
 */
public final class SearchHistory {

    public static final String PERSON = "person", QUERY = "query", BOOK = "book", TOPIC = "topic";
    public static final int MAX = 30;
    private static final String FILE = "search_history";
    private static final Gson GSON = new Gson();

    private SearchHistory() { }

    /**
     * One recent: a person (alias · avatar · about), a search (text), a book (bookId · title · cover ·
     * alias) or a topic (mood or letters-to text · label).
     */
    public static final class Entry {
        public String kind;
        @Nullable public String alias, avatar, about, text;
        @Nullable public String bookId, title, mood, label;
        public int cover;
        public long at;

        public boolean isPerson() {
            return PERSON.equals(kind);
        }

        /** What makes two entries the same thing (so searching it again moves it up). */
        @Nullable
        private String identity() {
            switch (kind) {
                case PERSON: return alias;
                case BOOK: return bookId;
                case TOPIC: return mood != null ? "mood:" + mood : "to:" + text;
                default: return text;
            }
        }

        boolean same(@NonNull Entry o) {
            if (!kind.equals(o.kind)) return false;
            String a = identity(), b = o.identity();
            return a != null && b != null && a.toLowerCase(Locale.ROOT).equals(b.toLowerCase(Locale.ROOT));
        }
    }

    /** A book opened from search. */
    public static void addBook(@NonNull Context c, @NonNull in.mohammad.ramiz.confess.data.model.Book b) {
        if (b.bookId == null) return;
        Entry e = new Entry();
        e.kind = BOOK;
        e.bookId = b.bookId;
        e.title = b.title;
        e.cover = b.cover;
        e.alias = b.author != null ? b.author.alias : null;
        put(c, e);
    }

    /** A topic opened from search: a mood, or letters addressed to some words. */
    public static void addTopic(@NonNull Context c, @NonNull in.mohammad.ramiz.confess.data.model.SearchResult.Topic t) {
        Entry e = new Entry();
        e.kind = TOPIC;
        e.mood = t.mood;
        e.text = t.to;
        e.label = t.label;
        put(c, e);
    }

    @NonNull
    public static synchronized List<Entry> list(@NonNull Context c) {
        String raw = prefs(c).getString(key(), null);
        if (raw == null) return new ArrayList<>();
        try {
            List<Entry> out = GSON.fromJson(raw, new TypeToken<List<Entry>>() { }.getType());
            return out == null ? new ArrayList<>() : out;
        } catch (RuntimeException e) {
            return new ArrayList<>();                           // unreadable: start fresh
        }
    }

    /** Opened from search: goes (back) to the top. */
    public static void addPerson(@NonNull Context c, @NonNull UserSummary u) {
        if (u.alias == null || u.alias.isEmpty()) return;
        Entry e = new Entry();
        e.kind = PERSON;
        e.alias = u.alias;
        e.avatar = u.avatar;
        e.about = u.about;
        put(c, e);
    }

    /** Searched for (the keyboard's search key): goes (back) to the top. */
    public static void addQuery(@NonNull Context c, @NonNull String text) {
        String t = text.trim();
        if (t.isEmpty()) return;
        Entry e = new Entry();
        e.kind = QUERY;
        e.text = t;
        put(c, e);
    }

    public static synchronized void remove(@NonNull Context c, @NonNull Entry e) {
        List<Entry> list = list(c);
        for (Iterator<Entry> it = list.iterator(); it.hasNext(); ) if (it.next().same(e)) it.remove();
        save(c, list);
    }

    public static synchronized void clear(@NonNull Context c) {
        prefs(c).edit().remove(key()).apply();
    }

    /** Sign-out: every account's history on this phone. */
    public static synchronized void wipe(@NonNull Context c) {
        prefs(c).edit().clear().apply();
    }

    private static synchronized void put(@NonNull Context c, @NonNull Entry e) {
        e.at = System.currentTimeMillis();
        List<Entry> list = list(c);
        for (Iterator<Entry> it = list.iterator(); it.hasNext(); ) if (it.next().same(e)) it.remove();
        list.add(0, e);
        while (list.size() > MAX) list.remove(list.size() - 1);
        save(c, list);
    }

    private static void save(@NonNull Context c, @NonNull List<Entry> list) {
        prefs(c).edit().putString(key(), GSON.toJson(list)).apply();
    }

    /** Per account, so a second account on the phone never sees the first one's searches. */
    @NonNull
    private static String key() {
        Me me = SessionManager.get().cachedMe();
        return "h_" + (me == null || me.id == null ? "anon" : me.id);
    }

    @NonNull
    private static SharedPreferences prefs(@NonNull Context c) {
        return c.getApplicationContext().getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }
}
