package in.mohammad.ramiz.confess.ui.auth;

import androidx.annotation.Nullable;

/**
 * What a new user has chosen so far during onboarding
 * (Google token → guidelines → alias → avatar). Kept in memory only: the
 * Google ID token is short-lived and must never be written to disk.
 */
public final class OnboardingDraft {

    private static OnboardingDraft current;

    @Nullable public String googleIdToken;
    @Nullable public String alias;
    @Nullable public String avatar;
    /** "I am" on the avatar step: female (1), male (2), 0 = not said. Picks the faces offered and is saved as the account's gender. */
    public int avatarBuild;
    public String about = "";
    @Nullable public String password;
    public boolean biometricEnabled;
    /** YYYY-MM-DD (required, 18+) and E.164 phone ("" = none) — the alias step. */
    @Nullable public String dob;
    @Nullable public String phone;
    public boolean guidelinesAccepted;

    private OnboardingDraft() { }

    public static synchronized OnboardingDraft start(String googleIdToken) {
        current = new OnboardingDraft();
        current.googleIdToken = googleIdToken;
        return current;
    }

    /** The draft in progress, or null if onboarding wasn't started (e.g. process was killed). */
    @Nullable
    public static synchronized OnboardingDraft get() {
        return current;
    }

    public static synchronized void clear() {
        current = null;
    }
}
