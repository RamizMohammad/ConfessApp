package in.mohammad.ramiz.confess.ui.avatar;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.core.graphics.ColorUtils;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;


import java.security.SecureRandom;
import java.util.ArrayDeque;
import java.util.Deque;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Haptics;
import in.mohammad.ramiz.confess.data.model.Me;
import in.mohammad.ramiz.confess.data.session.SessionManager;
import in.mohammad.ramiz.confess.databinding.ActivityAvatarStudioBinding;
import in.mohammad.ramiz.confess.databinding.ItemStudioOptionBinding;
import in.mohammad.ramiz.confess.ui.avatar.AvatarTileView.Frame;
import in.mohammad.ramiz.confess.ui.base.BaseActivity;
import in.mohammad.ramiz.confess.ui.components.AvatarGallery;
import in.mohammad.ramiz.confess.ui.components.AvatarRenderer;
import in.mohammad.ramiz.confess.ui.components.AvatarSpec;
import in.mohammad.ramiz.confess.ui.components.AvatarSpec.Part;
import in.mohammad.ramiz.confess.ui.components.Banner;
import in.mohammad.ramiz.confess.ui.components.ConfessDialog;
import in.mohammad.ramiz.confess.ui.components.SceneTint;
import in.mohammad.ramiz.confess.ui.util.EdgeInsets;
import in.mohammad.ramiz.confess.ui.util.Motion;

/**
 * The avatar studio, in the look of the banner editor: the person stands big in a moving scene (my own
 * banner's, in the avatar's backdrop colour), and under it a panel in the scene's colour with the
 * categories (Looks, Body, Face, Hair, Eyes, Style, Scene), each with its parts as chips, a colour row
 * when the part has a colour, and the choices zoomed in on what they change. The small round avatar on
 * the stage is what others see; tapping it, or the Scene category (backdrop, pattern, motion), shows that
 * one big. Undo, redo and shuffle on the stage. Returns the spec ("av1:…") in {@link #EXTRA_SPEC}; nothing
 * is saved here — the caller saves it with the profile.
 */
public class AvatarStudioActivity extends BaseActivity {

    public static final String EXTRA_SPEC = "avatar_spec";
    /** Onboarding has no session yet. */
    public static final String EXTRA_NO_SESSION = "no_session";
    /** Open on the ready-made looks instead of the parts. */
    public static final String EXTRA_LOOKS = "looks";
    /** Optional: 1 female, 2 male (what they picked at sign-up). */
    public static final String EXTRA_BUILD = "build";
    private static final String STATE_SPEC = "spec", STATE_CAT = "cat", STATE_TABS = "tabs";
    private static final int UNDO_MAX = 40;

    /** One part as a chip: what the grid changes, its colour strip (if any), and how tiles frame it. */
    private static final class Tab {
        @StringRes final int label;
        @Nullable final Part grid;                  // null = the ready-made looks
        @Nullable final Part strip;
        final Frame frame;

        Tab(@StringRes int label, @Nullable Part grid, @Nullable Part strip, Frame frame) {
            this.label = label;
            this.grid = grid;
            this.strip = strip;
            this.frame = frame;
        }
    }

