package in.mohammad.ramiz.confess.ui.feed;

import android.content.Context;
import android.content.res.ColorStateList;
import android.view.LayoutInflater;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Formats;
import in.mohammad.ramiz.confess.core.Haptics;
import in.mohammad.ramiz.confess.data.model.Poll;
import in.mohammad.ramiz.confess.data.model.Post;
import in.mohammad.ramiz.confess.databinding.ItemConfessionCardBinding;
import in.mohammad.ramiz.confess.databinding.ItemPollOptionBinding;
import in.mohammad.ramiz.confess.ui.util.Motion;

/**
 * Fills a confession row (item_confession_card) from a {@link Post}.
 * Shared by the feed, profiles, "my letters", bursts and the confession's own page, so they always look
 * alike: the page only moves the same row up when you open it.
 */
public final class PostCardBinder {

    public interface Listener {
        void onOpen(@NonNull Post post, boolean toResponses);

        /** The same, with the row it was tapped on: a screen that can lets it move up into its page. */
        default void onOpenFrom(@NonNull Post post, boolean toResponses, @NonNull ItemConfessionCardBinding row) {
            onOpen(post, toResponses);
        }

        void onFelt(@NonNull Post post);

        /** Tapped a poll choice (only offered before voting, while it's open). */
        default void onVote(@NonNull Post post, int option) { }

        /** Picked from the long-press reaction bar (felt · hug · same · strength · tears). */
        default void onReact(@NonNull Post post, @NonNull String reaction) { }

        void onMore(@NonNull Post post, @NonNull View anchor);

        /** Tapped the writer's aura or alias. Screens that can't open profiles ignore it. */
        default void onAuthor(@NonNull Post post) { }

        /** "Add to story": the story editor opens with this confession on it as a card. */
        default void onAddToStory(@NonNull Post post, @NonNull View from) {
            in.mohammad.ramiz.confess.ui.nav.Nav.addToStory(from.getContext(), post.postId);
        }
    }

    private PostCardBinder() { }

    public static void bind(@NonNull ItemConfessionCardBinding b, @NonNull Post post, @NonNull Listener l) {
        Context ctx = b.getRoot().getContext();
        String alias = post.author != null && post.author.alias != null ? post.author.alias : "";

        b.avatar.setAvatar(post.author != null ? post.author.avatar : null);
        b.avatar.setStoryAlias(alias);
        b.alias.setText(alias);
        String when = Formats.relative(post.createdAt);
        b.time.setText(post.isMine ? ctx.getString(R.string.feed_time_you, when) : when);
        // @alias → a link to that profile (taps elsewhere on the text still reach the card).
        b.text.setText(in.mohammad.ramiz.confess.ui.components.Mentions.linkify(ctx, post.text == null ? "" : post.text.trim()));
        in.mohammad.ramiz.confess.ui.components.Mentions.clickable(b.text);
        CardText.apply(b.text);                         // the reader's size, spacing and font
        b.text.setMaxLines(post.gif != null ? 2 : 6);   // with a GIF: two lines, the GIF does the rest
        b.text.setEllipsize(android.text.TextUtils.TruncateAt.END);
        bindMood(b, post);
        bindLetter(b, post);
        bindPoll(b, post, l);
        bindGif(b, post);
        bindResponses(b, post);
        b.responses.setText(post.commentCount > 0 ? Formats.count(post.commentCount) : "");
        bindFelt(b, post, false);

        b.card.setContentDescription(ctx.getString(R.string.cd_card, alias, when));
        in.mohammad.ramiz.confess.ui.theme.ThemeUi.ornament(b.ornament);                     // live theme's ornament (or none)
        // What moves into the confession's page (Nav.post): the same names there.
        b.head.setTransitionName(post.postId == null ? null : "head:" + post.postId);
        b.textFrame.setTransitionName(post.postId == null ? null : "words:" + post.postId);
        bindSensitive(b, post);
        ConfessionTranslator.bind(b, post);              // "Translate" when it's in another language
        bindScore(b, post);
        bindTaps(b, post, l, true);
        b.responses.setOnClickListener(v -> l.onOpenFrom(post, true, b));
        b.felt.setOnClickListener(v -> {
            if (Reactions.mine(post) == null) FeltEffect.play(b, post, Reactions.FELT, false);
            l.onFelt(post);
        });
        ReactionPicker.attach(b.felt, () -> Reactions.mine(post), r -> {
            l.onReact(post, r);
            if (!r.equals(Reactions.mine(post))) FeltEffect.play(b, post, r, false);
        });
        // Mine: the menu only deletes → bin icon. Theirs: report → flag icon.
        b.more.setIconResource(post.isMine ? R.drawable.ic_trash : R.drawable.ic_flag);
        b.more.setContentDescription(ctx.getString(post.isMine ? R.string.cd_delete_menu : R.string.cd_report_menu));
        b.more.setOnClickListener(v -> l.onMore(post, v));
        // Add to story: not for a burst stack (it stands for several) or a sensitive one that isn't mine
        boolean shareable = post.postId != null && post.burst == null && (!post.sensitive || post.isMine);
        b.storyAdd.setVisibility(shareable ? View.VISIBLE : View.GONE);
        b.storyAdd.setOnClickListener(v -> {
            in.mohammad.ramiz.confess.core.Haptics.tick(ctx);
            l.onAddToStory(post, v);
        });
        View.OnClickListener author = v -> l.onAuthor(post);
        b.avatar.setOnClickListener(author);
        b.alias.setOnClickListener(author);
        b.avatar.setContentDescription(ctx.getString(R.string.cd_author, alias));
    }

