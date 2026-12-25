package in.mohammad.ramiz.confess.data.model;

import androidx.annotation.Nullable;

/** POST users/me/details (server 4.7): date of birth (once, 18+), phone (set / change), or remove the phone; gender (4.17). */
public class DetailsRequest {
    @Nullable public final String dob;        // YYYY-MM-DD
    @Nullable public final String phone;      // E.164
    public final boolean clearPhone;
    /** {@link Gender}: female / male, "" = remove it, null = leave it as it is. */
    @Nullable public final String gender;

    public DetailsRequest(@Nullable String dob, @Nullable String phone, boolean clearPhone, @Nullable String gender) {
        this.dob = dob;
        this.phone = phone;
        this.clearPhone = clearPhone;
        this.gender = gender;
    }
}
