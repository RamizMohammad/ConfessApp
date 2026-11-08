package in.mohammad.ramiz.confess.data.dm;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

import in.mohammad.ramiz.confess.data.api.ApiClient;

/**
 * One message in a chat, as kept on this phone (DmStore encrypts {@link Data}).
 * A "notice" is a line drawn by the app itself in the middle of the chat (timer changed,
 * security code changed, a message that couldn't be decrypted).
 */
public final class DmMessage {

    // Mine
    public static final int FAILED = -1, SENDING = 0, SENT = 1, DELIVERED = 2, READ = 3;
    // Theirs
    public static final int UNREAD = 10, SEEN = 11;

    public static final String KIND_TEXT = "text", KIND_GIF = "gif", KIND_NOTICE = "notice";

    public final String id;
    public final String conv;
    public final boolean mine;
    public long sentAt;
    public long expiresAt;
    public int state;
    public Data data;

    /** Everything else (encrypted at rest). */
    public static final class Data {
        public String kind = KIND_TEXT;
        @Nullable public String text;
        @Nullable public String gifId;
        public int gifW, gifH;
        /** Reply: the message quoted, and a short snippet of it (in case it's gone here). */
        @Nullable public String replyTo;
        @Nullable public String quote;
        /** alias (lower case) → reaction key (felt · hug · same · strength · tears). */
        public Map<String, String> reactions = new LinkedHashMap<>();
        /** Disappearing timer this was sent under (seconds, 0 = off). */
        public int ttl;
        @Nullable public String senderAlias;
        // For reporting a received message (franking): the exact payload, commitment, tag, server time.
        @Nullable public String payload;
        @Nullable public String commitment;
        @Nullable public String tag;
        public long serverSentAt;
        // Notices
        @Nullable public String notice;
        @Nullable public String noticeArg;
        // Mine, when sending failed
        @Nullable public String error;
    }

    public DmMessage(@NonNull String id, @NonNull String conv, boolean mine, long sentAt, long expiresAt, int state,
                     @NonNull Data data) {
        this.id = id;
        this.conv = conv;
        this.mine = mine;
        this.sentAt = sentAt;
        this.expiresAt = expiresAt;
        this.state = state;
        this.data = data;
    }

    byte[] dataBytes() {
        return ApiClient.gson().toJson(data).getBytes(StandardCharsets.UTF_8);
    }

    @Nullable
    static DmMessage fromRow(String id, String conv, boolean mine, long sentAt, long expiresAt, int state, byte[] data) {
        try {
            Data d = ApiClient.gson().fromJson(new String(data, StandardCharsets.UTF_8), Data.class);
            if (d == null) return null;
            if (d.reactions == null) d.reactions = new LinkedHashMap<>();
            return new DmMessage(id, conv, mine, sentAt, expiresAt, state, d);
        } catch (Exception e) {
            return null;
        }
    }

    public boolean isNotice() {
        return KIND_NOTICE.equals(data.kind);
    }

    public boolean isGif() {
        return KIND_GIF.equals(data.kind) && data.gifId != null;
    }

    /** A short line for chat lists and quotes. */
    @NonNull
    public String preview() {
        if (isGif()) return "GIF";
        return data.text == null ? "" : data.text;
    }
}
