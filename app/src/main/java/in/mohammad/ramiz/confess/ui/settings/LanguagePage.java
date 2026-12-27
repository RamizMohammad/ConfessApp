package in.mohammad.ramiz.confess.ui.settings;

import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.LinearInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat;

import com.google.android.material.chip.ChipGroup;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Haptics;
import in.mohammad.ramiz.confess.core.Telemetry;
import in.mohammad.ramiz.confess.data.locale.AppLanguage;
import in.mohammad.ramiz.confess.databinding.ViewRoomRowBinding;
import in.mohammad.ramiz.confess.ui.util.Motion;

/**
 * The window: out there is the world at night, with a light wherever a language is at home ({@link WorldView}). Under
 * it the languages by name: the ones Confess speaks now, and the ones on their way, which can be noted
 * ({@link LanguageWishes}). Picking one sends the hello there in an envelope.
 *
 * Android makes the screen again in a new language: it comes back to this page, still looking at the old one, and the
 * envelope flies then.
 */
final class LanguagePage extends RoomPage {

    private static final int[] AREAS = {R.string.room_lang_south_asia, R.string.room_lang_east_asia, R.string.room_lang_europe, R.string.room_lang_middle_east};
    /** How much of the map is under the title. */
    private static final int MAP = 192;

    /** The language it was in before one was picked, until the new screen has taken over. */
    @Nullable private static String before;

    private final WorldView world;
    private final TextView say;
    private final Map<String, TextView> names = new HashMap<>();
    /** "Same as your phone" is under the empty name. */
    private final Map<String, ViewRoomRowBinding> ready = new HashMap<>();
    @Nullable private String heading;
    @Nullable private AnimatorSet coming;

    LanguagePage(@NonNull SettingsActivity a) {
        super(a, RoomView.LANGUAGE);
        float[] home = LanguagePlaces.home(a);
        world = new WorldView(a);
        world.setLayoutParams(new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(MAP)));
        world.setHome(home);
        world.setListener(tag -> pick(tag, true));

        LinearLayout p = group(R.string.room_lang_ready);
        ViewRoomRowBinding r = row(p, R.drawable.ic_smartphone, R.string.room_lang_phone, 0, () -> choose(null));
        r.subtitle.setVisibility(View.VISIBLE);
        r.subtitle.setText(a.getString(R.string.room_lang_phone_sub, AppLanguage.nameOf(a, AppLanguage.phone(a))));
        ready.put("", tick(r));
        List<List<AppLanguage.Lang>> later = new ArrayList<>();
        for (int i = 0; i < AREAS.length; i++) later.add(new ArrayList<>());
        for (AppLanguage.Lang l : AppLanguage.ALL) {
            if (!AppLanguage.ready(a, l)) {
                later.get(Math.max(0, LanguagePlaces.of(l.tag).area)).add(l);
                continue;
            }
            r = row(p, R.drawable.ic_globe, R.string.room_lang_ready, 0, () -> choose(l));
            r.title.setText(l.nativeName);
            r.title.setTextLocale(java.util.Locale.forLanguageTag(l.tag));
            String here = AppLanguage.nameOf(a, l);
            if (!here.equals(l.nativeName)) {
                r.subtitle.setVisibility(View.VISIBLE);
                r.subtitle.setText(here);
            }
            ready.put(l.tag, tick(r));
        }