    /**
     * On its own page: the whole text at the same size (so it only moves on the way there), no line and no
     * light of its own (the page has one), no menu (the top bar has it).
     */
    public static void bindDetail(@NonNull ItemConfessionCardBinding b, @NonNull Post post, @NonNull Listener l) {
        bind(b, post, l);
        b.card.setLine(false);
        b.card.setLight(0, 0f);
        b.card.setForeground(null);
        b.text.setMaxLines(Integer.MAX_VALUE);
        b.text.setEllipsize(null);
        b.text.setTextIsSelectable(false);           // double-tap = feel it, not "select text"; long-press copies
        b.more.setVisibility(View.GONE);
        bindTaps(b, post, l, false);
    }

    // ── Taps on the card ─────────────────────────────────────────────────────

    /**
     * One tap opens the confession (feed) or does nothing (detail); two quick taps feel it
     * with the feeling shown over the words; a long press copies the text. Done on the click listener (not a
     * touch listener) so the row keeps its press and TalkBack still works.
     */
    private static void bindTaps(@NonNull ItemConfessionCardBinding b, @NonNull Post post,
                                 @NonNull Listener l, boolean opens) {
        long window = android.view.ViewConfiguration.getDoubleTapTimeout();
        b.card.setClickable(true);
        b.card.setFocusable(true);
        b.card.setOnClickListener(v -> {
            Runnable pending = (Runnable) v.getTag(R.id.tag_single_tap);
            if (pending != null) {                                    // second tap in time → double tap
                v.removeCallbacks(pending);
                v.setTag(R.id.tag_single_tap, null);
                doubleTap(b, post, l);
                return;
            }
            Runnable single = () -> {
                v.setTag(R.id.tag_single_tap, null);
                if (Sensitive.hidden(post)) {                         // first tap on a blurred one reads it
                    reveal(b, post);
                    return;
                }
                if (opens) l.onOpenFrom(post, false, b);
            };
            v.setTag(R.id.tag_single_tap, single);
            v.postDelayed(single, window);
        });
        b.card.setOnLongClickListener(v -> {
            copy(v.getContext(), post.text);
            return true;
        });
    }

