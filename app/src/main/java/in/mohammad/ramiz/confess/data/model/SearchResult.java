package in.mohammad.ramiz.confess.data.model;

import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;

/** GET search (server 4.6): `top` fills all four lists; other types fill one and page with nextCursor. */
public class SearchResult {
    public List<UserSummary> people = new ArrayList<>();
    public List<Topic> topics = new ArrayList<>();
    public List<Book> books = new ArrayList<>();
    public List<Post> confessions = new ArrayList<>();
    @Nullable public String nextCursor;

    /** A mood the words point at ("dil" → Heartbreak), or unsent letters addressed to the words. */
    public static class Topic {
        public static final String MOOD = "mood", LETTERS = "letters";
        public String kind;
        @Nullable public String mood;
        @Nullable public String to;
        public String label;
        public int count;
    }
}
