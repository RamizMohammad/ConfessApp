package in.mohammad.ramiz.confess.ui.dm;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.material.snackbar.Snackbar;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Formats;
import in.mohammad.ramiz.confess.core.push.DmNotify;
import in.mohammad.ramiz.confess.data.api.ApiException;
import in.mohammad.ramiz.confess.data.dm.DmEngine;
import in.mohammad.ramiz.confess.data.dm.DmEvents;
import in.mohammad.ramiz.confess.data.dm.DmModels;
import in.mohammad.ramiz.confess.databinding.ActivityDmSettingsBinding;
import in.mohammad.ramiz.confess.databinding.ViewSettingRowBinding;
import in.mohammad.ramiz.confess.ui.base.BaseActivity;
import in.mohammad.ramiz.confess.ui.components.ChoiceSheet;
import in.mohammad.ramiz.confess.ui.components.ConfessDialog;
import in.mohammad.ramiz.confess.ui.util.EdgeInsets;

/**
 * Settings → Messages: who can message me, the default timer for new chats, read receipts,
 * typing, notifications, and the devices that have my message keys (approve / remove a device,
 * reset everything).
 */
public class MessageSettingsActivity extends BaseActivity {

    private ActivityDmSettingsBinding b;
    private DmEngine engine;
    @Nullable private DmModels.Settings settings;
    private boolean askedApproval;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        b = ActivityDmSettingsBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());
        EdgeInsets.padTop(b.topBar);
        EdgeInsets.padBottom(b.scroll, false);
        engine = DmEngine.get(this);
        b.back.setOnClickListener(v -> getOnBackPressedDispatcher().onBackPressed());

        setup(b.who, R.drawable.ic_users, R.string.dm_settings_who, false);
        setup(b.timer, R.drawable.ic_clock, R.string.dm_settings_timer, false);
        setup(b.receipts, R.drawable.ic_check_check, R.string.dm_settings_receipts, true);
        sub(b.receipts, R.string.dm_settings_receipts_sub);
        setup(b.typing, R.drawable.ic_pencil, R.string.dm_settings_typing, true);
        sub(b.typing, R.string.dm_settings_typing_sub);
        setup(b.notify, R.drawable.ic_bell, R.string.dm_settings_notify, true);
        setup(b.showText, R.drawable.ic_eye, R.string.dm_settings_show_text, true);
        sub(b.showText, R.string.dm_settings_show_text_sub);
        setup(b.reset, R.drawable.ic_refresh, R.string.dm_settings_reset, false);
        sub(b.reset, R.string.dm_settings_reset_sub);
        b.reset.title.setTextColor(getColor(R.color.brick_text));
        b.reset.icon.setImageTintList(android.content.res.ColorStateList.valueOf(getColor(R.color.brick_text)));

        b.who.row.setOnClickListener(v -> pickWho());
        b.timer.row.setOnClickListener(v -> DmUi.timerSheet(this, settings != null ? settings.defaultTimer : 86400, secs -> {
            DmModels.SettingsPatch p = new DmModels.SettingsPatch();
            p.defaultTimer = secs;
            save(p);
        }));
        b.receipts.row.setOnClickListener(v -> {
            DmModels.SettingsPatch p = new DmModels.SettingsPatch();
            p.readReceipts = !b.receipts.toggle.isChecked();
            save(p);
        });
        b.typing.row.setOnClickListener(v -> {
            DmModels.SettingsPatch p = new DmModels.SettingsPatch();
            p.typing = !b.typing.toggle.isChecked();
            save(p);
        });
        b.notify.row.setOnClickListener(v -> {
            DmModels.SettingsPatch p = new DmModels.SettingsPatch();
            p.notifications = !b.notify.toggle.isChecked();
            save(p);
        });
        b.showText.toggle.setChecked(DmNotify.showText(this));
        b.showText.row.setOnClickListener(v -> {
            boolean on = !b.showText.toggle.isChecked();
            DmNotify.setShowText(this, on);
            b.showText.toggle.setChecked(on);
        });
        b.reset.row.setOnClickListener(v -> confirmReset());

        settings = engine.cachedSettings();
        render();
        engine.loadSettings(new DmEngine.Done<DmModels.Settings>() {
            @Override public void ok(DmModels.Settings s) {
                settings = s;
                render();
            }
            @Override public void fail(@NonNull ApiException e) { snack(e); }
        });
        DmEvents.devices().observe(this, t -> loadDevices());
        DmEvents.setup().observe(this, s -> loadDevices());
    }

    @Override
    protected void onResume() {
        super.onResume();
        engine.ensureOn(null);                        // made automatically if this phone has no keys yet
    }

    private static void setup(ViewSettingRowBinding r, int icon, int title, boolean toggle) {
        r.icon.setImageResource(icon);
        r.title.setText(title);
        r.toggle.setVisibility(toggle ? View.VISIBLE : View.GONE);
        r.chevron.setVisibility(toggle ? View.GONE : View.VISIBLE);
    }

    private static void sub(ViewSettingRowBinding r, int text) {
        r.subtitle.setVisibility(View.VISIBLE);
        r.subtitle.setText(text);
    }

    private void render() {
        DmModels.Settings s = settings;
        boolean have = s != null;
        for (ViewSettingRowBinding r : new ViewSettingRowBinding[]{b.who, b.timer, b.receipts, b.typing, b.notify}) {
            r.row.setEnabled(have);
            r.row.setAlpha(have ? 1f : 0.4f);
        }
        if (s == null) return;
        b.who.value.setVisibility(View.VISIBLE);
        b.who.value.setText("following".equals(s.who) ? R.string.dm_who_following
                : "nobody".equals(s.who) ? R.string.dm_who_nobody : R.string.dm_who_everyone);
        b.timer.value.setVisibility(View.VISIBLE);
        b.timer.value.setText(DmUi.timer(this, s.defaultTimer));
        b.receipts.toggle.setChecked(s.readReceipts);
        b.typing.toggle.setChecked(s.typing);
        b.notify.toggle.setChecked(s.notifications);
    }

    private void save(@NonNull DmModels.SettingsPatch p) {
        engine.updateSettings(p, new DmEngine.Done<DmModels.Settings>() {
            @Override public void ok(DmModels.Settings s) {
                settings = s;
                render();
            }
            @Override public void fail(@NonNull ApiException e) { snack(e); }
        });
    }

    private void pickWho() {
        String cur = settings != null ? settings.who : "everyone";
        String[] keys = {"everyone", "following", "nobody"};
        int[] labels = {R.string.dm_who_everyone, R.string.dm_who_following, R.string.dm_who_nobody};
        int[] subs = {R.string.dm_who_everyone_sub, R.string.dm_who_following_sub, R.string.dm_who_nobody_sub};
        ChoiceSheet sheet = ChoiceSheet.with(this).title(R.string.dm_settings_who);
        for (int i = 0; i < keys.length; i++) {
            String k = keys[i];
            sheet.option(0, labels[i], subs[i], k.equals(cur), () -> {
                DmModels.SettingsPatch p = new DmModels.SettingsPatch();
                p.who = k;
                save(p);
            });
        }
        sheet.show();
    }

    // ── Devices ──────────────────────────────────────────────────────────────

    private void loadDevices() {
        DmEvents.Setup s = DmEvents.currentSetup();
        if (s == DmEvents.Setup.NONE || s == DmEvents.Setup.SETTING_UP || s == DmEvents.Setup.FAILED) {
            b.devices.removeAllViews();
            ViewSettingRowBinding r = ViewSettingRowBinding.inflate(LayoutInflater.from(this), b.devices, true);
            boolean failed = s == DmEvents.Setup.FAILED;
            setup(r, R.drawable.ic_lock, failed ? R.string.dm_setup_failed_title : R.string.dm_securing_title, false);
            sub(r, failed ? R.string.dm_setup_failed_body : R.string.dm_securing_body);
            r.chevron.setVisibility(failed ? View.VISIBLE : View.GONE);
            r.row.setOnClickListener(failed ? v -> engine.ensureOn(null) : null);
            r.row.setClickable(failed);
            return;
        }
        engine.devices(new DmEngine.Done<DmModels.DeviceList>() {
            @Override public void ok(DmModels.DeviceList list) { renderDevices(list); }
            @Override public void fail(@NonNull ApiException e) { }
        });
    }

    private void renderDevices(@NonNull DmModels.DeviceList list) {
        b.devices.removeAllViews();
        boolean thisActive = list.thisDevice != null && list.thisDevice.active();
        DmModels.Device firstPending = null;
        for (DmModels.Device d : list.devices) {
            ViewSettingRowBinding r = ViewSettingRowBinding.inflate(LayoutInflater.from(this), b.devices, true);
            r.icon.setImageResource(d.active() ? R.drawable.ic_shield : R.drawable.ic_clock);
            String label = d.label == null || d.label.isEmpty() ? d.platform : d.label;
            r.title.setText(d.isThisDevice ? label + " · " + getString(R.string.dm_device_this) : label);
            r.subtitle.setVisibility(View.VISIBLE);
            r.subtitle.setText(d.active()
                    ? getString(R.string.dm_device_active, Formats.relative(d.lastSeenAt))
                    : getString(R.string.dm_device_pending, DmEngine.approveCode(d.identitySignKey)));
            r.chevron.setVisibility(View.VISIBLE);
            r.row.setOnClickListener(v -> {
                if (!d.active() && thisActive) askApprove(d);
                else confirmRemove(d);
            });
            if (!d.active() && !d.isThisDevice && firstPending == null) firstPending = d;
        }
        // Came here from "approve your new device": ask straight away.
        if (thisActive && firstPending != null && !askedApproval) {
            askedApproval = true;
            askApprove(firstPending);
        }
    }

    private void askApprove(@NonNull DmModels.Device d) {
        String label = d.label == null || d.label.isEmpty() ? d.platform : d.label;
        ConfessDialog.with(this)
                .icon(R.drawable.ic_shield)
                .title(R.string.dm_device_approve_title)
                .body(getString(R.string.dm_device_approve_body, label, DmEngine.approveCode(d.identitySignKey)))
                .primary(R.string.dm_device_approve, dlg -> {
                    dlg.busy(true);
                    engine.approve(d, new DmEngine.Done<DmModels.Device>() {
                        @Override public void ok(DmModels.Device v) {
                            dlg.dismiss();
                            Snackbar.make(b.root, R.string.dm_device_approved, Snackbar.LENGTH_SHORT).show();
                            loadDevices();
                        }
                        @Override public void fail(@NonNull ApiException e) {
                            dlg.busy(false);
                            dlg.error(e.userMessage(MessageSettingsActivity.this));
                        }
                    });
                })
                .secondary(R.string.dm_device_not_me, () -> engine.removeDevice(d, new DmEngine.Done<Boolean>() {
                    @Override public void ok(Boolean v) { loadDevices(); }
                    @Override public void fail(@NonNull ApiException e) { snack(e); }
                }))
                .show();
    }

    private void confirmRemove(@NonNull DmModels.Device d) {
        ConfessDialog.with(this)
                .icon(R.drawable.ic_trash)
                .title(R.string.dm_device_remove_title)
                .body(R.string.dm_device_remove_body)
                .danger()
                .primary(R.string.dm_device_remove, dlg -> {
                    dlg.dismiss();
                    engine.removeDevice(d, new DmEngine.Done<Boolean>() {
                        @Override public void ok(Boolean v) { loadDevices(); }
                        @Override public void fail(@NonNull ApiException e) { snack(e); }
                    });
                })
                .secondary(R.string.action_cancel, null)
                .show();
    }

    private void confirmReset() {
        ConfessDialog.with(this)
                .icon(R.drawable.ic_alert)
                .title(R.string.dm_reset_title)
                .body(R.string.dm_reset_body)
                .danger()
                .primary(R.string.dm_reset_confirm, dlg -> {
                    dlg.busy(true);
                    engine.resetKeys(new DmEngine.Done<Boolean>() {
                        @Override public void ok(Boolean v) {
                            dlg.dismiss();
                            loadDevices();
                        }
                        @Override public void fail(@NonNull ApiException e) {
                            dlg.busy(false);
                            dlg.error(e.userMessage(MessageSettingsActivity.this));
                        }
                    });
                })
                .secondary(R.string.action_cancel, null)
                .show();
    }

    private void snack(@NonNull ApiException e) {
        Snackbar.make(b.root, e.userMessage(this), Snackbar.LENGTH_LONG).show();
    }
}
