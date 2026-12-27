package in.mohammad.ramiz.confess.data.model;

import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;

/** What isn't an ordinary confession: sealed letters, letters to a stranger, what happened next, me too. */
public final class Letters {

    private Letters() { }

    /** Written now, opened later. Its words only come out once it's open. */
    public static class Sealed {
        public String id;
        public boolean forAll, open;
        /** Its writer seems to be in danger: a helpline goes with it (only right after sealing). */
        public boolean care;
        @Nullable public String mood, letterTo, text, postId;
        public String opensAt, createdAt;
    }

    public static class SealedList {
        public List<Sealed> letters = new ArrayList<>();
    }

    public static class Seal {
        public final String text;
        public final boolean forAll, commentsEnabled;
        public final int months;
        @Nullable public final String mood, letterTo;

        public Seal(String text, boolean forAll, int months, @Nullable String mood, @Nullable String letterTo, boolean commentsEnabled) {
            this.text = text;
            this.forAll = forAll;
            this.months = months;
            this.mood = mood;
            this.letterTo = letterTo;
            this.commentsEnabled = commentsEnabled;
        }
    }

    /** A letter to or from a stranger. Nothing in it says who the other one is. */
    public static class Stranger {
        /** What I got: new (its words come when it's opened), read, answered. What I wrote: waiting, sent, read, answered. */
        public static final String NEW = "new", WAITING = "waiting", SENT = "sent", READ = "read", ANSWERED = "answered";

        public String id, state, at;
        public boolean mine, newReply, care;
        @Nullable public String text, reply, repliedAt;
    }

    public static class Box {
        public boolean on;
        /** One letter a day: when the next may go, null = now. */
        @Nullable public String nextAt;
        public List<Stranger> received = new ArrayList<>(), written = new ArrayList<>();

        /** Letters and answers nobody has opened yet. */
        public int unopened() {
            int n = 0;
            if (received != null) for (Stranger s : received) if (Stranger.NEW.equals(s.state)) n++;
            if (written != null) for (Stranger s : written) if (s.newReply) n++;
            return n;
        }
    }

    /** What happened next, in the writer's own words. */
    public static class Update {
        public String id, text, createdAt;
    }

    public static class Updates {
        public List<Update> updates = new ArrayList<>();
        public int most;
    }

    /** The me-toos under a confession. */
    public static class Echoes {
        public List<Comment> echoes = new ArrayList<>();
        @Nullable public String nextCursor;
        /** I said it here already. */
        public boolean mine;
    }
}
