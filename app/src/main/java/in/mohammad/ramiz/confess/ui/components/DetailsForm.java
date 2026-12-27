package in.mohammad.ramiz.confess.ui.components;

import android.text.Editable;
import android.text.TextWatcher;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.FragmentActivity;

import com.google.android.material.datepicker.CalendarConstraints;
import com.google.android.material.datepicker.DateValidatorPointBackward;
import com.google.android.material.datepicker.MaterialDatePicker;

import java.time.Instant;
import java.time.LocalDate;
import java.time.Period;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.function.Consumer;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.databinding.ViewDetailsFormBinding;

/**
 * Date of birth (required, 18+) and phone number (optional) — view_details_form. The "?" beside each
 * explains why we ask (India's DPDP Act, 2023). The date comes from a date picker (typing allowed);
 * the phone is checked and normalised the way the server does (+91 for a bare 10-digit Indian mobile).
 */
public final class DetailsForm {

    public static final int MIN_AGE = 18;
    private static final DateTimeFormatter SHOW = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH);

    private final FragmentActivity activity;
    private final ViewDetailsFormBinding b;
    @Nullable private final Runnable onChange;
    @Nullable private LocalDate dob;
    private boolean dobLocked;

    public DetailsForm(@NonNull FragmentActivity activity, @NonNull ViewDetailsFormBinding b, @Nullable Runnable onChange) {
        this.activity = activity;
        this.b = b;
        this.onChange = onChange;
        b.dobInput.setOnClickListener(v -> pickDob());
        b.dobLayout.setEndIconOnClickListener(v -> pickDob());
        b.dobHelp.setOnClickListener(v -> explain(R.string.details_dob_why_title, R.string.details_dob_why_body));
        b.phoneHelp.setOnClickListener(v -> explain(R.string.details_phone_why_title, R.string.details_phone_why_body));
        b.phoneInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int c, int d) { }
            @Override public void onTextChanged(CharSequence s, int a, int c, int d) { }
            @Override public void afterTextChanged(Editable s) {
                b.phoneLayout.setError(null);
                changed();
            }
        });
        b.phoneInput.setOnFocusChangeListener((v, has) -> {
            if (!has && !phoneValid()) b.phoneLayout.setError(activity.getString(R.string.details_phone_invalid));
        });
    }

    // ── Filling in (Edit profile, the sheet) ─────────────────────────────

    /** A saved date of birth: shown, and can't be picked again (corrections go through support). */
    public void setDob(@Nullable String iso) {
        if (iso == null || iso.isEmpty()) return;
        try {
            dob = LocalDate.parse(iso);
        } catch (RuntimeException e) {
            return;
        }
        dobLocked = true;
        b.dobInput.setText(SHOW.format(dob));
        b.dobLayout.setEndIconVisible(false);
        b.dobInput.setEnabled(false);
        b.dobLayout.setHelperText(activity.getString(R.string.details_dob_locked));
    }

    public void setPhone(@Nullable String phone) {
        b.phoneInput.setText(phone == null ? "" : phone);
    }

    // ── Reading ───────────────────────────────────────────────────────────

    /** A date of birth that says 18 or older. */
    public boolean dobValid() {
        return dob != null && age(dob) >= MIN_AGE;
    }

    /** YYYY-MM-DD, or null when not picked (or already saved: nothing to send). */
    @Nullable
    public String dobToSend() {
        return dob == null || dobLocked ? null : dob.toString();
    }

    public boolean dobLocked() {
        return dobLocked;
    }

    /** Empty is fine (optional); otherwise a number the server will take. */
    public boolean phoneValid() {
        String raw = rawPhone();
        return raw.isEmpty() || normalize(raw) != null;
    }

    /** The phone as the server stores it (+…), or "" when empty. */
    @NonNull
    public String phone() {
        String raw = rawPhone();
        if (raw.isEmpty()) return "";
        String n = normalize(raw);
        return n == null ? "" : n;
    }

    /** Both fields are fine to send. */
    public boolean valid() {
        return dobValid() && phoneValid();
    }

    /** The server refused the date of birth (under 18). */
    public void showUnder18() {
        b.dobLayout.setError(activity.getString(R.string.details_under_18));
    }

    private String rawPhone() {
        return b.phoneInput.getText() == null ? "" : b.phoneInput.getText().toString().trim();
    }

    /** E.164 like the server: drops spaces / dashes; a bare (or 0-led) 10-digit Indian mobile gets +91. */
    @Nullable
    public static String normalize(@NonNull String raw) {
        String v = raw.replaceAll("[\\s\\-()]", "");
        if (v.matches("[6-9][0-9]{9}")) v = "+91" + v;
        else if (v.matches("0[6-9][0-9]{9}")) v = "+91" + v.substring(1);
        return v.matches("\\+[1-9][0-9]{7,14}") ? v : null;
    }

    // ── Picking ───────────────────────────────────────────────────────────

    private void pickDob() {
        if (dobLocked || activity.getSupportFragmentManager().isStateSaved()) return;
        pickBirthday(activity, dob, day -> {
            dob = day;
            b.dobInput.setText(SHOW.format(dob));
            b.dobLayout.setError(dobValid() ? null : activity.getString(R.string.details_under_18));
            changed();
        });
    }

    /** The date picker for a birthday. Typing one beats scrolling years. */
    public static void pickBirthday(@NonNull FragmentActivity activity, @Nullable LocalDate now, @NonNull Consumer<LocalDate> picked) {
        if (activity.getSupportFragmentManager().isStateSaved()) return;
        LocalDate start = now != null ? now : LocalDate.now(ZoneOffset.UTC).minusYears(21);
        MaterialDatePicker<Long> picker = MaterialDatePicker.Builder.datePicker()
                .setTitleText(R.string.details_dob_pick)
                .setSelection(start.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
                .setInputMode(MaterialDatePicker.INPUT_MODE_TEXT)
                .setCalendarConstraints(new CalendarConstraints.Builder()
                        .setOpenAt(start.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
                        .setValidator(DateValidatorPointBackward.now())
                        .build())
                .build();
        picker.addOnPositiveButtonClickListener(ms -> picked.accept(Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate()));
        picker.show(activity.getSupportFragmentManager(), "dob");
    }

    private void explain(int title, int body) {
        ConfessDialog.with(activity)
                .icon(R.drawable.ic_help)
                .title(title)
                .body(body)
                .single()
                .primary(R.string.details_got_it, ConfessDialog::dismiss)
                .show();
    }

    private void changed() {
        if (onChange != null) onChange.run();
    }

    /** 18 or older. */
    public static boolean grownUp(@NonNull LocalDate dob) {
        return age(dob) >= MIN_AGE;
    }

    private static int age(@NonNull LocalDate dob) {
        return Period.between(dob, LocalDate.now()).getYears();
    }
}
