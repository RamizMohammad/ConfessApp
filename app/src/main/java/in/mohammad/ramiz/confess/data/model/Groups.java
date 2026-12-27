package in.mohammad.ramiz.confess.data.model;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Groups in Whispers: a fire many people sit around. Everybody in one has a name and a face only for it; {@code alias}
 * is there only when somebody came in as themselves.
 */
public final class Groups {

    private Groups() { }

    /** A group as somebody outside sees it, or one of mine in the list. */
    public static class Card {
        public String id, name, line, mood;
        /** The end of its link; only for whoever is in it or came through the link. */
        @Nullable public String code, toldAt;
        public boolean open, full, inside, keeper;
        public int hours, people, awake, most;
        public List<String> faces = new ArrayList<>();
        /** In my list: messages I haven't read, and the last one. */
        @com.google.gson.annotations.SerializedName("new") public int fresh;
        @Nullable public Last last;
        @Nullable public String lastAt;

        /** What the card on the feed shows. */
        @NonNull
        public String look() {
            return name + "|" + line + "|" + mood + "|" + people + "|" + awake + "|" + faces + "|" + inside + "|" + toldAt;
        }
    }

    public static class Last {
        public boolean mine, gif;
        public String name, text, at, endsAt;
    }

    public static class Cards {
        public List<Card> groups = new ArrayList<>();
    }

    public static class Name {
        public String name, face;
    }

    public static class Names {
        public List<Name> names = new ArrayList<>();
    }

    /** From the inside. */
    public static class Whole {
        public String id, code, link, name, line, mood, me;
        public boolean open, keeper, notify, own, canTell, hidden;
        public int hours, people, awake, most;
        public List<Person> members = new ArrayList<>();

        @Nullable
        public Person mine() {
            for (Person p : members) if (p.id.equals(me)) return p;
            return null;
        }
    }

    public static class Person {
        public String id, name, face;
        @Nullable public String alias, since;
        public boolean here, keeper, awake, hidden;
    }

    /** Something said, or a line about somebody (came, left, keeper). */
    public static class Said {
        public static final String SAY = "say", CAME = "came", LEFT = "left", KEEPER = "keeper";

        public String id, who, kind, text, at, endsAt;
        public long seq;
        @Nullable public Gif gif;
        @Nullable public Quote reply;
        public Map<String, Integer> hearts = new HashMap<>();
        @Nullable public String myHeart, clientId;
        /** Only on this phone, until the server has it. */
        public transient boolean sending, failed;
        /** When this phone sent it (ms): a page asked for a moment before may not have it yet. */
        public transient long sentHere;
        private transient long at0, ends0;

        public long atMs() {
            if (at0 == 0 && at != null) at0 = in.mohammad.ramiz.confess.core.Formats.millis(at);
            return at0 == 0 ? sentHere : at0;
        }

        /** 0 while the server doesn't have it. */
        public long endsMs() {
            if (ends0 == 0 && endsAt != null) ends0 = in.mohammad.ramiz.confess.core.Formats.millis(endsAt);
            return ends0;
        }

        public boolean say() { return SAY.equals(kind); }

        /** The same words before and after the server has them. */
        @NonNull
        public String key() { return clientId != null ? clientId : id; }
    }

    /** What was answered; without {@code who} it's gone. */
    public static class Quote {
        public String id;
        @Nullable public String who, text;
        public boolean gif;
    }

    public static class Page {
        public List<Said> messages = new ArrayList<>();
        public Map<String, Person> people = new HashMap<>();
        public boolean more;
        public String me, name, mood;
        public int count, awake, hours;
    }

    public static class Sent {
        public String id, at, endsAt;
        public long seq;
    }

    public static class Ticket {
        public String ticket, path;
    }

    // ── What goes out ────────────────────────────────────────────────────────

    /** As whom I come in. */
    public static class AsWhom {
        public boolean own;
        public String maskName = "", face = "";
        @Nullable public String code;
    }

    public static class Start extends AsWhom {
        public String name, line, mood;
        public boolean open;
        public int hours = 24;
    }

    public static class Say {
        public String clientId, text;
        @Nullable public GifOut gif;
        @Nullable public String replyTo;
    }

    public static class GifOut {
        public final String id;
        public final int width, height;

        public GifOut(@NonNull Gif g) {
            id = g.id;
            width = g.width;
            height = g.height;
        }
    }

    public static class Report {
        public String reason;
        @Nullable public String messageId, memberId;
    }
}
