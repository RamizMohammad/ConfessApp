package in.mohammad.ramiz.confess.ui.avatar;

import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.security.SecureRandom;
import java.util.ArrayDeque;
import java.util.Deque;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Haptics;
import in.mohammad.ramiz.confess.databinding.ActivityAvatarStudioBinding;
import in.mohammad.ramiz.confess.databinding.ItemStudioOptionBinding;
import in.mohammad.ramiz.confess.ui.avatar.AvatarTileView.Frame;
import in.mohammad.ramiz.confess.ui.base.BaseActivity;
import in.mohammad.ramiz.confess.ui.components.AvatarGallery;
import in.mohammad.ramiz.confess.ui.components.AvatarRenderer;
import in.mohammad.ramiz.confess.ui.components.AvatarSpec;
import in.mohammad.ramiz.confess.ui.components.AvatarSpec.Part;
import in.mohammad.ramiz.confess.ui.util.EdgeInsets;
import in.mohammad.ramiz.confess.ui.util.Motion;

/**
 * The avatar studio, laid out like a character creator: the avatar big on a stage, and under it a
 * panel of categories (Looks · Body · Face · Hair · Eyes · Style · Scene), each with its parts as pills,
 * a colour strip when the part has a colour, and the choices zoomed in on what they change.
 * Undo / redo / shuffle on the stage. Returns the spec ("av1:…") in {@link #EXTRA_SPEC}; nothing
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

    /** One part as a pill: what the grid changes, its colour strip (if any), and how tiles frame it. */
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
        LOOKS(R.string.avs_cat_looks, R.drawable.ic_sparkles,
                new Tab(R.string.avs_looks, null, null, Frame.FULL)),
        BODY(R.string.avs_cat_body, R.drawable.ic_user,
                new Tab(R.string.avs_body, Part.BODY, Part.SKIN, Frame.FULL)),
        FACE(R.string.avs_cat_face, R.drawable.ic_smile,
                new Tab(R.string.avs_tab_shape, Part.FACE, Part.SKIN, Frame.FACE),
                new Tab(R.string.avs_nose, Part.NOSE, Part.SKIN, Frame.NOSE),
                new Tab(R.string.avs_mouth, Part.MOUTH, null, Frame.MOUTH),
                new Tab(R.string.avs_marks, Part.MARKS, Part.SKIN, Frame.FACE)),
        HAIR(R.string.avs_cat_hair, R.drawable.ic_av_hair,
                new Tab(R.string.avs_tab_haircut, Part.HAIR, Part.HAIR_COLOR, Frame.HAIR),
                new Tab(R.string.avs_brows, Part.BROWS, Part.HAIR_COLOR, Frame.BROWS),
                new Tab(R.string.avs_beard, Part.BEARD, Part.HAIR_COLOR, Frame.BEARD)),
        EYES(R.string.avs_cat_eyes, R.drawable.ic_eye,
                new Tab(R.string.avs_eyes, Part.EYES, Part.EYE_COLOR, Frame.EYES),
                new Tab(R.string.avs_glasses, Part.GLASSES, null, Frame.GLASSES)),
        STYLE(R.string.avs_cat_style, R.drawable.ic_av_shirt,
                new Tab(R.string.avs_outfit_style, Part.OUTFIT_STYLE, Part.OUTFIT, Frame.BODY),
                new Tab(R.string.avs_hat, Part.HAT, Part.HAIR_COLOR, Frame.HAIR),     // strip only for scarves
                new Tab(R.string.avs_earrings, Part.EARRINGS, null, Frame.EARS)),
        SCENE(R.string.avs_cat_scene, R.drawable.ic_image,
                new Tab(R.string.avs_backdrop, Part.BACKDROP, null, Frame.SCENE),
                new Tab(R.string.avs_pattern, Part.PATTERN, null, Frame.SCENE),
                new Tab(R.string.avs_motion, Part.MOTION, null, Frame.FULL));

        @StringRes final int label;
        @DrawableRes final int icon;
        final Tab[] tabs;

        Cat(@StringRes int label, @DrawableRes int icon, Tab... tabs) {
            this.label = label;
            this.icon = icon;
            this.tabs = tabs;
        }
    }

    /** The builds as the grid shows them, slim to full: feminine, masculine, neutral (Part.BODY numbers). */
    private static final int[] BUILDS = {4, 3, 5, 7, 6, 8, 1, 0, 2};

    private ActivityAvatarStudioBinding b;
    private AvatarSpec spec;
    private String startedFrom;
    private Cat cat = Cat.HAIR;
    /** The pill chosen in each category, so going back to a category lands where you were. */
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
        dp = getResources().getDisplayMetrics().density;
        EdgeInsets.padTop(b.topBar);
        EdgeInsets.padBottom(b.bottom, false);

        String given = getIntent().getStringExtra(EXTRA_SPEC);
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

        grid = new GridLayoutManager(this, 4);
        b.options.setLayoutManager(grid);
        b.options.setAdapter(adapter);
        b.options.setItemAnimator(null);
        buildCategories();
        showCategory(cat, false);
        // Tiles are square for the column width, which is only known after the first layout
        b.options.post(adapter::notifyDataSetChanged);
        b.preview.setTurnable(true);                    // drag it and it looks around
        b.preview.setSmoothUpdates(true);
        renderPreview(false);
        updateUndo();

        b.close.setOnClickListener(v -> leave());
        b.done.setOnClickListener(v -> save());
        b.save.setOnClickListener(v -> save());
        b.preview.setOnClickListener(v -> bounce());
        b.shuffle.setOnClickListener(v -> {
            b.shuffle.animate().rotationBy(180f).setDuration(Motion.PAGE).start();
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
            LinearLayout item = new LinearLayout(this);
            item.setOrientation(LinearLayout.VERTICAL);
            item.setGravity(Gravity.CENTER_HORIZONTAL);
            item.setBackgroundResource(R.drawable.bg_studio_cat);
            int pad = Math.round(8 * dp);
            item.setPadding(0, pad, 0, pad);
            item.setTag(c);
            item.setContentDescription(getString(c.label));

            ImageView icon = new ImageView(this);
            icon.setImageResource(c.icon);
            item.addView(icon, new LinearLayout.LayoutParams(Math.round(22 * dp), Math.round(22 * dp)));
            TextView label = new TextView(this);
            label.setText(c.label);
            label.setTextAppearance(R.style.TextAppearance_Confess_MetaSmall);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = Math.round(4 * dp);
            item.addView(label, lp);

            item.setOnClickListener(v -> {
                if (cat == c) return;
                Haptics.tick(this);
                showCategory(c, true);
            });
            LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            int m = Math.round(2 * dp);
            ip.setMargins(m, 0, m, 0);
            b.categories.addView(item, ip);
        }
    }

    private void showCategory(@NonNull Cat c, boolean fromUser) {
        cat = c;
        for (int i = 0; i < b.categories.getChildCount(); i++) {
            LinearLayout item = (LinearLayout) b.categories.getChildAt(i);
            boolean on = item.getTag() == c;
            item.setSelected(on);
            int col = getColor(on ? R.color.amber : R.color.text_secondary);
            ((ImageView) item.getChildAt(0)).setImageTintList(ColorStateList.valueOf(col));
            ((TextView) item.getChildAt(1)).setTextColor(col);
        }
        buildSubtabs();
        showTab(fromUser);
    }

    private void buildSubtabs() {
        b.subtabs.removeAllViews();
        b.subtabsScroll.setVisibility(cat.tabs.length > 1 ? View.VISIBLE : View.GONE);
        if (cat.tabs.length <= 1) return;
        for (int i = 0; i < cat.tabs.length; i++) {
            final int index = i;
            TextView pill = new TextView(this);
            pill.setText(cat.tabs[i].label);
            pill.setTextAppearance(R.style.TextAppearance_Confess_Meta);
            pill.setBackgroundResource(R.drawable.bg_studio_subtab);
            int h = Math.round(16 * dp), v = Math.round(7 * dp);
            pill.setPadding(h, v, h, v);
            pill.setOnClickListener(x -> {
                if (tabIndex[cat.ordinal()] == index) return;
                Haptics.tick(this);
                tabIndex[cat.ordinal()] = index;
                markSubtabs();
                showTab(true);
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMarginEnd(Math.round(8 * dp));
            b.subtabs.addView(pill, lp);
        }
        markSubtabs();
    }

    private void markSubtabs() {
        int sel = tabIndex[cat.ordinal()];
        for (int i = 0; i < b.subtabs.getChildCount(); i++) {
            TextView pill = (TextView) b.subtabs.getChildAt(i);
            pill.setSelected(i == sel);
            pill.setTextColor(getColor(i == sel ? R.color.text_primary : R.color.text_secondary));
        }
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
        int size = Math.round(34 * dp), ring = Math.round(42 * dp);
        for (int i = 0; i < p.count; i++) {
            final int value = i;
            FrameLayout holder = new FrameLayout(this);
            View dot = new View(this);
            GradientDrawable fill = new GradientDrawable();
            fill.setShape(GradientDrawable.OVAL);
            fill.setColor(swatchColor(p, i, cloth));
            fill.setStroke(Math.max(1, Math.round(dp)), getColor(R.color.hairline));
            dot.setBackground(fill);
            holder.addView(dot, new FrameLayout.LayoutParams(size, size, Gravity.CENTER));
            holder.setContentDescription(getString(R.string.avs_option_cd, b.stripLabel.getText(), i + 1));
            holder.setOnClickListener(v -> {
                if (spec.get(p) == value) return;
                apply(spec.with(p, value));
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ring, ring);
            lp.setMarginEnd(Math.round(4 * dp));
            b.swatches.addView(holder, lp);
        }
        markStrip();
    }

    private void markStrip() {
        Part p = stripPart();
        if (p == null) return;
        int sel = spec.get(p);
        for (int i = 0; i < b.swatches.getChildCount(); i++) {
            View holder = b.swatches.getChildAt(i);
            if (i == sel) {
                GradientDrawable r = new GradientDrawable();
                r.setShape(GradientDrawable.OVAL);
                r.setStroke(Math.round(2 * dp), getColor(R.color.amber));
                holder.setBackground(r);
            } else {
                holder.setBackground(null);
            }
        }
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
        b.preview.setAvatar(spec.encode());
        int look = AvatarGallery.indexOf(spec.encode());
        b.lookName.setText(look >= 0 ? "“" + AvatarGallery.name(this, look) + "”" : "");
        if (animate) bounce();
    }

    private void bounce() {
        b.preview.animate().cancel();
        b.preview.setScaleX(0.94f);
        b.preview.setScaleY(0.94f);
        b.preview.animate().scaleX(1f).scaleY(1f).setDuration(Motion.SMALL)
                .setInterpolator(Motion.spring()).start();
    }

    private void save() {
        Haptics.click(this);
        setResult(RESULT_OK, new Intent().putExtra(EXTRA_SPEC, spec.encode()));
        finish();
    }

    private void leave() {
        if (spec.encode().equals(startedFrom)) { finish(); return; }
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.avs_discard_title)
                .setNegativeButton(R.string.action_cancel, null)
                .setPositiveButton(R.string.edit_discard_confirm, (d, w) -> finish())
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
            int side = width > 0 ? width / span - Math.round(8 * dp) : Math.round(80 * dp);
            ViewGroup.LayoutParams lp = h.b.tile.getLayoutParams();
            if (lp.height != side) {
                lp.height = side;
                h.b.tile.setLayoutParams(lp);
            }

            if (t.grid == null) {                                         // a ready-made look
                String look = AvatarGallery.spec(looks.get(i));
                boolean on = AvatarSpec.parse(look).equals(spec);
                String name = AvatarGallery.name(AvatarStudioActivity.this, looks.get(i));
                bindLive(h, look, on, side);
                h.b.name.setVisibility(View.VISIBLE);
                h.b.name.setText(name);
                h.b.name.setTextColor(getColor(on ? R.color.amber : R.color.text_secondary));
                h.b.tile.setContentDescription(name);
                h.b.tile.setOnClickListener(v -> apply(AvatarSpec.parse(look)));
                return;
            }
            Part p = t.grid;
            int value = p == Part.BODY ? BUILDS[i] : i;
            boolean on = spec.get(p) == value;
            h.b.name.setVisibility(View.GONE);
            h.b.tile.setContentDescription(getString(R.string.avs_option_cd, getString(t.label), i + 1));
            h.b.tile.setOnClickListener(v -> apply(spec.with(p, value)));
            if (p == Part.MOTION) {
                bindLive(h, tileSpec(p, value).encode(), on, side);
            } else {
                h.b.live.setVisibility(View.GONE);
                h.b.art.setVisibility(View.VISIBLE);
                h.b.art.setAvatar(tileSpec(p, value), t.frame);
                h.b.tile.setSelected(on);
                h.b.check.setVisibility(on ? View.VISIBLE : View.GONE);
            }
        }

        /** A live avatar in the tile (looks and motion can move), sized to the tile. */
        private void bindLive(@NonNull Holder h, @NonNull String value, boolean on, int side) {
            h.b.art.setVisibility(View.GONE);
            h.b.live.setVisibility(View.VISIBLE);
            int face = Math.max(Math.round(56 * dp), side - Math.round(18 * dp));
            ViewGroup.LayoutParams lp = h.b.live.getLayoutParams();
            if (lp.width != face) {
                lp.width = lp.height = face;
                h.b.live.setLayoutParams(lp);
            }
            h.b.live.setAvatar(value);
            h.b.tile.setSelected(on);
            h.b.check.setVisibility(on ? View.VISIBLE : View.GONE);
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