    /** The categories along the top of the panel. */
    private enum Cat {
        LOOKS(R.string.avs_cat_looks,
                new Tab(R.string.avs_looks, null, null, Frame.FULL)),
        BODY(R.string.avs_cat_body,
                new Tab(R.string.avs_body, Part.BODY, Part.SKIN, Frame.FULL)),
        FACE(R.string.avs_cat_face,
                new Tab(R.string.avs_tab_shape, Part.FACE, Part.SKIN, Frame.FACE),
                new Tab(R.string.avs_nose, Part.NOSE, Part.SKIN, Frame.NOSE),
                new Tab(R.string.avs_mouth, Part.MOUTH, null, Frame.MOUTH),
                new Tab(R.string.avs_marks, Part.MARKS, Part.SKIN, Frame.FACE)),
        HAIR(R.string.avs_cat_hair,
                new Tab(R.string.avs_tab_haircut, Part.HAIR, Part.HAIR_COLOR, Frame.HAIR),
                new Tab(R.string.avs_brows, Part.BROWS, Part.HAIR_COLOR, Frame.BROWS),
                new Tab(R.string.avs_beard, Part.BEARD, Part.HAIR_COLOR, Frame.BEARD)),
        EYES(R.string.avs_cat_eyes,
                new Tab(R.string.avs_eyes, Part.EYES, Part.EYE_COLOR, Frame.EYES),
                new Tab(R.string.avs_glasses, Part.GLASSES, null, Frame.GLASSES)),
        STYLE(R.string.avs_cat_style,
                new Tab(R.string.avs_outfit_style, Part.OUTFIT_STYLE, Part.OUTFIT, Frame.BODY),
                new Tab(R.string.avs_hat, Part.HAT, Part.HAIR_COLOR, Frame.HAIR),     // strip only for scarves
                new Tab(R.string.avs_earrings, Part.EARRINGS, null, Frame.EARS)),
        SCENE(R.string.avs_cat_scene,
                new Tab(R.string.avs_backdrop, Part.BACKDROP, null, Frame.SCENE),
                new Tab(R.string.avs_pattern, Part.PATTERN, null, Frame.SCENE),
                new Tab(R.string.avs_motion, Part.MOTION, null, Frame.FULL));

        @StringRes final int label;
        final Tab[] tabs;

        Cat(@StringRes int label, Tab... tabs) {
            this.label = label;
            this.tabs = tabs;
        }
    }

    /** The builds as the grid shows them, slim to full: feminine, masculine, neutral (Part.BODY numbers). */
    private static final int[] BUILDS = {4, 3, 5, 7, 6, 8, 1, 0, 2};

    private ActivityAvatarStudioBinding b;
    private AvatarSpec spec;
    private String startedFrom;
    private Cat cat = Cat.HAIR;
    /** The chip chosen in each category, so going back to a category lands where you were. */
    private final int[] tabIndex = new int[Cat.values().length];
    private final Deque<String> undo = new ArrayDeque<>(), redo = new ArrayDeque<>();
    private final OptionAdapter adapter = new OptionAdapter();
    private final SecureRandom random = new SecureRandom();
    /** 1 female, 2 male when that was picked at sign-up: shuffling keeps to it and its looks come first. */
    private int build;
    /** The ready-made looks in the order shown (AvatarGallery indexes). */
    private final java.util.List<Integer> looks = new java.util.ArrayList<>();
    private GridLayoutManager grid;
    private float dp;
    /** The scene behind the person: my banner's, or a hill in blossom (Banner numbers). */
    private int scenery = Banner.BLOSSOM;
    /** The small round avatar was tapped: it's shown big in any category. */
    private boolean peek;
    private boolean framedNow;
    private int panelTop, panelBottom;
    @Nullable private ValueAnimator tint;

    public static Intent intent(@NonNull Context ctx, @Nullable String current, boolean noSession) {
        return new Intent(ctx, AvatarStudioActivity.class)
                .putExtra(EXTRA_SPEC, current)
                .putExtra(EXTRA_NO_SESSION, noSession);
    }

    /** Opens on the ready-made looks. */
    public static Intent looks(@NonNull Context ctx, @Nullable String current, boolean noSession) {
        return intent(ctx, current, noSession).putExtra(EXTRA_LOOKS, true);
    }

    @Override
    protected boolean requiresSession() {
        return !getIntent().getBooleanExtra(EXTRA_NO_SESSION, false);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        b = ActivityAvatarStudioBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());
        setTitle(R.string.avs_title);
        dp = getResources().getDisplayMetrics().density;
        EdgeInsets.padTop(b.topBar);
        EdgeInsets.padBottom(b.bottom, false);

