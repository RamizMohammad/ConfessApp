package in.mohammad.ramiz.confess.ui.entry;

import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.snackbar.Snackbar;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Haptics;
import in.mohammad.ramiz.confess.data.model.Author;
import in.mohammad.ramiz.confess.data.model.Post;
import in.mohammad.ramiz.confess.databinding.ActivityWelcomeBinding;
import in.mohammad.ramiz.confess.databinding.SheetWelcomePeekBinding;
import in.mohammad.ramiz.confess.ui.base.BaseActivity;
import in.mohammad.ramiz.confess.ui.components.AuraAvatarView;
import in.mohammad.ramiz.confess.ui.components.AvatarGallery;
import in.mohammad.ramiz.confess.ui.components.ConfessSheet;
import in.mohammad.ramiz.confess.ui.components.DuskView;
import in.mohammad.ramiz.confess.ui.components.Note;
import in.mohammad.ramiz.confess.ui.components.SealOpening;
import in.mohammad.ramiz.confess.ui.feed.FeedState;
import in.mohammad.ramiz.confess.ui.feed.PostAdapter;
import in.mohammad.ramiz.confess.ui.feed.PostCardBinder;
import in.mohammad.ramiz.confess.ui.onboarding.JoinFlow;
import in.mohammad.ramiz.confess.ui.util.Motion;

/**
 * Welcome, and everything until someone is in. The evening ({@link DuskView}) is the same one the
 * splash landed in, and it goes on behind signing in and joining ({@link JoinFlow}), so this one page
 * holds it all.
 *
 * Both buttons open the sign-in sheet; the server decides whether this Google account is new (joining
 * starts here) or known (the app opens). Tapping the two notes opens a look inside: ten made-up
 * confessions, drawn with the real feed cards. Felt / respond there just say "join to…".
 */
public class WelcomeActivity extends BaseActivity implements SignInSheet.Host, JoinFlow.Host {

    /** The two samples on the notes, back and front. */
    private static final int BACK = 1, FRONT = 2;

    private ActivityWelcomeBinding b;
    private JoinFlow join;
    /** The notes are still on their way onto the evening. */
    private boolean dealing;
    private final OnBackPressedCallback backInJoining = new OnBackPressedCallback(false) {
        @Override public void handleOnBackPressed() {
            join.back();
        }
    };

    @Override
    protected boolean requiresSession() {
        return false;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        b = ActivityWelcomeBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());
        b.dusk.set(DuskView.WELCOME);
        join = new JoinFlow(this, b, this);
        getOnBackPressedDispatcher().addCallback(this, backInJoining);
        int side = b.welcome.getPaddingLeft();
        ViewCompat.setOnApplyWindowInsetsListener(b.root, (v, all) -> {
            Insets bars = all.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            b.welcome.setPadding(side + bars.left, bars.top, side + bars.right, bars.bottom);
            b.stepBar.setTranslationY(bars.top);
            join.insets(bars.top, bars.bottom, all.getInsets(WindowInsetsCompat.Type.ime()).bottom);
            return all;
        });

