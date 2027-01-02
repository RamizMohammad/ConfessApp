package in.mohammad.ramiz.confess.ui.stories;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewConfiguration;
import android.view.ViewTreeObserver;
import android.view.animation.AccelerateInterpolator;
import android.view.animation.Interpolator;
import android.view.animation.LinearInterpolator;
import android.view.animation.OvershootInterpolator;
import android.view.animation.PathInterpolator;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.view.WindowCompat;

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Formats;
import in.mohammad.ramiz.confess.core.Haptics;
import in.mohammad.ramiz.confess.data.api.ApiCallback;
import in.mohammad.ramiz.confess.data.api.ApiClient;
import in.mohammad.ramiz.confess.data.api.ApiException;
import in.mohammad.ramiz.confess.data.api.ErrorCode;
import in.mohammad.ramiz.confess.data.dm.DmEngine;
import in.mohammad.ramiz.confess.data.dm.DmEvents;
import in.mohammad.ramiz.confess.data.dm.DmMessage;
import in.mohammad.ramiz.confess.data.dm.DmModels;
import in.mohammad.ramiz.confess.data.model.Story;
import in.mohammad.ramiz.confess.data.model.StoryCanvas;
import in.mohammad.ramiz.confess.data.model.StoryExtras;
import in.mohammad.ramiz.confess.data.model.StoryGroup;
import in.mohammad.ramiz.confess.data.model.StoryTray;
import in.mohammad.ramiz.confess.data.model.StoryViewers;
import in.mohammad.ramiz.confess.data.repo.HighlightRepository;
import in.mohammad.ramiz.confess.data.repo.StoryRepository;
import in.mohammad.ramiz.confess.databinding.ActivityStoryViewerBinding;
import in.mohammad.ramiz.confess.ui.base.BaseActivity;
import in.mohammad.ramiz.confess.ui.components.AuraAvatarView;
import in.mohammad.ramiz.confess.ui.components.ChoiceSheet;
import in.mohammad.ramiz.confess.ui.components.ConfessDialog;
import in.mohammad.ramiz.confess.ui.components.Say;
import in.mohammad.ramiz.confess.ui.compose.Moderation;
import in.mohammad.ramiz.confess.ui.feed.Reactions;
import in.mohammad.ramiz.confess.ui.nav.Nav;
import in.mohammad.ramiz.confess.ui.stories.canvas.StoryCanvasView;
import in.mohammad.ramiz.confess.ui.stories.canvas.StoryPalette;
import in.mohammad.ramiz.confess.ui.stories.editor.Sheets;
import in.mohammad.ramiz.confess.ui.util.EdgeInsets;

/**
 * Full-screen stories, one person after another (the order of the feed tray).
 *  - 5 s per story (8 s with an interactive sticker); tap right → next, tap left → back, hold → pause,
 *    swipe left → skip what's left of this person and go to the next one, swipe right → the person before,
 *    swipe down → close
 *  - one person's stories melt into each other; another person comes in from the side, over the one before
 *  - opening someone starts at their first unseen story; each one shown is marked seen
 *  - like Instagram: started on someone with something new → moving on skips people whose
 *    stories you've all seen (and closes when nothing new is left); started on an all-seen ring →
 *    plays on through the rest. On close the tray puts people you've now seen after the new ones.
 *  - stickers are live: vote, slide, answer (anonymously), remind me, add yours, quick reaction, mentions
 *  - mine: "Seen by N", sticker results, ⋯ → edit · who can see · add to highlight · delete;
 *    others: Report (hides it for me)
 *
 * It grows out of the ring it was opened from, over the page that ring is on, and goes back into the ring
 * of the person being watched ({@link StoryOrigin}). Opened any other way it zooms in softly.
 *
 * Besides the tray it plays one person ({@link #EXTRA_ALIAS}, from a push), an Add yours chain
 * ({@link #EXTRA_CHAIN}) or a highlight ({@link #EXTRA_HIGHLIGHT}, read-only copies).
 */
public class StoryViewerActivity extends BaseActivity implements StoryCanvasView.Listener {

    public static final String EXTRA_GROUP = "group";
    /** Only that person (opened from an avatar ring), not the whole tray. */
    public static final String EXTRA_SINGLE = "single";
    public static final String EXTRA_ALIAS = "alias";
    public static final String EXTRA_CHAIN = "chain";
    public static final String EXTRA_HIGHLIGHT = "highlight";
    /** A {@link StoryOrigin} is waiting: grow out of it. */
    public static final String EXTRA_GROWS = "grows";
    private static final long GROW_MS = 420, BACK_MS = 300;
    private static final String STATE_GROUP = "g";
    private static final String STATE_STORY = "s";

    private static final long STORY_MS = 5_000;
    private static final long STICKER_STORY_MS = 8_000;
    private static final long HOLD_MS = 180;
    private static final long MELT_MS = 240, SLIDE_MS = 360;
    /** How far the page below slips away, and how dark it gets, while another person comes over it. */
    private static final float SLIP = 0.24f, DIM = 0.5f;
    private static final Interpolator SETTLE = new PathInterpolator(0.2f, 0f, 0f, 1f);

    private ActivityStoryViewerBinding b;
    /** The story on screen, and the one that comes next: two, so there is never an empty frame in between. */
    private StoryCanvasView canvas, spare;
    private boolean anyShown;
    /** The story the spare one already holds, out of sight: painted before it's needed. */
    @Nullable private Story ready;
    private final Runnable prepare = this::prepareNext;
    /** Faces of the first few who saw a story of mine, by story. */
    private final Map<String, List<StoryViewers.Viewer>> seenBy = new HashMap<>();
    private final StoryRepository repo = new StoryRepository();
    private final HighlightRepository highlights = new HighlightRepository();
    private final Handler handler = new Handler(Looper.getMainLooper());

    /** The cache's own list (or just one of its groups) — seen flags / removals here show up in the tray. */
    private List<StoryGroup> groups = new ArrayList<>();
    private boolean single, fromTray = true;
    private int groupIndex, storyIndex;
    /** Opened on someone with unseen stories: moving on skips people who have nothing new. */
    private boolean newOnly;
    private final List<View> fills = new ArrayList<>();
    @Nullable private ValueAnimator timer;
    @Nullable private String chainId, chainPrompt, highlightId, highlightTitle;

    /** Where it came from (null: opened without a ring). */
    @Nullable private StoryOrigin origin;
    private StoryReveal reveal;
    private boolean opening, closing;

    // Pause reasons — playback runs only when none is set.
    private boolean held, overlay, backgrounded, interacting;
    /** Typing a reply / the hold-the-heart picker is open: the story waits. */
    private boolean replying, picking;

    // Touch
    private float downX, downY;
    private boolean dragging;

    // Going to another person: the spare one holds their story and comes in from the side
    private boolean sideways, sliding, forward;
    /** The bars were hidden by a hold when the swipe began: they come back with the next person. */
    private boolean quiet;
    /** Who it goes to (-1: nobody there), the story of theirs it starts with, and how far it is (0-1). */
    private int slideTo = -1, slideStart;
    private float slid;
    @Nullable private ValueAnimator slide;
    @Nullable private VelocityTracker speed;
    private int touchSlop;
    private final Runnable holdStart = () -> {
        held = true;
        chrome(false);
        updatePlayback();
    };

