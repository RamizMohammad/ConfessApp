package in.mohammad.ramiz.confess.data.dm;

import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * What the /dm/* endpoints send and receive (server 4.0, API_V2.md → "Direct messages").
 * Keys, signatures and ciphertext are base64 strings. Times in message results are milliseconds.
 */
public final class DmModels {

    private DmModels() { }

    // ── Settings ──────────────────────────────────────────────────────────────

    public static class Settings {
        public String who = "everyone";              // everyone · following · nobody
        public int defaultTimer = 86400;
        public boolean readReceipts = true;
        public boolean typing = true;
        public boolean notifications = true;
    }

    /** Partial update: only non-null fields change. */
    public static class SettingsPatch {
        @Nullable public String who;
        @Nullable public Integer defaultTimer;
        @Nullable public Boolean readReceipts;
        @Nullable public Boolean typing;
        @Nullable public Boolean notifications;
    }

    // ── Devices ───────────────────────────────────────────────────────────────

    public static class Device {
        public String id;
        public String status;                        // active · pending
        public String label;
        public String platform;
        public String identitySignKey;
        public String identityDhKey;
        @Nullable public String approvedBy;
        @Nullable public String approvalSignature;
        @Nullable public String createdAt;
        @Nullable public String approvedAt;
        @Nullable public String lastSeenAt;
        public boolean isThisDevice;

        public boolean active() {
            return "active".equals(status);
        }
    }

    public static class DeviceList {
        public List<Device> devices = new ArrayList<>();
        @Nullable public Device thisDevice;
        public int maxDevices;
    }

    public static class Prekey {
        public long keyId;
        public String publicKey;

        public Prekey(long keyId, String publicKey) {
            this.keyId = keyId;
            this.publicKey = publicKey;
        }
    }

    public static class SignedPrekey extends Prekey {
        public String signature;

        public SignedPrekey(long keyId, String publicKey, String signature) {
            super(keyId, publicKey);
            this.signature = signature;
        }
    }

    public static class Register {
        public String identitySignKey;
        public String identityDhKey;
        public SignedPrekey signedPrekey;
        public List<Prekey> oneTimePrekeys = new ArrayList<>();
        public String label;
        @Nullable public String fcmToken;
    }

    public static class Registered {
        public Device device;
        public int oneTimePrekeys;
    }

    public static class DeviceUpdate {
        @Nullable public String fcmToken;
        @Nullable public String label;

        public DeviceUpdate(@Nullable String fcmToken, @Nullable String label) {
            this.fcmToken = fcmToken;
            this.label = label;
        }
    }

    public static class Approve {
        public final String signature;

        public Approve(String signature) {
            this.signature = signature;
        }
    }

    public static class PrekeyUpload {
        @Nullable public SignedPrekey signedPrekey;
        public List<Prekey> oneTimePrekeys = new ArrayList<>();
    }

    public static class PrekeyCount {
        public int oneTimePrekeys;
        public int max;
    }

    /** Another device as other people's apps see it. */
    public static class PublicDevice {
        public String deviceId;
        public String identitySignKey;
        public String identityDhKey;
        @Nullable public String approvedBy;
        @Nullable public String approvalSignature;
    }

    public static class Bundle extends PublicDevice {
        public SignedPrekey signedPrekey;
        @Nullable public Prekey oneTimePrekey;
    }

    public static class Bundles {
        public List<Bundle> them = new ArrayList<>();
        public List<Bundle> mine = new ArrayList<>();
    }

    public static class DeviceLists {
        public List<PublicDevice> them = new ArrayList<>();
        public List<PublicDevice> mine = new ArrayList<>();
    }

    // ── Chats ─────────────────────────────────────────────────────────────────

    public static class With {
        public String alias;
        @Nullable public String avatar;
        @Nullable public String banner;
        public boolean readReceipts = true;
        public boolean typing = true;
    }

    public static class Conv {
        public String id;
        public With with;
        public String state;                         // accepted · requested
        public boolean requestedByMe;
        public boolean canSend;
        public int timerSeconds;
        @Nullable public String timerChangedAt;
        @Nullable public String lastMessageAt;
        public int pending;
        /** Only on single-chat answers: they have a device (can receive). */
        @Nullable public Boolean ready;

        public boolean accepted() {
            return "accepted".equals(state);
        }

        /** A request someone sent me (not accepted yet). */
        public boolean incomingRequest() {
            return !accepted() && !requestedByMe;
        }
    }

    public static class ConvPage {
        public List<Conv> items = new ArrayList<>();
        @Nullable public String nextCursor;
        public int requests;
    }

    public static class RequestCount {
        public int requests;
    }

    public static class Start {
        public final String alias;

        public Start(String alias) {
            this.alias = alias;
        }
    }

    public static class Timer {
        public final int timerSeconds;

        public Timer(int timerSeconds) {
            this.timerSeconds = timerSeconds;
        }
    }

    // ── Messages ──────────────────────────────────────────────────────────────

    public static class Envelope {
        public final String deviceId;
        public final int kind;
        public final String body;

        public Envelope(String deviceId, int kind, String body) {
            this.deviceId = deviceId;
            this.kind = kind;
            this.body = body;
        }
    }

    public static class Send {
        public String conversationId;
        public String clientId;
        public String commitment;
        public List<Envelope> envelopes = new ArrayList<>();
        /** Receipts / unsend / timer notices: no push (the app picks them up when it opens). */
        public boolean silent;
    }

    public static class Sent {
        public String conversationId;
        public String clientId;
        public long sentAt;
        public long expiresAt;
        public boolean duplicate;
        public boolean accepted;
    }

    public static class InboxItem {
        public long id;
        public String conversationId;
        public String clientId;
        public String senderAlias;
        public String senderDeviceId;
        public int kind;
        public String body;
        public String commitment;
        public long sentAt;
        public long expiresAt;
        public String tag;
    }

    public static class Inbox {
        public List<InboxItem> items = new ArrayList<>();
        public boolean more;
    }

    public static class Ack {
        public final List<Long> ids;

        public Ack(List<Long> ids) {
            this.ids = ids;
        }
    }

    public static class ReportedMessage {
        public String payload;
        public long sentAt;
        public String commitment;
        public String tag;
    }

    public static class Report {
        public String conversationId;
        public String reason;
        public String note = "";
        public List<ReportedMessage> messages = new ArrayList<>();
    }

    public static class Ticket {
        public String ticket;
        public int expiresIn;
        public String path;
    }

    /** On GET /users/{alias}: the profile's Message button. */
    public static class Messaging {
        public boolean canMessage;
        @Nullable public String conversationId;
    }
}
