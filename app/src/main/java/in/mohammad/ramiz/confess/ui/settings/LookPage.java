package in.mohammad.ramiz.confess.ui.settings;

import android.animation.ObjectAnimator;
import android.content.res.ColorStateList;
import android.transition.ChangeBounds;
import android.transition.TransitionManager;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.google.android.material.button.MaterialButton;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Haptics;
import in.mohammad.ramiz.confess.data.theme.SuperDark;
import in.mohammad.ramiz.confess.data.theme.ThemeTokens;
import in.mohammad.ramiz.confess.databinding.ViewRoomCardBinding;
import in.mohammad.ramiz.confess.databinding.ViewRoomRowBinding;
import in.mohammad.ramiz.confess.databinding.ViewRoomSizeBinding;
import in.mohammad.ramiz.confess.ui.base.ThemeSwitch;
import in.mohammad.ramiz.confess.ui.components.AvatarGallery;
import in.mohammad.ramiz.confess.ui.components.FontPicker;
import in.mohammad.ramiz.confess.ui.components.PaperTone;
import in.mohammad.ramiz.confess.ui.components.SmoothSlider;
import in.mohammad.ramiz.confess.ui.feed.BurstChooser;
import in.mohammad.ramiz.confess.ui.feed.Bursts;
import in.mohammad.ramiz.confess.ui.feed.CardText;
import in.mohammad.ramiz.confess.ui.util.Motion;

/**
 * The lamp and the sheet of paper: Super dark, the paper and the words on it, and how a few confessions in a row show.
 * The sheet from the desk becomes a card that stays in view and changes while one chooses; the lamp dims with the paper.
 */
final class LookPage extends RoomPage {

    /** What the card has to fit in. */
    static final int TALL = 154;
    private static final int[] SPACING = {CardText.COMPACT, CardText.NORMAL, CardText.AIRY};
    private static final int[] BURSTS = {Bursts.SLIDER, Bursts.STACK, Bursts.SEPARATE};
    private static final PathInterpolator MOVE = new PathInterpolator(.4f, 0f, .2f, 1f);

    private final ViewRoomCardBinding card;
    private final ViewRoomRowBinding dark;
    private final ViewRoomSizeBinding size;
    private final Choice bursts;
    @Nullable private ObjectAnimator fading;

    LookPage(@NonNull SettingsActivity a) {
        super(a, RoomView.LOOK);
        card = ViewRoomCardBinding.inflate(LayoutInflater.from(a), new FrameLayout(a), false);
        card.face.setAvatar(AvatarGallery.spec(1));

        LinearLayout p = plate();
        dark = toggle(p, R.drawable.ic_moon, R.string.room_dark, R.string.room_dark_sub, this::switchDark);
        turn(dark, SuperDark.on(a));
        if (SuperDark.on(a) && SuperDark.hasLightSensor(a)) sun(p);

        p = airy();
        paper(p);

        p = airy();
        size = ViewRoomSizeBinding.inflate(LayoutInflater.from(a));
        size.smaller.setOnClickListener(v -> resize(-1));
        size.bigger.setOnClickListener(v -> resize(1));
        beside(p, R.string.room_text_size, size.getRoot());
        line(p, R.string.room_lines, choice(new int[]{R.string.room_lines_close, R.string.room_lines_normal, R.string.room_lines_airy},
                index(SPACING, CardText.spacing(a)), i -> {
                    CardText.setSpacing(a, SPACING[i]);
                    show(true);
                }).view);
        FontPicker fonts = new FontPicker(a);
        fonts.paper();
        fonts.select(CardText.font(a), false);
        fonts.setListener(f -> {
            CardText.setFont(a, f);
            show(true);
        });
        typefaces(p, fonts);

        p = airy();
        bursts = choice(new int[]{R.string.room_bursts_slider, R.string.room_bursts_stack, R.string.room_bursts_each},
                index(BURSTS, Bursts.mode(a)), i -> Bursts.setMode(a, BURSTS[i]));
        line(p, R.string.room_bursts, bursts.view);
        MaterialButton see = (MaterialButton) LayoutInflater.from(a).inflate(R.layout.view_room_link, p, false);
        see.setText(R.string.room_bursts_see);
        see.setOnClickListener(v -> BurstChooser.show(a, m -> bursts.set(index(BURSTS, Bursts.mode(a)))));
        LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) see.getLayoutParams();
        lp.setMargins(px(-10), px(4), 0, px(-8));
        p.addView(see);