        String given = getIntent().getStringExtra(EXTRA_SPEC);
        in.mohammad.ramiz.confess.ui.nav.Travel.Carried face = arrives(savedInstanceState, () -> b.mini);
        if (face != null && AvatarSpec.isSpec(given)) b.mini.borrow(face.still);
        AvatarSpec initial = AvatarSpec.isSpec(given) ? AvatarSpec.parse(given) : AvatarSpec.random(random);
        startedFrom = initial.encode();
        spec = initial;
        if (getIntent().getBooleanExtra(EXTRA_LOOKS, false)) cat = Cat.LOOKS;
        build = getIntent().getIntExtra(EXTRA_BUILD, 0);
        for (int i = 0; i < AvatarGallery.size(); i++) looks.add(i);
        if (build != 0) looks.sort(java.util.Comparator.comparingInt(i -> {      // theirs, then neutral, then the rest
            int of = AvatarGallery.build(i);
            return of == build ? 0 : of == 0 ? 1 : 2;
        }));
        if (savedInstanceState != null) {
            String s = savedInstanceState.getString(STATE_SPEC);
            if (AvatarSpec.isSpec(s)) spec = AvatarSpec.parse(s);
            int c = savedInstanceState.getInt(STATE_CAT, cat.ordinal());
            if (c >= 0 && c < Cat.values().length) cat = Cat.values()[c];
            int[] tabs = savedInstanceState.getIntArray(STATE_TABS);
            if (tabs != null && tabs.length == tabIndex.length) System.arraycopy(tabs, 0, tabIndex, 0, tabs.length);
        }

        Me me = getIntent().getBooleanExtra(EXTRA_NO_SESSION, false) ? null : SessionManager.get().cachedMe();
        if (me != null) {
            int mine = Banner.resolve(me.banner, me.avatar, me.alias).pattern;
            if (mine >= Banner.AURORA) scenery = mine;       // an illustrated scene, not a soft pattern
        }

        grid = new GridLayoutManager(this, 4);
        b.options.setLayoutManager(grid);
        b.options.setAdapter(adapter);
        b.options.setItemAnimator(null);
        buildCategories();
        showCategory(cat, false);
        // Tiles are square for the column width, which is only known after the first layout
        b.options.post(adapter::notifyDataSetChanged);
        b.preview.setTurnable(true);                    // drag it and it looks around, like the big one
        b.preview.setSmoothUpdates(true);
        b.mini.setSmoothUpdates(true);
        b.stage.addOnLayoutChangeListener((v, l, t, r, bt, ol, ot, or, ob) -> v.post(this::sizeFigure));
        paintScene(false);
        renderPreview(false);
        updateUndo();

