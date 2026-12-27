package in.mohammad.ramiz.confess.ui.dm;

import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.material.snackbar.Snackbar;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Formats;
import in.mohammad.ramiz.confess.core.Haptics;
import in.mohammad.ramiz.confess.core.push.DmNotify;
import in.mohammad.ramiz.confess.data.api.ApiException;
import in.mohammad.ramiz.confess.data.dm.DmEngine;
import in.mohammad.ramiz.confess.data.dm.DmEvents;
import in.mohammad.ramiz.confess.data.dm.DmModels;
import in.mohammad.ramiz.confess.databinding.ViewRoomRowBinding;
import in.mohammad.ramiz.confess.ui.components.ConfessDialog;
import in.mohammad.ramiz.confess.ui.components.Note;
import in.mohammad.ramiz.confess.ui.settings.RoomPage;
import in.mohammad.ramiz.confess.ui.settings.RoomView;
import in.mohammad.ramiz.confess.ui.settings.SettingsActivity;

/**
 * The candle: who can whisper to me, how long words last in new chats, what the two of us see of each other, what
 * rings on this phone, and the phones that have my keys (approve one, remove one, start over).
 */
public final class WhispersPage extends RoomPage {

    private static final String[] WHO = {"everyone", "following", "nobody"};
    private static final int[] WHO_SUB = {R.string.room_w_everyone_sub, R.string.room_w_following_sub, R.string.room_w_nobody_sub};

    private final DmEngine engine;
    private final Choice who;
    private final TextView whoSub;
    private final ViewRoomRowBinding last, read, typing, ring, words;
    private final LinearLayout phones;
    @Nullable private DmModels.Settings settings;
    private boolean asked;

    public WhispersPage(@NonNull SettingsActivity a) {
        super(a, RoomView.WHISPERS);
        engine = DmEngine.get(a);

        LinearLayout p = airy();
        who = choice(new int[]{R.string.room_w_everyone, R.string.room_w_following, R.string.room_w_nobody}, 0, i -> {
            DmModels.SettingsPatch s = new DmModels.SettingsPatch();
            s.who = WHO[i];
            whoSub().setText(WHO_SUB[i]);
            save(s);
        });
        line(p, R.string.room_w_who, who.view);
        whoSub = text(WHO_SUB[0], R.style.TextAppearance_Confess_Support, R.color.text_secondary);
        below(p, whoSub, 10);

        p = group(R.string.room_group_w_last);
        last = door(p, R.drawable.ic_flame, R.string.room_w_new, 0, () -> DmUi.timerSheet(a, settings != null ? settings.defaultTimer : 86400, secs -> {
            DmModels.SettingsPatch s = new DmModels.SettingsPatch();
            s.defaultTimer = secs;
            value(last(), DmUi.timer(a, secs));
            save(s);
        }));

        p = group(R.string.room_group_w_two);
        read = toggle(p, R.drawable.ic_eye, R.string.room_w_read, R.string.room_w_both, () -> {
            DmModels.SettingsPatch s = new DmModels.SettingsPatch();
            s.readReceipts = flip(read());
            save(s);
        });
        typing = toggle(p, R.drawable.ic_feather, R.string.room_w_typing, R.string.room_w_both, () -> {
            DmModels.SettingsPatch s = new DmModels.SettingsPatch();
            s.typing = flip(typing());
            save(s);
        });

        p = group(R.string.room_group_phone);
        ring = toggle(p, R.drawable.ic_bell, R.string.room_w_ring, 0, () -> {
            DmModels.SettingsPatch s = new DmModels.SettingsPatch();
            s.notifications = flip(ring());
            save(s);
        });
        words = toggle(p, R.drawable.ic_eye_off, R.string.room_w_words, R.string.room_w_words_sub, () -> DmNotify.setShowText(a, flip(words())));
        turn(words, DmNotify.showText(a));

        p = group(R.string.room_group_w_keys);
        phones = new LinearLayout(a);
        phones.setOrientation(LinearLayout.VERTICAL);
        p.addView(phones);
        red(row(p, R.drawable.ic_refresh, R.string.room_w_reset, R.string.room_w_reset_sub, this::startOver));

        settings = engine.cachedSettings();
        show();
        engine.loadSettings(new DmEngine.Done<DmModels.Settings>() {
            @Override public void ok(DmModels.Settings s) {
                settings = s;
                show();
            }

            @Override public void fail(@NonNull ApiException e) { say(e); }
        });
        DmEvents.devices().observe(a, t -> loadPhones());
        DmEvents.setup().observe(a, s -> loadPhones());
    }

    // The rows' own taps are written before the rows are there
    private ViewRoomRowBinding last() { return last; }

    private ViewRoomRowBinding read() { return read; }

    private ViewRoomRowBinding typing() { return typing; }

    private ViewRoomRowBinding ring() { return ring; }

    private ViewRoomRowBinding words() { return words; }

    private TextView whoSub() { return whoSub; }

    @Override
    protected void onResume() {
        engine.ensureOn(null);                              // made by itself if this phone has no keys yet
    }

    private boolean flip(@NonNull ViewRoomRowBinding r) {
        boolean on = !r.toggle.isChecked();
        turn(r, on);
        Haptics.tick(a);
        return on;
    }

    private void show() {
        DmModels.Settings s = settings;
        who.usable(s != null);
        for (ViewRoomRowBinding r : new ViewRoomRowBinding[]{last, read, typing, ring}) usable(r.row, s != null);
        if (s == null) return;
        int i = "following".equals(s.who) ? 1 : "nobody".equals(s.who) ? 2 : 0;
        who.set(i);
        whoSub.setText(WHO_SUB[i]);
        value(last, DmUi.timer(a, s.defaultTimer));
        turn(read, s.readReceipts);
        turn(typing, s.typing);
        turn(ring, s.notifications);
    }

