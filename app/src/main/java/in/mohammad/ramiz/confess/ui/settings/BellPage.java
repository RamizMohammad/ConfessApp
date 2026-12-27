package in.mohammad.ramiz.confess.ui.settings;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.Ringtone;
import android.media.RingtoneManager;
import android.net.Uri;
import android.provider.Settings;
import android.view.View;
import android.widget.LinearLayout;

import androidx.activity.result.ActivityResult;
import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;

import com.google.android.material.snackbar.Snackbar;
import com.google.gson.JsonObject;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Haptics;
import in.mohammad.ramiz.confess.core.push.NotificationSound;
import in.mohammad.ramiz.confess.core.push.Push;
import in.mohammad.ramiz.confess.core.push.SoundLibrary;
import in.mohammad.ramiz.confess.data.api.ApiCallback;
import in.mohammad.ramiz.confess.data.api.ApiException;
import in.mohammad.ramiz.confess.data.model.Me;
import in.mohammad.ramiz.confess.data.model.NotificationPrefs;
import in.mohammad.ramiz.confess.data.repo.ActivityRepository;
import in.mohammad.ramiz.confess.data.repo.UserRepository;
import in.mohammad.ramiz.confess.data.session.SessionManager;
import in.mohammad.ramiz.confess.databinding.ViewRoomRowBinding;
import in.mohammad.ramiz.confess.ui.components.ChoiceSheet;
import in.mohammad.ramiz.confess.ui.components.Note;

/**
 * The bell: which pushes Confess sends this account (kept on the server, so on every phone), and how they sound on
 * this phone. The first switch is for all of them. It rings when something is switched on; when all is off it's grey.
 * What's switched off is still on the Notifications page.
 */
final class BellPage extends RoomPage {

    private interface Kind {
        @Nullable Boolean get(@NonNull NotificationPrefs p);

        void set(@NonNull NotificationPrefs p, @NonNull Boolean on);
    }

    private final UserRepository users = new UserRepository();
    private final ViewRoomRowBinding all, sound;
    private final View silentPlate;
    private final Map<ViewRoomRowBinding, Kind> kinds = new LinkedHashMap<>();
    @Nullable private Me me;
    private boolean busy;

    BellPage(@NonNull SettingsActivity a) {
        super(a, RoomView.BELL);
        LinearLayout p = plate();
        all = toggle(p, R.drawable.ic_bell, R.string.room_bell, R.string.room_bell_on, this::switchAll);

        LinearLayout warn = plate();
        warn.setBackgroundResource(R.drawable.bg_plate_error);
        door(warn, R.drawable.ic_alert, R.string.room_sound_off, R.string.room_sound_off_sub, this::soundOn);
        silentPlate = warn;

        p = group(R.string.room_group_you);
        kind(p, R.drawable.ic_heart, R.string.room_n_felt, R.string.room_n_felt_sub, new Kind() {
            @Override public Boolean get(@NonNull NotificationPrefs n) { return n.likes; }

            @Override public void set(@NonNull NotificationPrefs n, @NonNull Boolean on) { n.likes = on; }
        });
        kind(p, R.drawable.ic_message, R.string.room_n_answers, R.string.room_n_answers_sub, new Kind() {
            @Override public Boolean get(@NonNull NotificationPrefs n) { return n.comments; }

            @Override public void set(@NonNull NotificationPrefs n, @NonNull Boolean on) { n.comments = on; }
        });
        kind(p, R.drawable.ic_user, R.string.room_n_followers, R.string.room_n_followers_sub, new Kind() {
            @Override public Boolean get(@NonNull NotificationPrefs n) { return n.follows; }

            @Override public void set(@NonNull NotificationPrefs n, @NonNull Boolean on) { n.follows = on; }
        });
        kind(p, R.drawable.ic_at_sign, R.string.room_n_mentions, R.string.room_n_mentions_sub, new Kind() {
            @Override public Boolean get(@NonNull NotificationPrefs n) { return n.mentions; }

            @Override public void set(@NonNull NotificationPrefs n, @NonNull Boolean on) { n.mentions = on; }
        });

        p = group(R.string.room_group_writing);
        kind(p, R.drawable.ic_letters, R.string.room_n_following, 0, new Kind() {
            @Override public Boolean get(@NonNull NotificationPrefs n) { return n.followingPosts; }

            @Override public void set(@NonNull NotificationPrefs n, @NonNull Boolean on) { n.followingPosts = on; }
        });
        kind(p, R.drawable.ic_book, R.string.room_n_chapters, R.string.room_n_chapters_sub, new Kind() {
            @Override public Boolean get(@NonNull NotificationPrefs n) { return n.bookChapters; }

            @Override public void set(@NonNull NotificationPrefs n, @NonNull Boolean on) { n.bookChapters = on; }
        });
        kind(p, R.drawable.ic_globe, R.string.room_n_everyone, R.string.room_n_everyone_sub, new Kind() {
            @Override public Boolean get(@NonNull NotificationPrefs n) { return n.newPosts; }

            @Override public void set(@NonNull NotificationPrefs n, @NonNull Boolean on) { n.newPosts = on; }
        });
        kind(p, R.drawable.ic_moon, R.string.room_n_nudges, R.string.room_n_nudges_sub, new Kind() {
            @Override public Boolean get(@NonNull NotificationPrefs n) { return n.nudges; }

            @Override public void set(@NonNull NotificationPrefs n, @NonNull Boolean on) { n.nudges = on; }
        });

        p = group(R.string.room_group_sound);
        sound = door(p, R.drawable.ic_music, R.string.room_sound, 0, this::chooseSound);
        ViewRoomRowBinding ring = row(p, R.drawable.ic_bell_echo, R.string.room_sound_try, 0, this::test);
        value(ring, a.getString(R.string.room_sound_ring));
        ring.value.setTextColor(ContextCompat.getColor(a, R.color.amber));
        door(p, R.drawable.ic_settings, R.string.room_sound_more, R.string.room_sound_more_sub, this::phone);
        renderSound();
    }

