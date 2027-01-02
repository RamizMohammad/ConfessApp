package in.mohammad.ramiz.confess.ui.profile;

import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.util.SparseArray;
import android.util.SparseIntArray;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.ComponentDialog;
import androidx.activity.OnBackPressedCallback;
import androidx.annotation.ArrayRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.content.res.AppCompatResources;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;
import androidx.core.graphics.Insets;
import androidx.core.view.AccessibilityDelegateCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat;
import androidx.interpolator.view.animation.FastOutSlowInInterpolator;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.button.MaterialButton;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Formats;
import in.mohammad.ramiz.confess.core.Haptics;
import in.mohammad.ramiz.confess.core.LockPrefs;
import in.mohammad.ramiz.confess.data.api.ApiCallback;
import in.mohammad.ramiz.confess.data.api.ApiException;
import in.mohammad.ramiz.confess.data.model.Me;
import in.mohammad.ramiz.confess.data.model.StoryCanvas;
import in.mohammad.ramiz.confess.data.repo.UserRepository;
import in.mohammad.ramiz.confess.data.theme.PageLight;
import in.mohammad.ramiz.confess.data.theme.ThemeTokens;
import in.mohammad.ramiz.confess.databinding.DialogBannerBinding;
import in.mohammad.ramiz.confess.databinding.ItemBannerSceneBinding;
import in.mohammad.ramiz.confess.databinding.ItemBannerToneBinding;
import in.mohammad.ramiz.confess.ui.components.AvatarRenderer;
import in.mohammad.ramiz.confess.ui.components.Banner;
import in.mohammad.ramiz.confess.ui.components.BannerView;
import in.mohammad.ramiz.confess.ui.components.GlideToggleGroup;
import in.mohammad.ramiz.confess.ui.components.Say;
import in.mohammad.ramiz.confess.ui.components.SceneTint;
import in.mohammad.ramiz.confess.ui.stories.canvas.StoryCanvasView;
import in.mohammad.ramiz.confess.ui.stories.canvas.StoryPalette;
import in.mohammad.ramiz.confess.ui.util.Motion;

/**
 * Change my banner, full screen. The scene itself fills the top and moves; swiping it goes to the next one.
 * Under it a panel in the scene's own colour:
 *
 *   Scene    "Match avatar" and the 21 scenes as tall pictures in my colours, by group
 *   Colour   the sky (Banner.colour) and the horizon (Banner.blend): what suits the scene first, then all 24
 *   Mood     my scene deep, bright and at midnight (tone) · details (strength) · movement (motion)
 *
 * "Use in the whole app" puts the banner's colours behind every page on this phone (PageLight); the small
 * page beside it shows how. "On my page" shows the header of my page at its real size. Nothing is kept until Save, which posts
 * users/me/banner; choices that fit the original form are saved as bn1, so older apps draw them (Banner.spec()).
 *
 * {@link #forStory}: the same editor for the background of a story. The scene fills the screen with the story's
 * own words on it, "Match avatar" becomes "Like my page", and nothing is sent: the story gets the choice.
 */
public final class BannerEditor {

    public interface Saved {
        void onSaved(@NonNull String spec);
    }

    private static final int AUTO = -1;                      // the "Match avatar" card
    private static final int SCENE = 0, COLOUR = 1, MOOD = 2;
    private static final Object LOOK = new Object(), PICKED = new Object();

    private final Context ctx;
    private final Me me;
    /** The story this is for; null when it's for my page. */
    @Nullable private final StoryCanvas story;
    private final DialogBannerBinding s;
    private final ComponentDialog d;
    private final float dp;
    private final String[] names, colourNames;
    private final Random random = new Random();
    private final String original;
    /** "Use in the whole app": as it was, as it is now; and the look the screens behind were drawn with. */
    private final boolean wasEverywhere;
    private final String drawnWith = ThemeTokens.stamp();
    private boolean everywhere;
    private final MiniPage mini;
    /** My colours before I turned to Confess's own scene, to go back to. */
    @Nullable private Banner before;
    @Nullable private final Saved saved;

    @NonNull private Banner chosen;
    private int tab = SCENE, group = BannerLooks.ALL;
    private boolean horizon;                                 // Colour picks the horizon, not the sky
    private boolean onPage, saving, closed;
    /** The switches are being set to match a choice made elsewhere: not a choice of its own. */
    private boolean following;

    /** The scene on show; the other view gets the next one and they swap. */
    private BannerView front, spare;
    private final Cards cards = new Cards();
    private final List<TextView> groups = new ArrayList<>();
    private final List<ItemBannerToneBinding> tones = new ArrayList<>();
    private boolean tonesStale = true;
    private int panelTop, panelBottom;
    @Nullable private ValueAnimator tint;
    @Nullable private StoryCanvasView preview;

    public static void show(@NonNull Context ctx, @Nullable Me me, @Nullable Saved saved) {
        if (me != null) new BannerEditor(ctx, me, null, saved).open();
    }