    /** Shown at once; if the server doesn't take it, everything goes back to what it was. */
    private void save(@NonNull DmModels.SettingsPatch p) {
        engine.updateSettings(p, new DmEngine.Done<DmModels.Settings>() {
            @Override public void ok(DmModels.Settings s) {
                settings = s;
                show();
            }

            @Override public void fail(@NonNull ApiException e) {
                show();
                say(e);
            }
        });
    }

    // ── Phones with my keys ──────────────────────────────────────────────────

    private void loadPhones() {
        DmEvents.Setup s = DmEvents.currentSetup();
        if (s == DmEvents.Setup.NONE || s == DmEvents.Setup.SETTING_UP || s == DmEvents.Setup.FAILED) {
            phones.removeAllViews();
            boolean failed = s == DmEvents.Setup.FAILED;
            ViewRoomRowBinding r = row(phones, R.drawable.ic_lock, failed ? R.string.dm_setup_failed_title : R.string.dm_securing_title,
                    failed ? R.string.dm_setup_failed_body : R.string.dm_securing_body, failed ? () -> engine.ensureOn(null) : null);
            if (failed) r.chevron.setVisibility(android.view.View.VISIBLE);
            return;
        }
        engine.devices(new DmEngine.Done<DmModels.DeviceList>() {
            @Override public void ok(DmModels.DeviceList list) { showPhones(list); }

            @Override public void fail(@NonNull ApiException e) { }
        });
    }

    @NonNull
    private static String nameOf(@NonNull DmModels.Device d) {
        return d.label == null || d.label.isEmpty() ? String.valueOf(d.platform) : d.label;
    }

    private void showPhones(@NonNull DmModels.DeviceList list) {
        phones.removeAllViews();
        boolean mine = list.thisDevice != null && list.thisDevice.active();
        DmModels.Device waits = null;
        for (DmModels.Device d : list.devices) {
            ViewRoomRowBinding r = door(phones, d.active() ? R.drawable.ic_smartphone : R.drawable.ic_clock, R.string.dm_device_this, 0, () -> {
                if (!d.active() && mine) approve(d);
                else remove(d);
            });
            r.title.setText(d.isThisDevice ? a.getString(R.string.room_w_this, nameOf(d)) : nameOf(d));
            r.subtitle.setVisibility(android.view.View.VISIBLE);
            r.subtitle.setText(d.active() ? a.getString(R.string.dm_device_active, Formats.relative(d.lastSeenAt))
                    : a.getString(R.string.dm_device_pending, DmEngine.approveCode(d.identitySignKey)));
            if (!d.active() && !d.isThisDevice && waits == null) waits = d;
        }
        // Came here from "approve your new device": ask straight away
        if (mine && waits != null && !asked && a.at() == RoomView.WHISPERS) {
            asked = true;
            approve(waits);
        }
    }

    private void approve(@NonNull DmModels.Device d) {
        ConfessDialog.with(a)
                .icon(R.drawable.ic_shield)
                .title(R.string.dm_device_approve_title)
                .body(a.getString(R.string.dm_device_approve_body, nameOf(d), DmEngine.approveCode(d.identitySignKey)))
                .primary(R.string.dm_device_approve, dlg -> {
                    dlg.busy(true);
                    engine.approve(d, new DmEngine.Done<DmModels.Device>() {
                        @Override public void ok(DmModels.Device v) {
                            dlg.done(null);
                            Note.ok(a.root(), R.string.dm_device_approved, Snackbar.LENGTH_SHORT).show();
                            loadPhones();
                        }

                        @Override public void fail(@NonNull ApiException e) { dlg.error(e.userMessage(a)); }
                    });
                })
                .secondary(R.string.dm_device_not_me, () -> drop(d))
                .show();
    }

    private void remove(@NonNull DmModels.Device d) {
        ConfessDialog.with(a)
                .icon(R.drawable.ic_trash)
                .title(R.string.dm_device_remove_title)
                .body(R.string.dm_device_remove_body)
                .danger()
                .primary(R.string.dm_device_remove, dlg -> {
                    dlg.dismiss();
                    drop(d);
                })
                .secondary(R.string.action_cancel, null)
                .show();
    }

    private void drop(@NonNull DmModels.Device d) {
        engine.removeDevice(d, new DmEngine.Done<Boolean>() {
            @Override public void ok(Boolean v) { loadPhones(); }

            @Override public void fail(@NonNull ApiException e) { say(e); }
        });
    }

    private void startOver() {
        ConfessDialog.with(a)
                .icon(R.drawable.ic_alert)
                .title(R.string.dm_reset_title)
                .body(R.string.dm_reset_body)
                .danger()
                .primary(R.string.dm_reset_confirm, dlg -> {
                    dlg.busy(true);
                    engine.resetKeys(new DmEngine.Done<Boolean>() {
                        @Override public void ok(Boolean v) {
                            dlg.done(null);
                            loadPhones();
                        }

                        @Override public void fail(@NonNull ApiException e) {
                            dlg.busy(false);
                            dlg.error(e.userMessage(a));
                        }
                    });
                })
                .secondary(R.string.action_cancel, null)
                .show();
    }

    private void say(@NonNull ApiException e) {
        Note.bad(a.root(), e.userMessage(a), Snackbar.LENGTH_LONG).show();
    }
}