    private void kind(@NonNull LinearLayout p, @DrawableRes int icon, @StringRes int name, @StringRes int under, @NonNull Kind k) {
        ViewRoomRowBinding[] r = new ViewRoomRowBinding[1];
        r[0] = toggle(p, icon, name, under, () -> switchKind(r[0], k));
        kinds.put(r[0], k);
    }

    // ── What rings ───────────────────────────────────────────────────────────

    @Override
    protected void render(@NonNull Me m) {
        me = m;
        if (busy) return;
        turn(all, m.pushEnabled);
        under(all, m.pushEnabled ? R.string.room_bell_on : R.string.room_bell_off);
        NotificationPrefs p = m.notifications != null ? m.notifications : new NotificationPrefs();
        for (Map.Entry<ViewRoomRowBinding, Kind> e : kinds.entrySet()) {
            turn(e.getKey(), NotificationPrefs.on(e.getValue().get(p)));
            usable(e.getKey().row, m.pushEnabled);
        }
    }

    private void switchAll() {
        if (busy || me == null) return;
        busy = true;
        boolean on = !me.pushEnabled;
        Haptics.tick(a);
        turn(all, on);
        a.room().setQuiet(!on, true);
        if (on) a.room().ring();
        new ActivityRepository().setPushEnabled(on, new ApiCallback<JsonObject>() {
            @Override public void onSuccess(JsonObject data) {
                busy = false;
                me.pushEnabled = on;
                SessionManager.get().cacheMe(me);
                a.show(me);
                if (on) Push.sync(a);
            }

            @Override public void onError(ApiException e) {
                busy = false;
                turn(all, !on);
                a.room().setQuiet(on, true);
                say(e);
            }
        });
    }

    private void switchKind(@NonNull ViewRoomRowBinding r, @NonNull Kind k) {
        if (busy || me == null || !me.pushEnabled) return;
        busy = true;
        boolean on = !NotificationPrefs.on(k.get(me.notifications != null ? me.notifications : new NotificationPrefs()));
        Haptics.tick(a);
        turn(r, on);
        if (on) a.room().ring();
        NotificationPrefs change = new NotificationPrefs();
        k.set(change, on);
        users.setNotificationPrefs(change, new ApiCallback<NotificationPrefs>() {
            @Override public void onSuccess(NotificationPrefs saved) {
                busy = false;
                me.notifications = saved;
                SessionManager.get().cacheMe(me);
                a.show(me);
            }

            @Override public void onError(ApiException e) {
                busy = false;
                turn(r, !on);
                say(e);
            }
        });
    }

    private void say(@NonNull ApiException e) {
        Note.bad(a.root(), e.userMessage(a), Snackbar.LENGTH_SHORT).show();
    }

    // ── How it sounds on this phone ──────────────────────────────────────────

    @Override
    protected void onResume() {
        renderSound();                                      // back from the phone's own settings
    }

    private void renderSound() {
        value(sound, NotificationSound.label(a));
        silentPlate.setVisibility(Push.soundOff(a) ? View.VISIBLE : View.GONE);
    }