    /** {@code picked} gets the scene for StoryCanvas.Bg. */
    public static void forStory(@NonNull Context ctx, @Nullable Me me, @NonNull StoryCanvas story, @NonNull Saved picked) {
        new BannerEditor(ctx, me != null ? me : new Me(), story, picked).open();
    }

    private BannerEditor(@NonNull Context ctx, @NonNull Me me, @Nullable StoryCanvas story, @Nullable Saved saved) {
        this.ctx = ctx;
        this.me = me;
        this.story = story;
        this.saved = saved;
        dp = ctx.getResources().getDisplayMetrics().density;
        names = ctx.getResources().getStringArray(R.array.banner_patterns);
        colourNames = ctx.getResources().getStringArray(R.array.banner_colours);
        Banner now = story == null ? null : Banner.parse(story.bg != null ? story.bg.scene : null);
        original = story != null ? "" : me.banner == null ? "" : me.banner;
        chosen = story == null ? Banner.resolve(original, me.avatar, me.alias) : now != null ? now : likeMyPage();
        wasEverywhere = everywhere = PageLight.on(ctx);
        mini = new MiniPage(ctx);
        d = new ComponentDialog(ctx, R.style.Theme_Confess_Editor);
        s = DialogBannerBinding.inflate(LayoutInflater.from(ctx));   // the screen's inflater: live theme colours
        front = s.sceneA;
        spare = s.sceneB;
    }

    /** The "Match avatar" card; for a story, the scene of my page. */
    @NonNull
    private Banner auto() {
        return story != null ? likeMyPage() : Banner.automatic(me.avatar, me.alias);
    }

    @NonNull
    private Banner likeMyPage() {
        return Banner.resolve(me.banner, me.avatar, me.alias).following();
    }

    // ── Opening ──────────────────────────────────────────────────────────────

    private void open() {
        d.setContentView(s.getRoot());
        Window w = d.getWindow();
        if (w != null) {
            WindowCompat.setDecorFitsSystemWindows(w, false);
            w.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT);
            w.setStatusBarColor(Color.TRANSPARENT);
            w.setNavigationBarColor(Color.TRANSPARENT);
            WindowCompat.getInsetsController(w, s.getRoot()).setAppearanceLightStatusBars(false);
            if (LockPrefs.secureScreen(ctx)) w.addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        }
        d.getOnBackPressedDispatcher().addCallback(new OnBackPressedCallback(true) {
            @Override public void handleOnBackPressed() {
                if (onPage) showPage(false); else d.dismiss();
            }
        });
        d.setOnDismissListener(x -> {
            closed = true;
            if (tint != null) tint.cancel();
        });

        front.setFadeToInk(false);
        spare.setFadeToInk(false);
        front.setAlpha(0f);
        s.avatar.setAvatar(me.avatar);
        s.close.setOnClickListener(v -> d.dismiss());
        s.shuffle.setOnClickListener(v -> {
            Banner b = BannerLooks.surprise(chosen, random);
            if (BannerLooks.indexOf(BannerLooks.group(group), b.pattern) < 0) openGroup(BannerLooks.ALL);
            pick(b, 1);
        });
        s.see.setOnClickListener(v -> showPage(true));
        s.keep.setOnClickListener(v -> showPage(false));
        s.save.setOnClickListener(v -> save());
        s.mineSave.setOnClickListener(v -> save());
        s.tabScene.setOnClickListener(v -> openTab(SCENE));
        s.tabColour.setOnClickListener(v -> openTab(COLOUR));
        s.tabMood.setOnClickListener(v -> openTab(MOOD));

