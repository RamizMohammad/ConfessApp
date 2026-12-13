package in.mohammad.ramiz.confess.data.model;

import androidx.annotation.Nullable;

/** POST users/me/details (server 4.7): date of birth (once, 18+), phone (set / change), or remove the phone. */
public class DetailsRequest {
    @Nullable public final String dob;        // YYYY-MM-DD
    @Nullable public final String phone;      // E.164
    public final boolean clearPhone;

    public DetailsRequest(@Nullable String dob, @Nullable String phone, boolean clearPhone) {
        this.dob = dob;
        this.phone = phone;
        this.clearPhone = clearPhone;
    }
}
