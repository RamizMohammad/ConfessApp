package in.mohammad.ramiz.confess.ui.compose;

import android.animation.ValueAnimator;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Outline;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputFilter;
import android.text.InputType;
import android.text.format.DateFormat;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsAnimationCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.interpolator.view.animation.FastOutSlowInInterpolator;

import com.google.android.material.snackbar.Snackbar;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Care;
import in.mohammad.ramiz.confess.core.Haptics;
import in.mohammad.ramiz.confess.core.PostEvents;
import in.mohammad.ramiz.confess.data.api.ApiCallback;
import in.mohammad.ramiz.confess.data.api.ApiException;
import in.mohammad.ramiz.confess.data.api.ErrorCode;
import in.mohammad.ramiz.confess.data.drafts.Drafts;
import in.mohammad.ramiz.confess.data.drafts.KeptLetters;
import in.mohammad.ramiz.confess.data.model.Author;
import in.mohammad.ramiz.confess.data.model.CreatePostRequest;
import in.mohammad.ramiz.confess.data.model.Letters;
import in.mohammad.ramiz.confess.data.model.Me;
import in.mohammad.ramiz.confess.data.model.Poll;
import in.mohammad.ramiz.confess.data.model.Post;
import in.mohammad.ramiz.confess.data.model.Voice;
import in.mohammad.ramiz.confess.data.repo.LettersRepository;
import in.mohammad.ramiz.confess.data.repo.PostRepository;
import in.mohammad.ramiz.confess.data.repo.UserRepository;
import in.mohammad.ramiz.confess.data.repo.VoiceRepository;
import in.mohammad.ramiz.confess.data.session.SessionManager;
import in.mohammad.ramiz.confess.databinding.ActivityComposeBinding;
import in.mohammad.ramiz.confess.databinding.ItemConfessionCardBinding;
import in.mohammad.ramiz.confess.ui.base.BaseActivity;
import in.mohammad.ramiz.confess.ui.components.ConfessDialog;
import in.mohammad.ramiz.confess.ui.components.MoodColors;
import in.mohammad.ramiz.confess.ui.components.Note;
import in.mohammad.ramiz.confess.ui.components.PaperTone;
import in.mohammad.ramiz.confess.ui.components.Say;
import in.mohammad.ramiz.confess.ui.entry.GuidelinesActivity;
import in.mohammad.ramiz.confess.ui.feed.CardText;
import in.mohammad.ramiz.confess.ui.feed.Moods;
import in.mohammad.ramiz.confess.ui.feed.PostCardBinder;
import in.mohammad.ramiz.confess.ui.util.EdgeInsets;
import in.mohammad.ramiz.confess.ui.util.Motion;
import in.mohammad.ramiz.confess.ui.util.SimpleTextWatcher;
import in.mohammad.ramiz.confess.ui.voice.VoicePlayer;
import in.mohammad.ramiz.confess.ui.voice.VoiceRules;
import in.mohammad.ramiz.confess.ui.voice.VoiceSheet;
import retrofit2.Call;

/**
 * S8 · Write a confession. Old: CreatePost (EditText + "Enable Comments" switch + Toasts).
 *
 *  - the paper is the card as it will be on Home: the mood and the time, the words in the reader's own font
 *    (a few words large, more of them smaller), who wrote it at the foot
 *  - 2000-character limit (server's POST_MAX); the count shows once it matters; over the limit → blocked
 *  - under it is Home's dock with the tools around the seal (letter / poll / GIF / mood). The seal is cold as long
 *    as there are no words; pressing it is "next"
 *  - page 2, before it goes out: the real card, where it goes (to everyone, sealed until later, to one stranger, or only
 *    kept here), how people should respond, "Allow responses" = commentsEnabled. The
 *    dock has closed into the seal, and pressing it lets go. "Publish now" skips page 2
 *  - the dock rides above the keyboard; outside the valley gets quieter as the words come, and the page takes the
 *    mood's colour once there is one
 *  - "Say it instead" is there while nothing is written: up to two minutes of voice ({@link VoiceSheet}), after its rules
 *    were agreed to once ({@link VoiceRules}). With it go at most 100 letters; no letter, poll or GIF; always to everyone
 *  - letting go ({@link in.mohammad.ramiz.confess.ui.components.LettingGoView}): the card goes into an
 *    envelope, the pressed seal closes it while the server reads it, and it flies only once it's really out. If it can't go out,
 *    the envelope opens again and the words are back on the page.
 *  - every confession is moderated on the server before it is saved:
 *      451 CONTENT_FLAGGED      → red notice with the specific reason + guidelines link
 *      503 MODERATION_UNAVAILABLE → amber notice + try again (nothing was posted)
 *  - the draft is kept on this phone while you write, and restored next time
 *  - success → RESULT_OK; the feed puts it on top (via PostEvents)
 */
public class ComposeActivity extends BaseActivity {

    /** Open this draft (from Me → Drafts) instead of a blank page. */
    public static final String EXTRA_DRAFT_ID = "draft_id";
    /** In the result: the confession that just went out. */
    public static final String EXTRA_POST_ID = "post_id";
    /** Its words and "allow responses", for taking it back. */
    public static final String EXTRA_TEXT = "text", EXTRA_ALLOW = "allow", EXTRA_VOICE = "voice";
    /** It didn't go to everyone: what to say about it (a string). */
    public static final String EXTRA_SAYS = "says";
    /** The server thinks its writer is in danger, and the phone hadn't noticed (Care). */
    public static final String EXTRA_CARE = "care";
    private static final String STATE_VOICE = "voice", STATE_VOICE_WAVE = "voice_wave", STATE_VOICE_MS = "voice_ms";
    /** What I said, when I said it instead of writing: in the app's cache until it's out. */
    @Nullable private File said;
    @Nullable private String saidWave;
    private int saidMs;
    private final ActivityResultLauncher<String> microphone = registerForActivityResult(
            new ActivityResultContracts.RequestPermission(), yes -> {
                if (yes) record();
                else say(getString(R.string.voice_no_permission));
            });
    private static final String STATE_WHERE = "where", STATE_MONTHS = "months", STATE_LATER_ALL = "later_all";
    /** The server's limit for a letter to a stranger. */
    private static final int STRANGER_MAX = 1000;
    private static final String STATE_DRAFT_ID = "draft_id";
    private static final String STATE_LETTER = "letter_on";
    private static final String STATE_POLL = "poll_on";
    private static final String STATE_CHOICES = "poll_choices";
    private static final String STATE_MOOD = "mood";
    private static final String STATE_GIF = "gif";
    private static final String STATE_HOURS = "poll_hours";
    private static final int POLL_MIN = 2, POLL_MAX = 4, CHOICE_MAX = 60;

    public static final int MAX_CHARS = 2000;
    /** A GIF confession says at most this much (server: GIF_POST_MAX). */
    public static final int GIF_MAX_CHARS = 100;
    private static final int WARN_AT = 1800;
    private static final long DRAFT_DELAY_MS = 700;