    /** Double tap = ❤️ (never takes a reaction back, like every app people know). */
    private static void doubleTap(@NonNull ItemConfessionCardBinding b, @NonNull Post post, @NonNull Listener l) {
        String mine = Reactions.mine(post);
        if (mine == null) l.onFelt(post);                             // the screen ticks
        else Haptics.tick(b.getRoot().getContext());
        FeltEffect.play(b, post, mine != null ? mine : Reactions.FELT, true);
    }

    private static void copy(@NonNull Context ctx, @androidx.annotation.Nullable String text) {
        if (text == null || text.trim().isEmpty()) return;
        android.content.ClipboardManager cm =
                (android.content.ClipboardManager) ctx.getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm == null) return;
        cm.setPrimaryClip(android.content.ClipData.newPlainText("confession", text.trim()));
        Haptics.tick(ctx);
        // Android 13+ shows its own "copied" chip; earlier versions get a toast.
        if (android.os.Build.VERSION.SDK_INT < 33) {
            android.widget.Toast.makeText(ctx, R.string.copied, android.widget.Toast.LENGTH_SHORT).show();
        }
    }

    // ── Mood, unsent letter, poll ────────────────────────────────────────────

    private static void bindMood(@NonNull ItemConfessionCardBinding b, @NonNull Post post) {
        boolean letter = post.letterTo != null && !post.letterTo.trim().isEmpty();
        if (Moods.known(post.mood)) {
            b.card.setLight(in.mohammad.ramiz.confess.ui.components.PageLightView.moodColor(post.mood), PostRowView.MOOD);
        } else {
            b.card.setLight(letter ? R.color.light_ember : 0, letter ? PostRowView.LETTER : 0f);
        }
        if (!Moods.known(post.mood)) {
            b.mood.setVisibility(View.GONE);
            return;
        }
        Context ctx = b.getRoot().getContext();
        b.mood.setText(Moods.label(post.mood));
        b.mood.setTextColor(ContextCompat.getColor(ctx, in.mohammad.ramiz.confess.ui.components.PageLightView.moodText(post.mood)));
        b.mood.setVisibility(View.VISIBLE);
    }

    private static void bindLetter(@NonNull ItemConfessionCardBinding b, @NonNull Post post) {
        boolean letter = post.letterTo != null && !post.letterTo.trim().isEmpty();
        b.letterTo.setVisibility(letter ? View.VISIBLE : View.GONE);
        // The words sit closer under "To my dad" than under the writer.
        int top = Math.round((letter ? 4 : 14) * b.getRoot().getResources().getDisplayMetrics().density);
        android.view.ViewGroup.MarginLayoutParams lp = (android.view.ViewGroup.MarginLayoutParams) b.textFrame.getLayoutParams();
        if (lp.topMargin != top) {
            lp.topMargin = top;
            b.textFrame.setLayoutParams(lp);
        }
        if (letter) b.letterTo.setText(b.getRoot().getContext().getString(R.string.letter_to, post.letterTo.trim()));
    }

    private static void bindPoll(@NonNull ItemConfessionCardBinding b, @NonNull Post post, @NonNull Listener l) {
        Poll poll = post.poll;
        if (poll == null || poll.options == null || poll.options.isEmpty()) {
            b.poll.setVisibility(View.GONE);
            b.pollOptions.removeAllViews();
            b.poll.setTag(null);
            return;
        }
        Context ctx = b.getRoot().getContext();
        b.poll.setVisibility(View.VISIBLE);
        boolean results = poll.resultsVisible();
        String sig = post.postId + "|" + poll.signature();
        boolean animate = results && !sig.equals(b.poll.getTag())
                && b.poll.getTag() != null && String.valueOf(b.poll.getTag()).startsWith(post.postId + "|");   // just voted
        b.poll.setTag(sig);

        int total = Math.max(0, poll.totalVotes);
        LayoutInflater inf = LayoutInflater.from(ctx);
        int n = poll.options.size();
        while (b.pollOptions.getChildCount() > n) b.pollOptions.removeViewAt(b.pollOptions.getChildCount() - 1);
        for (int i = 0; i < n; i++) {
            Poll.Option o = poll.options.get(i);
            ItemPollOptionBinding r;
            if (i < b.pollOptions.getChildCount()) {
                r = ItemPollOptionBinding.bind(b.pollOptions.getChildAt(i));
            } else {
                r = ItemPollOptionBinding.inflate(inf, b.pollOptions, false);
                b.pollOptions.addView(r.getRoot());
            }
            r.label.setText(o.text);
            r.row.animate().cancel();
            r.row.setAlpha(1f);
            int index = i;
            boolean mine = poll.myVote != null && poll.myVote == i;
            r.tick.setVisibility(mine ? View.VISIBLE : View.GONE);
            if (results) {
                int votes = o.votes == null ? 0 : o.votes;
                float share = total > 0 ? votes / (float) total : 0f;
                int pct = Math.round(share * 100);
                r.pct.setVisibility(View.VISIBLE);
                r.pct.setText(pct + "%");
                r.pct.setTextColor(ContextCompat.getColor(ctx, mine ? R.color.text_primary : R.color.text_secondary));
                r.bar.setShare(share, mine, animate, 40L * i);
                if (animate && mine) Motion.pop(r.tick);
                r.row.setOnClickListener(null);
                r.row.setClickable(false);
                r.row.setContentDescription(ctx.getString(R.string.cd_poll_result, o.text, pct));
            } else {
                r.pct.setVisibility(View.GONE);
                r.bar.setShare(0f, false, false, 0);
                r.row.setContentDescription(ctx.getString(R.string.cd_poll_option, o.text, i + 1, n));
                r.row.setOnClickListener(v -> {
                    Haptics.tick(ctx);
                    voted(b, sig, index);
                    l.onVote(post, index);
                });
            }
        }

        String votes = ctx.getResources().getQuantityString(R.plurals.poll_votes, total, Formats.count(total));
        if (poll.closed) {
            b.pollMeta.setText(ctx.getString(R.string.poll_line, ctx.getString(R.string.poll_final), votes));
        } else {
            String left = timeLeft(ctx, poll.closesAt);
            String first = results ? votes : ctx.getString(R.string.poll_vote_to_see);
            b.pollMeta.setText(left.isEmpty() ? first : ctx.getString(R.string.poll_line, first, left));
        }
    }

    /**
     * Tapped a choice: it's ticked at once and the others step back until the results come. If they
     * don't (no internet), the choices come back as they were so it can be tried again.
     */
    private static void voted(@NonNull ItemConfessionCardBinding b, @NonNull String sig, int index) {
        for (int i = 0; i < b.pollOptions.getChildCount(); i++) {
            View row = b.pollOptions.getChildAt(i);
            row.setClickable(false);
            if (i == index) {
                View tick = row.findViewById(R.id.tick);
                tick.setVisibility(View.VISIBLE);
                Motion.pop(tick);
            } else {
                row.animate().alpha(.5f).setDuration(Motion.SMALL).start();
            }
        }
        b.poll.postDelayed(() -> {
            if (!sig.equals(b.poll.getTag())) return;                 // voted, or the row shows another one
            for (int i = 0; i < b.pollOptions.getChildCount(); i++) {
                View row = b.pollOptions.getChildAt(i);
                row.setClickable(true);
                row.animate().alpha(1f).setDuration(Motion.SMALL).start();
                row.findViewById(R.id.tick).setVisibility(View.GONE);
            }
        }, 8000);
    }

    private static String timeLeft(@NonNull Context ctx, @androidx.annotation.Nullable String iso) {
        if (iso == null) return "";
        try {
            long mins = java.time.Duration.between(java.time.OffsetDateTime.now(),
                    java.time.OffsetDateTime.parse(iso)).toMinutes();
            if (mins <= 0) return ctx.getString(R.string.poll_left_soon);
            long hours = mins / 60;
            if (hours >= 48) return ctx.getString(R.string.poll_left_days, (int) (hours / 24));
            if (hours >= 24) return ctx.getString(R.string.poll_left_day);
            if (hours >= 1) return ctx.getString(R.string.poll_left_hours, (int) hours);
            return ctx.getString(R.string.poll_left_soon);
        } catch (Exception e) {
            return "";
        }
    }

    /** For DiffUtil: anything about mood / letter / poll that the card shows. */
    public static String extrasSignature(@NonNull Post p) {
        return p.mood + "|" + p.letterTo + "|" + (p.poll == null ? "" : p.poll.signature()) + "|" + p.sensitive;
    }

    // ── Score ────────────────────────────────────────────────────────────────

    /** Blur threshold the server uses (SENSITIVE_THRESHOLD) — for the colour and the explanation. */
    private static final int SCORE_BLUR = 85;

    /** The sensitivity score beside the flag: green under 60, amber to 84, red from 85 (blurred). */
    private static void bindScore(@NonNull ItemConfessionCardBinding b, @NonNull Post post) {
        Integer s = post.riskScore;
        if (s == null) {
            b.score.setVisibility(View.GONE);
            return;
        }
        Context ctx = b.getRoot().getContext();
        int color = androidx.core.content.ContextCompat.getColor(ctx,
                s >= SCORE_BLUR ? R.color.brick : s >= 60 ? R.color.amber : R.color.sage);
        float d = ctx.getResources().getDisplayMetrics().density;
        b.score.setText(String.valueOf(s));
        b.score.setTextColor(color);
        b.score.setCompoundDrawableTintList(android.content.res.ColorStateList.valueOf(color));
        android.graphics.drawable.Drawable[] ds = b.score.getCompoundDrawablesRelative();
        if (ds[0] != null) {
            int px = Math.round(14 * d);
            ds[0].setBounds(0, 0, px, px);
            b.score.setCompoundDrawablesRelative(ds[0], null, null, null);
        }
        String what = ctx.getString(s >= SCORE_BLUR ? R.string.score_explain_blurred : R.string.score_explain, s, SCORE_BLUR);
        b.score.setContentDescription(ctx.getString(R.string.cd_score, s));
        b.score.setTooltipText(what);
        b.score.setOnClickListener(v -> android.widget.Toast.makeText(ctx, what, android.widget.Toast.LENGTH_LONG).show());
        b.score.setVisibility(View.VISIBLE);
    }

    // ── GIF ──────────────────────────────────────────────────────────────────

    /** GIF confession: the GIPHY GIF under the words, in its own shape (very tall ones are cropped). */
    private static void bindGif(@NonNull ItemConfessionCardBinding b, @NonNull Post post) {
        boolean has = post.gif != null && post.gif.id != null;
        b.gif.setVisibility(has ? View.VISIBLE : View.GONE);
        in.mohammad.ramiz.confess.ui.gif.GifViews.show(b.gif, has ? post.gif : null, false);
    }

    // ── Sensitive ────────────────────────────────────────────────────────────

    /**
     * Sensitive (scored high by moderation): the words, the letter line and the poll are blurred
     * under a "Sensitive, tap to read" pill until tapped. My own: clear, with a note.
     */
    private static void bindSensitive(@NonNull ItemConfessionCardBinding b, @NonNull Post post) {
        Context ctx = b.getRoot().getContext();
        boolean hide = Sensitive.hidden(post);
        float r = hide ? Sensitive.BLUR_DP * ctx.getResources().getDisplayMetrics().density : 0f;
        Sensitive.blur(b.text, r);
        Sensitive.blur(b.letterTo, r);
        Sensitive.blur(b.gif, r);
        Sensitive.blur(b.poll, r);
        b.poll.setEnabled(!hide);
        for (int i = 0; i < b.pollOptions.getChildCount(); i++) b.pollOptions.getChildAt(i).setEnabled(!hide);
        b.text.setMinHeight(hide ? Math.round(56 * ctx.getResources().getDisplayMetrics().density) : 0);  // room for the pill
        b.sensitive.setVisibility(hide ? View.VISIBLE : View.GONE);
        b.sensitive.setOnClickListener(hide ? v -> reveal(b, post) : null);
        b.sensitiveNote.setVisibility(post.sensitive && post.isMine ? View.VISIBLE : View.GONE);
        b.text.setContentDescription(hide ? ctx.getString(R.string.cd_sensitive) : null);
    }

    private static void reveal(@NonNull ItemConfessionCardBinding b, @NonNull Post post) {
        Context ctx = b.getRoot().getContext();
        Sensitive.reveal(post);
        Haptics.tick(ctx);
        b.sensitive.animate().alpha(0f).setDuration(Motion.SMALL).withEndAction(() -> {
            b.sensitive.setVisibility(View.GONE);
            b.sensitive.setAlpha(1f);
        }).start();
        Sensitive.unblur(new View[]{b.text, b.letterTo, b.poll, b.gif}, Sensitive.BLUR_DP * ctx.getResources().getDisplayMetrics().density);
        b.poll.setEnabled(true);
        for (int i = 0; i < b.pollOptions.getChildCount(); i++) b.pollOptions.getChildAt(i).setEnabled(true);
        b.text.setContentDescription(null);
    }

    /** Responses closed → the bubble is struck through (no "comments closed" label). */
    private static void bindResponses(@NonNull ItemConfessionCardBinding b, @NonNull Post post) {
        Context ctx = b.getRoot().getContext();
        b.responses.setIconResource(post.commentsEnabled ? R.drawable.ic_message : R.drawable.ic_message_off);
        b.responses.setContentDescription(ctx.getString(post.commentsEnabled ? R.string.cd_responses
                : R.string.cd_responses_closed));
    }

    /**
     * Only the felt button — used for the quick in-place update after a tap.
     *   none  → outline heart · "12"
     *   ❤️    → amber filled heart · "13"
     *   other → that emoji (no heart) · "🫂 13"
     * Other people's non-heart reactions show as small emoji before the count.
     */
    public static void bindFelt(@NonNull ItemConfessionCardBinding b, @NonNull Post post, boolean animate) {
        Context ctx = b.getRoot().getContext();
        String mine = Reactions.mine(post);
        int color = mine != null ? ContextCompat.getColor(ctx, R.color.amber) : ContextCompat.getColor(ctx, R.color.text_secondary);
        if (mine == null || Reactions.FELT.equals(mine)) {
            b.felt.setIconResource(mine != null ? R.drawable.ic_heart_filled : R.drawable.ic_heart);
            b.felt.setIconTint(ColorStateList.valueOf(color));
        } else {
            b.felt.setIcon(null);                                   // the emoji leads instead
        }
        b.felt.setTextColor(color);
        String emoji = Reactions.summary(post, 3);
        String count = post.likeCount > 0 ? Formats.count(post.likeCount) : "";
        b.felt.setText(emoji.isEmpty() ? count : (count.isEmpty() ? emoji : emoji + " " + count));
        b.felt.setContentDescription((mine != null
                ? ctx.getString(R.string.cd_reacted, ctx.getString(Reactions.label(mine)))
                : ctx.getString(R.string.cd_felt))
                + (post.likeCount > 0 ? ", " + post.likeCount : "") + ". " + ctx.getString(R.string.cd_react_hint));
        b.felt.animate().cancel();
        b.felt.setAlpha(1f);
        b.felt.setScaleX(1f);
        b.felt.setScaleY(1f);
        if (!animate || mine == null || !Motion.enabled()) return;
        if (FeltEffect.heavy(post)) {                               // comes up slowly, nothing jumps
            b.felt.setAlpha(.25f);
            b.felt.animate().alpha(1f).setDuration(900).setInterpolator(Motion.arrive()).start();
        } else {
            b.felt.setPivotX(b.felt.getPaddingStart() + b.felt.getIconSize() / 2f);
            b.felt.setPivotY(b.felt.getHeight() / 2f);
            Motion.pop(b.felt);
        }
    }
}