        setUpScenes();
        setUpColours();
        setUpMood();
        setUpPage();
        setUpEverywhere();
        setUpSwipe();
        if (story != null) setUpStory();
        insets();
        s.panel.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (b - t != ob - ot || s.stage.getLayoutParams().height != stageHeight()) v.post(this::place);
        });
        openTab(SCENE);
        tintPanel(false);
        labels(false);
        marks();
        d.show();
        s.hint.postDelayed(this::dropHint, 6000);
    }

    private void insets() {
        int panel = s.panel.getPaddingBottom(), bar = s.mineBar.getPaddingBottom(), top = s.topBar.getPaddingTop();
        ViewCompat.setOnApplyWindowInsetsListener(s.getRoot(), (v, in) -> {
            Insets i = in.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            s.topBar.setPadding(s.topBar.getPaddingLeft(), top + i.top, s.topBar.getPaddingRight(), s.topBar.getPaddingBottom());
            s.panel.setPadding(0, s.panel.getPaddingTop(), 0, panel + i.bottom);
            s.mineBar.setPadding(s.mineBar.getPaddingLeft(), s.mineBar.getPaddingTop(), s.mineBar.getPaddingRight(), bar + i.bottom);
            // My page's header, the same sums as MeFragment
            int h = i.top + px(R.dimen.toolbar_height) + px(R.dimen.me_banner_below_bar);
            s.minePage.setPadding(0, h - px(R.dimen.me_avatar_over), 0, 0);
            return in;
        });
        ViewCompat.requestApplyInsets(s.getRoot());
    }

    /** The story's words and stickers over the scene, as they'll be seen. */
    private void setUpStory() {
        front.setClean(true);
        spare.setClean(true);
        StoryCanvasView words = new StoryCanvasView(ctx);
        words.setMode(StoryCanvasView.MODE_THUMB);
        words.setBare(true);
        words.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        words.setStory(story, me.avatar, null, true);
        s.stageShade.setVisibility(View.GONE);
        s.stage.addView(words, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        preview = words;
        s.sceneLabel.setVisibility(View.GONE);
        s.see.setVisibility(View.GONE);
        s.everywhere.setVisibility(View.GONE);
        s.save.setText(R.string.story_bg_use);
        ink();
    }

    /** Dark words on the folded letter, light ones on the rest (only those in the app's own two inks). */
    private void ink() {
        if (preview == null || story == null) return;
        StoryCanvas c = story.copy();
        StoryPalette.ink(c, chosen.light());
        preview.setStory(c, me.avatar, null, true);
        s.veil.setVisibility(chosen.light() ? View.GONE : View.VISIBLE);
    }

    private int stageHeight() {
        if (story != null) return s.getRoot().getHeight();   // a story is seen on the whole screen
        return Math.max(Math.round(160 * dp), s.getRoot().getHeight() - s.panel.getHeight() + Math.round(28 * dp));
    }

    /** The scene reaches a little under the panel's round corners; the names sit right above the panel. */
    private void place() {
        if (closed || s.getRoot().getHeight() == 0) return;
        height(s.stage, stageHeight());
        margin(s.sceneLabel, s.panel.getHeight() + Math.round(16 * dp));
        margin(s.hint, s.panel.getHeight() + Math.round((story != null ? 16 : 92) * dp));
        if (front.getAlpha() == 0f && front == s.sceneA) {
            BannerView first = front;                        // the first scene, painted off the main thread
            s.stage.post(() -> {
                if (!closed) first.prepare(chosen, () -> {
                    if (closed || first != front) return;
                    first.setAnimated(!onPage);
                    first.animate().alpha(1f).setDuration(Motion.enabled() ? 260 : 0).start();
                });
            });
        }
    }

    // ── Scene ────────────────────────────────────────────────────────────────

    private void setUpScenes() {
        String[] titles = ctx.getResources().getStringArray(story != null ? R.array.story_bg_groups : R.array.banner_groups);
        int[] kinds = story != null ? new int[]{BannerLooks.ALL, BannerLooks.MOVING, BannerLooks.STILL, BannerLooks.SKY, BannerLooks.SOFT}
                : new int[]{BannerLooks.ALL, BannerLooks.SKY, BannerLooks.WATER, BannerLooks.LAND, BannerLooks.SOFT};
        for (int g = 0; g < Math.min(titles.length, kinds.length); g++) {
            final int which = kinds[g];
            TextView t = new TextView(ctx);
            t.setText(titles[g]);
            t.setTextAppearance(R.style.TextAppearance_Confess_Section);
            t.setTextColor(AppCompatResources.getColorStateList(ctx, R.color.sl_banner_chip_text));
            t.setTextSize(14);
            t.setBackgroundResource(R.drawable.bg_banner_chip);
            t.setGravity(Gravity.CENTER);
            int side = Math.round(14 * dp);
            t.setPadding(side, 0, side, 0);
            t.setMinHeight(Math.round(40 * dp));
            t.setOnClickListener(v -> {
                Haptics.tick(ctx);
                openGroup(which);
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMarginEnd(Math.round(8 * dp));
            t.setTag(which);
            s.groups.addView(t, lp);
            groups.add(t);
        }
        s.scenes.setLayoutManager(new LinearLayoutManager(ctx, LinearLayoutManager.HORIZONTAL, false));
        s.scenes.setItemAnimator(null);
        s.scenes.setAdapter(cards);
        openGroup(group);
    }

    private void openGroup(int g) {
        group = g;
        for (TextView t : groups) t.setSelected(Integer.valueOf(g).equals(t.getTag()));
        cards.fill(BannerLooks.group(g), g == BannerLooks.ALL);
        s.scenes.scrollToPosition(0);
        s.scenes.post(() -> reveal(false));
    }

    /** The chosen card in the middle of the row. */
    private void reveal(boolean smooth) {
        int at = cards.positionOf(chosen);
        if (closed || at < 0 || s.scenes.getWidth() == 0) return;
        float card = 118 * dp;
        int to = Math.max(0, Math.round(at * card + card / 2 + s.scenes.getPaddingLeft() - s.scenes.getWidth() / 2f));
        int by = to - s.scenes.computeHorizontalScrollOffset();
        if (smooth && Motion.enabled()) s.scenes.smoothScrollBy(by, 0); else s.scenes.scrollBy(by, 0);
    }

    /** The scene cards. Pictures are painted when a card first shows, and again when the colours change. */
    private final class Cards extends RecyclerView.Adapter<Cards.Holder> {

        private final List<Integer> list = new ArrayList<>();
        private final SparseArray<Bitmap> pictures = new SparseArray<>();
        private final SparseIntArray drawnFor = new SparseIntArray(), askedFor = new SparseIntArray();
        /** Every card made: a picture reaches its card even while that one is scrolled away. */
        private final List<Holder> made = new ArrayList<>();
        private int look = 1;                                // grows with every new colour, mood or strength

        final class Holder extends RecyclerView.ViewHolder {
            final ItemBannerSceneBinding c;
            /** The pattern this card shows now. */
            int shows = Integer.MIN_VALUE;

            Holder(ItemBannerSceneBinding c) {
                super(c.getRoot());
                this.c = c;
            }
        }

        @SuppressLint("NotifyDataSetChanged")
        void fill(@NonNull int[] patterns, boolean withAuto) {
            list.clear();
            if (withAuto) list.add(AUTO);
            for (int p : patterns) list.add(p);
            notifyDataSetChanged();
        }

        int positionOf(@NonNull Banner b) {
            return list.indexOf(b.automatic ? AUTO : b.pattern);
        }

        void newLook() {
            look++;
            notifyItemRangeChanged(0, list.size(), LOOK);
        }

        void newPick() {
            notifyItemRangeChanged(0, list.size(), PICKED);
        }

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
            Holder h = new Holder(ItemBannerSceneBinding.inflate(LayoutInflater.from(ctx), parent, false));
            made.add(h);
            h.c.getRoot().setOnClickListener(v -> {
                int at = h.getBindingAdapterPosition();
                if (at < 0) return;
                int p = list.get(at);
                pick(p == AUTO ? auto() : dressed(p), 1);
            });
            return h;
        }

        @Override
        public void onBindViewHolder(@NonNull Holder h, int position) {
            int p = list.get(position);
            h.shows = p;
            String name = p == AUTO ? ctx.getString(story != null ? R.string.story_bg_page : R.string.banner_match) : sceneName(p);
            h.c.name.setText(name);
            h.c.getRoot().setContentDescription(name);
            h.c.me.setVisibility(p == AUTO ? View.VISIBLE : View.GONE);
            if (p == AUTO) h.c.avatar.setAvatar(me.avatar);
            h.c.picture.setImageBitmap(pictures.get(p));
            picked(h, position);
            paint(p);
        }

        @Override
        public void onBindViewHolder(@NonNull Holder h, int position, @NonNull List<Object> payloads) {
            if (payloads.isEmpty()) {
                onBindViewHolder(h, position);
                return;
            }
            picked(h, position);
            if (payloads.contains(LOOK)) paint(list.get(position));
        }

        private void picked(@NonNull Holder h, int position) {
            boolean on = position == positionOf(chosen);
            h.c.frame.setSelected(on);
            h.c.name.setSelected(on);
            h.c.getRoot().setSelected(on);
        }

        private void paint(int p) {
            int want = p == AUTO ? 1 : look;                 // my avatar's own banner has its own colours
            if (drawnFor.get(p) == want || askedFor.get(p) == want) return;
            askedFor.put(p, want);
            Banner b = p == AUTO ? auto() : dressed(p);
            BannerView.still(ctx, b, Math.round(104 * dp), Math.round(142 * dp), bm -> {
                if (closed || drawnFor.get(p) > want) return;
                pictures.put(p, bm);
                drawnFor.put(p, want);
                for (Holder h : made) if (h.shows == p) h.c.picture.setImageBitmap(bm);
            });
        }

        @Override
        public int getItemCount() {
            return list.size();
        }
    }

    // ── Colour ───────────────────────────────────────────────────────────────

    private void setUpColours() {
        s.which.addOnButtonCheckedListener((g, id, on) -> {
            if (!on) return;
            horizon = id == R.id.whichHorizon;
            fillColours();
            marks();
            s.skyScroll.scrollTo(0, 0);
        });
        fillColours();
    }

    /** What suits this scene first, then the rest. For the horizon the first tile is "Same". */
    private void fillColours() {
        int[] suits = BannerLooks.suits(chosen.pattern);
        List<Integer> lead = new ArrayList<>();
        if (horizon) lead.add(-1);
        for (int c : suits) if (lead.size() < 4) lead.add(c);
        s.suits.removeAllViews();
        s.skies.removeAllViews();
        for (int c : lead) s.suits.addView(tile(c));
        for (int c = 0; c < Banner.COLOURS; c++) if (!lead.contains(c)) s.skies.addView(tile(c));
    }

    @NonNull
    private View tile(int colour) {
        FrameLayout frame = new FrameLayout(ctx);
        int edge = Math.round(4 * dp), size = Math.round(66 * dp);
        frame.setPadding(edge, edge, edge, edge);
        frame.setBackgroundResource(R.drawable.bg_banner_pick);
        frame.setTag(colour);
        TextView sky = new TextView(ctx);
        sky.setBackground(sky(colour < 0 ? chosen.colour : colour));
        sky.setGravity(Gravity.CENTER);
        if (colour < 0) {
            sky.setText(R.string.banner_same);
            sky.setTextAppearance(R.style.TextAppearance_Confess_Section);
            sky.setTextSize(12);
            sky.setTextColor(Color.WHITE);
            sky.setShadowLayer(6 * dp, 0, dp, 0x99000000);
        }
        frame.addView(sky, new FrameLayout.LayoutParams(size, size));
        frame.setContentDescription(colour < 0 ? ctx.getString(R.string.cd_banner_same) : colourName(colour));
        frame.setOnClickListener(v -> pick(horizon ? chosen.withBlend(colour) : chosen.withColour(colour), 0));
        GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
        lp.width = lp.height = size + 2 * edge;
        frame.setLayoutParams(lp);
        return frame;
    }

    /** A colour as a small sky: dark above, light at the horizon. */
    @NonNull
    private GradientDrawable sky(int colour) {
        int[] c = AvatarRenderer.backdropColours(colour);    // glow, mid, base
        GradientDrawable g = new GradientDrawable();
        g.setOrientation(GradientDrawable.Orientation.TOP_BOTTOM);
        g.setColors(new int[]{ColorUtils.blendARGB(c[2], Color.BLACK, 0.2f), ColorUtils.blendARGB(c[2], c[1], 0.75f),
                ColorUtils.blendARGB(c[1], c[0], 0.55f), ColorUtils.blendARGB(c[0], Color.WHITE, 0.12f)},
                new float[]{0f, 0.48f, 0.8f, 1f});
        g.setCornerRadius(14 * dp);
        g.setStroke(Math.max(1, Math.round(dp)), 0x1FFFFFFF);
        return g;
    }

    // ── Mood ─────────────────────────────────────────────────────────────────

    private void setUpMood() {
        String[] moods = ctx.getResources().getStringArray(R.array.banner_moods);
        for (int i = 0; i < Math.min(moods.length, Banner.TONES); i++) {
            final int tone = i;
            ItemBannerToneBinding t = ItemBannerToneBinding.inflate(LayoutInflater.from(ctx), s.tones, false);
            t.name.setText(moods[i]);
            t.getRoot().setContentDescription(moods[i]);
            t.getRoot().setOnClickListener(v -> pick(chosen.withTone(tone), 0));
            if (i > 0) ((ViewGroup.MarginLayoutParams) t.getRoot().getLayoutParams()).setMarginStart(Math.round(6 * dp));
            s.tones.addView(t.getRoot());
            tones.add(t);
        }
        segments(s.strength, R.array.banner_strengths, chosen.strength, v -> pick(chosen.withStrength(v), 0));
        segments(s.motion, R.array.banner_motions, chosen.motion, v -> pick(chosen.withMotion(v), 0));
    }

    private interface Pick {
        void on(int value);
    }

    private void segments(@NonNull GlideToggleGroup g, @ArrayRes int labels, int now, @NonNull Pick to) {
        String[] titles = ctx.getResources().getStringArray(labels);
        for (int i = 0; i < titles.length; i++) {
            MaterialButton b = (MaterialButton) LayoutInflater.from(ctx).inflate(R.layout.item_banner_segment, g, false);
            b.setId(View.generateViewId());
            b.setTag(i);
            b.setText(titles[i]);
            g.addView(b);
        }
        g.check(g.getChildAt(now).getId());
        g.addOnButtonCheckedListener((x, id, on) -> {
            if (on && !following) to.on((Integer) g.findViewById(id).getTag());
        });
    }

    private void paintTones() {
        if (tab != MOOD || !tonesStale) return;
        tonesStale = false;
        Banner look = chosen;
        for (int i = 0; i < tones.size(); i++) {
            ItemBannerToneBinding t = tones.get(i);
            BannerView.still(ctx, look.withTone(i), Math.round(108 * dp), Math.round(76 * dp), bm -> {
                if (!closed && sameButTone(look, chosen)) t.picture.setImageBitmap(bm);
            });
        }
    }

    private static boolean sameButTone(@NonNull Banner a, @NonNull Banner b) {
        return a.withTone(0).withMotion(0).equals(b.withTone(0).withMotion(0));
    }

    // ── Choosing ─────────────────────────────────────────────────────────────

    /** {@code way}: 1 = the next scene comes from the right, -1 from the left, 0 = it changes in place. */
    private void pick(@NonNull Banner b, int way) {
        if (saving || b.equals(chosen)) return;
        Haptics.tick(ctx);
        Banner was = chosen;
        if (b.pattern == Banner.CONFESS && was.pattern != Banner.CONFESS) before = was;
        chosen = b;
        boolean scene = b.pattern != was.pattern;
        boolean look = b.colour != was.colour || b.blend != was.blend || b.tone != was.tone || b.strength != was.strength;
        if (scene || look) swap(scene ? way : 0); else front.setBanner(b);
        if (look) cards.newLook(); else cards.newPick();
        if (scene || (horizon && b.colour != was.colour)) fillColours();
        if (scene || look) tonesStale = true;
        paintTones();
        tintPanel(true);
        labels(scene || b.automatic != was.automatic);
        if (b.light() != was.light()) ink();
        marks();
        if (scene || b.automatic != was.automatic) reveal(true);
        if (scene) dropHint();
    }

    /**
     * The next scene in my colours. Confess's own comes in Confess's colours, and leaving it unchanged
     * brings mine back.
     */
    @NonNull
    private Banner dressed(int pattern) {
        Banner b = chosen.withPattern(pattern);
        boolean from = chosen.pattern == Banner.CONFESS, to = pattern == Banner.CONFESS;
        if (to && !from) return b.withColour(Banner.CONFESS_SKY).withBlend(Banner.CONFESS_HORIZON);
        if (from && !to && before != null && chosen.colour == Banner.CONFESS_SKY && chosen.blend == Banner.CONFESS_HORIZON) {
            return b.withColour(before.colour).withBlend(before.blend);
        }
        return b;
    }

    private void step(int way) {
        int[] l = BannerLooks.group(group);
        int at = BannerLooks.indexOf(l, chosen.pattern);
        if (at < 0) {
            l = BannerLooks.group(BannerLooks.ALL);
            at = BannerLooks.indexOf(l, chosen.pattern);
        }
        pick(dressed(l[Math.floorMod(at + way, l.length)]), way);
    }

    /** Paints the new scene in the spare view, then crossfades. sceneB always lies over sceneA. */
    private void swap(int way) {
        BannerView in = spare, out = front;
        in.animate().cancel();
        out.animate().cancel();
        in.setAlpha(0f);
        in.setTranslationX(0f);
        out.setAlpha(1f);
        in.prepare(chosen, () -> {
            if (closed || in != spare) return;
            front = in;
            spare = out;
            in.setAnimated(!onPage);
            float shift = 36 * dp * way;
            long ms = Motion.enabled() ? 420 : 0;
            FastOutSlowInInterpolator ease = new FastOutSlowInInterpolator();
            if (in == s.sceneB) {                            // on top: it fades in over the old one
                in.setTranslationX(shift);
                in.animate().alpha(1f).translationX(0f).setDuration(ms).setInterpolator(ease)
                        .withEndAction(() -> retire(out)).start();
            } else {                                         // underneath: the old one fades away
                in.setAlpha(1f);
                out.animate().alpha(0f).translationX(-shift).setDuration(ms).setInterpolator(ease)
                        .withEndAction(() -> retire(out)).start();
            }
        });
    }

    private void retire(@NonNull BannerView v) {
        if (v != spare) return;
        v.setAnimated(false);
        v.setAlpha(0f);
        v.setTranslationX(0f);
    }

    /** Dragging moves the scene a little; letting go far enough turns to the next one. */
    @SuppressLint("ClickableViewAccessibility")
    private void setUpSwipe() {
        float[] from = {0f};
        s.stage.setOnTouchListener((v, e) -> {
            float dx = e.getX() - from[0];
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    from[0] = e.getX();
                    return !onPage;
                case MotionEvent.ACTION_MOVE:
                    float pull = Math.min(1f, Math.abs(dx) / (70 * dp));
                    s.stage.setScaleX(1f + 0.07f * pull);
                    s.stage.setScaleY(1f + 0.07f * pull);
                    s.stage.setTranslationX(Math.signum(dx) * 13 * dp * pull);
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    s.stage.animate().scaleX(1f).scaleY(1f).translationX(0f).setDuration(300)
                            .setInterpolator(new FastOutSlowInInterpolator()).start();
                    if (e.getActionMasked() == MotionEvent.ACTION_UP && Math.abs(dx) > 40 * dp) step(dx < 0 ? 1 : -1);
                    return true;
                default:
                    return false;
            }
        });
    }

    private void dropHint() {
        if (!closed && s.hint.getVisibility() == View.VISIBLE) {
            s.hint.animate().alpha(0f).setDuration(300).withEndAction(() -> s.hint.setVisibility(View.GONE)).start();
        }
    }

    // ── What's shown ─────────────────────────────────────────────────────────

    private void openTab(int t) {
        tab = t;
        s.tabScene.setSelected(t == SCENE);
        s.tabColour.setSelected(t == COLOUR);
        s.tabMood.setSelected(t == MOOD);
        s.paneScene.setVisibility(t == SCENE ? View.VISIBLE : View.INVISIBLE);
        s.paneColour.setVisibility(t == COLOUR ? View.VISIBLE : View.INVISIBLE);
        s.paneMood.setVisibility(t == MOOD ? View.VISIBLE : View.INVISIBLE);
        paintTones();
    }

    private void marks() {
        int colour = horizon ? chosen.blend : chosen.colour;
        for (GridLayout g : new GridLayout[]{s.suits, s.skies}) {
            for (int i = 0; i < g.getChildCount(); i++) {
                View v = g.getChildAt(i);
                v.setSelected(((Integer) v.getTag()) == colour);
            }
        }
        for (int i = 0; i < tones.size(); i++) {
            tones.get(i).frame.setSelected(i == chosen.tone);
            tones.get(i).name.setSelected(i == chosen.tone);
        }
        following = true;
        check(s.strength, chosen.strength);
        check(s.motion, chosen.motion);
        following = false;
        paintMini();
        boolean changed = story != null || !saving && (!chosen.spec().equals(original) || everywhere != wasEverywhere);
        s.save.setEnabled(changed);
        s.mineSave.setEnabled(changed);
    }

    private static void check(@NonNull GlideToggleGroup g, int value) {
        View v = g.getChildAt(value);
        if (v != null && g.getCheckedButtonId() != v.getId()) g.check(v.getId());
    }

    private void labels(boolean smooth) {
        String name = chosen.automatic ? ctx.getString(story != null ? R.string.story_bg_page : R.string.banner_match) : sceneName(chosen.pattern);
        String colour = chosen.blend >= 0 && chosen.blend != chosen.colour
                ? ctx.getString(R.string.banner_into, colourName(chosen.colour), colourName(chosen.blend)) : colourName(chosen.colour);
        s.stage.setContentDescription(ctx.getString(story != null ? R.string.cd_story_bg : R.string.cd_banner_stage, name, colour));
        s.names.animate().cancel();
        if (!smooth || !Motion.enabled()) {
            s.names.setAlpha(1f);
            s.names.setTranslationY(0f);
            s.sceneName.setText(name);
            s.sceneColour.setText(colour);
            return;
        }
        s.names.animate().alpha(0f).translationY(6 * dp).setDuration(120).withEndAction(() -> {
            s.sceneName.setText(name);
            s.sceneColour.setText(colour);
            s.names.animate().alpha(1f).translationY(0f).setDuration(220).start();
        }).start();
    }

    /** The panel takes on the scene's darkest colour. */
    private void tintPanel(boolean smooth) {
        int[] to = SceneTint.of(ctx, chosen.colour, chosen.tone == Banner.TONE_MIDNIGHT);
        int top = to[0], bottom = to[1];
        if (tint != null) tint.cancel();
        if (!smooth || !Motion.enabled()) {
            paintPanel(top, bottom);
            return;
        }
        int fromTop = panelTop, fromBottom = panelBottom;
        tint = ValueAnimator.ofFloat(0f, 1f).setDuration(360);
        tint.addUpdateListener(a -> {
            float f = (float) a.getAnimatedValue();
            paintPanel(ColorUtils.blendARGB(fromTop, top, f), ColorUtils.blendARGB(fromBottom, bottom, f));
        });
        tint.start();
    }

    private void paintPanel(int top, int bottom) {
        panelTop = top;
        panelBottom = bottom;
        s.panel.setBackground(SceneTint.panel(ctx, top, bottom));
    }

    @NonNull
    private String sceneName(int p) {
        return p >= 0 && p < names.length ? names[p] : "";
    }

    @NonNull
    private String colourName(int c) {
        return c >= 0 && c < colourNames.length ? colourNames[c] : "";
    }

    // ── On my page ───────────────────────────────────────────────────────────

    private void setUpPage() {
        s.mineBanner.setLongFade();
        s.minePage.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> v.post(() -> {
            if (!closed && s.mineEdit.getHeight() > 0) height(s.mineBanner, s.minePage.getTop() + s.mineEdit.getTop() + s.mineEdit.getHeight() / 2);
        }));
        s.mineAvatar.setAvatar(me.avatar);
        s.mineAlias.setText(me.alias);
        boolean about = me.about != null && !me.about.trim().isEmpty();
        s.mineAbout.setVisibility(about ? View.VISIBLE : View.GONE);
        if (about) s.mineAbout.setText(me.about.trim());
        String since = Formats.monthYear(me.createdAt);
        s.mineSince.setVisibility(since.isEmpty() ? View.GONE : View.VISIBLE);
        s.mineSince.setText(ctx.getString(R.string.me_since, since));
        s.mineLetters.label.setText(R.string.me_card_letters);
        s.mineFollowers.label.setText(R.string.me_followers);
        s.mineFollowing.label.setText(R.string.me_following);
        s.mineLetters.value.setText(Formats.count(me.postCount));
        s.mineFollowers.value.setText(Formats.count(me.followers));
        s.mineFollowing.value.setText(Formats.count(me.following));
    }

    private void showPage(boolean on) {
        if (on == onPage || saving) return;
        onPage = on;
        Haptics.tick(ctx);
        long ms = Motion.enabled() ? 340 : 0;
        FastOutSlowInInterpolator ease = new FastOutSlowInInterpolator();
        front.setAnimated(!on);
        s.mineBanner.setAnimated(on);
        for (View v : new View[]{s.stage, s.topBar, s.sceneLabel}) {
            v.animate().cancel();
            v.setVisibility(View.VISIBLE);
            v.animate().alpha(on ? 0f : 1f).scaleX(1f).scaleY(1f).translationX(0f).setDuration(ms * 2 / 3).withEndAction(() -> {
                if (onPage) v.setVisibility(View.INVISIBLE);
            }).start();
        }
        if (on) dropHint();
        s.panel.animate().cancel();
        s.panel.animate().translationY(on ? s.panel.getHeight() + 24 * dp : 0f).setDuration(ms).setInterpolator(ease).start();
        s.mine.animate().cancel();
        if (on) {
            s.mineBanner.setAlpha(0f);
            s.mine.setVisibility(View.VISIBLE);
            s.mine.setAlpha(0f);
            s.minePage.setTranslationY(20 * dp);
            s.minePage.animate().translationY(0f).setDuration(ms).setInterpolator(ease).start();
            s.mine.animate().alpha(1f).setDuration(ms).withEndAction(null).start();
            s.mineBanner.prepare(chosen, () -> s.mineBanner.animate().alpha(1f).setDuration(Motion.enabled() ? 260 : 0).start());
        } else {
            s.mine.animate().alpha(0f).setDuration(ms * 2 / 3).withEndAction(() -> {
                if (!onPage) s.mine.setVisibility(View.INVISIBLE);
            }).start();
        }
    }

    // ── Use in the whole app ─────────────────────────────────────────────────

    private void setUpEverywhere() {
        s.everywherePage.setImageDrawable(mini);
        s.everywhereOn.setChecked(everywhere);
        s.everywhere.setOnClickListener(v -> {
            if (saving) return;
            Haptics.tick(ctx);
            everywhere = !everywhere;
            s.everywhereOn.setChecked(everywhere);
            marks();
        });
        ViewCompat.setAccessibilityDelegate(s.everywhere, new AccessibilityDelegateCompat() {
            @Override
            public void onInitializeAccessibilityNodeInfo(@NonNull View host, @NonNull AccessibilityNodeInfoCompat info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                info.setClassName(android.widget.Switch.class.getName());
                info.setCheckable(true);
                info.setChecked(everywhere);
            }
        });
    }

    /** The small page: my banner's light when it's on, the app's own amber when it's off. */
    private void paintMini() {
        int amber = ContextCompat.getColor(ctx, R.color.amber);
        int[] l = everywhere ? PageLight.of(chosen) : new int[]{amber, amber};
        mini.light(l[0], l[1]);
    }

    /** The screen behind the editor (and the others, when they come back) takes the new light. */
    private void relight() {
        PageLight.set(ctx, everywhere, chosen, me.id);
        if (drawnWith.equals(ThemeTokens.stamp())) return;
        Context c = ctx;
        while (c instanceof ContextWrapper && !(c instanceof Activity)) c = ((ContextWrapper) c).getBaseContext();
        if (!(c instanceof Activity)) return;
        Activity a = (Activity) c;
        a.getWindow().getDecorView().post(() -> {
            if (a.isFinishing() || a.isDestroyed()) return;
            a.getWindow().setWindowAnimations(android.R.style.Animation_Toast);
            a.recreate();
        });
    }

    // ── Saving ───────────────────────────────────────────────────────────────

    private void save() {
        if (saving) return;
        if (story != null) {
            saving = true;
            Haptics.click(ctx);
            d.dismiss();
            if (saved != null) saved.onSaved(chosen.chosen().spec());
            return;
        }
        String spec = chosen.spec();
        saving = true;
        saveText(R.string.edit_saving);
        marks();
        if (spec.equals(original)) {                         // only the switch changed: nothing for the server
            done(spec);
            return;
        }
        UserRepository users = new UserRepository();
        users.updateBanner(spec, new ApiCallback<JsonObject>() {
            @Override public void onSuccess(JsonObject data) {
                me.banner = spec;                            // the cached copy shows it at once
                users.me(new ApiCallback<Me>() {
                    @Override public void onSuccess(Me m) { done(spec); }
                    @Override public void onError(ApiException e) { done(spec); }
                });
            }

            @Override public void onError(ApiException e) {
                saving = false;
                Say.bad(ctx, e.userMessage(ctx));
                if (closed) return;
                Haptics.reject(ctx);
                saveText(R.string.banner_save);
                marks();
            }
        });
    }

    private void done(@NonNull String spec) {
        Haptics.click(ctx);
        Say.ok(ctx, spec.equals(original) ? R.string.banner_app_saved : R.string.banner_saved);
        if (!closed) d.dismiss();
        if (saved != null) saved.onSaved(spec);
        relight();
    }

    private void saveText(int text) {
        s.save.setText(text);
        s.mineSave.setText(text);
    }

    // ── Sizes ────────────────────────────────────────────────────────────────

    private int px(int dimen) {
        return ctx.getResources().getDimensionPixelSize(dimen);
    }

    private static void height(@NonNull View v, int px) {
        ViewGroup.LayoutParams lp = v.getLayoutParams();
        if (lp.height == px) return;
        lp.height = px;
        v.setLayoutParams(lp);
    }

    private static void margin(@NonNull View v, int bottom) {
        ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) v.getLayoutParams();
        if (lp.bottomMargin == bottom) return;
        lp.bottomMargin = bottom;
        v.setLayoutParams(lp);
    }
}
