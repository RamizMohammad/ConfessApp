package in.mohammad.ramiz.confess.data.model;

/** The signed-in user's own profile + settings (GET users/me, login, register). */
public class Me {
    public String id;
    public String alias;
    public String about;
    public String avatar;
    /** "" = automatic (from the avatar), else "bn1:p3.c5" — see ui.components.Banner. */
    public String banner;
    /** Scanned Conmoji face numbers (JSON, "" = none); the picture is {@link #avatar}. See ui.conmoji.ConmojiFace. */
    @androidx.annotation.Nullable public String conmoji;
    public boolean hasPassword;
    public boolean biometricEnabled;
    /** Voice confessions: the version of the rules I agreed to, and the one that counts now (0 = switched off). */
    public int voiceOk, voiceRules;
    /** Groups in Whispers are there (an older server says nothing: they aren't). */
    public boolean groups;
    /** A password reset switched biometrics off; offer to turn it back on. */
    public boolean biometricResetPending;
    public boolean pushEnabled;
    public boolean isPro;
    public String createdAt;
    public int postCount;
    public int likesReceived;
    public int likesGiven;
    public int commentsReceived;
    public int commentsMade;
    public int followers;
    public int following;
    /** Per-type push switches (null on an old cached copy → treat as all on). */
    @androidx.annotation.Nullable public NotificationPrefs notifications;
    /** Days in a row I opened the app (null on an old cached copy). */
    @androidx.annotation.Nullable public ConfessionGraph.Streak streak;
    /** My confession graph's look ("" = default) and whether others can see it. */
    @androidx.annotation.Nullable public String graphStyle;
    public boolean graphPublic = true;
    // Private details (server 4.7) — only ever in my own profile.
    /** The Google sign-in email. */
    @androidx.annotation.Nullable public String email;
    /** YYYY-MM-DD; asked once (18+, DPDP Act 2023). */
    @androidx.annotation.Nullable public String dob;
    /** E.164, optional. */
    @androidx.annotation.Nullable public String phone;
    /** {@link Gender}: "female", "male" or "" (null from an older server) = not said. */
    @androidx.annotation.Nullable public String gender;
    /** No date of birth yet: the app asks (sheet on opening). */
    public boolean needsDob;
}
