package in.mohammad.ramiz.confess.ui.settings;

import android.content.Intent;
import android.view.View;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.material.snackbar.Snackbar;
import com.google.gson.JsonObject;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Analytics;
import in.mohammad.ramiz.confess.core.Haptics;
import in.mohammad.ramiz.confess.core.LockPrefs;
import in.mohammad.ramiz.confess.core.ShakeLock;
import in.mohammad.ramiz.confess.core.Telemetry;
import in.mohammad.ramiz.confess.data.api.ApiCallback;
import in.mohammad.ramiz.confess.data.api.ApiException;
import in.mohammad.ramiz.confess.data.api.ErrorCode;
import in.mohammad.ramiz.confess.data.model.Me;
import in.mohammad.ramiz.confess.data.repo.UserRepository;
import in.mohammad.ramiz.confess.databinding.ViewRoomRowBinding;
import in.mohammad.ramiz.confess.ui.auth.Biometrics;
import in.mohammad.ramiz.confess.ui.components.ChoiceSheet;
import in.mohammad.ramiz.confess.ui.components.ConfessDialog;
import in.mohammad.ramiz.confess.ui.components.Note;

/**
 * The door: password lock (turning it off asks for the password), when it locks again, fingerprint (proved once
 * before it's on), shake to lock, private screen, devices, and what Confess may collect. The switches show what the
 * server says and go back if it says no. The door shuts and opens with the lock.
 */
final class LockPage extends RoomPage {

    private final UserRepository users = new UserRepository();
    private final ViewRoomRowBinding lock, again, finger, shake, change, hidden, counts, crashes;
    @Nullable private Me me;
    private boolean busy;

    LockPage(@NonNull SettingsActivity a) {
        super(a, RoomView.LOCK);
        LinearLayout p = plate();
        lock = toggle(p, R.drawable.ic_lock, R.string.room_lock_password, 0, this::switchLock);
        again = door(p, R.drawable.ic_clock, R.string.room_lock_again, 0, this::chooseAgain);
        finger = toggle(p, R.drawable.ic_fingerprint, R.string.room_lock_finger, 0, this::switchFinger);
        shake = toggle(p, R.drawable.ic_vibrate, R.string.room_lock_shake, 0, this::switchShake);
        shake.row.setVisibility(ShakeLock.available(a) ? View.VISIBLE : View.GONE);
        change = door(p, R.drawable.ic_pencil, R.string.room_lock_change, 0, () -> password(PasswordActivity.MODE_CHANGE));

        p = group(R.string.room_group_phone);
        hidden = toggle(p, R.drawable.ic_eye_off, R.string.room_private, R.string.room_private_sub, this::switchHidden);
        door(p, R.drawable.ic_smartphone, R.string.room_devices, 0, DevicesActivity.class);

        p = group(R.string.room_group_collect);
        counts = toggle(p, R.drawable.ic_chart, R.string.room_counts, R.string.room_counts_sub, this::switchCounts);
        crashes = toggle(p, R.drawable.ic_bug, R.string.room_crashes, R.string.room_crashes_sub, this::switchCrashes);
        turn(hidden, LockPrefs.secureScreen(a));
        turn(counts, Analytics.enabled(a));
        turn(crashes, Telemetry.enabled(a));
    }

    @Override
    protected void render(@NonNull Me m) {
        me = m;
        if (busy) return;
        boolean on = m.hasPassword, reader = Biometrics.available(a);
        turn(lock, on);
        under(lock, on ? R.string.room_lock_on : R.string.room_lock_off);
        value(again, a.getString(LockPrefs.label(LockPrefs.timeoutMs(a))));
        usable(again.row, on);
        turn(finger, on && m.biometricEnabled);
        under(finger, reader ? 0 : R.string.room_lock_finger_none);
        usable(finger.row, on && reader);
        turn(shake, on && LockPrefs.shakeToLock(a));
        usable(shake.row, on);
        usable(change.row, on);
    }

    private void password(@NonNull String mode) {
        a.startActivity(new Intent(a, PasswordActivity.class).putExtra(PasswordActivity.EXTRA_MODE, mode));
    }