        LinearLayout all = new LinearLayout(a);
        all.setOrientation(LinearLayout.VERTICAL);
        all.addView(title(R.string.room_lang_later));
        say = text(R.string.room_lang_tap, R.style.TextAppearance_Confess_Support, R.color.text_secondary);
        say.setTextSize(14);
        say.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(px(4), 0, px(4), 0);
        all.addView(say, lp);
        int first = LanguagePlaces.area(home);                     // where the person is comes first
        for (int i = -1; i < AREAS.length; i++) {
            int area = i < 0 ? first : i;
            if (i == first || later.get(area).isEmpty()) continue;
            all.addView(area(area), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            ChipGroup g = new ChipGroup(a);
            g.setChipSpacingHorizontal(px(9));
            g.setChipSpacingVertical(px(9));
            for (AppLanguage.Lang l : later.get(area)) g.addView(name(l, g));
            all.addView(g, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        if (!names.isEmpty()) add(all);

        row(plate(), R.drawable.ic_message, R.string.room_lang_words, R.string.room_lang_words_sub, null);

        world.put(before != null ? before : AppLanguage.current(a).tag);
        mark();
    }

    /** The arrow at the end of a row, as a tick. */
    @NonNull
    private ViewRoomRowBinding tick(@NonNull ViewRoomRowBinding r) {
        r.chevron.setImageResource(R.drawable.ic_check);
        r.chevron.setImageTintList(ContextCompat.getColorStateList(a, R.color.amber));
        r.chevron.getLayoutParams().width = px(22);
        r.chevron.getLayoutParams().height = px(22);
        return r;
    }

    /** The name of a part of the world. A tap moves the map there. */
    @NonNull
    private View area(int which) {
        TextView t = text(AREAS[which], R.style.TextAppearance_Confess_Section, R.color.text_secondary);
        t.setTextSize(13);
        t.setPadding(px(4), px(16), px(4), px(9));
        t.setOnClickListener(v -> {
            Haptics.tick(a);
            world.area(which);
        });
        ViewCompat.setAccessibilityHeading(t, true);
        ViewCompat.replaceAccessibilityAction(t, AccessibilityNodeInfoCompat.AccessibilityActionCompat.ACTION_CLICK, a.getString(R.string.room_lang_show), null);
        return t;
    }

    @NonNull
    private View name(@NonNull AppLanguage.Lang l, @NonNull ViewGroup in) {
        TextView t = (TextView) LayoutInflater.from(a).inflate(R.layout.view_room_name, in, false);
        t.setText(l.nativeName);
        t.setTextLocale(java.util.Locale.forLanguageTag(l.tag));
        t.setContentDescription(AppLanguage.nameOf(a, l));
        t.setOnClickListener(v -> pick(l.tag, false));
        names.put(l.tag, t);
        return t;
    }

    // ── Picking ──────────────────────────────────────────────────────────────

    /** @param keep from the map or the search: it's looked for, so a second tap doesn't take it back */
    private void pick(@NonNull String tag, boolean keep) {
        AppLanguage.Lang l = AppLanguage.byTag(tag);
        if (l == null) return;
        if (AppLanguage.ready(a, l)) {
            choose(l);
            return;
        }
        boolean on = keep || !LanguageWishes.has(a, tag);
        Haptics.tick(a);
        LanguageWishes.set(a, tag, on);
        mark();
        say(on ? a.getString(R.string.room_lang_noted, AppLanguage.nameOf(a, l)) : a.getString(R.string.room_lang_tap));
        fly(on ? tag : AppLanguage.current(a).tag);
    }

    /** Speak it from now on; null = as the phone does. */
    private void choose(@Nullable AppLanguage.Lang l) {
        AppLanguage.Lang now = AppLanguage.chosen();
        if (l == null ? now == null : now != null && now.tag.equals(l.tag)) {
            fly(AppLanguage.current(a).tag);
            return;
        }
        Haptics.click(a);
        Telemetry.key("app_language", l == null ? "phone" : l.tag);
        before = world.at();
        for (Map.Entry<String, ViewRoomRowBinding> r : ready.entrySet()) picked(r.getValue(), r.getKey().equals(l == null ? "" : l.tag));
        AppLanguage.set(l);
        // The same words as before (the phone speaks it too): then no new screen comes, and it flies from here
        scroll.postDelayed(() -> {
            if (a.isDestroyed() || a.isChangingConfigurations() || before == null) return;
            before = null;
            mark();
            fly(AppLanguage.current(a).tag);
        }, 700);
    }

    private void fly(@NonNull String tag) {
        if (!tag.equals(world.at())) world.fly(tag);
        else world.put(tag);
    }

    /** Found by its name: bring it into view and pick it. */
    void found(@NonNull String tag) {
        TextView t = names.get(tag);
        if (t != null) point(t);
        scroll.postDelayed(() -> {
            if (!a.isDestroyed() && a.at() == id) pick(tag, true);
        }, Motion.enabled() ? 260 : 0);
    }

    private void mark() {
        AppLanguage.Lang now = AppLanguage.chosen();
        String on = now == null ? "" : now.tag;
        for (Map.Entry<String, ViewRoomRowBinding> r : ready.entrySet()) picked(r.getValue(), r.getKey().equals(on));
        for (Map.Entry<String, TextView> n : names.entrySet()) {
            boolean noted = LanguageWishes.has(a, n.getKey());
            n.getValue().setSelected(noted);
            ViewCompat.setStateDescription(n.getValue(), noted ? a.getString(R.string.room_lang_noted_state) : null);
        }
    }

    private void picked(@NonNull ViewRoomRowBinding r, boolean on) {
        r.chevron.setVisibility(on ? View.VISIBLE : View.INVISIBLE);
        r.row.setSelected(on);
    }

    private void say(@NonNull String words) {
        if (words.equals(heading)) return;
        heading = words;
        say.animate().cancel();
        if (!Motion.enabled()) {
            say.setText(words);
            return;
        }
        say.animate().alpha(0f).setDuration(110).withEndAction(() -> {
            say.setText(words);
            say.animate().alpha(1f).setDuration(220).start();
        }).start();
    }

    // ── The map ──────────────────────────────────────────────────────────────

    @NonNull
    @Override
    protected View front() {
        return world;
    }

    @Override
    protected float frontTall() {
        return MAP - 12;
    }

    /** From the top of the screen down to where the names start. */
    @Override
    protected void placeFront(int bar, int start) {
        world.setBar(bar);
        ViewGroup.LayoutParams lp = world.getLayoutParams();
        if (lp.height == start) return;
        lp.height = start;
        world.setLayoutParams(lp);
    }

    /** At the window the room goes and the world comes up; on the way back the room is there first. */
    @Override
    protected void showFront(boolean in, boolean animate) {
        if (coming != null) coming.cancel();
        boolean moves = animate && Motion.enabled();
        if (in) {
            if (before == null) world.put(AppLanguage.current(a).tag);
            world.setVisibility(View.VISIBLE);
        } else {
            world.still();
        }
        if (!moves) {
            world.setAlpha(in ? 1f : 0f);
            world.setScaleX(1f);
            world.setScaleY(1f);
            arrived(in);
            return;
        }
        ObjectAnimator fade = ObjectAnimator.ofFloat(world, View.ALPHA, in ? 0f : world.getAlpha(), in ? 1f : 0f);
        fade.setStartDelay(in ? 300 : 0);
        fade.setDuration(in ? 450 : 300);
        fade.setInterpolator(new LinearInterpolator());
        coming = new AnimatorSet();
        if (in) {
            world.setAlpha(0f);
            ObjectAnimator x = ObjectAnimator.ofFloat(world, View.SCALE_X, 1.12f, 1f), y = ObjectAnimator.ofFloat(world, View.SCALE_Y, 1.12f, 1f);
            for (ObjectAnimator s : new ObjectAnimator[]{x, y}) {
                s.setStartDelay(300);
                s.setDuration(900);
                s.setInterpolator(Motion.ARRIVE);
            }
            coming.playTogether(fade, x, y);
        } else {
            coming.play(fade);
        }
        world.setLayerType(View.LAYER_TYPE_HARDWARE, null);         // it stands still in there: one picture is faded and moved
        coming.addListener(new AnimatorListenerAdapter() {
            private boolean stopped;

            @Override public void onAnimationCancel(@NonNull Animator x) {
                stopped = true;
            }

            @Override public void onAnimationEnd(@NonNull Animator x) {
                world.setLayerType(View.LAYER_TYPE_NONE, null);
                if (!stopped) arrived(in);
            }
        });
        coming.start();
    }

    private void arrived(boolean in) {
        if (!in) {
            world.setVisibility(View.INVISIBLE);
            return;
        }
        if (a.at() == id) a.room().setVisibility(View.INVISIBLE);   // the candle needn't burn behind the map
        if (before == null) return;
        String to = AppLanguage.current(a).tag;                    // a new language: now it goes there
        before = null;
        world.postDelayed(() -> {
            if (!a.isDestroyed()) fly(to);
        }, 320);
    }
}