        notes();
        b.join.setOnClickListener(v -> signIn());
        b.haveAccount.setOnClickListener(v -> signIn());
        if (join.restore(savedInstanceState)) {
            backInJoining.setEnabled(true);
            b.welcome.setVisibility(View.INVISIBLE);
        } else if (savedInstanceState == null) {
            SealOpening opening = SealOpening.take(this);
            if (opening != null) opening.sun(b.dusk, DuskView.WELCOME, null, () -> { });
            animateIn(opening == null ? 120 : 520);           // the splash's seal is the sun first
        }
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle out) {
        super.onSaveInstanceState(out);
        join.save(out);
    }

    @Override
    protected void onDestroy() {
        if (join != null) join.destroy();
        super.onDestroy();
    }

    // ── Signing in, joining ──────────────────────────────────────────────────

    /** The evening leans in while the sheet is open. */
    private void signIn() {
        if (join.active() || getSupportFragmentManager().isStateSaved()) return;
        b.dusk.go(DuskView.SIGN_IN);
        SignInSheet.show(getSupportFragmentManager());
    }

    @Override
    public void signInClosed() {
        if (!join.active()) b.dusk.go(DuskView.WELCOME);
    }

    /** A Google account we don't know yet. */
    @Override
    public void startJoining() {
        backInJoining.setEnabled(true);
        b.welcome.animate().cancel();
        b.welcome.animate().alpha(0f).setDuration(200).withEndAction(() -> b.welcome.setVisibility(View.INVISIBLE)).start();
        join.start();
    }

    @Override
    public void leftJoining() {
        backInJoining.setEnabled(false);
        b.dusk.go(DuskView.WELCOME);
        b.welcome.animate().cancel();
        b.welcome.setAlpha(1f);
        b.welcome.setVisibility(View.VISIBLE);
        animateIn(160);
    }

    // ── The two notes ────────────────────────────────────────────────────────

    private void notes() {
        note(BACK, b.noteBackText, b.noteBackFace, b.noteBackName);
        note(FRONT, b.noteFrontText, b.noteFrontFace, b.noteFrontName);
        View.OnClickListener look = v -> {
            Haptics.click(this);
            openPeek(v == b.noteBack ? BACK : FRONT);
        };
        b.noteBack.setOnClickListener(look);
        b.noteFront.setOnClickListener(look);
        b.notes.addOnLayoutChangeListener((v, l, t, r, bt, ol, ot, or, ob) -> {
            if (bt - t != ob - ot) v.post(() -> room(v.getHeight()));
        });
        lay(b.noteBack, 26, -8, 5f);
        lay(b.noteFront, -4, 42, -3f);
    }

    private void note(int sample, @NonNull TextView text, @NonNull AuraAvatarView face, @NonNull TextView name) {
        text.setText(getResources().getStringArray(R.array.demo_texts)[sample]);
        name.setText(getResources().getStringArray(R.array.demo_aliases)[sample]);
        face.setAvatar(AvatarGallery.spec(sample * 5));       // the same face it has inside
    }

    private void lay(@NonNull View note, int x, int y, float turn) {
        note.setTranslationX(dp(x));
        note.setTranslationY(dp(y));
        note.setRotation(turn);
    }

    /** A short screen or large words: one note, or none. */
    private void room(int high) {
        b.noteBack.setVisibility(high >= b.noteFront.getHeight() + dp(48) ? View.VISIBLE : View.GONE);
        if (dealing) deal(b.noteFront, 380);
        else b.noteFront.setTranslationY(dp(b.noteBack.getVisibility() == View.GONE ? 4 : 42));
        b.noteFront.setVisibility(high >= b.noteFront.getHeight() ? View.VISIBLE : View.INVISIBLE);
    }

    // ── A glimpse inside ──────────────────────────────────────────────────

    /** The sample feed, opened at the note that was tapped. */
    private void openPeek(int sample) {
        BottomSheetDialog d = new ConfessSheet(this);
        SheetWelcomePeekBinding s = SheetWelcomePeekBinding.inflate(getLayoutInflater());
        ViewGroup.LayoutParams lp = s.list.getLayoutParams();
        lp.height = Math.round(getResources().getDisplayMetrics().heightPixels * 0.58f);
        s.list.setLayoutParams(lp);

        PostCardBinder.Listener nudge = new PostCardBinder.Listener() {
            @Override public void onOpen(@NonNull Post post, boolean toResponses) { say(s); }
            @Override public void onFelt(@NonNull Post post) { say(s); }
            @Override public void onReact(@NonNull Post post, @NonNull String reaction) { say(s); }
            @Override public void onMore(@NonNull Post post, @NonNull View anchor) { say(s); }
        };
        PostAdapter adapter = new PostAdapter(nudge, () -> { });
        LinearLayoutManager layout = new LinearLayoutManager(this);
        s.list.setLayoutManager(layout);
        s.list.setAdapter(adapter);
        adapter.submit(samples(), FeedState.Footer.END, () -> layout.scrollToPositionWithOffset(sample, 0));

        s.join.setOnClickListener(v -> {
            d.dismiss();
            signIn();
        });
        d.setContentView(s.getRoot());
        d.getBehavior().setState(BottomSheetBehavior.STATE_EXPANDED);
        d.getBehavior().setSkipCollapsed(true);
        d.show();
    }

    private void say(@NonNull SheetWelcomePeekBinding s) {
        Note.tell(s.root, R.string.welcome_peek_nudge, Snackbar.LENGTH_SHORT)
                .setAction(R.string.welcome_join, v -> signIn())
                .show();
    }

    /** Ten made-up confessions with believable reactions, newest first. */
    @NonNull
    private List<Post> samples() {
        String[] texts = getResources().getStringArray(R.array.demo_texts);
        String[] aliases = getResources().getStringArray(R.array.demo_aliases);
        String[] moods = getResources().getStringArray(R.array.demo_moods);
        int[] minutesAgo = {4, 18, 42, 75, 130, 190, 260, 400, 610, 900};
        int[] felt = {38, 112, 241, 57, 304, 23, 86, 167, 92, 211};
        int[] hugs = {6, 31, 64, 19, 12, 4, 27, 58, 9, 40};
        int[] responses = {7, 0, 19, 12, 25, 9, 14, 0, 6, 17};
        List<Post> out = new ArrayList<>();
        OffsetDateTime now = OffsetDateTime.now();
        for (int i = 0; i < texts.length; i++) {
            Post p = new Post();
            p.postId = "sample-" + i;
            p.author = new Author();
            p.author.alias = aliases[i % aliases.length];
            p.author.avatar = AvatarGallery.spec(i * 5);   // sample faces
            p.text = texts[i];
            String mood = i < moods.length ? moods[i] : "";
            p.mood = mood.isEmpty() ? null : mood;
            p.commentsEnabled = !"listen".equals(p.mood);
            p.commentCount = p.commentsEnabled ? responses[i % responses.length] : 0;
            Map<String, Integer> reactions = new HashMap<>();
            reactions.put("felt", felt[i % felt.length]);
            reactions.put("hug", hugs[i % hugs.length]);
            p.reactions = reactions;
            p.likeCount = felt[i % felt.length] + hugs[i % hugs.length];
            p.createdAt = now.minusMinutes(minutesAgo[i % minutesAgo.length]).toString();
            if (i == 7) p.letterTo = getString(R.string.welcome_sample_letter_to);   // an unsent letter
            out.add(p);
        }
        return out;
    }

    /** The words come up one after another, then the notes are dealt onto the evening. */
    private void animateIn(long from) {
        if (!Motion.enabled()) return;
        View[] seq = {b.wordmark, b.headline1, b.headline2, b.sub, b.join, b.haveAccount};
        for (int i = 0; i < seq.length; i++) {
            View v = seq[i];
            v.animate().cancel();
            v.setAlpha(0f);
            v.setTranslationY(dp(18));
            v.animate().alpha(1f).translationY(0f).setStartDelay(from + 60L * i).setDuration(420).setInterpolator(Motion.ARRIVE).start();
        }
        dealing = true;
        deal(b.noteBack, from + 260);
        deal(b.noteFront, from + 380);
    }

    private void deal(@NonNull View note, long after) {
        note.animate().cancel();
        boolean back = note == b.noteBack;
        lay(note, 60, 130, 14f);
        note.setScaleX(.7f);
        note.setScaleY(.7f);
        note.setAlpha(0f);
        note.animate().translationX(dp(back ? 26 : -4)).translationY(dp(back ? -8 : b.noteBack.getVisibility() == View.GONE ? 4 : 42))
                .rotation(back ? 5f : -3f).scaleX(1f).scaleY(1f).alpha(1f)
                .setStartDelay(after).setDuration(600).setInterpolator(Motion.ARRIVE)
                .withEndAction(back ? null : () -> dealing = false).start();
    }

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
