package in.mohammad.ramiz.confess.ui.settings;

import android.text.Spannable;
import android.text.SpannableString;
import android.text.style.ForegroundColorSpan;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.StringRes;
import androidx.core.content.ContextCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import java.text.Normalizer;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.data.locale.AppLanguage;
import in.mohammad.ramiz.confess.databinding.ItemRoomFoundBinding;
import in.mohammad.ramiz.confess.databinding.ViewRoomFindBinding;
import in.mohammad.ramiz.confess.ui.util.EdgeInsets;
import in.mohammad.ramiz.confess.ui.util.Motion;
import in.mohammad.ramiz.confess.ui.util.SimpleTextWatcher;

/**
 * Finding a setting by its name, or by another word people use for it ("dark mode", "screenshot"). A tap on one opens
 * its page, scrolls to it and lights it for a moment. On the Language page it finds languages instead, by their own
 * name or by what they're called here.
 */
final class SettingsFind {

    /** Name, page, other words for it (0 = none). */
    private static final int[][] ALL = {
            {R.string.room_picture, RoomView.MAIN, R.string.room_like_picture}, {R.string.room_pic_make, RoomView.PICTURE, R.string.room_like_make},
            {R.string.room_pic_about, RoomView.PICTURE, R.string.room_like_about}, {R.string.room_pic_email, RoomView.PICTURE, 0},
            {R.string.room_pic_birthday, RoomView.PICTURE, R.string.room_like_birthday}, {R.string.room_pic_phone, RoomView.PICTURE, R.string.room_like_phone},
            {R.string.room_pic_gender, RoomView.PICTURE, 0},
            {R.string.room_look, RoomView.MAIN, 0}, {R.string.room_stories, RoomView.MAIN, R.string.room_like_stories}, {R.string.room_bar, RoomView.MAIN, 0}, {R.string.room_book_pages, RoomView.MAIN, 0},
            {R.string.room_language, RoomView.MAIN, R.string.room_like_language}, {R.string.room_bell, RoomView.BELL, R.string.room_like_push}, {R.string.room_whispers, RoomView.MAIN, 0},
            {R.string.room_lock, RoomView.MAIN, 0}, {R.string.room_devices, RoomView.MAIN, R.string.room_like_devices}, {R.string.room_friends, RoomView.MAIN, R.string.room_like_friends},
            {R.string.room_blocked, RoomView.MAIN, R.string.room_like_blocked}, {R.string.room_help, RoomView.MAIN, R.string.room_like_help}, {R.string.room_sign_out, RoomView.MAIN, 0},
            {R.string.room_delete, RoomView.MAIN, 0}, {R.string.devices_sign_out_all, RoomView.DEVICES, R.string.room_like_devices},
            {R.string.room_dark, RoomView.LOOK, R.string.room_like_dark}, {R.string.room_paper, RoomView.LOOK, R.string.room_like_paper},
            {R.string.room_words, RoomView.LOOK, 0}, {R.string.room_text_size, RoomView.LOOK, R.string.room_like_size}, {R.string.room_lines, RoomView.LOOK, 0},
            {R.string.room_typeface, RoomView.LOOK, R.string.room_like_font}, {R.string.room_bursts, RoomView.LOOK, 0},
            {R.string.room_tabs, RoomView.BAR, 0}, {R.string.room_bar_where, RoomView.BAR, 0}, {R.string.room_bar_made, RoomView.BAR, 0},
            {R.string.room_bar_clear, RoomView.BAR, 0}, {R.string.room_bar_names, RoomView.BAR, 0}, {R.string.room_bar_closes, RoomView.BAR, 0}, {R.string.room_bar_moves, RoomView.BAR, 0},
            {R.string.room_bar_reset, RoomView.BAR, 0},
            {R.string.room_lock_password, RoomView.LOCK, R.string.room_like_password}, {R.string.room_lock_again, RoomView.LOCK, 0},
            {R.string.room_lock_finger, RoomView.LOCK, R.string.room_like_finger}, {R.string.room_lock_shake, RoomView.LOCK, 0},
            {R.string.room_lock_change, RoomView.LOCK, 0}, {R.string.room_private, RoomView.LOCK, R.string.room_like_private},
            {R.string.room_counts, RoomView.LOCK, 0}, {R.string.room_crashes, RoomView.LOCK, 0},
            {R.string.room_book_page, RoomView.BOOK, R.string.room_like_book_page}, {R.string.room_text_size, RoomView.BOOK, R.string.room_like_size},
            {R.string.room_lines, RoomView.BOOK, 0}, {R.string.room_typeface, RoomView.BOOK, R.string.room_like_font}, {R.string.room_book_turns, RoomView.BOOK, 0},
            {R.string.room_book_lines, RoomView.BOOK, 0}, {R.string.room_book_edge, RoomView.BOOK, R.string.room_like_edge}, {R.string.room_book_keys, RoomView.BOOK, 0},
            {R.string.room_book_light, RoomView.BOOK, R.string.room_like_light}, {R.string.room_book_tone, RoomView.BOOK, 0},
            {R.string.room_n_felt, RoomView.BELL, 0}, {R.string.room_n_answers, RoomView.BELL, 0}, {R.string.room_n_followers, RoomView.BELL, 0},
            {R.string.room_n_mentions, RoomView.BELL, 0}, {R.string.room_n_following, RoomView.BELL, 0}, {R.string.room_n_chapters, RoomView.BELL, 0},
            {R.string.room_n_everyone, RoomView.BELL, 0}, {R.string.room_n_nudges, RoomView.BELL, 0}, {R.string.room_sound, RoomView.BELL, R.string.room_like_sound},
            {R.string.room_sound_try, RoomView.BELL, 0}, {R.string.room_sound_more, RoomView.BELL, 0},
            {R.string.room_w_who, RoomView.WHISPERS, 0}, {R.string.room_w_new, RoomView.WHISPERS, R.string.room_like_last},
            {R.string.room_w_read, RoomView.WHISPERS, R.string.room_like_read}, {R.string.room_w_typing, RoomView.WHISPERS, R.string.room_like_typing},
            {R.string.room_w_ring, RoomView.WHISPERS, 0}, {R.string.room_w_words, RoomView.WHISPERS, 0}, {R.string.room_w_reset, RoomView.WHISPERS, 0},
            {R.string.room_new, RoomView.HELP, 0}, {R.string.room_tour, RoomView.HELP, 0}, {R.string.room_updates, RoomView.HELP, 0},
            {R.string.room_idea, RoomView.HELP, R.string.room_like_idea}, {R.string.room_broken, RoomView.HELP, R.string.room_like_broken},
            {R.string.room_rate, RoomView.HELP, 0}, {R.string.room_guidelines, RoomView.HELP, 0}, {R.string.room_privacy, RoomView.HELP, 0}};
    private static final int[] FIRST = {R.string.room_text_size, R.string.room_lock_password, R.string.room_sound, R.string.room_dark};
    private static final int MOST = 12, FEW = 6;