        b.close.setOnClickListener(v -> leave());
        b.save.setOnClickListener(v -> save());
        b.figure.setOnClickListener(v -> bounce());
        b.preview.setOnClickListener(v -> {
            if (peek && cat != Cat.SCENE) peek(false); else bounce();
        });
        b.small.setOnClickListener(v -> peek(true));
        b.shuffle.setOnClickListener(v -> {
            b.shuffle.animate().rotationBy(180f).setDuration(260).start();
            apply(build == 0 ? AvatarSpec.random(random)
                    : AvatarSpec.random(random, AvatarSpec.build(spec.get(Part.BODY))));    // the build they have now
        });
        b.undo.setOnClickListener(v -> step(undo, redo));
        b.redo.setOnClickListener(v -> step(redo, undo));
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override public void handleOnBackPressed() { leave(); }
        });
    }

    // ── Categories and parts ─────────────────────────────────────────────────

    private void buildCategories() {
        for (Cat c : Cat.values()) {
            TextView t = new TextView(this, null, 0, R.style.Confess_BannerTab);
            t.setText(c.label);
            t.setTextSize(15);
            t.setTag(c);
            t.setPadding(Math.round(9 * dp), 0, Math.round(9 * dp), 0);
            t.setOnClickListener(v -> {
                if (cat == c) return;
                Haptics.tick(this);
                peek = false;
                showCategory(c, true);
            });
            // They share the width; with large text they keep their own and the row scrolls
            b.categories.addView(t, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
    }

    private void showCategory(@NonNull Cat c, boolean fromUser) {
        cat = c;
        for (int i = 0; i < b.categories.getChildCount(); i++) {
            View t = b.categories.getChildAt(i);
            boolean on = t.getTag() == c;
            t.setSelected(on);
            if (on) b.categoryScroll.post(() -> b.categoryScroll.smoothScrollTo(Math.max(0, t.getLeft() - b.categoryScroll.getWidth() / 3), 0));
        }
        buildSubtabs();
        showTab(fromUser);
        frame(fromUser);
    }

    private void buildSubtabs() {
        b.subtabs.removeAllViews();
        b.subtabsScroll.setVisibility(cat.tabs.length > 1 ? View.VISIBLE : View.GONE);
        if (cat.tabs.length <= 1) return;
        for (int i = 0; i < cat.tabs.length; i++) {
            final int index = i;
            TextView chip = new TextView(this);
            chip.setText(cat.tabs[i].label);
            chip.setTextAppearance(R.style.TextAppearance_Confess_Section);
            chip.setTextSize(14);
            chip.setTextColor(androidx.appcompat.content.res.AppCompatResources.getColorStateList(this, R.color.sl_banner_chip_text));
            chip.setBackgroundResource(R.drawable.bg_banner_chip);
            chip.setGravity(Gravity.CENTER);
            chip.setMinHeight(Math.round(38 * dp));
            int side = Math.round(15 * dp);
            chip.setPadding(side, 0, side, 0);
            chip.setOnClickListener(x -> {
                if (tabIndex[cat.ordinal()] == index) return;
                Haptics.tick(this);
                tabIndex[cat.ordinal()] = index;
                markSubtabs();
                showTab(true);
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMarginEnd(Math.round(8 * dp));
            b.subtabs.addView(chip, lp);
        }
        markSubtabs();
    }

    private void markSubtabs() {
        int sel = tabIndex[cat.ordinal()];
        for (int i = 0; i < b.subtabs.getChildCount(); i++) b.subtabs.getChildAt(i).setSelected(i == sel);
    }

    // ── The stage ────────────────────────────────────────────────────────────

    /** As big as the stage allows under the status bar; the feet of the picture go under the panel. */
    private void sizeFigure() {
        int free = b.stage.getHeight() - b.topBar.getPaddingTop() - Math.round(14 * dp);
        int size = Math.min(Math.round(b.stage.getWidth() * 1.02f), free);
        ViewGroup.LayoutParams lp = b.figure.getLayoutParams();
        if (size > 0 && lp.width != size) {
            lp.width = lp.height = size;
            b.figure.setLayoutParams(lp);
        }
        // The round one sits between the status bar and the panel, never bigger than there's room for
        int room = b.stage.getHeight() - b.topBar.getPaddingTop() - Math.round((28 + 24) * dp);
        int round = Math.min(Math.round(220 * dp), room);
        FrameLayout.LayoutParams fp = (FrameLayout.LayoutParams) b.framed.getLayoutParams();
        int down = (b.topBar.getPaddingTop() - Math.round(28 * dp)) / 2;
        if (round > 0 && (fp.width != round || fp.topMargin != down)) {
            fp.width = fp.height = round;
            fp.topMargin = Math.max(0, down);
            fp.bottomMargin = Math.max(0, -down);
            b.framed.setLayoutParams(fp);
            ViewGroup.LayoutParams pp = b.preview.getLayoutParams();
            pp.width = pp.height = round - Math.round(8 * dp);
            b.preview.setLayoutParams(pp);
        }
    }

    private void peek(boolean on) {
        if (peek == on) return;
        Haptics.tick(this);
        peek = on;
        frame(true);
    }

    /** The person in the scene, or (Scene, peeking) the round avatar others see. */
    private void frame(boolean animate) {
        boolean round = peek || cat == Cat.SCENE;
        if (round) b.preview.setAvatar(spec.encode());
        if (round == framedNow) return;
        framedNow = round;
        long ms = animate && Motion.enabled() ? 260 : 0;
        swap(b.framed, round, 0.86f, ms);
        swap(b.figure, !round, 0.97f, ms);
        swap(b.small, !round, 0.8f, ms);
    }

    private static void swap(@NonNull View v, boolean in, float from, long ms) {
        v.animate().cancel();
        if (in) v.setVisibility(View.VISIBLE);
        if (ms == 0) {
            v.setAlpha(in ? 1f : 0f);
            v.setScaleX(1f);
            v.setScaleY(1f);
            if (!in) v.setVisibility(View.INVISIBLE);
            return;
        }
        if (in) {
            v.setAlpha(0f);
            v.setScaleX(from);
            v.setScaleY(from);
        }
        v.animate().alpha(in ? 1f : 0f).scaleX(in ? 1f : from).scaleY(in ? 1f : from).setDuration(ms)
                .setInterpolator(new android.view.animation.PathInterpolator(0.2f, 0f, 0f, 1f))
                .withEndAction(() -> {
                    if (!in) v.setVisibility(View.INVISIBLE);
                    v.setScaleX(1f);
                    v.setScaleY(1f);
                }).start();
    }

    /** The scene and the panel in the avatar's backdrop colour. */
    private void paintScene(boolean animate) {
        int colour = spec.get(Part.BACKDROP);
        b.scenery.show(Banner.of(scenery, colour).withMotion(Banner.SLOW));
        int[] to = SceneTint.of(this, colour, false);
        if (tint != null) tint.cancel();
        if (!animate || !Motion.enabled()) {
            paintPanel(to[0], to[1]);
            return;
        }
        if (to[0] == panelTop && to[1] == panelBottom) return;
        int fromTop = panelTop, fromBottom = panelBottom;
        tint = ValueAnimator.ofFloat(0f, 1f).setDuration(360);
        tint.addUpdateListener(a -> {
            float f = (float) a.getAnimatedValue();
            paintPanel(ColorUtils.blendARGB(fromTop, to[0], f), ColorUtils.blendARGB(fromBottom, to[1], f));
        });
        tint.start();
    }

    private void paintPanel(int top, int bottom) {
        panelTop = top;
        panelBottom = bottom;
        b.panel.setBackground(SceneTint.panel(this, top, bottom));
    }

    @Override
    protected void onDestroy() {
        if (tint != null) tint.cancel();
        super.onDestroy();
    }

    @NonNull
    private Tab tab() {
        int i = Math.min(tabIndex[cat.ordinal()], cat.tabs.length - 1);
        return cat.tabs[i];
    }

    private void showTab(boolean fromUser) {
        Tab t = tab();
        grid.setSpanCount(t.grid == null || t.grid == Part.BODY ? 3 : 4);
        buildStrip();
        b.note.setVisibility(t.grid == Part.MOTION ? View.VISIBLE : View.GONE);
        b.note.setText(R.string.avs_motion_note);
        adapter.notifyDataSetChanged();
        if (fromUser) b.options.scrollToPosition(0);
    }

    // ── Colour strip ─────────────────────────────────────────────────────────

    /** Under a hijab or turban the hair colour picks the cloth instead. */
    private boolean hairCovered() {
        int hat = spec.get(Part.HAT);
        return hat == 7 || hat == 8;
    }

    /** The strip's part for this tab, or null (the headwear strip only shows for scarves). */
    @Nullable
    private Part stripPart() {
        Tab t = tab();
        if (t.grid == Part.HAT && !hairCovered()) return null;
        return t.strip;
    }

    private void buildStrip() {
        Part p = stripPart();
        b.swatches.removeAllViews();
        b.stripRow.setVisibility(p == null ? View.GONE : View.VISIBLE);
        if (p == null) return;
        boolean cloth = p == Part.HAIR_COLOR && hairCovered() && tab().grid == Part.HAT;
        b.stripLabel.setText(cloth ? R.string.avs_cloth_color : p.label);
        int edge = Math.round(4 * dp), size = Math.round(38 * dp);
        for (int i = 0; i < p.count; i++) {
            final int value = i;
            FrameLayout holder = new FrameLayout(this);
            holder.setBackgroundResource(R.drawable.bg_banner_pick);
            holder.setPadding(edge, edge, edge, edge);
            View paint = new View(this);
            int c = swatchColor(p, i, cloth);
            GradientDrawable fill = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,     // lit from above
                    new int[]{ColorUtils.blendARGB(c, 0xFFFFFFFF, 0.14f), c, ColorUtils.blendARGB(c, 0xFF000000, 0.12f)});
            fill.setCornerRadius(14 * dp);
            fill.setStroke(Math.max(1, Math.round(dp)), 0x24FFFFFF);
            paint.setBackground(fill);
            holder.addView(paint, new FrameLayout.LayoutParams(size, size));
            holder.setContentDescription(getString(R.string.avs_option_cd, b.stripLabel.getText(), i + 1));
            holder.setOnClickListener(v -> {
                if (spec.get(p) == value) return;
                apply(spec.with(p, value));
            });
            b.swatches.addView(holder, new LinearLayout.LayoutParams(size + 2 * edge, size + 2 * edge));
        }
        markStrip();
    }

    private void markStrip() {
        Part p = stripPart();
        if (p == null) return;
        int sel = spec.get(p);
        for (int i = 0; i < b.swatches.getChildCount(); i++) b.swatches.getChildAt(i).setSelected(i == sel);
    }

    private int swatchColor(Part p, int i, boolean cloth) {
        switch (p) {
            case SKIN: return AvatarRenderer.SKIN[i];
            case HAIR_COLOR: return cloth ? AvatarRenderer.CLOTH[i] : AvatarRenderer.HAIR[i];
            case EYE_COLOR: return AvatarRenderer.EYE[i];
            default: return AvatarRenderer.OUTFIT[i];
        }
    }

    // ── Changing the avatar ──────────────────────────────────────────────────

    /** Every change goes through here: undo history, preview, tiles, strip. */
    private void apply(@NonNull AvatarSpec next) {
        if (next.equals(spec)) return;
        boolean coveredBefore = hairCovered();
        undo.push(spec.encode());
        while (undo.size() > UNDO_MAX) undo.removeLast();
        redo.clear();
        spec = next;
        Haptics.tick(this);
        refresh(coveredBefore);
    }

    private void step(@NonNull Deque<String> from, @NonNull Deque<String> to) {
        if (from.isEmpty()) return;
        boolean coveredBefore = hairCovered();
        to.push(spec.encode());
        spec = AvatarSpec.parse(from.pop());
        Haptics.tick(this);
        refresh(coveredBefore);
    }

    private void refresh(boolean coveredBefore) {
        renderPreview(true);
        updateUndo();
        if (coveredBefore != hairCovered()) buildStrip(); else markStrip();
        adapter.notifyDataSetChanged();                 // tiles show the rest of the avatar too
    }

    private void updateUndo() {
        b.undo.setEnabled(!undo.isEmpty());
        b.undo.setAlpha(undo.isEmpty() ? 0.35f : 1f);
        b.redo.setEnabled(!redo.isEmpty());
        b.redo.setAlpha(redo.isEmpty() ? 0.35f : 1f);
    }

    private void renderPreview(boolean animate) {
        b.figure.setAvatar(spec);
        b.mini.setAvatar(spec.encode());
        if (framedNow) b.preview.setAvatar(spec.encode());
        int look = AvatarGallery.indexOf(spec.encode());
        b.lookName.setVisibility(look >= 0 ? View.VISIBLE : View.GONE);
        if (look >= 0) b.lookName.setText(AvatarGallery.name(this, look));
        if (!animate) return;
        paintScene(true);
        bounce();
    }

    private void bounce() {
        if (!Motion.enabled()) return;
        View v = framedNow ? b.framed : b.figure;
        if (v.getAlpha() < 1f) return;                       // still fading in or out
        v.animate().cancel();
        v.setPivotX(v.getWidth() / 2f);
        v.setPivotY(framedNow ? v.getHeight() / 2f : v.getHeight());   // the person grows up from the panel
        v.setScaleX(0.97f);
        v.setScaleY(0.97f);
        v.animate().scaleX(1f).scaleY(1f).setDuration(240)
                .setInterpolator(new android.view.animation.OvershootInterpolator(2.5f)).withEndAction(null).start();
    }

    private void save() {
        Haptics.click(this);
        setResult(RESULT_OK, new Intent().putExtra(EXTRA_SPEC, spec.encode()));
        finish();
    }

    private void leave() {
        if (spec.encode().equals(startedFrom)) { finish(); return; }
        ConfessDialog.with(this)
                .avatar(spec.encode())
                .title(R.string.avs_discard_title)
                .danger()
                .primary(R.string.edit_discard_confirm, d -> {
                    d.dismiss();
                    finish();
                })
                .secondary(R.string.pop_keep_editing, null)
                .show();
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle out) {
        super.onSaveInstanceState(out);
        out.putString(STATE_SPEC, spec.encode());
        out.putInt(STATE_CAT, cat.ordinal());
        out.putIntArray(STATE_TABS, tabIndex);
    }

    // ── Choices grid ─────────────────────────────────────────────────────────

    /** What a choice tile shows: the avatar with that choice, minus anything that would hide it. */
    @NonNull
    private AvatarSpec tileSpec(@NonNull Part p, int i) {
        AvatarSpec s = spec.with(p, i);
        if (p != Part.MOTION) s = s.with(Part.MOTION, 0);                  // only the Motion tiles move
        if (p == Part.HAIR || p == Part.BROWS) s = s.with(Part.HAT, 0);    // see the haircut, not the hat
        if (p == Part.EYES || p == Part.BROWS) s = s.with(Part.GLASSES, 0);
        if (p == Part.EARRINGS && (s.get(Part.HAT) == 7 || s.get(Part.HAT) == 3)) s = s.with(Part.HAT, 0);
        if (p == Part.FACE) {                                              // see the jaw: hair up, nothing over it
            s = s.with(Part.BEARD, 0).with(Part.HAT, 0);
            if (coversJaw(s.get(Part.HAIR))) s = s.with(Part.HAIR, 5);
        }
        return s;
    }

    /** Haircuts that fall over the sides of the face. */
    private static boolean coversJaw(int hair) {
        return hair == 6 || hair == 7 || hair == 10 || hair == 13 || hair == 15 || hair == 16 || hair == 18;
    }

    private final class OptionAdapter extends RecyclerView.Adapter<OptionAdapter.Holder> {

        @Override
        public int getItemCount() {
            Part p = tab().grid;
            return p == null ? looks.size() : p.count;
        }

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new Holder(ItemStudioOptionBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull Holder h, int i) {
            Tab t = tab();
            int span = grid.getSpanCount();
            int width = b.options.getWidth() - b.options.getPaddingLeft() - b.options.getPaddingRight();
            int side = width > 0 ? width / span - Math.round(4 * dp) : Math.round(80 * dp);
            int tall = t.grid == null ? Math.round(side * 1.25f) : side;
            ViewGroup.LayoutParams lp = h.b.tile.getLayoutParams();
            if (lp.height != tall) {
                lp.height = tall;
                h.b.tile.setLayoutParams(lp);
            }

            if (t.grid == null) {                                         // a ready-made look, as a tall card
                AvatarSpec look = AvatarSpec.parse(AvatarGallery.spec(looks.get(i)));
                String name = AvatarGallery.name(AvatarStudioActivity.this, looks.get(i));
                art(h, look, t.frame, look.equals(spec));
                h.b.name.setVisibility(View.VISIBLE);
                h.b.name.setText(name);
                h.b.name.setSelected(look.equals(spec));
                h.b.tile.setContentDescription(name);
                h.b.tile.setOnClickListener(v -> apply(look));
                return;
            }
            Part p = t.grid;
            int value = p == Part.BODY ? BUILDS[i] : i;
            boolean on = spec.get(p) == value;
            h.b.name.setVisibility(View.GONE);
            h.b.tile.setContentDescription(getString(R.string.avs_option_cd, getString(t.label), i + 1));
            h.b.tile.setOnClickListener(v -> apply(spec.with(p, value)));
            if (p == Part.MOTION) live(h, tileSpec(p, value).encode(), on, side);
            else art(h, tileSpec(p, value), t.frame, on);
        }

        private void art(@NonNull Holder h, @NonNull AvatarSpec s, @NonNull Frame f, boolean on) {
            h.b.liveBox.setVisibility(View.GONE);
            h.b.art.setVisibility(View.VISIBLE);
            h.b.art.setAvatar(s, f);
            h.b.tile.setSelected(on);
        }

        /** A live avatar in the tile (Motion moves), sized to the tile. */
        private void live(@NonNull Holder h, @NonNull String value, boolean on, int side) {
            h.b.art.setVisibility(View.GONE);
            h.b.liveBox.setVisibility(View.VISIBLE);
            int face = Math.max(Math.round(56 * dp), side - Math.round(18 * dp));
            ViewGroup.LayoutParams lp = h.b.live.getLayoutParams();
            if (lp.width != face) {
                lp.width = lp.height = face;
                h.b.live.setLayoutParams(lp);
            }
            h.b.live.setAvatar(value);
            h.b.tile.setSelected(on);
        }

        final class Holder extends RecyclerView.ViewHolder {
            final ItemStudioOptionBinding b;

            Holder(ItemStudioOptionBinding b) {
                super(b.getRoot());
                this.b = b;
            }
        }
    }
}