        show(false);
    }

    private static int index(@NonNull int[] of, int what) {
        for (int i = 0; i < of.length; i++) if (of[i] == what) return i;
        return 0;
    }

    // ── Super dark ───────────────────────────────────────────────────────────

    /** The lamp goes out (or on) while the switch slides; then the whole app follows behind a night sky. */
    private void switchDark() {
        if (ThemeSwitch.busy()) return;
        boolean on = !SuperDark.on(a);
        turn(dark, on);
        Haptics.click(a);
        a.room().setDark(on, true);
        SuperDark.set(a, on);
        dark.row.postDelayed(() -> {
            if (!a.isFinishing() && !a.isDestroyed()) ThemeSwitch.recreate(a, dark.toggle);
        }, 320);
    }

    /** Only with a light sensor, and only while Super dark is on. */
    private void sun(@NonNull LinearLayout p) {
        ViewRoomRowBinding[] r = new ViewRoomRowBinding[1];
        r[0] = toggle(p, R.drawable.ic_eye, R.string.room_dark_sun, SuperDark.paused() ? R.string.room_dark_sun_now : R.string.room_dark_sun_sub, () -> {
            boolean on = !SuperDark.autoBright(a), waiting = SuperDark.paused();
            Haptics.tick(a);
            turn(r[0], on);
            SuperDark.setAutoBright(a, on);
            if (waiting && !on) r[0].row.postDelayed(() -> {                // it was waiting: back to Super dark now
                if (!a.isFinishing() && !a.isDestroyed()) ThemeSwitch.recreate(a, r[0].toggle);
            }, 220);
        });
        turn(r[0], SuperDark.autoBright(a));
    }

    // ── The paper ────────────────────────────────────────────────────────────

    private void paper(@NonNull LinearLayout p) {
        boolean own = ThemeTokens.superDark();                         // Super dark's paper can't be changed
        int white = ContextCompat.getColor(a, R.color.paper);
        SmoothSlider s = new SmoothSlider(a);
        s.setContentDescription(a.getString(R.string.room_paper));
        s.setColors(PaperTone.tint(white, 0), PaperTone.tint(white, 50), PaperTone.tint(white, 100));
        s.setValue(PaperTone.get(a) / 100f);
        s.setListener((v, done) -> {
            int tone = Math.round(v * 100);
            if (tone != PaperTone.get(a)) {
                PaperTone.set(a, tone);
                colours();
            }
            a.room().setTone(v);
        });
        LinearLayout ends = new LinearLayout(a);
        ends.setGravity(Gravity.CENTER_VERTICAL);
        ends.addView(text(R.string.room_paper_bright, R.style.TextAppearance_Confess_Support, R.color.text_secondary));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMarginStart(px(8));
        lp.setMarginEnd(px(8));
        ends.addView(s, lp);
        ends.addView(text(R.string.room_paper_dark, R.style.TextAppearance_Confess_Support, R.color.text_secondary));
        line(p, R.string.room_paper, ends);

        int saved = PaperTone.text(a);
        if (saved != PaperTone.AUTO && saved != 0 && saved != 100) {      // from the slider there was before: the nearest
            saved = saved < 50 ? 0 : 100;
            PaperTone.setText(a, saved);
        }
        Choice words = choice(new int[]{R.string.room_words_auto, R.string.room_words_dark, R.string.room_words_light},
                saved == PaperTone.AUTO ? 0 : saved == 0 ? 1 : 2, i -> {
                    PaperTone.setText(a, i == 0 ? PaperTone.AUTO : i == 1 ? 0 : 100);
                    colours();
                });
        line(p, R.string.room_words, words.view);
        if (!own) return;
        s.setEnabled(false);
        ends.setAlpha(DIM);
        words.usable(false);
        below(p, text(R.string.room_paper_super, R.style.TextAppearance_Confess_Support, R.color.text_secondary), 12);
    }

    private void resize(int by) {
        CardText.setSize(a, CardText.size(a) + by);
        Haptics.tick(a);
        show(true);
    }

    // ── The card ─────────────────────────────────────────────────────────────

    /** Size, spacing and typeface as chosen. A card too tall for its place loses the line with the name. */
    private void show(boolean animate) {
        int sp = CardText.size(a);
        size.size.setText(String.valueOf(sp));
        size.smaller.setEnabled(sp > CardText.MIN_SIZE);
        size.bigger.setEnabled(sp < CardText.MAX_SIZE);
        if (animate && Motion.enabled() && card.card.isLaidOut()) {
            TransitionManager.beginDelayedTransition(card.card, new ChangeBounds().setDuration(160));
        }
        CardText.apply(card.words);
        int wide = a.getResources().getDisplayMetrics().widthPixels - px(64 + 36);
        card.words.setMaxLines(Integer.MAX_VALUE);
        card.words.measure(View.MeasureSpec.makeMeasureSpec(wide, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        int line = Math.max(1, card.words.getLineHeight()), free = px(TALL - 30);
        boolean who = card.words.getMeasuredHeight() <= free - px(43);
        card.who.setVisibility(who ? View.VISIBLE : View.GONE);
        card.words.setMaxLines(Math.max(1, (who ? free - px(43) : free) / line));
        colours();
    }

    private void colours() {
        int ink = PaperTone.ink(a);
        card.card.setBackgroundTintList(ColorStateList.valueOf(PaperTone.paper(a)));
        card.words.setTextColor(ink);
        card.name.setTextColor(ink);
        card.when.setTextColor(PaperTone.meta(a));
    }

    @NonNull
    @Override
    protected View front() {
        return card.card;
    }

    /** The sheet on the desk grows into the card, or lies down again. */
    @Override
    protected void showFront(boolean in, boolean animate) {
        View v = card.card;
        v.animate().cancel();
        if (fading != null) fading.cancel();
        boolean moves = animate && Motion.enabled();
        float x = px(-36), y = px(96), small = .24f, lean = -4f;
        if (!moves) {
            v.setTranslationX(0f);
            v.setTranslationY(0f);
            v.setScaleX(1f);
            v.setScaleY(1f);
            v.setRotation(0f);
            v.setAlpha(in ? 1f : 0f);
            v.setVisibility(in ? View.VISIBLE : View.INVISIBLE);
            return;
        }
        if (in && v.getVisibility() != View.VISIBLE) {
            v.setTranslationX(x);
            v.setTranslationY(y);
            v.setScaleX(small);
            v.setScaleY(small);
            v.setRotation(lean);
            v.setAlpha(0f);
        }
        v.setVisibility(View.VISIBLE);
        v.animate().translationX(in ? 0 : x).translationY(in ? 0 : y).scaleX(in ? 1 : small).scaleY(in ? 1 : small).rotation(in ? 0 : lean)
                .setStartDelay(in ? 60 : 0).setDuration(600).setInterpolator(MOVE).withLayer().withEndAction(() -> {
                    if (a.at() != id) v.setVisibility(View.INVISIBLE);
                }).start();
        fading = ObjectAnimator.ofFloat(v, View.ALPHA, in ? 1f : 0f);
        fading.setStartDelay(in ? 160 : 0);
        fading.setDuration(in ? 140 : 200);
        fading.start();
    }
}