    private ActivityComposeBinding b;
    private final PostRepository posts = new PostRepository();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable saveDraft = this::saveDraftNow;
    @Nullable private String userId;
    /** The draft being written (Drafts store); null until there's text. */
    @Nullable private String draftId;
    private Drafts drafts;
    @Nullable private Call<?> pending;
    private final LettersRepository letters = new LettersRepository();
    /** Where it goes (WhereRow), and in how many months a sealed one opens. */
    private int where = WhereRow.EVERYONE, months = 1;
    /** The card with the helpline was here: not again for these words. */
    private boolean cared;
    private boolean working = false;
    private boolean finished = false;
    @Nullable private String mood;
    /** GIF confession: the chosen GIPHY GIF (null = none). Letter, poll and GIF are one at a time. */
    @Nullable private in.mohammad.ramiz.confess.data.model.Gif gif;
    /** "Allow responses" as the writer left it, before "just listen" turned it off. */
    private boolean allowBeforeListen = true;
    /** Page 2 ("before it goes out") is showing. */
    private boolean onOptions = false;
    /** The mood chips are open above the tools. */
    private boolean moodsOpen = false;
    private boolean imeUp = false;
    /** How far the keyboard lifts the page, once it's settled. */
    private int lift;
    private float warmth = 0f;
    /** 0 = the seal is cold (no words), 1 = warm; and where it's going. */
    private float heat = -1f, hot;
    @Nullable private ValueAnimator heating, folding, sizing;
    /** 0 = the dock is open around the seal, 1 = closed into it (page 2). */
    private float folded;
    /** The words are few and set large, as on the card. */
    private boolean big = true;
    /** The poll stays open this many hours. */
    private int hours = 24;
    /** Page 2's card. */
    @Nullable private ItemConfessionCardBinding card;
    @Nullable private Me me;
    private static final FastOutSlowInInterpolator EASE = new FastOutSlowInInterpolator();
    /** The last day someone watched the envelope at its full length (it's quicker after that). */
    private static final String PREFS = "compose", KEY_SEEN_DAY = "letting_go_day", KEY_KNOWS_SEAL = "seal_pressed";
    /** So many times the paper says what the seal is for. */
    private static final int SAY_SEAL = 3;
    /** The paper's valley begins this far down in Home's (HomeScene): mountains behind the bar, the forest behind the question. */
    private static final int DOWN = 104;
    private static final int[] MONTHS = {1, 6, 12}, MONTH_NAMES = {R.string.later_1m, R.string.later_6m, R.string.later_1y};
    private static final int[] HOURS = {24, 72, 168}, HOUR_NAMES = {R.string.compose_poll_1d, R.string.compose_poll_3d, R.string.compose_poll_7d};

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        b = ActivityComposeBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());
        makes(savedInstanceState, b.getRoot());
        // Live theme (data/theme): banners above the note + the ambient effect.
        in.mohammad.ramiz.confess.ui.theme.ThemeSlot.above(b.prompt, "compose_top", null, this);
        in.mohammad.ramiz.confess.ui.theme.AmbientEffect.attach(b.getRoot(), "compose", this);
        drafts = Drafts.get(this);
        if (savedInstanceState != null) draftId = savedInstanceState.getString(STATE_DRAFT_ID);
        standOutside();
        watchKeyboard();

        me = SessionManager.get().cachedMe();
        renderAuthor(me);
        b.paper.setCardBackgroundColor(PaperTone.paper(this));
        CardText.apply(b.input, big);
        buildHours();
        buildLater();
        PaperTone.apply(b.paper);
        b.prompt.setText(question());
        if (me == null) {
            new UserRepository().me(new ApiCallback<Me>() {
                @Override public void onSuccess(Me m) {
                    renderAuthor(m);
                    offerVoice();
                }
                @Override public void onError(ApiException e) { }
            });
        }
        b.time.setText(timeLabel());

        VoiceSheet.sweep(this, said);
        if (savedInstanceState == null) restoreDraft();
        setUpExtras(savedInstanceState);
        updateCounter();
        updateAllowText();
        lightColor();
        size(false);

        // "@" → people you follow; picking one writes "@alias " (they get tagged when it posts).
        in.mohammad.ramiz.confess.ui.components.MentionPopup.attach(b.input);
        b.input.addTextChangedListener(new SimpleTextWatcher(t -> {
            updateCounter();
            warm();
            size(true);
            if (b.moderation.getVisibility() == View.VISIBLE && !working) hideNotice();
            b.draftStamp.setVisibility(View.INVISIBLE);
            handler.removeCallbacks(saveDraft);
            handler.postDelayed(saveDraft, DRAFT_DELAY_MS);
        }));
        b.allow.setOnCheckedChangeListener((v, on) -> {
            Haptics.tick(this);
            updateAllowText();
            if (onOptions) preview();
            handler.removeCallbacks(saveDraft);
            handler.postDelayed(saveDraft, DRAFT_DELAY_MS);
        });
        b.allowText.setOnClickListener(v -> b.allow.toggle());

        b.seal.setOnClickListener(v -> press());
        b.instant.setOnClickListener(v -> {
            goTo(WhereRow.EVERYONE);                       // "now" is always to everyone
            release();
        });
        b.discard.setOnClickListener(v -> {
            if (onOptions) showOptions(false); else askToClose();
        });
        b.paperMood.setOnClickListener(v -> openMoods(!moodsOpen));
        b.sayIt.setOnClickListener(v -> sayIt());
        b.voiceRemove.setOnClickListener(v -> unsay());
        b.help.setOnClickListener(v -> openGuidelines());
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override public void handleOnBackPressed() {
                if (working) return;                 // the envelope is waiting for its answer
                if (onOptions) showOptions(false); else leave();
            }
        });

        if (savedInstanceState == null) {
            b.input.postDelayed(() -> {
                if (isFinishing()) return;
                b.input.requestFocus();
                b.input.setSelection(text().length());
                WindowCompat.getInsetsController(getWindow(), b.input).show(WindowInsetsCompat.Type.ime());
            }, 350);
        }
    }

    // ── Pages + keyboard ─────────────────────────────────────────────────────

    /** The valley of Home behind the bar and the question, and the dock's own shadow. */
    private void standOutside() {
        EdgeInsets.padTop(b.topBar);
        b.scene.addOnLayoutChangeListener((v, l, t, right, bt, ol, ot, or, ob) ->
                v.setTranslationY(-b.scene.above(DOWN, right - l)));
        b.dock.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline o) {
                b.plate.outline(o);
            }
        });
        b.dock.setElevation(12 * getResources().getDisplayMetrics().density);
        b.plate.addOnLayoutChangeListener((v, l, t, r, bt, ol, ot, or, ob) -> b.dock.invalidateOutline());
        b.plate.setFrosted(false);
        b.dock.setPivotY(0f);
    }

    /** What the page asks, by the hour it is outside. */
    private int question() {
        int h = LocalTime.now().getHour();
        return h >= 5 && h < 9 ? R.string.compose_prompt_morning : h >= 9 && h < 17 ? R.string.compose_prompt
                : h >= 17 && h < 21 ? R.string.compose_prompt_evening : R.string.compose_prompt_night;
    }

    /** Keyboard up: the page ends above it, with the dock on top of it (it travels with it). */
    private void watchKeyboard() {
        float dp = getResources().getDisplayMetrics().density;
        int below = ((ViewGroup.MarginLayoutParams) b.dock.getLayoutParams()).bottomMargin;
        ViewCompat.setOnApplyWindowInsetsListener(b.root, (v, insets) -> {
            boolean up = insets.isVisible(WindowInsetsCompat.Type.ime());
            int nav = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom;
            b.scene.setBar(insets.getInsets(WindowInsetsCompat.Type.statusBars()).top);
            lift = up ? insets.getInsets(WindowInsetsCompat.Type.ime()).bottom : 0;
            b.content.setPadding(0, 0, 0, lift);
            ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) b.dock.getLayoutParams();
            int bottom = up ? Math.round(8 * dp) : below + nav;      // without it: exactly where Home's dock is
            if (lp.bottomMargin != bottom) {
                lp.bottomMargin = bottom;
                b.dock.setLayoutParams(lp);
            }
            if (up != imeUp) {
                imeUp = up;
                if (up) b.scroll.post(this::keepCaretInView);
            }
            return insets;
        });
        ViewCompat.setWindowInsetsAnimationCallback(b.root, new WindowInsetsAnimationCompat.Callback(
                WindowInsetsAnimationCompat.Callback.DISPATCH_MODE_CONTINUE_ON_SUBTREE) {
            @NonNull
            @Override
            public WindowInsetsCompat onProgress(@NonNull WindowInsetsCompat insets,
                                                 @NonNull List<WindowInsetsAnimationCompat> running) {
                // The page is already laid out for where the keyboard will end; the dock catches up with it.
                ride(lift - insets.getInsets(WindowInsetsCompat.Type.ime()).bottom);
                return insets;
            }

            @Override
            public void onEnd(@NonNull WindowInsetsAnimationCompat animation) {
                ride(0);
            }
        });
    }

    private void ride(float y) {
        b.dock.setTranslationY(y);
        b.moodStrip.setTranslationY(y);
        b.sealSays.setTranslationY(y);
    }

    /** After the layout shifts for the keyboard, bring the line being typed back into view. */
    private void keepCaretInView() {
        View focus = getCurrentFocus();
        if (focus == null || onOptions) return;
        int[] at = new int[2], top = new int[2];
        focus.getLocationInWindow(at);
        b.scroll.getLocationInWindow(top);
        int y = at[1] - top[1] + b.scroll.getScrollY();
        if (focus == b.input && b.input.getLayout() != null) {
            int line = b.input.getLayout().getLineForOffset(Math.max(0, b.input.getSelectionStart()));
            y += b.input.getLayout().getLineBottom(line) + b.input.getPaddingTop();
        }
        int visible = b.scroll.getHeight();
        if (y > b.scroll.getScrollY() + visible || y < b.scroll.getScrollY()) {
            b.scroll.smoothScrollTo(0, Math.max(0, y - visible + visible / 4));
        }
    }

    /**
     * The moods are one row in two places: above the dock while writing (when Mood is open), and under
     * "How should people respond?" before it goes out.
     */
    private void placeMoods(boolean onPageTwo) {
        ViewGroup to = onPageTwo ? b.moodHome : b.moodStrip;
        if (b.moods.getParent() == to) return;
        ((ViewGroup) b.moods.getParent()).removeView(b.moods);
        to.addView(b.moods);
    }

    /** Mood in the dock: the row opens above it (and closes again). */
    private void openMoods(boolean open) {
        moodsOpen = open;
        b.moodStrip.setVisibility(open && !onOptions ? View.VISIBLE : View.GONE);
        if (open && Motion.enabled()) {
            b.moods.animate().cancel();
            b.moods.setAlpha(0f);
            b.moods.setTranslationY(b.moods.getResources().getDisplayMetrics().density * 14);
            b.moods.animate().alpha(1f).translationY(0f).setDuration(220).setInterpolator(EASE).start();
        }
        b.moodToggle.setChecked(open || mood != null);
    }

    /** The seal: on with it, or, on page 2, let it go. Without any words it only shows where they belong. */
    private void press() {
        if (working) return;
        if (onOptions) {
            release();
            return;
        }
        int n = text().trim().length();
        if (n == 0 && said == null || n > limit()) {
            Haptics.reject(this);
            if (n == 0) {
                b.input.requestFocus();
                WindowCompat.getInsetsController(getWindow(), b.input).show(WindowInsetsCompat.Type.ime());
            }
            View v = n == 0 ? b.prompt : b.tooLong;
            if (Motion.enabled()) {
                float dp = getResources().getDisplayMetrics().density;
                android.animation.ObjectAnimator.ofFloat(v, View.TRANSLATION_X, 0f, -7 * dp, 6 * dp, -4 * dp, 2 * dp, 0f)
                        .setDuration(360).start();
            }
            return;
        }
        SharedPreferences p = getSharedPreferences(PREFS, MODE_PRIVATE);
        p.edit().putInt(KEY_KNOWS_SEAL, Math.min(SAY_SEAL, p.getInt(KEY_KNOWS_SEAL, 0) + 1)).apply();
        showOptions(true);
    }

    /** Page 2 comes in from the side while the writing page steps back, and the dock closes into its seal (and back). */
    private void showOptions(boolean show) {
        if (show == onOptions || (show && working)) return;
        if (show) {
            if (!ready()) return;
            Haptics.click(this);
            WindowCompat.getInsetsController(getWindow(), b.input).hide(WindowInsetsCompat.Type.ime());
            boolean forAll = gif != null || said != null || b.pollToggle.isChecked();
            if (forAll) goTo(WhereRow.EVERYONE);
            b.whereBox.setVisibility(forAll ? View.GONE : View.VISIBLE);
            b.footnote.setText(said != null ? R.string.voice_footnote : R.string.compose_options_note);
            preview();
            b.options.scrollTo(0, 0);
        }
        onOptions = show;
        placeMoods(show);
        b.moods.animate().cancel();
        b.moods.setAlpha(1f);
        b.moods.setTranslationY(0f);
        b.moodStrip.setVisibility(!show && moodsOpen ? View.VISIBLE : View.GONE);
        b.sealSays.setVisibility(show ? View.VISIBLE : View.GONE);
        b.seal.setContentDescription(getString(show ? R.string.compose_seal_cd : R.string.compose_next));
        b.discard.setIconResource(show ? R.drawable.ic_arrow_left : R.drawable.ic_close);
        b.discard.setContentDescription(getString(show ? R.string.cd_compose_back : R.string.cd_compose_close));
        b.help.setVisibility(show ? View.VISIBLE : View.GONE);
        if (show) turn(b.options, b.scroll, 1); else turn(b.scroll, b.options, -1);
        if (Motion.enabled() && show) {
            fadeIn(b.help);
            fadeIn(b.sealSays);
        }
        foldTo(show ? 1f : 0f);
        updateButton();
    }

    /** The tools go in behind the seal from both sides, or come out again (Home's dock does the same). */
    private void foldTo(float to) {
        if (folding != null) folding.cancel();
        if (!Motion.enabled()) {
            fold(to);
            return;
        }
        folding = ValueAnimator.ofFloat(folded, to);
        folding.setDuration(380);
        folding.setInterpolator(EASE);
        folding.addUpdateListener(x -> fold((float) x.getAnimatedValue()));
        folding.start();
    }

    private void fold(float f) {
        folded = f;
        b.plate.fold(f);
        float dp = getResources().getDisplayMetrics().density, wide = b.dock.getWidth(), in = f * (wide - 54 * dp) / 2f;
        for (View t : new View[]{b.letterToggle, b.pollToggle, b.gifToggle, b.moodToggle}) {
            float x = b.toolRow.getLeft() + t.getLeft() + t.getWidth() / 2f, far = Math.min(x, wide - x);
            float there = f <= 0f || f >= 1f || far <= 0f ? 1f - f : Math.max(0f, 1f - in / far);
            t.setTranslationX((x < wide / 2f ? 34 : -34) * dp * f);
            t.setAlpha(there * (said != null && t != b.moodToggle ? .35f : 1f));
            t.setVisibility(there > 0f ? View.VISIBLE : View.INVISIBLE);
        }
        b.dock.invalidateOutline();
    }

    /** The card as it will stand on Home. */
    private void preview() {
        if (card == null) {
            card = ItemConfessionCardBinding.inflate(getLayoutInflater(), b.optionsPreview, false);
            b.optionsPreview.addView(card.getRoot());
            card.getRoot().setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            View over = new View(this);                       // nothing on it can be used yet: a tap goes back to the words
            over.setElevation(24 * getResources().getDisplayMetrics().density);
            over.setOutlineProvider(null);
            over.setOnClickListener(v -> showOptions(false));
            b.optionsPreview.addView(over, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
        Post p = new Post();
        p.author = new Author();
        p.author.alias = me == null ? "" : me.alias;
        p.author.avatar = me == null ? null : me.avatar;
        p.text = text().trim();
        p.mood = mood;
        p.letterTo = letterTo();
        p.gif = gif;
        if (said != null) {
            p.voice = new Voice();
            p.voice.ms = saidMs;
            p.voice.wave = saidWave;
            p.voice.words = !p.text.isEmpty();
        }
        p.commentsEnabled = b.allow.isChecked() && !Moods.LISTEN.equals(mood);
        p.createdAt = java.time.OffsetDateTime.now().toString();
        CreatePostRequest.PollIn asked = b.pollToggle.isChecked() ? pollOrNull() : null;
        if (asked != null) {
            p.poll = new Poll();
            for (String o : asked.options) {
                Poll.Option choice = new Poll.Option();
                choice.text = o;
                p.poll.options.add(choice);
            }
            p.poll.closesAt = java.time.OffsetDateTime.now().plusHours(asked.durationHours).toString();
        }
        PostCardBinder.bind(card, p, new PostCardBinder.Listener() {
            @Override public void onOpen(@NonNull Post post, boolean toResponses) { }
            @Override public void onFelt(@NonNull Post post) { }
            @Override public void onMore(@NonNull Post post, @NonNull View anchor) { }
        });
        card.more.setVisibility(View.GONE);
        ((View) b.optionsPreview.getChildAt(1)).setContentDescription(getString(R.string.compose_preview_cd, p.text));
    }

    /** {@code in} takes over from {@code out}; dir 1 = forward (from the right), -1 = back. */
    private void turn(@NonNull View in, @NonNull View out, int dir) {
        in.animate().cancel();
        out.animate().cancel();
        in.setVisibility(View.VISIBLE);
        if (!Motion.enabled()) {
            in.setAlpha(1f);
            in.setTranslationX(0f);
            out.setVisibility(View.INVISIBLE);
            return;
        }
        float step = b.pages.getWidth() * 0.18f * dir;
        in.setAlpha(0f);
        in.setTranslationX(step);
        in.animate().alpha(1f).translationX(0f).setStartDelay(50).setDuration(280).setInterpolator(EASE)
                .withLayer().withEndAction(null).start();
        out.animate().alpha(0f).translationX(-step).setStartDelay(0).setDuration(200).setInterpolator(EASE)
                .withLayer().withEndAction(() -> out.setVisibility(View.INVISIBLE)).start();
    }

    private static void fadeIn(@NonNull View v) {
        v.setAlpha(0f);
        v.animate().alpha(1f).setDuration(240).start();
    }

    // ── The page's light ─────────────────────────────────────────────────────

    /** Its colour: the mood's, or the app's amber. */
    private void lightColor() {
        int c = MoodColors.mood(this, mood);
        if (c == 0) c = ContextCompat.getColor(this, R.color.light_ember);
        b.light.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{
                ColorUtils.setAlphaComponent(c, 0x42), ColorUtils.setAlphaComponent(c, 0x1C),
                ColorUtils.setAlphaComponent(c, 0)}));
        warm();
    }

    /** Brighter with every line, all of it after a few sentences. */
    private void warm() {
        int n = text().trim().length();
        float to = n == 0 ? (mood != null ? 0.45f : 0f) : Math.min(1f, 0.3f + n / 320f);
        if (to == warmth) return;
        warmth = to;
        b.light.animate().cancel();
        b.light.animate().alpha(to).setDuration(600).start();
        b.scene.animate().cancel();
        b.scene.animate().alpha(1f - .45f * to).setDuration(600).start();
    }

    // ── The seal ─────────────────────────────────────────────────────────────

    /** Cold and dark without words; with them the wax gets its colour and there is light around it. */
    private void heat(float to) {
        if (hot == to && heat >= 0f) return;
        hot = to;
        if (heating != null) heating.cancel();
        if (heat < 0f || !Motion.enabled()) {
            wax(to);
            return;
        }
        heating = ValueAnimator.ofFloat(heat, to);
        heating.setDuration(420);
        heating.addUpdateListener(x -> wax((float) x.getAnimatedValue()));
        heating.start();
    }

    private void wax(float h) {
        heat = h;
        float light = (.5f + .5f * h) * (in.mohammad.ramiz.confess.data.theme.SuperDark.on(this) ? .7f : 1f);
        ColorMatrix m = new ColorMatrix(), dim = new ColorMatrix();
        m.setSaturation(.22f + .78f * h);
        dim.setScale(light, light, light, 1f);
        m.postConcat(dim);
        b.seal.setColorFilter(h >= 1f && light >= 1f ? null : new ColorMatrixColorFilter(m));
        b.glow.setAlpha(.8f * h);
        b.plate.warm(h);
    }

    // ── The size of the words ────────────────────────────────────────────────

    /** A few words are set large, more of them smaller, exactly like on the card. */
    private void size(boolean animate) {
        boolean to = gif == null && said == null && !b.letterToggle.isChecked() && !b.pollToggle.isChecked() && PostCardBinder.few(text());
        if (to == big && animate) return;
        big = to;
        if (sizing != null) sizing.cancel();
        float from = b.input.getTextSize();
        int line = b.input.getLineHeight();
        CardText.apply(b.input, to);
        float end = b.input.getTextSize();
        int endLine = b.input.getLineHeight();
        if (!animate || !Motion.enabled() || from == end) return;
        sizing = ValueAnimator.ofFloat(0f, 1f);
        sizing.setDuration(180);
        sizing.setInterpolator(EASE);
        sizing.addUpdateListener(x -> {
            float p = (float) x.getAnimatedValue();
            b.input.setTextSize(TypedValue.COMPLEX_UNIT_PX, from + (end - from) * p);
            b.input.setLineHeight(Math.round(line + (endLine - line) * p));
        });
        sizing.start();
    }

    // ── Header ───────────────────────────────────────────────────────────────

    private void renderAuthor(@Nullable Me me) {
        if (me == null) return;
        this.me = me;
        userId = me.id;
        b.avatar.setAvatar(me.avatar);
        b.alias.setText(me.alias);
    }

    /** "Tonight, 02:48" between 8 pm and 5 am, otherwise "Today, 14:20" — in the phone's clock format. */
    private String timeLabel() {
        LocalTime now = LocalTime.now();
        String pattern = DateFormat.is24HourFormat(this) ? "HH:mm" : "h:mm a";
        String clock = now.format(DateTimeFormatter.ofPattern(pattern, Locale.getDefault()));
        boolean night = now.getHour() >= 20 || now.getHour() < 5;
        return getString(night ? R.string.compose_tonight : R.string.compose_today, clock);
    }

    // ── Text, counter, switch ────────────────────────────────────────────────

    private String text() {
        return b.input.getText() == null ? "" : b.input.getText().toString();
    }

    /** 150 with a GIF, 2000 otherwise. */
    private int limit() {
        return gif != null || said != null ? GIF_MAX_CHARS : MAX_CHARS;
    }

    private void updateCounter() {
        int n = text().trim().length();
        int limit = limit();
        int over = n - limit;
        boolean near = n > 0 && n >= (limit == GIF_MAX_CHARS ? limit - 40 : WARN_AT);      // it only says so once it matters
        b.count.setVisibility(near ? View.VISIBLE : View.GONE);
        if (near) b.draftStamp.setVisibility(View.GONE);
        b.count.setText(getString(R.string.compose_count, n, limit));
        b.count.setTextColor(over > 0 ? ContextCompat.getColor(this, R.color.brick) : PaperTone.meta(this));
        b.tooLong.setVisibility(over > 0 ? View.VISIBLE : View.GONE);
        if (over > 0) b.tooLong.setText(said != null ? getString(R.string.voice_words_limit, GIF_MAX_CHARS) : gif != null ? getString(R.string.compose_gif_limit, GIF_MAX_CHARS)
                : getString(R.string.compose_too_long, over));
        markOverflow();
        updateButton();
        offerVoice();
    }

    /** Red + struck through: what's past the GIF limit (it stays in the box, it just won't fit). */
    private static final class OverColor extends android.text.style.ForegroundColorSpan {
        OverColor(int color) { super(color); }
    }

    private static final class OverStrike extends android.text.style.StrikethroughSpan { }

    private void markOverflow() {
        android.text.Editable e = b.input.getText();
        if (e == null) return;
        for (Object o : e.getSpans(0, e.length(), OverColor.class)) e.removeSpan(o);
        for (Object o : e.getSpans(0, e.length(), OverStrike.class)) e.removeSpan(o);
        if (limit() != GIF_MAX_CHARS) return;
        // Count like the server: from the first non-space character.
        int start = 0;
        while (start < e.length() && Character.isWhitespace(e.charAt(start))) start++;
        int cut = start + GIF_MAX_CHARS;
        int end = e.length();
        while (end > cut && Character.isWhitespace(e.charAt(end - 1))) end--;
        if (cut >= end) return;
        e.setSpan(new OverColor(ContextCompat.getColor(this, R.color.brick)), cut, end,
                android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        e.setSpan(new OverStrike(), cut, end, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    private void updateButton() {
        int n = text().trim().length();
        boolean ok = !working && (n > 0 || said != null) && n <= limit();
        b.seal.setEnabled(!working);
        heat(working || ok ? 1f : 0f);
        boolean now = ok && !onOptions;
        b.instant.setEnabled(now);
        if (now == (b.instant.getVisibility() == View.VISIBLE)) return;
        b.instant.animate().cancel();
        b.instant.setVisibility(now ? View.VISIBLE : View.INVISIBLE);
        b.instant.setAlpha(1f);
        if (now && Motion.enabled()) fadeIn(b.instant);
    }

    private void updateAllowText() {
        if (Moods.LISTEN.equals(mood)) {
            b.allowSub.setText(R.string.compose_allow_listen);
            return;
        }
        b.allowSub.setText(b.allow.isChecked() ? R.string.compose_allow_on : R.string.compose_allow_off);
    }

    // ── Extras: unsent letter · poll · mood ──────────────────────────────────

    private void setUpExtras(@Nullable Bundle state) {
        b.moods.listen(this::applyMood);
        b.airmail.setBackground(PostCardBinder.airmail(this));
        b.moodSays.setText(says(null));
        int accent = MoodColors.accent(this);
        b.addOption.setTextColor(accent);
        b.addOption.setIconTint(ColorStateList.valueOf(accent));

        b.letterToggle.addOnCheckedChangeListener((btn, on) -> {
            if (on) {                                   // one at a time: letter · poll · GIF
                b.pollToggle.setChecked(false);
                if (gif != null) setGif(null);
            }
            b.letterRow.setVisibility(on ? View.VISIBLE : View.GONE);
            offerVoice();
            b.airmail.setVisibility(on ? View.VISIBLE : View.GONE);
            b.prompt.setText(on ? R.string.compose_prompt_letter : question());
            size(b.input.isLaidOut());
            if (on && btn.isPressed()) {
                Haptics.tick(this);
                b.letterInput.requestFocus();
                WindowCompat.getInsetsController(getWindow(), b.letterInput).show(WindowInsetsCompat.Type.ime());
            }
        });
        b.letterInput.addTextChangedListener(new SimpleTextWatcher(t -> {
            if (b.moderation.getVisibility() == View.VISIBLE && !working) hideNotice();
        }));

        b.pollToggle.addOnCheckedChangeListener((btn, on) -> {
            if (on) {
                b.letterToggle.setChecked(false);
                if (gif != null) setGif(null);
            }
            b.pollEditor.setVisibility(on ? View.VISIBLE : View.GONE);
            offerVoice();
            if (on && b.pollOptions.getChildCount() == 0) {
                for (int i = 0; i < POLL_MIN; i++) addChoice(null);
            }
            room();
            size(b.input.isLaidOut());
            if (on && btn.isPressed()) {
                Haptics.tick(this);
                b.scroll.post(() -> b.scroll.smoothScrollTo(0, b.paper.getTop() + b.pollEditor.getTop() / 2));
                if (b.pollOptions.getChildCount() > 0) choiceInput(0).requestFocus();
            }
        });
        // GIF: choosing it opens the picker (closing the picker without one un-chooses it);
        // tapping it again, or choosing letter / poll, takes the GIF off. The group keeps it one at a time.
        b.gifToggle.addOnCheckedChangeListener((btn, on) -> {
            if (on && gif == null) {
                pickGif();
            } else if (!on && gif != null) {
                setGif(null);
            }
        });
        b.moodToggle.setOnClickListener(v -> {
            Haptics.tick(this);
            openMoods(!moodsOpen);
        });
        b.gifPreview.setOnClickListener(v -> pickGif());   // tap the GIF to change it
        b.gifRemove.setOnClickListener(v -> {
            Haptics.tick(this);
            setGif(null);
        });

        b.addOption.setOnClickListener(v -> {
            if (b.pollOptions.getChildCount() >= POLL_MAX) return;
            Haptics.tick(this);
            addChoice(null).requestFocus();
        });

        if (state != null) {
            ArrayList<String> choices = state.getStringArrayList(STATE_CHOICES);
            if (choices != null) for (String c : choices) addChoice(c);
            String m = state.getString(STATE_MOOD);
            if (m != null) {
                b.moods.select(m);
                applyMood(m);
            }
            openFor(state.getInt(STATE_HOURS, 24));
            opensIn(state.getInt(STATE_MONTHS, 1));
            b.laterAll.setChecked(state.getBoolean(STATE_LATER_ALL));
            goTo(state.getInt(STATE_WHERE, WhereRow.EVERYONE));
            String v = state.getString(STATE_VOICE);
            if (v != null) said(new File(v), state.getString(STATE_VOICE_WAVE), state.getInt(STATE_VOICE_MS));
            b.letterToggle.setChecked(state.getBoolean(STATE_LETTER));
            b.pollToggle.setChecked(state.getBoolean(STATE_POLL));
            String g = state.getString(STATE_GIF);
            if (g != null) setGif(in.mohammad.ramiz.confess.data.api.ApiClient.gson()
                    .fromJson(g, in.mohammad.ramiz.confess.data.model.Gif.class));
        }
        refreshChoices();
    }

    // ── Saying it instead ────────────────────────────────────────────────────

    /** Only on an empty page, and only where the server has it on. */
    private void offerVoice() {
        boolean may = VoiceRules.available(me) && said == null && gif == null && text().trim().isEmpty()
                && !b.letterToggle.isChecked() && !b.pollToggle.isChecked()
                && getPackageManager().hasSystemFeature(android.content.pm.PackageManager.FEATURE_MICROPHONE);
        b.sayIt.setVisibility(may ? View.VISIBLE : View.GONE);
    }

    private void sayIt() {
        if (working || me == null) return;
        Haptics.tick(this);
        WindowCompat.getInsetsController(getWindow(), b.input).hide(WindowInsetsCompat.Type.ime());
        VoiceRules.before(this, me, () -> {
            me = SessionManager.get().cachedMe();                  // agreed now
            if (ContextCompat.checkSelfPermission(this, android.Manifest.permission.RECORD_AUDIO)
                    == android.content.pm.PackageManager.PERMISSION_GRANTED) record();
            else microphone.launch(android.Manifest.permission.RECORD_AUDIO);
        });
    }

    private void record() {
        if (isFinishing() || isDestroyed()) return;
        VoiceSheet.show(this, this::said);
    }

    private void said(@Nullable File sound, @Nullable String wave, int ms) {
        byte[] all = null;
        if (sound != null) {
            try {
                all = Files.readAllBytes(sound.toPath());
            } catch (IOException e) {
                sound = null;                                      // the phone cleared it away meanwhile
            }
        }
        said = sound;
        saidWave = wave;
        saidMs = ms;
        boolean on = sound != null;
        if (on) {
            goTo(WhereRow.EVERYONE);
            b.voiceHeard.show(all, wave, ms);
        }
        b.voiceAttach.setVisibility(on ? View.VISIBLE : View.GONE);
        b.input.setHint(on ? R.string.voice_hint : R.string.compose_hint);
        tools(!working);
        room();
        size(b.input.isLaidOut());
        updateCounter();
    }

    /** With a voice there is no letter, poll or GIF. */
    private void tools(boolean on) {
        for (View t : new View[]{b.letterToggle, b.pollToggle, b.gifToggle}) {
            t.setEnabled(on && said == null);
            if (folded == 0f) t.setAlpha(said == null ? 1f : .35f);
        }
    }

    private void unsay() {
        if (working || said == null) return;
        ConfessDialog.with(this).icon(R.drawable.ic_trash).title(R.string.voice_remove_title).body(R.string.voice_remove_body).danger()
                .primary(R.string.voice_remove, d -> {
                    d.dismiss();
                    dropVoice();
                    said(null, null, 0);
                })
                .secondary(R.string.pop_keep_it, null)
                .show();
    }

    private void dropVoice() {
        VoicePlayer.stop(this);
        if (said != null) said.delete();
    }

    // ── GIF ──────────────────────────────────────────────────────────────────

    private void pickGif() {
        if (working) return;
        Haptics.tick(this);
        WindowCompat.getInsetsController(getWindow(), b.input).hide(WindowInsetsCompat.Type.ime());
        in.mohammad.ramiz.confess.ui.gif.GifPicker.show(this, picked -> setGif(picked), () -> {
            if (gif == null) b.gifToggle.setChecked(false);   // closed without one: the pill fades away
        });
    }

    /**
     * Attach (or with null, remove) the GIF. Attaching turns the letter and poll off and drops
     * the limit to 100: anything past it is marked, never deleted.
     */
    private void setGif(@Nullable in.mohammad.ramiz.confess.data.model.Gif g) {
        gif = g;
        if (g != null) {
            b.letterToggle.setChecked(false);
            b.pollToggle.setChecked(false);
            in.mohammad.ramiz.confess.ui.gif.GifViews.show(b.gifPreview, g, false);
            if (b.gifAttach.getVisibility() != View.VISIBLE) {
                b.gifAttach.setVisibility(View.VISIBLE);
                if (android.animation.ValueAnimator.areAnimatorsEnabled()) {
                    b.gifAttach.setAlpha(0f);
                    b.gifAttach.setScaleX(0.96f);
                    b.gifAttach.setScaleY(0.96f);
                    b.gifAttach.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(220).start();
                }
            }
        } else {
            in.mohammad.ramiz.confess.ui.gif.GifViews.show(b.gifPreview, null, false);
            b.gifAttach.setVisibility(View.GONE);
        }
        b.gifToggle.setChecked(g != null);
        room();
        size(b.input.isLaidOut());
        updateCounter();
    }

    /**
     * The writing fills the paper; with a GIF or a poll it's only as tall as what's written, so that sits right under
     * the last line and moves down as the text grows.
     */
    private void room() {
        boolean more = gif != null || said != null || b.pollToggle.isChecked();
        b.input.setMinLines(more ? 1 : 2);
        LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) b.input.getLayoutParams();
        lp.height = more ? LinearLayout.LayoutParams.WRAP_CONTENT : 0;
        lp.weight = more ? 0f : 1f;
        b.input.setLayoutParams(lp);
        b.rest.setVisibility(more ? View.VISIBLE : View.GONE);
    }

    /** 1 day, 3 days, 1 week: small words on the paper, the picked one in ink. */
    private void buildHours() {
        float d = getResources().getDisplayMetrics().density;
        for (int i = 0; i < HOURS.length; i++) {
            int h = HOURS[i];
            TextView t = new TextView(this);
            t.setText(HOUR_NAMES[i]);
            t.setTextAppearance(R.style.TextAppearance_Confess_Support);
            t.setTypeface(android.graphics.Typeface.create(androidx.core.content.res.ResourcesCompat.getFont(this, R.font.manrope), 600, false));
            t.setGravity(Gravity.CENTER);
            t.setMinHeight(Math.round(40 * d));
            t.setPadding(Math.round(13 * d), 0, Math.round(13 * d), 0);
            t.setOnClickListener(v -> {
                Haptics.tick(this);
                openFor(h);
            });
            b.pollDuration.addView(t);
        }
        openFor(hours);
    }

    /** A pill a little lower than what can be tapped. Its insets would take the place of the words' own room, so that comes after. */
    private static void pill(@NonNull TextView t, @NonNull GradientDrawable back) {
        float d = t.getResources().getDisplayMetrics().density;
        int high = Math.round(4 * d), side = Math.round(13 * d);
        t.setBackground(new android.graphics.drawable.InsetDrawable(back, 0, high, 0, high));
        t.setPadding(side, high, side, high);
    }

    private void openFor(int h) {
        hours = h;
        float d = getResources().getDisplayMetrics().density;
        for (int i = 0; i < HOURS.length; i++) {
            TextView t = (TextView) b.pollDuration.getChildAt(i);
            boolean on = HOURS[i] == h;
            GradientDrawable ink = new GradientDrawable();
            ink.setColor(on ? PaperTone.ink(this) : Color.TRANSPARENT);
            ink.setCornerRadius(16 * d);
            pill(t, ink);
            t.setTextColor(on ? PaperTone.paper(this) : PaperTone.meta(this));
            t.setSelected(on);
        }
    }

    /** "Just listen" means no replies — the switch turns off and locks until another mood is picked. */
    private void applyMood(@Nullable String key) {
        boolean wasListen = Moods.LISTEN.equals(mood);
        mood = key;
        boolean listen = Moods.LISTEN.equals(key);
        if (listen && !wasListen) {
            allowBeforeListen = b.allow.isChecked();
            b.allow.setChecked(false);
        } else if (!listen && wasListen) {
            b.allow.setChecked(allowBeforeListen);
        }
        b.allow.setEnabled(!working && !listen);
        b.allowText.setEnabled(!listen);
        updateAllowText();
        b.moodToggle.setChecked(moodsOpen || mood != null);
        b.moodToggle.setIconResource(key == null ? R.drawable.ic_smile : MoodRow.sign(key));
        b.paperMood.setVisibility(key == null ? View.GONE : View.VISIBLE);
        if (key != null) {
            b.paperMood.setText(Moods.label(key));
            b.paperMood.setTextColor(MoodColors.moodInk(this, key));
        }
        b.moodSays.setText(says(key));
        lightColor();
        if (onOptions) preview();
    }

    /** What this mood tells the people who read it. */
    private static int says(@Nullable String key) {
        if (key == null) return R.string.compose_mood_none;
        switch (key) {
            case "vent": return R.string.compose_mood_vent;
            case "advice": return R.string.compose_mood_advice;
            case "listen": return R.string.compose_mood_listen;
            case "happy": return R.string.compose_mood_happy;
            default: return R.string.compose_mood_heartbreak;
        }
    }

    @NonNull
    private EditText addChoice(@Nullable String value) {
        int index = b.pollOptions.getChildCount();
        float d = getResources().getDisplayMetrics().density;

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        rowLp.topMargin = Math.round(8 * d);
        row.setLayoutParams(rowLp);

        EditText input = new EditText(this);
        GradientDrawable box = new GradientDrawable();          // the same outline the choice has on the card
        box.setCornerRadius(12 * d);
        box.setStroke(Math.round(1.5f * d), PaperTone.rule(this));
        input.setBackground(box);
        input.setPadding(Math.round(16 * d), Math.round(12 * d), Math.round(16 * d), Math.round(12 * d));
        input.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        input.setTextColor(PaperTone.ink(this));
        input.setHintTextColor(PaperTone.meta(this));
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        input.setSingleLine(true);
        input.setImeOptions(EditorInfo.IME_ACTION_NEXT);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(CHOICE_MAX)});
        input.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        if (value != null) input.setText(value);
        input.addTextChangedListener(new SimpleTextWatcher(t -> {
            if (b.moderation.getVisibility() == View.VISIBLE && !working) hideNotice();
        }));
        row.addView(input, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        ImageButton remove = new ImageButton(this);
        remove.setImageResource(R.drawable.ic_close);
        remove.setImageTintList(ColorStateList.valueOf(PaperTone.meta(this)));
        TypedValue ripple = new TypedValue();
        getTheme().resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, ripple, true);
        remove.setBackgroundResource(ripple.resourceId);
        remove.setContentDescription(getString(R.string.compose_poll_remove));
        int size = Math.round(40 * d);
        LinearLayout.LayoutParams removeLp = new LinearLayout.LayoutParams(size, size);
        removeLp.setMarginStart(Math.round(4 * d));
        remove.setOnClickListener(v -> {
            if (b.pollOptions.getChildCount() <= POLL_MIN) return;
            Haptics.tick(this);
            b.pollOptions.removeView(row);
            refreshChoices();
        });
        row.addView(remove, removeLp);

        b.pollOptions.addView(row, index);
        refreshChoices();
        return input;
    }

    @NonNull
    private EditText choiceInput(int i) {
        return (EditText) ((LinearLayout) b.pollOptions.getChildAt(i)).getChildAt(0);
    }

    /** Re-number hints, show ✕ only above two choices, hide "Add" at four. */
    private void refreshChoices() {
        int n = b.pollOptions.getChildCount();
        for (int i = 0; i < n; i++) {
            LinearLayout row = (LinearLayout) b.pollOptions.getChildAt(i);
            ((EditText) row.getChildAt(0)).setHint(getString(R.string.compose_poll_hint, i + 1));
            row.getChildAt(1).setVisibility(n > POLL_MIN ? View.VISIBLE : View.GONE);
        }
        b.addOption.setVisibility(n < POLL_MAX ? View.VISIBLE : View.GONE);
    }

    @NonNull
    private ArrayList<String> rawChoices() {
        ArrayList<String> out = new ArrayList<>();
        for (int i = 0; i < b.pollOptions.getChildCount(); i++) {
            CharSequence t = choiceInput(i).getText();
            out.add(t == null ? "" : t.toString());
        }
        return out;
    }

    /** The poll to send, or null when the choices aren't valid (fewer than two distinct, non-empty). */
    @Nullable
    private CreatePostRequest.PollIn pollOrNull() {
        Set<String> seen = new LinkedHashSet<>();
        List<String> choices = new ArrayList<>();
        for (String raw : rawChoices()) {
            String c = raw.trim().replaceAll("\\s+", " ");
            if (c.isEmpty()) continue;
            if (!seen.add(c.toLowerCase(Locale.ROOT))) return null;
            choices.add(c);
        }
        if (choices.size() < POLL_MIN) return null;
        return new CreatePostRequest.PollIn(choices, hours);
    }

    @Nullable
    private String letterTo() {
        if (!b.letterToggle.isChecked()) return null;
        CharSequence t = b.letterInput.getText();
        String to = t == null ? "" : t.toString().trim();
        return to;
    }

    // ── Where it goes ────────────────────────────────────────────────────────

    private void buildLater() {
        float d = getResources().getDisplayMetrics().density;
        for (int i = 0; i < MONTHS.length; i++) {
            int m = MONTHS[i];
            TextView t = new TextView(this);
            t.setText(MONTH_NAMES[i]);
            t.setTextAppearance(R.style.TextAppearance_Confess_Support);
            t.setTypeface(android.graphics.Typeface.create(androidx.core.content.res.ResourcesCompat.getFont(this, R.font.manrope), 600, false));
            t.setGravity(Gravity.CENTER);
            t.setMinHeight(Math.round(40 * d));
            t.setPadding(Math.round(12 * d), 0, Math.round(12 * d), 0);
            t.setOnClickListener(v -> {
                Haptics.tick(this);
                opensIn(m);
            });
            b.laterFor.addView(t);
        }
        opensIn(months);
        b.where.listen(this::goTo);
        b.laterAllText.setOnClickListener(v -> b.laterAll.toggle());
        b.laterAll.setOnCheckedChangeListener((v, on) -> {
            if (v.isPressed()) Haptics.tick(this);
            b.laterAllSub.setText(on ? R.string.later_all_on : R.string.later_all_off);
            goTo(where);
        });
    }

    private void opensIn(int m) {
        months = m;
        float d = getResources().getDisplayMetrics().density;
        for (int i = 0; i < MONTHS.length; i++) {
            TextView t = (TextView) b.laterFor.getChildAt(i);
            boolean on = MONTHS[i] == m;
            GradientDrawable light = new GradientDrawable();
            light.setColor(on ? ContextCompat.getColor(this, R.color.dock_on) : Color.TRANSPARENT);
            light.setCornerRadius(16 * d);
            pill(t, light);
            t.setTextColor(ContextCompat.getColor(this, on ? R.color.paper_ink : R.color.text_secondary));
            t.setSelected(on);
        }
        sealWords();
    }

    /** What's asked below depends on who reads it: nobody answers a letter that is only mine. */
    private void goTo(int to) {
        where = to;
        b.where.select(to);
        boolean people = to == WhereRow.EVERYONE || to == WhereRow.LATER && b.laterAll.isChecked();
        b.whereSays.setText(to == WhereRow.EVERYONE ? R.string.where_everyone_says : to == WhereRow.LATER ? R.string.where_later_says
                : to == WhereRow.STRANGER ? R.string.where_stranger_says : R.string.where_me_says);
        b.laterBox.setVisibility(to == WhereRow.LATER ? View.VISIBLE : View.GONE);
        for (View v : new View[]{b.moodLabel, b.moodHome, b.moodSays, b.allowBox, b.footnote}) v.setVisibility(people ? View.VISIBLE : View.GONE);
        sealWords();
    }

    /** What the seal will do. */
    private void sealWords() {
        b.sealSays.setText(where == WhereRow.EVERYONE ? getString(R.string.compose_seal_go)
                : where == WhereRow.STRANGER ? getString(R.string.seal_stranger)
                : where == WhereRow.ME ? getString(R.string.seal_me)
                : getString(R.string.seal_later, getString(MONTH_NAMES[months == 1 ? 0 : months == 6 ? 1 : 2])));
    }

    // ── Draft ────────────────────────────────────────────────────────────────

    /**
     * Which text to start with:
     *   opened from Drafts (EXTRA_DRAFT_ID)       → that draft
     *   left the composer less than a minute ago  → continue that draft
     *   otherwise                                 → a blank page (drafts wait in Me → Drafts)
     */
    private void restoreDraft() {
        String asked = getIntent().getStringExtra(EXTRA_DRAFT_ID);
        Drafts.Draft draft = asked != null ? drafts.find(userId, asked) : drafts.takeResumable(userId);
        if (draft == null) return;
        draftId = draft.id;
        b.input.setText(draft.text);
        b.allow.setChecked(draft.allowResponses);
        showStamp(R.string.compose_draft_restored);
    }

    private void saveDraftNow() {
        if (finished || b == null) return;
        draftId = drafts.save(userId, draftId, text(), b.allow.isChecked());
        if (draftId != null) showStamp(R.string.compose_draft_kept);
    }

    private void showStamp(int res) {
        if (b.count.getVisibility() == View.VISIBLE) return;            // the room that's left matters more
        // The first few times the paper says what comes next instead
        if (res == R.string.compose_draft_kept && getSharedPreferences(PREFS, MODE_PRIVATE).getInt(KEY_KNOWS_SEAL, 0) < SAY_SEAL) {
            res = R.string.compose_seal_hint;
        }
        b.draftStamp.setText(res);
        if (b.draftStamp.getVisibility() != View.VISIBLE) {
            b.draftStamp.setAlpha(0f);
            b.draftStamp.setVisibility(View.VISIBLE);
            b.draftStamp.animate().alpha(1f).setDuration(200).start();
        }
    }

    // ── Release ──────────────────────────────────────────────────────────────

    /**
     * The words, the letter's name and the poll are all fine to send. If not: say what's missing, on
     * the page where it can be fixed.
     */
    private boolean ready() {
        String body = text().trim();
        if (body.isEmpty() && said == null || body.length() > limit()) return false;
        String to = letterTo();
        if (to != null && to.isEmpty()) {
            Haptics.reject(this);
            showOptions(false);
            b.letterInput.setError(getString(R.string.compose_letter_invalid));
            b.letterInput.requestFocus();
            return false;
        }
        if (b.pollToggle.isChecked() && pollOrNull() == null) {
            Haptics.reject(this);
            say(getString(R.string.compose_poll_invalid));
            return false;
        }
        return true;
    }

    private void say(@NonNull CharSequence what) {
        Note.tell(b.root, what, Snackbar.LENGTH_LONG).setAnchorView(b.dock).show();
    }

    private void release() {
        if (working || !ready()) return;
        String body = text().trim();
        if (!cared && Care.heavy(body)) {                     // nothing is stopped: one card with a number first
            cared = true;
            handler.removeCallbacks(saveDraft);
            saveDraftNow();
            Care.ask(this, this::release);
            return;
        }
        String to = letterTo();
        String forOne = to == null ? body : getString(R.string.letter_to_line, to) + "\n\n" + body;
        if (where == WhereRow.STRANGER && forOne.length() > STRANGER_MAX) {
            Haptics.reject(this);
            say(getString(R.string.stranger_too_long, STRANGER_MAX));
            return;
        }
        CreatePostRequest.PollIn poll = b.pollToggle.isChecked() ? pollOrNull() : null;
        boolean allow = b.allow.isChecked() && !Moods.LISTEN.equals(mood);
        CreatePostRequest request = new CreatePostRequest(body, allow, mood, letterTo(), poll, gif);

        handler.removeCallbacks(saveDraft);
        saveDraftNow();                         // safe even if the app dies mid-request
        hideNotice();
        Haptics.click(this);
        boolean show = Motion.enabled();
        if (show) letGo();
        setWorking(true);

        if (where == WhereRow.ME) {                              // it never leaves this phone
            if (KeptLetters.get(this).keep(userId, body, mood, to)) gone(show, new Intent().putExtra(EXTRA_SAYS, getString(R.string.went_me)), false);
            else back(show, ApiException.unknown(null));
            return;
        }
        if (where == WhereRow.LATER) {
            boolean all = b.laterAll.isChecked();
            pending = letters.seal(new Letters.Seal(body, all, months, all ? mood : null, to, allow), new ApiCallback<Letters.Sealed>() {
                @Override public void onSuccess(Letters.Sealed s) {
                    gone(show, new Intent().putExtra(EXTRA_SAYS, getString(R.string.went_later, in.mohammad.ramiz.confess.ui.letters.LetterWords.day(s.opensAt))), s.care);
                }
                @Override public void onError(ApiException e) { back(show, e); }
            });
            return;
        }
        if (where == WhereRow.STRANGER) {
            pending = letters.toStranger(forOne, new ApiCallback<Letters.Stranger>() {
                @Override public void onSuccess(Letters.Stranger s) {
                    gone(show, new Intent().putExtra(EXTRA_SAYS, getString(R.string.went_stranger)), s.care);
                }
                @Override public void onError(ApiException e) { back(show, e); }
            });
            return;
        }
        if (said != null) {
            VoicePlayer.stop(this);
            pending = new VoiceRepository().create(said, saidWave == null ? "" : saidWave, body, allow, mood, new ApiCallback<Post>() {
                @Override public void onSuccess(Post post) {
                    dropVoice();
                    PostEvents.created(post);
                    gone(show, new Intent().putExtra(EXTRA_VOICE, true).putExtra(EXTRA_POST_ID, post.postId).putExtra(EXTRA_TEXT, body).putExtra(EXTRA_ALLOW, allow), post.care);
                }
                @Override public void onError(ApiException e) { back(show, e); }
            });
            return;
        }
        pending = posts.create(request, new ApiCallback<Post>() {
            @Override
            public void onSuccess(Post post) {
                PostEvents.created(post);
                gone(show, new Intent().putExtra(EXTRA_POST_ID, post.postId).putExtra(EXTRA_TEXT, body).putExtra(EXTRA_ALLOW, allow), post.care);
            }

            @Override
            public void onError(ApiException e) {
                back(show, e);
            }
        });
    }

    /** It went where it should: the envelope flies, and the page closes. */
    private void gone(boolean show, @NonNull Intent result, boolean care) {
        finished = true;
        drafts.delete(userId, draftId);
        if (care && !cared) result.putExtra(EXTRA_CARE, true);
        setResult(RESULT_OK, result);
        String says = result.getStringExtra(EXTRA_SAYS);
        if (says != null && getCallingActivity() == null) Say.ok(this, says);     // nobody else will say it
        if (isDestroyed()) return;
        if (!show) {
            close();
            return;
        }
        hideWait();
        b.letting.fly(() -> {
            leavesItsOwnWay();
            finish();
            overridePendingTransition(R.anim.stay, R.anim.let_go_out);
        });
    }

    /** It couldn't: the envelope opens again and the words are back on the page. */
    private void back(boolean show, @NonNull ApiException e) {
        if (isDestroyed()) return;
        if (!show) {
            refused(e);
            return;
        }
        hideWait();
        b.letting.giveBack(() -> {
            b.input.setCursorVisible(true);
            b.seal.setVisibility(View.VISIBLE);              // it's back in its place
            around(true);
            refused(e);
        });
    }

    private void refused(@NonNull ApiException e) {
        setWorking(false);
        if (e.is(ErrorCode.CONTENT_FLAGGED) || e.is(ErrorCode.MODERATION_UNAVAILABLE)) showOptions(false);
        handleError(e);
    }

    /** Letting go: the page fades, the paper goes into its envelope and waits there for an answer. */
    private void letGo() {
        WindowCompat.getInsetsController(getWindow(), b.input).hide(WindowInsetsCompat.Type.ime());
        b.input.setCursorVisible(false);
        SharedPreferences p = getSharedPreferences(PREFS, MODE_PRIVATE);
        long today = LocalDate.now().toEpochDay();
        boolean seenToday = p.getLong(KEY_SEEN_DAY, -1) == today;
        p.edit().putLong(KEY_SEEN_DAY, today).apply();
        b.letting.with(b.seal);
        b.letting.take(onOptions && card != null ? card.getRoot() : b.paper, seenToday, () -> Haptics.click(this), () -> {
            b.lettingWait.setText(waits());
            b.lettingWait.setVisibility(View.VISIBLE);
            b.lettingWait.animate().alpha(1f).setDuration(300).start();
        });
        // The envelope draws the paper now; the rest of the page steps out behind it.
        b.seal.setVisibility(View.INVISIBLE);
        around(false);
        b.lettingWait.setAlpha(0f);
    }

    /** Everything around the paper and the seal goes, or is there again. The valley stays. */
    private void around(boolean there) {
        for (View v : new View[]{b.topBar, b.pages, b.moodStrip, b.sealSays, b.toolRow, b.glow, b.plate}) {
            if (v == b.plate && folded > 0f) continue;                // closed into the seal: there is nothing to see of it
            float to = !there ? 0f : v == b.glow ? .8f * heat : 1f;
            v.animate().cancel();
            v.animate().alpha(to).setDuration(there ? 220 : 180).withLayer().start();
        }
        b.dock.animate().translationZ(there ? 0f : -b.dock.getElevation()).setDuration(there ? 220 : 180).start();     // its shadow too
    }

    /** What there is to wait for: what's only mine nobody reads. */
    private int waits() {
        if (said != null) return R.string.voice_sending;
        return where == WhereRow.ME || where == WhereRow.LATER && !b.laterAll.isChecked() ? R.string.letters_closing : R.string.compose_checking;
    }

    private void hideWait() {
        b.lettingWait.animate().alpha(0f).setDuration(160).start();
    }

    private void handleError(ApiException e) {
        if (e.is(ErrorCode.CONTENT_FLAGGED)) {
            Haptics.reject(this);
            if (Moderation.isEmptyAfterCleaning(e)) {
                showNotice(false, R.string.mod_flagged_title, getString(R.string.compose_empty_after_clean), false);
            } else {
                showNotice(false, R.string.mod_flagged_title, getString(Moderation.reason(e)), true);
            }
        } else if (e.is(ErrorCode.MODERATION_UNAVAILABLE)) {
            showNotice(true, R.string.mod_unavailable_title, getString(R.string.mod_unavailable_body), false);
        } else if (said != null && e.httpStatus == 403) {         // its rules changed (or the yes never got there)
            if (me != null) me.voiceOk = 0;
            if (me != null) VoiceRules.before(this, me, () -> {
                me = SessionManager.get().cachedMe();
                say(getString(R.string.voice_now));
            });
        } else if (said != null && e.is(ErrorCode.RATE_LIMITED)) {
            say(getString(R.string.voice_enough));
        } else if (said != null && !e.isOffline() && (e.httpStatus == 503 || e.httpStatus == 422)) {
            say(getString(R.string.voice_not_sent));
        } else if (where == WhereRow.STRANGER && e.is(ErrorCode.VALIDATION_ERROR)) {
            say(getString(R.string.stranger_tomorrow));           // one a day: the only thing it can say no to here
        } else if (where == WhereRow.STRANGER && e.httpStatus == 403) {
            say(getString(R.string.stranger_stopped));
        } else if (where == WhereRow.LATER && e.is(ErrorCode.VALIDATION_ERROR)) {
            say(getString(R.string.later_full));
        } else {
            say(e.userMessage(this));
        }
    }

    /** Red (rejected) or amber (couldn't check) notice, above the paper. */
    private void showNotice(boolean soft, int title, String body, boolean guidelinesLink) {
        b.moderation.setBackgroundResource(soft ? R.drawable.bg_plate_amber : R.drawable.bg_plate_error);
        int tint = ContextCompat.getColor(this, soft ? R.color.amber : R.color.brick_text);
        b.modIcon.setImageResource(soft ? R.drawable.ic_shield : R.drawable.ic_alert);
        b.modIcon.setImageTintList(ColorStateList.valueOf(tint));
        b.modTitle.setText(title);
        b.modBody.setText(body);

        if (soft) {
            b.modAction.setVisibility(View.VISIBLE);
            b.modAction.setText(R.string.action_retry);
            b.modAction.setIconResource(R.drawable.ic_refresh);
            b.modAction.setOnClickListener(v -> release());
        } else if (guidelinesLink) {
            b.modAction.setVisibility(View.VISIBLE);
            b.modAction.setText(R.string.mod_review);
            b.modAction.setIconResource(R.drawable.ic_arrow_right);
            b.modAction.setOnClickListener(v -> openGuidelines());
        } else {
            b.modAction.setVisibility(View.GONE);
        }

        b.moderation.setAlpha(0f);
        b.moderation.setVisibility(View.VISIBLE);
        b.moderation.animate().alpha(1f).setDuration(200).start();
        b.scroll.post(() -> b.scroll.smoothScrollTo(0, 0));
    }

    private void hideNotice() {
        b.moderation.setVisibility(View.GONE);
    }

    private void setWorking(boolean on) {
        working = on;
        if (on) b.sealSays.setText(waits()); else sealWords();
        b.where.setEnabled(!on);
        b.laterAll.setEnabled(!on);
        for (int i = 0; i < b.laterFor.getChildCount(); i++) b.laterFor.getChildAt(i).setEnabled(!on);
        b.input.setEnabled(!on);
        b.allow.setEnabled(!on && !Moods.LISTEN.equals(mood));
        b.discard.setEnabled(!on);
        b.letterInput.setEnabled(!on);
        tools(!on);
        b.voiceRemove.setEnabled(!on);
        b.voiceHeard.setEnabled(!on);
        b.moodToggle.setEnabled(!on);
        b.gifRemove.setEnabled(!on);
        b.gifPreview.setEnabled(!on);
        b.addOption.setEnabled(!on);
        for (int i = 0; i < b.pollOptions.getChildCount(); i++) {
            LinearLayout row = (LinearLayout) b.pollOptions.getChildAt(i);
            row.getChildAt(0).setEnabled(!on);
            row.getChildAt(1).setEnabled(!on);
        }
        b.moods.setEnabled(!on);
        b.paperMood.setEnabled(!on);
        for (int i = 0; i < b.pollDuration.getChildCount(); i++) b.pollDuration.getChildAt(i).setEnabled(!on);
        if (!Motion.enabled()) b.paper.setAlpha(on ? 0.7f : 1f);
        updateButton();
    }

    // ── Leaving ──────────────────────────────────────────────────────────────

    /** Back: whatever was written is kept in Drafts (and resumes if they come straight back). */
    private void leave() {
        if (working) return;
        if (said != null) {
            leaveVoice();
            return;
        }
        handler.removeCallbacks(saveDraft);
        finished = true;
        draftId = drafts.save(userId, draftId, text(), b.allow.isChecked());
        if (draftId != null) {
            drafts.markLeft(userId, draftId);
            Say.ok(this, R.string.compose_saved_to_drafts);
        }
        close();
    }

    /** The × : nothing written → just close; otherwise keep it as a draft, or throw it away. */
    private void askToClose() {
        if (working) return;
        if (said != null) {
            leaveVoice();
            return;
        }
        if (text().trim().isEmpty()) {
            throwAway();
            return;
        }
        ConfessDialog.with(this)
                .quote(null, text())
                .title(R.string.compose_close_title)
                .body(R.string.compose_close_body)
                .primary(R.string.compose_close_keep, d -> {
                    d.dismiss();
                    leave();
                })
                .secondary(R.string.compose_leave_discard, this::throwAway)
                .show();
    }

    private void leaveVoice() {
        ConfessDialog.with(this).icon(R.drawable.ic_mic).title(R.string.voice_leave_title).body(R.string.voice_leave_body).danger()
                .primary(R.string.voice_leave, d -> {
                    d.dismiss();
                    throwAway();
                })
                .secondary(R.string.voice_stay, null)
                .show();
    }

    private void throwAway() {
        handler.removeCallbacks(saveDraft);
        finished = true;
        drafts.delete(userId, draftId);
        close();
    }

    private void openGuidelines() {
        startActivity(new Intent(this, GuidelinesActivity.class));
    }

    private void close() {
        finish();                                    // back into the button, or down (BaseActivity.makes)
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle out) {
        super.onSaveInstanceState(out);
        out.putString(STATE_DRAFT_ID, draftId);
        out.putBoolean(STATE_LETTER, b.letterToggle.isChecked());
        out.putBoolean(STATE_POLL, b.pollToggle.isChecked());
        out.putStringArrayList(STATE_CHOICES, rawChoices());
        out.putString(STATE_MOOD, mood);
        out.putInt(STATE_HOURS, hours);
        out.putInt(STATE_WHERE, where);
        if (said != null) {
            out.putString(STATE_VOICE, said.getAbsolutePath());
            out.putString(STATE_VOICE_WAVE, saidWave);
            out.putInt(STATE_VOICE_MS, saidMs);
        }
        out.putInt(STATE_MONTHS, months);
        out.putBoolean(STATE_LATER_ALL, b.laterAll.isChecked());
        if (gif != null) out.putString(STATE_GIF, in.mohammad.ramiz.confess.data.api.ApiClient.gson().toJson(gif));
    }

    @Override
    protected void onResume() {
        super.onResume();
        b.scene.refresh();                                    // another part of the day meanwhile
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (!finished) {
            handler.removeCallbacks(saveDraft);
            draftId = drafts.save(userId, draftId, text(), b.allow.isChecked());
        }
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacks(saveDraft);
        if (pending != null && !finished) pending.cancel();
        if (isFinishing()) dropVoice();
        super.onDestroy();
    }
}