    private void phone() {
        a.startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, a.getPackageName()));
    }

    private void soundOn() {
        try {
            a.startActivity(Push.soundSettings(a));
        } catch (Exception e) {
            phone();
        }
    }

    private void chooseSound() {
        int kind = NotificationSound.kind(a);
        ChoiceSheet.with(a)
                .title(R.string.nsound_title)
                .subtitle(R.string.nsound_title_sub)
                .option(R.drawable.ic_music, R.string.nsound_library, R.string.nsound_library_sub, kind == NotificationSound.LIBRARY, this::chooseOurs)
                .option(R.drawable.ic_bell, R.string.nsound_default, R.string.nsound_default_sub, kind == NotificationSound.DEFAULT,
                        () -> use(NotificationSound.DEFAULT, null, null))
                .option(R.drawable.ic_settings, R.string.nsound_pick_phone, R.string.nsound_pick_phone_sub, kind == NotificationSound.PHONE, this::choosePhones)
                .option(R.drawable.ic_heart, R.string.nsound_pick_file, R.string.nsound_pick_file_sub, kind == NotificationSound.FILE,
                        () -> a.soundFile.launch(new String[]{"audio/*"}))
                .option(R.drawable.ic_moon, R.string.nsound_silent, R.string.nsound_silent_sub, kind == NotificationSound.SILENT,
                        () -> use(NotificationSound.SILENT, null, null))
                .show();
    }

    /** Confess's own sounds: tap one to hear it, then "Use this sound". */
    private void chooseOurs() {
        List<SoundLibrary.Sound> sounds = SoundLibrary.ALL;
        SoundLibrary.Sound now = SoundLibrary.current(a);
        SoundLibrary.Preview preview = new SoundLibrary.Preview();
        ChoiceSheet sheet = ChoiceSheet.with(a).title(R.string.nsound_library).subtitle(R.string.slib_subtitle);
        for (SoundLibrary.Sound s : sounds) sheet.option(R.drawable.ic_music, s.name, s.about, s == now, null);
        sheet.onMark(i -> preview.play(a, sounds.get(i).uri(a)))
                .confirm(R.string.slib_use, false, i -> {
                    preview.stop();
                    SoundLibrary.Sound s = sounds.get(i);
                    use(NotificationSound.LIBRARY, s.uri(a), a.getString(s.name));
                })
                .onDismiss(preview::stop)
                .show();
    }

    /** Android's own list of notification sounds, opened at the current one. */
    private void choosePhones() {
        a.phoneSound.launch(new Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
                .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_NOTIFICATION)
                .putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, a.getString(R.string.nsound_title))
                .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, true)
                .putExtra(RingtoneManager.EXTRA_RINGTONE_DEFAULT_URI, Settings.System.DEFAULT_NOTIFICATION_URI)
                .putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, NotificationSound.uri(a)));
    }

    void phonePicked(@NonNull ActivityResult r) {
        if (r.getResultCode() != Activity.RESULT_OK || r.getData() == null) return;
        @SuppressWarnings("deprecation")                    // the typed one is for Android 13 and newer only
        Uri uri = r.getData().getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI);
        if (uri == null) {
            use(NotificationSound.SILENT, null, null);
        } else if (uri.equals(Settings.System.DEFAULT_NOTIFICATION_URI)) {
            use(NotificationSound.DEFAULT, null, null);
        } else {
            Ringtone tone = RingtoneManager.getRingtone(a, uri);
            use(NotificationSound.PHONE, uri, tone != null ? tone.getTitle(a) : null);
        }
    }

    void filePicked(@Nullable Uri picked) {
        if (picked == null) return;
        value(sound, a.getString(R.string.nsound_importing));
        java.util.concurrent.ExecutorService work = Executors.newSingleThreadExecutor();
        work.execute(() -> {
            Uri copy = NotificationSound.importFile(a, picked);
            String name = NotificationSound.displayName(a, picked);
            a.runOnUiThread(() -> {
                if (a.isFinishing() || a.isDestroyed()) return;
                if (copy == null) {
                    renderSound();
                    Note.bad(a.root(), R.string.nsound_import_failed, Snackbar.LENGTH_LONG).show();
                } else {
                    use(NotificationSound.FILE, copy, name);
                }
            });
        });
        work.shutdown();
    }

    /** Keep it (new channels, the server is told), show it, and let them hear it. */
    private void use(int kind, @Nullable Uri uri, @Nullable String label) {
        NotificationSound.choose(a, kind, uri, label);
        Haptics.tick(a);
        renderSound();
        Uri play = NotificationSound.uri(a);
        if (play != null) {
            a.room().ring();
            try {
                Ringtone tone = RingtoneManager.getRingtone(a, play);
                if (tone != null) tone.play();
            } catch (Exception ignored) { }
        }
        Note.ok(a.root(), a.getString(R.string.nsound_saved, NotificationSound.label(a)), Snackbar.LENGTH_SHORT).show();
    }

    /** A real notification, with the sound, the vibration and the pop-up real ones come with. */
    private void test() {
        if (ContextCompat.checkSelfPermission(a, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED || Push.soundOff(a)) {
            renderSound();
            Note.bad(a.root(), R.string.nsound_off_warning, Snackbar.LENGTH_LONG).setAction(R.string.nsound_fix, v -> soundOn()).show();
            return;
        }
        a.room().ring();
        Push.ensureChannels(a);
        NotificationManagerCompat.from(a).notify(0x5EED, new NotificationCompat.Builder(a, Push.channelId(a, Push.CHANNEL_ACTIVITY))
                .setSmallIcon(R.drawable.ic_stat_confess)
                .setColor(ContextCompat.getColor(a, R.color.amber))
                .setContentTitle(a.getString(R.string.nsound_test_title))
                .setContentText(a.getString(R.string.nsound_test_body))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .build());
    }
}