    private ActivityResultLauncher<Intent> editLauncher;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        b = ActivityStoryViewerBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());
        reveal = new StoryReveal(b.page);
        if (savedInstanceState == null && getIntent().getBooleanExtra(EXTRA_GROWS, false)) origin = StoryOrigin.take();
        opening = origin != null;
        if (opening) grow();
        EdgeInsets.padTop(b.top);
        EdgeInsets.padBottom(b.bottom, true);              // the reply bar rides above the keyboard
        touchSlop = ViewConfiguration.get(this).getScaledTouchSlop();
        canvas = b.canvas;
        spare = b.spare;
        for (StoryCanvasView v : new StoryCanvasView[]{canvas, spare}) {
            v.setMode(StoryCanvasView.MODE_VIEW);
            v.setListener(this);
        }

        editLauncher = registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), r -> {
            setOverlay(false);
            if (r.getResultCode() != RESULT_OK || r.getData() == null || groups.isEmpty()) return;
            Story edited = ApiClient.gson().fromJson(r.getData().getStringExtra(StoryComposeActivity.RESULT_STORY), Story.class);
            Story s = current();
            if (edited == null || s == null || !s.id.equals(edited.id)) return;
            s.text = edited.text;
            s.style = edited.style;
            s.canvas = edited.canvas;
            s.audience = edited.audience;
            s.stickers = edited.stickers;
            s.editedAt = edited.editedAt;
            if (fromTray) StoryTrayCache.changed();
            show(storyIndex);
        });

        b.close.setOnClickListener(v -> close());
        b.more.setOnClickListener(this::showMenu);
        b.seenBy.setOnClickListener(v -> showViewers());
        buildReplyBar();
        setupTouch();
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override public void handleOnBackPressed() {
                if (picking) hidePicker();                    // back closes the picker / keyboard first
                else if (replying) stopReplying(false);
                else close();
            }
        });

        Intent in = getIntent();
        String alias = in.getStringExtra(EXTRA_ALIAS);
        chainId = in.getStringExtra(EXTRA_CHAIN);
        highlightId = in.getStringExtra(EXTRA_HIGHLIGHT);
        if (alias == null && chainId == null && highlightId == null) {
            groups = StoryTrayCache.get();
            single = in.getBooleanExtra(EXTRA_SINGLE, false);
            int requested = in.getIntExtra(EXTRA_GROUP, 0);
            if (single) {
                StoryGroup only = requested >= 0 && requested < groups.size() ? groups.get(requested) : null;
                groups = new ArrayList<>();
                if (only != null) groups.add(only);
                requested = 0;
            }
            begin(savedInstanceState, requested);
            return;
        }
        fromTray = false;
        single = true;
        b.loading.setVisibility(View.VISIBLE);
        b.bottom.setVisibility(View.GONE);
        if (alias != null) {
            repo.of(alias, new ApiCallback<StoryTray>() {
                @Override public void onSuccess(StoryTray t) { loaded(t.people, savedInstanceState); }
                @Override public void onError(ApiException e) { failed(e); }
            });
        } else if (chainId != null) {
            single = false;
            repo.chain(chainId, new ApiCallback<StoryExtras.Chain>() {
                @Override public void onSuccess(StoryExtras.Chain c) {
                    chainPrompt = c.chain != null ? c.chain.prompt : null;
                    loaded(c.people, savedInstanceState);
                }
                @Override public void onError(ApiException e) { failed(e); }
            });
        } else {
            highlights.get(highlightId, new ApiCallback<StoryExtras.HighlightDetail>() {
                @Override public void onSuccess(StoryExtras.HighlightDetail d) {
                    highlightTitle = d.highlight != null ? d.highlight.title : null;
                    StoryGroup g = new StoryGroup();
                    g.author = d.author;
                    g.isMe = d.isMe;
                    for (StoryExtras.HighlightItem it : d.items) g.stories.add(it.asStory());
                    List<StoryGroup> one = new ArrayList<>();
                    one.add(g);
                    loaded(one, savedInstanceState);
                }
                @Override public void onError(ApiException e) { failed(e); }
            });
        }
    }

    /** Out of the ring: the picture first, then the words rise and the bars and buttons come in. */
    private void grow() {
        b.page.setVisibility(View.INVISIBLE);
        b.root.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            @Override public boolean onPreDraw() {
                b.root.getViewTreeObserver().removeOnPreDrawListener(this);
                if (isFinishing() || origin == null) return true;
                b.page.setVisibility(View.VISIBLE);
                float[] ring = origin.centre(b.root, watching());
                if (ring == null) {
                    opened();
                    return true;
                }
                reveal.open(ring, GROW_MS, StoryViewerActivity.this::opened);
                origin.step(0.96f, GROW_MS);
                canvas.riseIn(18 * getResources().getDisplayMetrics().density, 180, GROW_MS);
                for (View v : new View[]{b.top, b.bottom}) {
                    v.setAlpha(0f);
                    v.animate().alpha(1f).setStartDelay(200).setDuration(240)
                            .withEndAction(() -> v.animate().setStartDelay(0)).start();
                }
                return true;
            }
        });
    }

    private void opened() {
        opening = false;
        prepareSoon();
        updatePlayback();
    }

    /** The person on screen, when they have a ring in the tray. */
    @Nullable
    private String watching() {
        if (!fromTray || groups.isEmpty() || groupIndex >= groups.size()) return null;
        StoryGroup g = groups.get(groupIndex);
        return g.author != null ? g.author.alias : null;
    }

    private void loaded(@Nullable List<StoryGroup> people, @Nullable Bundle state) {
        if (isFinishing() || isDestroyed()) return;
        b.loading.setVisibility(View.GONE);
        groups = people != null ? new ArrayList<>(people) : new ArrayList<>();
        begin(state, 0);
    }

    private void failed(@NonNull ApiException e) {
        if (isFinishing() || isDestroyed()) return;
        Say.bad(this, e.is(ErrorCode.NOT_FOUND) ? getString(R.string.story_ended) : e.userMessage(this));
        finish();
    }

    private void begin(@Nullable Bundle state, int requested) {
        dropEmptyGroups();
        if (groups.isEmpty()) {
            if (!fromTray) Say.bad(this, R.string.story_ended);
            finish();
            return;
        }
        if (state != null) {
            groupIndex = single ? 0 : state.getInt(STATE_GROUP, 0);
            storyIndex = state.getInt(STATE_STORY, 0);
        } else {
            groupIndex = requested;
            storyIndex = -1;
        }
        groupIndex = Math.max(0, Math.min(groupIndex, groups.size() - 1));
        StoryGroup first = groups.get(groupIndex);
        newOnly = fromTray && !first.isMe && first.hasUnseen;     // before anything is marked seen
        openGroup(groupIndex, storyIndex);
    }

    private boolean inHighlight() {
        return highlightId != null;
    }

    // ── Navigation ───────────────────────────────────────────────────────────

    private StoryGroup group() {
        return groups.get(groupIndex);
    }

    @Nullable
    private Story current() {
        if (groups.isEmpty() || groupIndex >= groups.size()) return null;
        List<Story> list = group().stories;
        return storyIndex >= 0 && storyIndex < list.size() ? list.get(storyIndex) : null;
    }

    /** startAt < 0 → first unseen (or the first one if all are seen / it's mine). */
    private void openGroup(int index, int startAt) {
        groupIndex = index;
        StoryGroup g = group();
        buildSegments(g.stories.size());
        bindHeader(g);
        show(startOf(g, startAt));
    }

    private static int startOf(@NonNull StoryGroup g, int startAt) {
        if (startAt >= 0 && startAt < g.stories.size()) return startAt;
        if (!g.isMe && startAt < 0) {
            for (int i = 0; i < g.stories.size(); i++) if (!g.stories.get(i).seen) return i;
        }
        return 0;
    }

    private void paint(@NonNull StoryCanvasView on, @NonNull StoryGroup g, @NonNull Story s) {
        StoryCanvas c = s.isCanvas() ? s.canvas
                : StoryCanvas.fromText(s.text, s.style, StoryPalette.hex(StoryStyles.text(this, s.style)));
        on.setStory(c, g.author != null ? g.author.avatar : null, s.stickers, g.isMe);
    }

    /** The spare one takes over; what was on screen becomes the spare. */
    private void swap() {
        StoryCanvasView was = canvas;
        canvas = spare;
        spare = was;
    }

    /** Out of sight, with nothing on it (its GIFs stop). */
    private void empty(@NonNull StoryCanvasView v) {
        if (v == spare) ready = null;
        v.setEdge(0f);
        v.animate().cancel();
        v.setVisibility(View.INVISIBLE);
        v.setAlpha(1f);
        v.setTranslationX(0f);
        v.setStory(new StoryCanvas(), null, null, false);
    }

    /** Paints what most likely comes next on the spare one, so its scene is there at once. */
    private void prepareNext() {
        if (closing || opening || sideways || sliding || groups.isEmpty() || spare.getVisibility() == View.VISIBLE) return;
        StoryGroup g = group();
        Story s = null;
        if (storyIndex < g.stories.size() - 1) {
            s = g.stories.get(storyIndex + 1);
        } else {
            int to = nextGroup();
            if (to >= 0) {
                g = groups.get(to);
                s = g.stories.get(startOf(g, -1));
            }
        }
        if (s == null || s == ready) return;
        paint(spare, g, s);
        ready = s;
    }

    private void prepareSoon() {
        handler.removeCallbacks(prepare);
        handler.postDelayed(prepare, MELT_MS + 160);
    }

    /** The next story fades in over the one before, which stays as it is until it's covered. */
    private void melt(@NonNull StoryGroup g, @NonNull Story s) {
        boolean there = ready == s;
        ready = null;
        swap();
        StoryCanvasView in = canvas, under = spare;
        in.animate().cancel();
        under.animate().cancel();
        under.setAlpha(1f);
        under.setTranslationX(0f);
        if (!there) paint(in, g, s);
        in.setTranslationX(0f);
        in.setAlpha(0f);
        in.setVisibility(View.VISIBLE);
        in.bringToFront();
        in.animate().alpha(1f).setStartDelay(0).setDuration(MELT_MS).setInterpolator(SETTLE)
                .withEndAction(() -> {
                    if (under != spare || sideways || sliding) return;
                    empty(under);
                    prepareSoon();
                }).start();
    }

    private void show(int index) {
        show(index, false);
    }

    /** there: it's already on screen (it came in from the side). */
    private void show(int index, boolean there) {
        StoryGroup g = group();
        storyIndex = index;
        Story s = g.stories.get(index);

        for (int i = 0; i < fills.size(); i++) fills.get(i).setScaleX(i < index ? 1f : 0f);

        if (!there) {
            if (anyShown && !opening) melt(g, s);
            else paint(canvas, g, s);                    // the first one: it's there from the start
        }
        anyShown = true;
        chromeOn(canvas.isLight());
        prepareSoon();
        String when = Formats.relative(s.createdAt);
        b.time.setText(s.editedAt != null ? getString(R.string.story_time_edited, when) : when);
        b.card.setContentDescription(s.text);
        bindContext(s);

        b.bottom.setVisibility(View.VISIBLE);
        hidePicker();
        if (replying) stopReplying(false);
        b.reply.setText("");
        if (inHighlight()) {
            b.seenBy.setVisibility(View.GONE);
            b.theirs.setVisibility(View.GONE);
        } else if (g.isMe) {
            seen(s);
            b.seenBy.setVisibility(View.VISIBLE);
            b.theirs.setVisibility(View.GONE);
        } else {
            b.seenBy.setVisibility(View.GONE);
            b.theirs.setVisibility(View.VISIBLE);
            String alias = g.author != null ? g.author.alias : null;
            b.reply.setHint(alias != null ? getString(R.string.story_reply_to, alias) : getString(R.string.story_reply_hint_plain));
            renderLike(s);
            markSeen(g, s);
        }
        startTimer();
    }

    /** Mine: who saw it. The faces come a moment later. */
    private void seen(@NonNull Story s) {
        int n = s.viewCount == null ? 0 : s.viewCount, reacted = s.reactionCount == null ? 0 : s.reactionCount;
        b.seenText.setText(n == 0 ? getString(R.string.story_seen_by_none) : getString(R.string.story_seen_by, n));
        b.seenReacted.setText(reacted > 0 ? getString(R.string.story_reacted_by, reacted) : "");
        faces(n == 0 ? null : seenBy.get(s.id));
        if (n == 0 || seenBy.containsKey(s.id)) return;
        seenBy.put(s.id, new ArrayList<>());                    // asked once
        repo.viewers(s.id, null, new ApiCallback<StoryViewers>() {
            @Override public void onSuccess(StoryViewers page) {
                if (isFinishing() || isDestroyed() || page.users == null) return;
                seenBy.put(s.id, page.users);
                if (s == current()) faces(page.users);
            }
            @Override public void onError(ApiException e) { }   // the number is enough
        });
    }

    private void faces(@Nullable List<StoryViewers.Viewer> people) {
        float d = getResources().getDisplayMetrics().density;
        int size = Math.round(32 * d);
        b.seenFaces.removeAllViews();
        for (int i = 0; people != null && i < Math.min(3, people.size()); i++) {
            AuraAvatarView face = new AuraAvatarView(this);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(size, size);
            lp.setMarginStart(i == 0 ? 0 : Math.round(-9 * d));
            b.seenFaces.addView(face, lp);
            face.setAvatar(people.get(i).avatar);
        }
        b.seenFaces.setVisibility(b.seenFaces.getChildCount() > 0 ? View.VISIBLE : View.GONE);
    }

    /** Everything around the story: light on a dark background, dark on a light one. */
    private void chromeOn(boolean light) {
        int ink = light ? 0xFF241C18 : Color.WHITE, soft = light ? 0xB3241C18 : 0xBDFFFFFF;
        ColorStateList tint = ColorStateList.valueOf(ink);
        b.alias.setTextColor(ink);
        b.time.setTextColor(soft);
        b.more.setIconTint(tint);
        b.close.setIconTint(tint);
        b.reply.setTextColor(ink);
        b.reply.setHintTextColor(soft);
        b.seenText.setTextColor(ink);
        b.seenReacted.setTextColor(soft);
        ColorStateList glass = ColorStateList.valueOf(light ? 0xA8FFFCF6 : 0x2BFFFFFF);
        b.reply.setBackgroundTintList(glass);
        b.like.setBackgroundTintList(glass);
        b.seenBy.setBackgroundTintList(glass);
        ColorStateList track = ColorStateList.valueOf((ink & 0xFFFFFF) | 0xD9000000);
        for (View fill : fills) {
            fill.setBackgroundTintList(tint);
            ((View) fill.getParent()).setBackgroundTintList(track);
        }
        lightPage = light;
        Story s = current();
        if (s != null && !group().isMe) renderLike(s);
        WindowCompat.getInsetsController(getWindow(), b.root).setAppearanceLightStatusBars(light);
    }

    /** The story on screen has a light background. */
    private boolean lightPage;

    /** The label under the header: the Add yours prompt, the highlight's name, or who it's shared with. */
    private void bindContext(@NonNull Story s) {
        CharSequence label = null;
        if (chainPrompt != null) label = getString(R.string.story_context_chain, chainPrompt);
        else if (highlightTitle != null) label = highlightTitle;
        else if (StoryRepository.CLOSE.equals(s.audience)) label = getString(R.string.story_audience_close);
        else if (StoryRepository.FOLLOWERS.equals(s.audience) && group().isMe) label = getString(R.string.story_audience_followers);
        b.context.setText(label);
        b.context.setVisibility(label != null ? View.VISIBLE : View.GONE);
        b.context.setCompoundDrawablesRelativeWithIntrinsicBounds(
                StoryRepository.CLOSE.equals(s.audience) && chainPrompt == null && highlightTitle == null ? R.drawable.ic_star_small : 0,
                0, 0, 0);
    }

    private void next() {
        if (slide != null) slide.end();
        StoryGroup g = group();
        if (storyIndex < g.stories.size() - 1) {
            show(storyIndex + 1);
        } else {
            int to = nextGroup();
            if (to >= 0) switchGroup(to, true);
            else close();                                   // nothing new left to watch
        }
    }

    /** The next person to show: the very next one, or (newOnly) the next one with something unseen. */
    private int nextGroup() {
        for (int j = groupIndex + 1; j < groups.size(); j++) {
            StoryGroup g = groups.get(j);
            if (!newOnly || (!g.isMe && g.hasUnseen)) return j;
        }
        return -1;
    }

    private void prev() {
        if (slide != null) slide.end();
        if (storyIndex > 0) {
            show(storyIndex - 1);
        } else if (groupIndex > 0) {
            switchGroup(groupIndex - 1, false);
        } else {
            show(0);                                   // first of all: replay it
        }
    }

    /** The person before this one (they've been watched: nothing is skipped going back). */
    private int beforeGroup() {
        return groupIndex - 1;
    }

    /** On to another person by itself (the last story ended, a tap): the same movement as with a finger. */
    private void switchGroup(int index, boolean forward) {
        stopTimer();
        if (spare.getWidth() == 0) {                     // not laid out yet: nothing to slide
            openGroup(index, forward ? -1 : 0);
            return;
        }
        slideReady(index, forward, forward ? -1 : 0);
        slideOn(true, 0f);
    }

    // ── From one person to the next ──────────────────────────────────────────

    /** Puts their story on the spare one, just outside. index -1: there is nobody that way. */
    private void slideReady(int index, boolean forward, int startAt) {
        this.forward = forward;
        slideTo = index;
        canvas.animate().cancel();
        canvas.setAlpha(1f);
        handler.removeCallbacks(prepare);
        StoryGroup g = index >= 0 ? groups.get(index) : null;
        if (g != null) slideStart = startOf(g, startAt);
        if (g == null || spare.getVisibility() == View.VISIBLE || ready != g.stories.get(slideStart)) empty(spare);
        if (g != null) {
            if (ready == null) paint(spare, g, g.stories.get(slideStart));
            ready = null;
            spare.setVisibility(View.VISIBLE);
            (forward ? spare : canvas).bringToFront();   // the later person always lies on top
        }
        slideAt(0f);
    }

    /** 0 this person, 1 the other one. The bars and names change half-way, in the dark. */
    private void slideAt(float f) {
        slid = f;
        float w = b.card.getWidth();
        if (slideTo < 0) {                               // nobody there: it gives a little
            canvas.setTranslationX((forward ? -1 : 1) * w * 0.22f * f);
            return;
        }
        StoryCanvasView top = forward ? spare : canvas, under = forward ? canvas : spare;
        float over = forward ? f : 1f - f;               // how much of the page below is covered
        top.setTranslationX(w * (1f - over));
        top.setAlpha(1f);
        top.setEdge(over > 0f && over < 1f ? 26 * getResources().getDisplayMetrics().density : 0f);
        under.setEdge(0f);
        under.setTranslationX(-w * SLIP * over);
        under.setAlpha(1f - DIM * over);
        float names = quiet ? 0f : Math.max(0f, 1f - f * 2f);
        b.top.setAlpha(names);
        b.bottom.setAlpha(names);
    }

    /** Let go: all the way over (there) or back. */
    private void slideOn(boolean there, float pace) {
        sideways = false;
        sliding = true;
        float to = there && slideTo >= 0 ? 1f : 0f, left = Math.abs(to - slid);
        slide = ValueAnimator.ofFloat(slid, to);
        slide.setDuration(Math.max(140, Math.round(SLIDE_MS * left / (1f + pace))));
        slide.setInterpolator(SETTLE);
        slide.addUpdateListener(a -> slideAt((float) a.getAnimatedValue()));
        slide.addListener(new AnimatorListenerAdapter() {
            private boolean cancelled;
            @Override public void onAnimationCancel(Animator a) { cancelled = true; }
            @Override public void onAnimationEnd(Animator a) {
                slide = null;
                sliding = false;
                if (!cancelled && !isFinishing() && !isDestroyed()) slideDone(to == 1f);
            }
        });
        slide.start();
        updatePlayback();
    }

    private void slideDone(boolean there) {
        int to = slideTo;
        slideTo = -1;
        slid = 0f;
        quiet = false;
        if (there && to >= 0 && to < groups.size()) {
            stopTimer();
            swap();
            empty(spare);
            groupIndex = to;
            StoryGroup g = group();
            buildSegments(g.stories.size());
            bindHeader(g);
            show(Math.min(slideStart, g.stories.size() - 1), true);
            if (origin != null) origin.follow(watching());
        } else {
            empty(spare);
        }
        canvas.setTranslationX(0f);
        canvas.setAlpha(1f);
        canvas.setEdge(0f);
        prepareSoon();
        chrome(true);
        updatePlayback();
    }

    private void bindHeader(@NonNull StoryGroup g) {
        b.more.setIconResource(g.isMe ? R.drawable.ic_more : R.drawable.ic_flag);
        b.more.setContentDescription(getString(g.isMe ? R.string.cd_story_more : R.string.story_report));
        String alias = g.author != null ? g.author.alias : null;
        b.avatar.setAvatar(g.author != null ? g.author.avatar : null);
        b.alias.setText(g.isMe ? getString(R.string.story_yours) : alias == null ? "" : alias);
        if (!g.isMe && alias != null) {
            b.who.setOnClickListener(v -> Nav.profile(this, alias));
            b.who.setClickable(true);
        } else {
            b.who.setOnClickListener(null);
            b.who.setClickable(false);
        }
    }

    private void close() {
        if (closing) return;
        closing = true;
        stopTimer();
        if (slide != null) slide.cancel();
        canvas.animate().translationX(0f).setStartDelay(0).setDuration(140).start();
        handler.removeCallbacks(holdStart);
        float[] ring = origin == null ? null : origin.centre(b.root, watching());
        if (fromTray) StoryTrayCache.seenLast();            // before the feed resumes and redraws the tray
        if (origin != null) origin.step(1f, BACK_MS);
        if (ring == null) {
            finish();
            overridePendingTransition(R.anim.stay, R.anim.story_close);
            return;
        }
        for (View v : new View[]{b.top, b.bottom}) v.animate().alpha(0f).setStartDelay(0).setDuration(140).start();
        shade(0f);
        reveal.close(ring, BACK_MS, () -> {
            finish();
            overridePendingTransition(0, 0);
        });
    }

    /** The dark over the page behind while a story is pulled down off it: 0 none, 1 full. */
    private void shade(float f) {
        b.root.setBackgroundColor(Color.argb(Math.round(150 * f), 0, 0, 0));
    }

    // ── Progress ─────────────────────────────────────────────────────────────

    private void buildSegments(int count) {
        b.progress.removeAllViews();
        fills.clear();
        int gap = Math.round(getResources().getDisplayMetrics().density * 5);
        for (int i = 0; i < count; i++) {
            FrameLayout track = new FrameLayout(this);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f);
            if (i > 0) lp.setMarginStart(gap);
            track.setLayoutParams(lp);
            track.setBackgroundResource(R.drawable.bg_story_segment_track);
            View fill = new View(this);
            fill.setLayoutParams(new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
            fill.setBackgroundResource(R.drawable.bg_story_segment_fill);
            fill.setPivotX(0f);
            fill.setScaleX(0f);
            track.addView(fill);
            b.progress.addView(track);
            fills.add(fill);
        }
        // pivotX 0 must be measured from the real left edge in RTL too
        b.progress.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
    }

    private void startTimer() {
        stopTimer();
        if (storyIndex < 0 || storyIndex >= fills.size()) return;
        View fill = fills.get(storyIndex);
        Story s = current();
        ValueAnimator a = ValueAnimator.ofFloat(0f, 1f);
        a.setDuration(s != null && s.stickers != null && !s.stickers.isEmpty() ? STICKER_STORY_MS : STORY_MS);
        a.setInterpolator(new LinearInterpolator());
        a.addUpdateListener(an -> fill.setScaleX((float) an.getAnimatedValue()));
        a.addListener(new AnimatorListenerAdapter() {
            private boolean cancelled;
            @Override public void onAnimationCancel(Animator animation) { cancelled = true; }
            @Override public void onAnimationEnd(Animator animation) {
                if (!cancelled && timer == animation && !isFinishing()) next();
            }
        });
        timer = a;
        a.start();
        updatePlayback();
    }

    private void stopTimer() {
        if (timer != null) {
            ValueAnimator t = timer;
            timer = null;
            t.cancel();
        }
    }

    private void updatePlayback() {
        if (timer == null) return;
        if (opening || closing || held || overlay || backgrounded || interacting || replying || picking || hinting || sideways || sliding) timer.pause();
        else timer.resume();
    }

    private void chrome(boolean visible) {
        float a = visible ? 1f : 0f;
        b.top.animate().alpha(a).setDuration(150).start();
        b.bottom.animate().alpha(a).setDuration(150).start();
    }

    // ── Touch: tap sides, hold, swipe between people, swipe down ─────────────

    @SuppressLint("ClickableViewAccessibility")
    private void setupTouch() {
        b.card.setOnClickListener(v -> next());          // accessibility "click" = next
        b.card.setOnGrab((x, y) -> {                     // a swipe that began on a sticker: the card takes it over
            handler.removeCallbacks(holdStart);
            downX = x;
            downY = y;
            dragging = false;
            sideways = false;
            if (slide != null) slide.end();
        });
        b.card.setOnTouchListener((v, e) -> {
            if (speed == null) speed = VelocityTracker.obtain();
            MotionEvent at = MotionEvent.obtain(e);
            at.setLocation(e.getRawX(), e.getRawY());        // the card itself moves with a swipe down
            speed.addMovement(at);
            at.recycle();
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    if (slide != null) slide.end();          // tapping on while one comes in: it's there now
                    downX = e.getRawX();
                    downY = e.getRawY();
                    dragging = false;
                    sideways = false;
                    handler.postDelayed(holdStart, HOLD_MS);
                    return true;
                case MotionEvent.ACTION_MOVE: {
                    if (closing || opening || groups.isEmpty()) return true;
                    float dx = e.getRawX() - downX, dy = e.getRawY() - downY;
                    if (!dragging && !sideways) {
                        if (dy > touchSlop && dy > Math.abs(dx)) {
                            dragging = true;
                            handler.removeCallbacks(holdStart);
                            held = true;
                            updatePlayback();
                        } else if (Math.abs(dx) > touchSlop && Math.abs(dx) > Math.abs(dy)) {
                            handler.removeCallbacks(holdStart);
                            quiet = held;
                            held = false;
                            sideways = true;
                            downX += dx > 0 ? touchSlop : -touchSlop;     // it starts from under the finger
                            dx = e.getRawX() - downX;
                            b.top.animate().cancel();
                            b.bottom.animate().cancel();
                            boolean on = dx < 0;
                            slideReady(on ? nextGroup() : beforeGroup(), on, -1);
                            updatePlayback();
                        }
                    }
                    if (sideways) {
                        slideAt(Math.max(0f, Math.min(1f, (forward ? -dx : dx) / Math.max(1, v.getWidth()))));
                    } else if (dragging) {
                        float t = Math.max(0f, dy);
                        float f = Math.min(1f, t / Math.max(1, b.root.getHeight()));
                        b.page.setTranslationY(t);
                        b.page.setScaleX(1f - f * 0.12f);
                        b.page.setScaleY(1f - f * 0.12f);
                        reveal.round(28 * getResources().getDisplayMetrics().density * Math.min(1f, f * 8f));
                        shade(1f - f);
                    }
                    return true;
                }
                case MotionEvent.ACTION_UP: {
                    handler.removeCallbacks(holdStart);
                    float dy = e.getRawY() - downY, vx = pace();
                    if (closing || groups.isEmpty()) return true;
                    if (sideways) {
                        float along = forward ? -vx : vx;    // widths a second, the way it's going
                        boolean there = along > 0.9f || (slid > 0.3f && along > -0.5f);
                        if (there && slideTo < 0 && forward) {
                            sideways = false;
                            close();                         // past the last person
                        } else {
                            if (there && slideTo >= 0) Haptics.tick(this);
                            slideOn(there, Math.min(1.5f, Math.abs(vx) * 0.4f));
                        }
                    } else if (dragging) {
                        dragging = false;
                        if (dy > b.root.getHeight() * 0.18f) {
                            close();
                        } else {
                            springBack();
                            held = false;
                            updatePlayback();
                        }
                    } else if (held) {
                        held = false;
                        chrome(true);
                        updatePlayback();
                    } else if (e.getX() < v.getWidth() * 0.3f) {
                        prev();
                    } else {
                        v.performClick();                    // → next()
                    }
                    return true;
                }
                case MotionEvent.ACTION_CANCEL:
                    handler.removeCallbacks(holdStart);
                    pace();
                    if (sideways) slideOn(false, 0f);
                    if (dragging) springBack();
                    dragging = false;
                    if (held) chrome(true);
                    held = false;
                    updatePlayback();
                    return true;
                default:
                    return true;
            }
        });
    }

    /** How fast the finger went sideways, in widths a second. */
    private float pace() {
        if (speed == null) return 0f;
        speed.computeCurrentVelocity(1000);
        float vx = speed.getXVelocity();
        speed.recycle();
        speed = null;
        return vx / Math.max(1, b.card.getWidth());
    }

    private void springBack() {
        chrome(true);
        b.page.animate().translationY(0f).scaleX(1f).scaleY(1f).setDuration(180).withEndAction(() -> {
            reveal.round(0f);
            shade(0f);
        }).start();
    }

    // ── Seen ─────────────────────────────────────────────────────────────────

    private void markSeen(@NonNull StoryGroup g, @NonNull Story s) {
        if (s.seen || s.highlightItem != null) return;
        s.seen = true;
        boolean any = false;
        for (Story x : g.stories) if (!x.seen) { any = true; break; }
        g.hasUnseen = any;
        if (fromTray) StoryTrayCache.changed();
        repo.markSeen(s.id, new ApiCallback<JsonObject>() {
            @Override public void onSuccess(JsonObject data) { }
            @Override public void onError(ApiException e) { }   // best effort — the ring catches up on next load
        });
    }

    // ── Stickers ─────────────────────────────────────────────────────────────

    /** Server answered: keep the new state on the story (the tray shares the object) and redraw it. */
    private void applySticker(@NonNull Story s, @NonNull String kind, @Nullable StoryExtras.Answered a) {
        if (a == null || a.sticker == null || isFinishing() || isDestroyed()) return;
        s.stickerMap().put(kind, a.sticker);
        if (s == current()) canvas.setSticker(kind, a.sticker);
    }

    private ApiCallback<StoryExtras.Answered> answered(@NonNull Story s, @NonNull String kind, boolean restart) {
        return new ApiCallback<StoryExtras.Answered>() {
            @Override public void onSuccess(StoryExtras.Answered a) {
                applySticker(s, kind, a);
                if (restart && s == current()) startTimer();            // let them see the result land
            }
            @Override public void onError(ApiException e) {
                if (isFinishing() || isDestroyed()) return;
                if (s == current()) canvas.setSticker(kind, s.sticker(kind));   // undo the optimistic look
                Say.bad(StoryViewerActivity.this, e.is(ErrorCode.CONTENT_FLAGGED) ? getString(Moderation.reason(e)) : e.userMessage(StoryViewerActivity.this));
            }
        };
    }

    private boolean readOnly() {
        Story s = current();
        return s == null || s.highlightItem != null || groups.isEmpty() || group().isMe;
    }

    @Override
    public void onVote(int option) {
        Story s = current();
        if (s == null || readOnly()) return;
        Haptics.click(this);
        repo.vote(s.id, option, answered(s, StoryCanvas.POLL, true));
    }

    @Override
    public void onSlide(float value) {
        Story s = current();
        if (s == null || readOnly()) return;
        Haptics.click(this);
        repo.slide(s.id, value, answered(s, StoryCanvas.SLIDER, true));
    }

    @Override
    public void onInteracting(boolean on) {
        interacting = on;
        updatePlayback();
    }

    @Override
    public void onRemind(boolean on) {
        Story s = current();
        if (s == null || readOnly()) return;
        Haptics.click(this);
        if (on) Say.ok(this, R.string.sticker_countdown_will_remind);
        repo.toggle(s.id, StoryCanvas.COUNTDOWN, on, answered(s, StoryCanvas.COUNTDOWN, false));
    }

    @Override
    public void onReact(boolean on) {
        Story s = current();
        if (s == null || readOnly()) return;
        StoryCanvas.Layer l = s.canvas != null ? s.canvas.interactive(StoryCanvas.REACT) : null;
        if (on && l != null && l.e != null) burst(l.e);
        Haptics.click(this);
        repo.toggle(s.id, StoryCanvas.REACT, on, answered(s, StoryCanvas.REACT, false));
    }

    @Override
    public void onMention(@NonNull String alias) {
        Nav.profile(this, alias);
    }

    @Override
    public void onOpenPost(@NonNull String postId) {
        Haptics.tick(this);
        Nav.post(this, postId, false);                      // the story waits (onPause) until they're back
    }

    @Override
    public void onOpenBook(@NonNull String bookId) {
        Haptics.tick(this);
        Nav.book(this, bookId);
    }

    @Override
    public void onAnswer() {
        Story s = current();
        if (s == null || readOnly() || s.canvas == null) return;
        StoryCanvas.Layer l = s.canvas.interactive(StoryCanvas.QUESTION);
        if (l == null) return;
        setOverlay(true);
        LinearLayout col = Sheets.column(this);
        col.addView(Sheets.title(this, l.q == null ? "" : l.q));
        col.addView(Sheets.note(this, getString(R.string.sticker_question_private)));
        EditText field = Sheets.field(this, getString(R.string.sticker_question_hint), null, 200, true);
        col.addView(field, Sheets.gap(this, 4));
        MaterialButton send = Sheets.primary(this, getString(R.string.sticker_question_send));
        col.addView(send, Sheets.gap(this, 16));
        BottomSheetDialog d = Sheets.sheet(this, col);
        d.setOnDismissListener(x -> setOverlay(false));
        send.setOnClickListener(v -> {
            String text = field.getText() == null ? "" : field.getText().toString().trim();
            if (text.isEmpty()) return;
            send.setEnabled(false);
            repo.answer(s.id, text, new ApiCallback<StoryExtras.Answered>() {
                @Override public void onSuccess(StoryExtras.Answered a) {
                    applySticker(s, StoryCanvas.QUESTION, a);
                    Say.ok(StoryViewerActivity.this, R.string.sticker_question_sent_toast);
                    d.dismiss();
                }
                @Override public void onError(ApiException e) {
                    send.setEnabled(true);
                    field.setError(e.is(ErrorCode.CONTENT_FLAGGED) ? getString(Moderation.reason(e))
                            : e.serverMessage != null && e.is(ErrorCode.VALIDATION_ERROR) ? e.serverMessage
                            : e.userMessage(StoryViewerActivity.this));
                }
            });
        });
        d.show();
        field.requestFocus();
    }

    @Override
    public void onAddYours() {
        Story s = current();
        if (s == null || s.canvas == null) return;
        StoryCanvas.Layer l = s.canvas.interactive(StoryCanvas.ADD_YOURS);
        String chain = chainOf(s, l);
        if (chain == null || l == null) return;
        setOverlay(true);
        editLauncher.launch(new Intent(this, StoryComposeActivity.class)
                .putExtra(StoryComposeActivity.EXTRA_CHAIN_ID, chain)
                .putExtra(StoryComposeActivity.EXTRA_CHAIN_PROMPT, l.prompt),
                        in.mohammad.ramiz.confess.ui.nav.Nav.composeAnimation(this));
    }

    @Override
    public void onOpenChain() {
        Story s = current();
        if (s == null || s.canvas == null) return;
        String chain = chainOf(s, s.canvas.interactive(StoryCanvas.ADD_YOURS));
        if (chain == null) return;
        if (chain.equals(chainId)) return;                        // already watching it
        Nav.storyChain(this, chain);
    }

    /** The story's Add yours chain: from the server's sticker state, else the layer. */
    @Nullable
    private static String chainOf(@NonNull Story s, @Nullable StoryCanvas.Layer l) {
        in.mohammad.ramiz.confess.data.model.StorySticker st = s.sticker(StoryCanvas.ADD_YOURS);
        if (st != null && st.chainId != null) return st.chainId;
        return l != null ? l.chain : null;
    }

    @Override
    public void onMyResults(@NonNull String kind) {
        Story s = current();
        if (s == null || s.highlightItem != null) return;
        setOverlay(true);
        StoryResultsSheet.show(this, repo, s, kind, new StoryResultsSheet.Callbacks() {
            @Override public void onShareAnswer(@NonNull String q, @NonNull String a) {
                setOverlay(true);
                editLauncher.launch(new Intent(StoryViewerActivity.this, StoryComposeActivity.class)
                        .putExtra(StoryComposeActivity.EXTRA_QA_Q, q)
                        .putExtra(StoryComposeActivity.EXTRA_QA_A, a),
                        in.mohammad.ramiz.confess.ui.nav.Nav.composeAnimation(StoryViewerActivity.this));
            }
            @Override public void onOpenChain() {
                StoryViewerActivity.this.onOpenChain();
            }
            @Override public void onDismiss() {
                setOverlay(false);
            }
        });
    }

    // ── Menu ─────────────────────────────────────────────────────────────────

    private void showMenu(@NonNull View anchor) {
        Story s = current();
        if (s == null) return;
        Haptics.tick(this);
        setOverlay(true);
        if (inHighlight()) {
            if (group().isMe) highlightMenu(s);
            else confirmReport();
            return;
        }
        if (!group().isMe) {
            confirmReport();
            return;
        }
        ChoiceSheet.with(this)
                .option(R.drawable.ic_pencil, R.string.story_menu_edit, 0, false, () -> {
                    setOverlay(true);
                    editLauncher.launch(StoryComposeActivity.editIntent(this, s,
                            StoryPalette.hex(StoryStyles.text(this, s.style))),
                        in.mohammad.ramiz.confess.ui.nav.Nav.composeAnimation(this));
                })
                .option(R.drawable.ic_users, R.string.story_menu_audience, 0, false, () -> changeAudience(s))
                .option(R.drawable.ic_highlight_add, R.string.story_menu_highlight, 0, false, () -> {
                    setOverlay(true);
                    AddToHighlightSheet.show(this, s.id, () -> setOverlay(false));
                })
                .danger(R.drawable.ic_trash, getString(R.string.story_delete), null, this::confirmDelete)
                .onDismiss(() -> setOverlay(false))
                .show();
    }

    private void changeAudience(@NonNull Story s) {
        setOverlay(true);
        String now = s.audience == null ? StoryRepository.EVERYONE : s.audience;
        ChoiceSheet.with(this)
                .title(R.string.story_audience_title)
                .option(R.drawable.ic_users, R.string.story_audience_everyone, R.string.story_audience_everyone_sub,
                        StoryRepository.EVERYONE.equals(now), () -> setAudience(s, StoryRepository.EVERYONE))
                .option(R.drawable.ic_user, R.string.story_audience_followers, R.string.story_audience_followers_sub,
                        StoryRepository.FOLLOWERS.equals(now), () -> setAudience(s, StoryRepository.FOLLOWERS))
                .option(R.drawable.ic_star, R.string.story_audience_close, R.string.story_audience_close_sub,
                        StoryRepository.CLOSE.equals(now), () -> setAudience(s, StoryRepository.CLOSE))
                .onDismiss(() -> setOverlay(false))
                .show();
    }

    private void setAudience(@NonNull Story s, @NonNull String audience) {
        if (audience.equals(s.audience)) return;
        repo.edit(s.id, null, audience, new ApiCallback<Story>() {
            @Override public void onSuccess(Story st) {
                s.audience = st.audience;
                s.editedAt = st.editedAt;
                if (fromTray) StoryTrayCache.changed();
                if (s == current()) bindContext(s);
                Say.ok(StoryViewerActivity.this, R.string.story_audience_saved);
            }
            @Override public void onError(ApiException e) {
                Say.bad(StoryViewerActivity.this, e.userMessage(StoryViewerActivity.this));
            }
        });
    }

    private void highlightMenu(@NonNull Story s) {
        ChoiceSheet.with(this)
                .title(highlightTitle != null ? highlightTitle : "")
                .option(R.drawable.ic_pencil, R.string.highlight_rename, 0, false, () ->
                        HighlightsRow.rename(this, highlightId, highlightTitle, t -> {
                            highlightTitle = t;
                            bindContext(s);
                        }))
                .danger(R.drawable.ic_trash, getString(R.string.highlight_remove_story), null, () -> {
                    if (s.highlightItem == null || highlightId == null) return;
                    highlights.remove(highlightId, s.highlightItem, new ApiCallback<StoryExtras.HighlightRemoved>() {
                        @Override public void onSuccess(StoryExtras.HighlightRemoved r) {
                            Say.ok(StoryViewerActivity.this, R.string.highlight_removed);
                            HighlightsRow.changed();
                            removeStory(s);
                        }
                        @Override public void onError(ApiException e) {
                            Say.bad(StoryViewerActivity.this, e.userMessage(StoryViewerActivity.this));
                        }
                    });
                })
                .onDismiss(() -> setOverlay(false))
                .show();
    }

    private void confirmDelete() {
        Story s = current();
        if (s == null) return;
        setOverlay(true);
        ConfessDialog.with(this)
                .icon(R.drawable.ic_trash)
                .title(R.string.story_delete_title)
                .body(R.string.story_delete_body)
                .danger()
                .primary(R.string.action_delete, d -> {
                    d.busy(true);
                    repo.delete(s.id, new ApiCallback<JsonObject>() {
                        @Override public void onSuccess(JsonObject data) {
                            d.done(() -> {
                                Say.ok(StoryViewerActivity.this, R.string.story_deleted);
                                removeStory(s);
                            });
                        }
                        @Override public void onError(ApiException e) {
                            d.error(e.userMessage(StoryViewerActivity.this));
                        }
                    });
                })
                .secondary(R.string.pop_keep_it, null)
                .onDismiss(() -> setOverlay(false))
                .show();
    }

    private void confirmReport() {
        Story s = current();
        if (s == null) return;
        String[] codes = {"hate_or_harassment", "reveals_identity", "threat_or_self_harm", "spam", "other"};
        CharSequence[] labels = {
                getString(R.string.report_hate), getString(R.string.report_personal),
                getString(R.string.report_threat), getString(R.string.report_spam), getString(R.string.report_other)};
        int[] icons = {R.drawable.ic_ban, R.drawable.ic_eye_off, R.drawable.ic_alert, R.drawable.ic_mail_open, R.drawable.ic_flag};
        ChoiceSheet sheet = ChoiceSheet.with(this)
                .title(R.string.story_report_title)
                .subtitle(R.string.story_report_sub);
        for (int i = 0; i < labels.length; i++) sheet.option(icons[i], labels[i], null, false, null);
        sheet.confirm(R.string.story_report_send, true, which -> {
                    ApiCallback<JsonObject> cb = new ApiCallback<JsonObject>() {
                        @Override public void onSuccess(JsonObject data) {
                            Say.ok(StoryViewerActivity.this, R.string.story_reported);
                            removeStory(s);
                        }
                        @Override public void onError(ApiException e) {
                            Say.bad(StoryViewerActivity.this, e.userMessage(StoryViewerActivity.this));
                        }
                    };
                    if (s.highlightItem != null) highlights.report(s.highlightItem, codes[which], cb);
                    else repo.report(s.id, codes[which], cb);
                })
                .onDismiss(() -> setOverlay(false))
                .show();
    }

    /** Deleted / reported: take it out here and in the tray, then carry on. */
    private void removeStory(@NonNull Story s) {
        if (isFinishing() || isDestroyed()) return;
        StoryGroup g = null;
        int gi = -1;
        for (int i = 0; i < groups.size(); i++) {
            if (groups.get(i).stories.remove(s)) { g = groups.get(i); gi = i; break; }
        }
        if (g == null) return;
        boolean any = false;
        for (Story x : g.stories) if (!x.seen) { any = true; break; }
        g.hasUnseen = any;

        if (fromTray) {
            if (g.stories.isEmpty() && single) StoryTrayCache.get().remove(g);
            StoryTrayCache.changed();
        }

        if (!g.stories.isEmpty()) {
            if (gi == groupIndex) openGroup(groupIndex, Math.min(storyIndex, g.stories.size() - 1));
            return;
        }
        groups.remove(gi);
        if (gi < groupIndex) groupIndex--;
        if (groups.isEmpty()) {
            close();
        } else if (gi == groupIndex) {
            if (groupIndex < groups.size()) openGroup(groupIndex, -1);
            else close();
        }
    }

    // ── Like · reply (others' stories) ───────────────────────────────────────
    //
    // Like Instagram: tap the heart to like (❤️ = "felt"), tap again to take it back. Hold it and the
    // other reactions pop up above it — slide onto one and let go, or tap one. Typing in "Reply to
    // @alias…" pauses the story; Send delivers it to their Whispers (end-to-end encrypted), quoting
    // the story. The heart becomes Send while there's text.

    private final List<TextView> pickerViews = new ArrayList<>();
    /** The picker emoji the finger is over while sliding from a hold (-1: none). */
    private int pickerHover = -1;
    private boolean likeHeld;

    @SuppressLint("ClickableViewAccessibility")
    private void buildReplyBar() {
        float d = getResources().getDisplayMetrics().density;
        int size = Math.round(46 * d);
        for (String key : Reactions.KEYS) {
            TextView e = new TextView(this);
            e.setText(Reactions.emoji(key));
            e.setTextSize(TypedValue.COMPLEX_UNIT_SP, 26);
            e.setGravity(Gravity.CENTER);
            e.setLayoutParams(new LinearLayout.LayoutParams(size, size));
            e.setContentDescription(getString(R.string.story_react_cd, getString(Reactions.label(key))));
            e.setOnClickListener(v -> {
                hidePicker();
                react(key, b.like);
            });
            b.picker.addView(e);
            pickerViews.add(e);
        }

        b.like.setOnClickListener(v -> {
            Story s = current();
            if (s == null) return;
            react(s.myReaction != null ? s.myReaction : Reactions.FELT, b.like);   // again = take it back
        });
        b.like.setOnLongClickListener(v -> {
            Haptics.click(this);
            likeHeld = true;
            showPicker();
            return true;
        });
        b.like.setOnTouchListener((v, e) -> {
            if (!likeHeld) return false;                       // a normal tap / the long-press timer
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_MOVE:
                    hover(pickerAt(e.getRawX(), e.getRawY()));
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL: {
                    likeHeld = false;
                    v.setPressed(false);                        // the long-press took the touch: clear the ripple
                    int i = pickerHover;
                    hover(-1);
                    if (i >= 0 && e.getActionMasked() == MotionEvent.ACTION_UP) {
                        hidePicker();
                        react(Reactions.KEYS[i], b.like);
                    }                                           // let go elsewhere: the picker stays to tap
                    return true;
                }
                default:
                    return true;
            }
        });

        b.reply.setOnFocusChangeListener((v, has) -> {
            if (has) startReplying();
        });
        b.reply.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence t, int a, int c, int n) { }
            @Override public void onTextChanged(CharSequence t, int a, int c, int n) { }
            @Override public void afterTextChanged(android.text.Editable t) {
                boolean typed = t.toString().trim().length() > 0;
                if (typed == (b.send.getVisibility() == View.VISIBLE)) return;
                b.send.setVisibility(typed ? View.VISIBLE : View.GONE);
                b.like.setVisibility(typed ? View.GONE : View.VISIBLE);
                View in = typed ? b.send : b.like;
                in.setScaleX(0.6f);
                in.setScaleY(0.6f);
                in.animate().scaleX(1f).scaleY(1f).setDuration(180).setInterpolator(new OvershootInterpolator(2f)).start();
            }
        });
        b.reply.setOnEditorActionListener((v, action, ev) -> {
            if (action == android.view.inputmethod.EditorInfo.IME_ACTION_SEND) {
                sendReply();
                return true;
            }
            return false;
        });
        b.send.setOnClickListener(v -> sendReply());
    }

    private void renderLike(@NonNull Story s) {
        String mine = s.myReaction;
        boolean heart = mine == null || Reactions.FELT.equals(mine);
        b.likeIcon.setVisibility(heart ? View.VISIBLE : View.GONE);
        b.likeEmoji.setVisibility(heart ? View.GONE : View.VISIBLE);
        if (heart) {
            b.likeIcon.setImageResource(mine == null ? R.drawable.ic_heart : R.drawable.ic_heart_filled);
            b.likeIcon.setImageTintList(android.content.res.ColorStateList.valueOf(
                    mine == null ? (lightPage ? 0xFF241C18 : Color.WHITE) : ContextCompat.getColor(this, R.color.brick)));
        } else {
            b.likeEmoji.setText(Reactions.emoji(mine));
        }
        b.like.setContentDescription(getString(mine == null ? R.string.story_like_cd : R.string.story_unlike_cd));
        for (int i = 0; i < pickerViews.size(); i++) {
            boolean on = Reactions.KEYS[i].equals(mine);
            pickerViews.get(i).setBackgroundResource(on ? R.drawable.bg_reaction_selected : 0);
        }
    }

    private void showPicker() {
        if (picking) return;
        picking = true;
        updatePlayback();
        b.picker.setVisibility(View.VISIBLE);
        b.picker.setPivotX(b.picker.getWidth() > 0 ? b.picker.getWidth() : 9999);
        b.picker.setPivotY(b.picker.getHeight());
        b.picker.setScaleX(0.6f);
        b.picker.setScaleY(0.6f);
        b.picker.setAlpha(0f);
        b.picker.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(200)
                .setInterpolator(new OvershootInterpolator(1.6f)).start();
        for (int i = 0; i < pickerViews.size(); i++) {            // the emoji pop in one by one
            TextView e = pickerViews.get(i);
            e.setScaleX(0f);
            e.setScaleY(0f);
            e.setTranslationY(12 * getResources().getDisplayMetrics().density);
            e.animate().scaleX(1f).scaleY(1f).translationY(0f).setStartDelay(30L * i).setDuration(220)
                    .setInterpolator(new OvershootInterpolator(2.2f)).start();
        }
    }

    private void hidePicker() {
        likeHeld = false;
        pickerHover = -1;
        if (!picking) return;
        picking = false;
        updatePlayback();
        b.picker.animate().scaleX(0.7f).scaleY(0.7f).alpha(0f).setDuration(140)
                .withEndAction(() -> b.picker.setVisibility(View.GONE)).start();
    }

    /** Which picker emoji is under this screen point (-1: none, or below the picker). */
    private int pickerAt(float rawX, float rawY) {
        int[] at = new int[2];
        for (int i = 0; i < pickerViews.size(); i++) {
            View v = pickerViews.get(i);
            v.getLocationOnScreen(at);
            float slack = v.getHeight() * 0.6f;                     // forgiving above and below
            if (rawX >= at[0] && rawX < at[0] + v.getWidth() && rawY >= at[1] - slack
                    && rawY < at[1] + v.getHeight() + slack) return i;
        }
        return -1;
    }

    private void hover(int i) {
        if (i == pickerHover) return;
        if (pickerHover >= 0) pickerViews.get(pickerHover).animate().scaleX(1f).scaleY(1f).translationY(0f)
                .setStartDelay(0).setDuration(120).start();
        pickerHover = i;
        if (i >= 0) {
            Haptics.tick(this);
            pickerViews.get(i).animate().scaleX(1.45f).scaleY(1.45f)
                    .translationY(-10 * getResources().getDisplayMetrics().density)
                    .setStartDelay(0).setDuration(120).start();
        }
    }

    /** Like / react (the same reaction again takes it back), with a burst. */
    private void react(@NonNull String key, @NonNull View from) {
        StoryGroup g = group();
        if (g.isMe) return;
        Story s = g.stories.get(storyIndex);
        String before = s.myReaction;
        String want = key.equals(before) ? null : key;
        s.myReaction = want;                                   // optimistic (the tray cache shares this object)
        renderLike(s);
        Haptics.click(this);
        from.animate().scaleX(1.35f).scaleY(1.35f).setDuration(110)
                .withEndAction(() -> from.animate().scaleX(1f).scaleY(1f).setDuration(160).start()).start();
        if (want != null) {
            burst(Reactions.emoji(want));
            startTimer();                                      // restart this story so they see it land
        }
        repo.react(s.id, want, new ApiCallback<JsonObject>() {
            @Override public void onSuccess(JsonObject data) { }
            @Override public void onError(ApiException e) {
                if (isFinishing() || isDestroyed()) return;
                s.myReaction = before;                          // undo
                if (group().stories.indexOf(s) == storyIndex) renderLike(s);
                Say.bad(StoryViewerActivity.this, e.userMessage(StoryViewerActivity.this));
            }
        });
    }

    private void startReplying() {
        if (replying) return;
        replying = true;
        hidePicker();
        updatePlayback();
        b.top.animate().alpha(0.35f).setDuration(150).start();
    }

    /** Leave the reply box (keep = keep what's typed for later). */
    private void stopReplying(boolean keep) {
        replying = false;
        if (!keep) b.reply.setText("");
        b.reply.clearFocus();
        android.view.inputmethod.InputMethodManager imm = getSystemService(android.view.inputmethod.InputMethodManager.class);
        if (imm != null) imm.hideSoftInputFromWindow(b.reply.getWindowToken(), 0);
        b.top.animate().alpha(1f).setDuration(150).start();
        updatePlayback();
    }

    /** Send the reply to their Whispers, quoting this story. */
    private void sendReply() {
        StoryGroup g = group();
        Story s = current();
        String text = b.reply.getText() == null ? "" : b.reply.getText().toString().trim();
        if (s == null || g.isMe || g.author == null || g.author.alias == null || text.isEmpty()) return;
        String alias = g.author.alias;
        String words = s.text == null || s.text.startsWith("✨") ? "" : s.text.trim().replaceAll("\\s+", " ");
        if (words.length() > 50) words = words.substring(0, 50) + "…";
        String quote = words.isEmpty() ? getString(R.string.story_reply_quote_plain)
                : getString(R.string.story_reply_quote, words);
        Haptics.click(this);
        stopReplying(false);
        sentToast(alias);
        DmEngine dm = DmEngine.get(this);
        DmEngine.Done<DmModels.Conv> opened = new DmEngine.Done<DmModels.Conv>() {
            @Override public void ok(DmModels.Conv conv) {
                dm.sendStoryReply(conv, s.id, quote, text, new DmEngine.Done<DmMessage>() {
                    @Override public void ok(DmMessage m) {
                        if (m != null && m.state == DmMessage.FAILED) replyFailed(alias, text);
                    }
                    @Override public void fail(@NonNull ApiException e) { replyFailed(alias, text); }
                });
            }
            @Override public void fail(@NonNull ApiException e) {
                if (isFinishing() || isDestroyed()) return;
                String wait = in.mohammad.ramiz.confess.ui.dm.NewHere.why(StoryViewerActivity.this, e);
                String msg = wait != null ? wait : e.is("DM_NOT_ALLOWED") ? getString(R.string.dm_cant_send, alias)
                        : e.is("DM_REQUEST_LIMIT") && !e.serverMessage.isEmpty() ? e.serverMessage
                        : getString(R.string.story_reply_failed);
                Say.bad(StoryViewerActivity.this, msg);
            }
        };
        // Messages need this phone's keys; the first time, they're made on the spot.
        dm.ensureOn(new DmEngine.Done<DmEvents.Setup>() {
            @Override public void ok(DmEvents.Setup st) {
                if (st == DmEvents.Setup.ACTIVE) dm.start(alias, opened);
                else if (!isFinishing()) Say.bad(StoryViewerActivity.this, st == DmEvents.Setup.PENDING ? R.string.story_reply_pending : R.string.story_reply_failed);
            }
            @Override public void fail(@NonNull ApiException e) { opened.fail(e); }
        });
    }

    private void replyFailed(@NonNull String alias, @NonNull String text) {
        if (isFinishing() || isDestroyed()) return;
        Say.bad(this, R.string.story_reply_failed);
        if (b.reply.getText() == null || b.reply.getText().length() == 0) b.reply.setText(text);   // nothing lost
    }

    /** "Sent to @alias" floats up over the bar for a moment. */
    private void sentToast(@NonNull String alias) {
        TextView t = new TextView(this);
        t.setText(getString(R.string.story_reply_sent, alias));
        t.setTextColor(ContextCompat.getColor(this, R.color.ink));
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        t.setTypeface(t.getTypeface(), android.graphics.Typeface.BOLD);
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setColor(ContextCompat.getColor(this, R.color.amber));
        bg.setCornerRadius(999f);
        t.setBackground(bg);
        float d = getResources().getDisplayMetrics().density;
        t.setPadding(Math.round(14 * d), Math.round(7 * d), Math.round(14 * d), Math.round(7 * d));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL | Gravity.BOTTOM);
        lp.bottomMargin = b.bottom.getHeight() + Math.round(8 * d);
        ((FrameLayout) b.bottom.getParent()).addView(t, lp);
        t.setAlpha(0f);
        t.setTranslationY(16 * d);
        t.animate().alpha(1f).translationY(0f).setDuration(200).withEndAction(() ->
                t.animate().alpha(0f).translationY(-12 * d).setStartDelay(1100).setDuration(260)
                        .withEndAction(() -> ((ViewGroup) t.getParent()).removeView(t)).start()).start();
    }

    /** While typing a reply, a tap anywhere else just closes the keyboard (it doesn't skip the story). */
    private boolean swallowing;

    @Override
    public boolean dispatchTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN && (replying || picking)
                && !inside(b.replyBar, e) && !inside(b.picker, e)) {
            swallowing = true;
            if (picking) hidePicker();
            if (replying) stopReplying(true);
            return true;
        }
        if (swallowing) {
            if (e.getActionMasked() == MotionEvent.ACTION_UP || e.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                swallowing = false;
            }
            return true;
        }
        return super.dispatchTouchEvent(e);
    }

    private static boolean inside(@NonNull View v, @NonNull MotionEvent e) {
        if (v.getVisibility() != View.VISIBLE) return false;
        int[] at = new int[2];
        v.getLocationOnScreen(at);
        return e.getRawX() >= at[0] && e.getRawX() < at[0] + v.getWidth()
                && e.getRawY() >= at[1] && e.getRawY() < at[1] + v.getHeight();
    }

    /** The emoji pops in the middle of the card and floats up. */
    private void burst(@NonNull String emoji) {
        float d = getResources().getDisplayMetrics().density;
        TextView v = b.burst;
        v.animate().cancel();
        v.setText(emoji);
        v.setVisibility(View.VISIBLE);
        v.setAlpha(0f);
        v.setScaleX(0.2f);
        v.setScaleY(0.2f);
        v.setTranslationY(0f);
        v.animate().alpha(1f).scaleX(1.1f).scaleY(1.1f).setStartDelay(0).setDuration(260)
                .setInterpolator(new OvershootInterpolator(2.6f))
                .withEndAction(() -> v.animate().alpha(0f).scaleX(1.4f).scaleY(1.4f).translationY(-80 * d)
                        .setStartDelay(260).setDuration(380).setInterpolator(new AccelerateInterpolator())
                        .withEndAction(() -> {
                            v.animate().setStartDelay(0);
                            v.setVisibility(View.GONE);
                        }).start())
                .start();
    }

    // ── Viewers ──────────────────────────────────────────────────────────────

    private void showViewers() {
        StoryGroup g = group();
        Story s = current();
        if (!g.isMe || s == null) return;
        setOverlay(true);
        StoryViewersSheet sheet = new StoryViewersSheet(this, repo, s.id, s.viewCount == null ? 0 : s.viewCount);
        sheet.setOnDismiss(() -> setOverlay(false));
        sheet.show();
    }

    private void setOverlay(boolean on) {
        overlay = on;
        updatePlayback();
    }

    private void dropEmptyGroups() {
        for (int i = groups.size() - 1; i >= 0; i--) {
            StoryGroup g = groups.get(i);
            if (g == null || g.stories == null || g.stories.isEmpty()) groups.remove(i);
        }
    }

    // ── Lifecycle ────────────────────────────────────────────────────────────

    @Override
    protected void onPause() {
        super.onPause();
        backgrounded = true;
        updatePlayback();
    }

    @Override
    protected void onResume() {
        super.onResume();
        backgrounded = false;
        updatePlayback();
        // What's new here: like (hold for more) and reply — the story waits meanwhile
        in.mohammad.ramiz.confess.ui.hints.DoodleHints.show(this, showing -> {
                    hinting = showing;
                    updatePlayback();
                },
                new in.mohammad.ramiz.confess.ui.hints.DoodleHints.Hint("story_like", 30, () -> b.like, R.string.hint_story_like).round(),
                new in.mohammad.ramiz.confess.ui.hints.DoodleHints.Hint("story_reply", 30, () -> b.reply, R.string.hint_story_reply));
    }

    /** Doodle hints are on screen: the story holds still. */
    private boolean hinting;

    @Override
    protected void onSaveInstanceState(@NonNull Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt(STATE_GROUP, groupIndex);
        out.putInt(STATE_STORY, storyIndex);
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        reveal.stop();
        if (slide != null) slide.cancel();
        pace();
        if (origin != null) origin.step(1f, 160);           // any way out: the page behind is full size again
        stopTimer();
        // Any other way out (e.g. opening a profile, then back): same re-order, once nothing uses the list.
        if (isFinishing() && fromTray) StoryTrayCache.seenLast();
        super.onDestroy();
    }
}
