package in.mohammad.ramiz.confess.data.model;

import androidx.annotation.Nullable;

/**
 * POST auth/register. password == null → no password lock (biometrics are then ignored).
 * alias: 3–15 of A–Z a–z 0–9 _ · avatar: aura_01…aura_12 · about: ≤ 50 chars.
 */
public class RegisterRequest {
    public final String idToken;
    public final String alias;
    public final String avatar;
    public final String about;
    @Nullable public final String password;
    public final boolean biometricEnabled;
    /** YYYY-MM-DD — checked 18+ on the server (DPDP Act 2023). */
    @Nullable public String dob;
    /** E.164; null = not given. */
    @Nullable public String phone;
    /** "female" / "male"; null = not said (optional, private). */
    @Nullable public String gender;
    /** A friend's share-card code this install came with (Play install referrer); null = none. */
    @Nullable public String inviteCode;
    /** Filled in by AuthRepository just before sending (integrity verdict + session kind). */
    @Nullable public ClientInfo client;

    public RegisterRequest(String idToken, String alias, String avatar, String about,
                           @Nullable String password, boolean biometricEnabled) {
        this.idToken = idToken;
        this.alias = alias;
        this.avatar = avatar;
        this.about = about;
        this.password = password;
        this.biometricEnabled = biometricEnabled;
    }
}