    private final SettingsActivity a;
    private final ViewRoomFindBinding b;
    private boolean open;
    /** On the Language page. */
    private boolean tongues;

    SettingsFind(@NonNull SettingsActivity a, @NonNull FrameLayout root) {
        this.a = a;
        b = ViewRoomFindBinding.inflate(LayoutInflater.from(a), root, false);
        root.addView(b.look, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        b.look.setVisibility(View.GONE);
        EdgeInsets.padTop(b.bar);
        EdgeInsets.padBottom(b.scroll, true);
        b.close.setOnClickListener(v -> close());
        b.input.addTextChangedListener(new SimpleTextWatcher(this::look));
        b.input.setOnEditorActionListener((v, action, e) -> {
            keys(false);
            return true;
        });
    }

    boolean isOpen() {
        return open;
    }

    /** The field grows out of the icon that was tapped. */
    void open() {
        open = true;
        tongues = a.at() == RoomView.LANGUAGE;
        b.input.setHint(tongues ? R.string.room_lang_find : R.string.room_find_hint);
        b.input.setText("");
        look("");
        View all = b.look, field = b.input;
        all.animate().cancel();
        field.animate().cancel();
        all.setVisibility(View.VISIBLE);
        if (Motion.enabled()) {
            all.setAlpha(0f);
            all.animate().alpha(1f).setDuration(220).start();
            field.post(() -> field.setPivotX(field.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL ? 0f : field.getWidth()));
            field.setScaleX(.2f);
            field.setAlpha(0f);
            field.animate().scaleX(1f).alpha(1f).setDuration(340).setInterpolator(Motion.ARRIVE).start();
        }
        field.requestFocus();
        keys(true);
        a.backs();
    }

    void close() {
        if (!open) return;
        open = false;
        keys(false);
        View all = b.look;
        all.animate().cancel();
        if (Motion.enabled()) all.animate().alpha(0f).setDuration(220).withEndAction(() -> {
            if (!open) all.setVisibility(View.GONE);
        }).start();
        else all.setVisibility(View.GONE);
        b.input.clearFocus();
        a.backs();
    }

    private void keys(boolean on) {
        androidx.core.view.WindowInsetsControllerCompat c = WindowCompat.getInsetsController(a.getWindow(), b.input);
        if (on) b.input.post(() -> {
            if (open) c.show(WindowInsetsCompat.Type.ime());
        });
        else c.hide(WindowInsetsCompat.Type.ime());
    }

    private void look(@NonNull String typed) {
        String t = typed.trim().toLowerCase(Locale.getDefault());
        b.found.removeAllViews();
        if (tongues) {
            languages(fold(typed.trim()));
            return;
        }
        int n = 0;
        if (t.isEmpty()) {
            for (int f : FIRST) for (int[] s : ALL) if (s[0] == f) {
                hit(s, 0, 0);
                break;
            }
        } else {
            // By name first, then by the other words
            for (int turn = 0; turn < 2; turn++) for (int[] s : ALL) {
                if (n == MOST) break;
                int at = a.getString(s[0]).toLowerCase(Locale.getDefault()).indexOf(t);
                boolean also = s[2] != 0 && a.getString(s[2]).toLowerCase(Locale.getDefault()).contains(t);
                if (turn == 0 ? at < 0 : at >= 0 || !also) continue;
                hit(s, Math.max(0, at), at < 0 ? 0 : t.length());
                n++;
            }
        }
        b.say.setVisibility(t.isEmpty() || n == 0 ? View.VISIBLE : View.GONE);
        b.say.setText(t.isEmpty() ? R.string.room_find_try : R.string.room_find_none);
    }

    /** The phone's own languages to start with, then any by its name. */
    private void languages(@NonNull String t) {
        Set<AppLanguage.Lang> all = new LinkedHashSet<>();
        if (t.isEmpty()) all.addAll(AppLanguage.phoneLanguages());
        for (AppLanguage.Lang l : AppLanguage.ALL) {
            if (t.isEmpty() ? all.size() < FEW : fold(l.nativeName).contains(t) || fold(l.englishName).contains(t) || fold(AppLanguage.nameOf(a, l)).contains(t)
                    || l.tag.toLowerCase(Locale.ROOT).equals(t)) all.add(l);
        }
        for (AppLanguage.Lang l : all) {
            ItemRoomFoundBinding r = ItemRoomFoundBinding.inflate(LayoutInflater.from(a), b.found, true);
            r.name.setText(l.nativeName);
            r.name.setTextLocale(Locale.forLanguageTag(l.tag));
            r.place.setText(a.getString(AppLanguage.ready(a, l) ? R.string.room_lang_found_ready : R.string.room_lang_found_later, AppLanguage.nameOf(a, l)));
            r.hit.setOnClickListener(v -> {
                close();
                a.language(l.tag);
            });
        }
        b.say.setVisibility(t.isEmpty() || all.isEmpty() ? View.VISIBLE : View.GONE);
        b.say.setText(t.isEmpty() ? R.string.room_find_try : R.string.room_lang_none);
    }

    /** Small letters, no accents: "francais" finds Français. */
    @NonNull
    private static String fold(@NonNull String s) {
        String n = Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("[\\u0300-\\u036f]+", "");
        return n.toLowerCase(Locale.ROOT);
    }

    private void hit(@NonNull int[] s, int from, int length) {
        ItemRoomFoundBinding r = ItemRoomFoundBinding.inflate(LayoutInflater.from(a), b.found, true);
        SpannableString name = new SpannableString(a.getString(s[0]));
        if (length > 0) name.setSpan(new ForegroundColorSpan(ContextCompat.getColor(a, R.color.amber)), from, Math.min(name.length(), from + length),
                Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        r.name.setText(name);
        r.place.setText(title(s[1]));
        r.hit.setOnClickListener(v -> {
            close();
            a.go(s[1]);
            a.point(s[1], s[0]);
        });
    }

    /** What a page is called. */
    @StringRes
    static int title(int page) {
        switch (page) {
            case RoomView.LOOK: return R.string.room_look;
            case RoomView.LOCK: return R.string.room_lock;
            case RoomView.BELL: return R.string.room_bell;
            case RoomView.BAR: return R.string.room_bar;
            case RoomView.WHISPERS: return R.string.room_whispers;
            case RoomView.HELP: return R.string.room_help;
            case RoomView.BOOK: return R.string.room_book_pages;
            case RoomView.LANGUAGE: return R.string.room_language;
            case RoomView.PICTURE: return R.string.room_picture;
            case RoomView.DEVICES: return R.string.room_devices;
            case RoomView.FRIENDS: return R.string.room_friends;
            case RoomView.BLOCKED: return R.string.room_blocked;
            case RoomView.PASSWORD: return R.string.room_lock_change;
            default: return R.string.room_title;
        }
    }
}