    private void switchLock() {
        if (busy || me == null) return;
        if (!me.hasPassword) {
            password(PasswordActivity.MODE_SET);
            return;
        }
        ConfessDialog.with(a)
                .icon(R.drawable.ic_lock)
                .title(R.string.lock_off_title)
                .body(R.string.lock_off_body)
                .password(R.string.password_current_hint)
                .danger()
                .primary(R.string.lock_off_confirm, d -> {
                    d.busy(true);
                    users.removePassword(d.text(), new ApiCallback<JsonObject>() {
                        @Override public void onSuccess(JsonObject data) {
                            d.done(() -> {
                                Note.ok(a.root(), R.string.lock_off_done, Snackbar.LENGTH_SHORT).show();
                                a.refresh();
                            });
                        }

                        @Override public void onError(ApiException e) {
                            d.error(e.is(ErrorCode.WRONG_PASSWORD) ? a.getString(R.string.error_wrong_password) : e.userMessage(a));
                        }
                    });
                })
                .show();
    }

    private void chooseAgain() {
        if (me == null || !me.hasPassword) return;
        long now = LockPrefs.timeoutMs(a);
        ChoiceSheet sheet = ChoiceSheet.with(a).title(R.string.room_lock_again).subtitle(R.string.settings_autolock_sub);
        for (int i = 0; i < LockPrefs.OPTIONS_MS.length; i++) {
            long ms = LockPrefs.OPTIONS_MS[i];
            sheet.option(R.drawable.ic_clock, a.getString(LockPrefs.LABELS[i]), null, ms == now, () -> {
                LockPrefs.setTimeoutMs(a, ms);
                Haptics.tick(a);
                value(again, a.getString(LockPrefs.label(ms)));
            });
        }
        sheet.show();
    }

    private void switchFinger() {
        if (busy || me == null || !me.hasPassword || !Biometrics.available(a)) return;
        if (me.biometricEnabled) {
            setFinger(false);
            return;
        }
        // Prove the finger works before relying on it
        Biometrics.prompt(a, a.getString(R.string.bio_prompt_title), a.getString(R.string.bio_prompt_subtitle), new Biometrics.Callback() {
            @Override public void onSuccess() { setFinger(true); }

            @Override public void onFailure(@NonNull CharSequence reason) { }
        });
    }

    private void setFinger(boolean on) {
        busy = true;
        Haptics.tick(a);
        turn(finger, on);
        users.setBiometric(on, new ApiCallback<JsonObject>() {
            @Override public void onSuccess(JsonObject data) {
                busy = false;
                Note.ok(a.root(), on ? R.string.bio_on_done : R.string.bio_off_done, Snackbar.LENGTH_SHORT).show();
                a.refresh();
            }

            @Override public void onError(ApiException e) {
                busy = false;
                turn(finger, !on);
                Note.bad(a.root(), e.userMessage(a), Snackbar.LENGTH_LONG).show();
            }
        });
    }

    private void switchShake() {
        if (me == null || !me.hasPassword) return;
        boolean on = !LockPrefs.shakeToLock(a);
        LockPrefs.setShakeToLock(a, on);
        turn(shake, on);
        Haptics.tick(a);
        ShakeLock.settingChanged(a);
        if (on) Note.ok(a.root(), R.string.settings_shake_lock_on, Snackbar.LENGTH_SHORT).show();
    }

    private void switchHidden() {
        boolean on = !LockPrefs.secureScreen(a);
        LockPrefs.setSecureScreen(a, on);
        turn(hidden, on);
        Haptics.tick(a);
        a.applySecure();
    }

    private void switchCounts() {
        boolean on = !Analytics.enabled(a);
        Analytics.setEnabled(a, on);
        turn(counts, on);
        Haptics.tick(a);
    }

    private void switchCrashes() {
        boolean on = !Telemetry.enabled(a);
        Telemetry.setEnabled(a, on);
        turn(crashes, on);
        Haptics.tick(a);
    }
}
