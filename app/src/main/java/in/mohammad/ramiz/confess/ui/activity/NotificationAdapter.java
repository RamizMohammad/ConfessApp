package in.mohammad.ramiz.confess.ui.activity;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.Drawable;
import android.text.Html;
import android.text.Spannable;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;
import androidx.viewbinding.ViewBinding;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Formats;
import in.mohammad.ramiz.confess.data.model.Author;
import in.mohammad.ramiz.confess.data.model.Notification;
import in.mohammad.ramiz.confess.databinding.ItemNotifAskBinding;
import in.mohammad.ramiz.confess.databinding.ItemNotifEndBinding;
import in.mohammad.ramiz.confess.databinding.ItemNotifLoadingBinding;
import in.mohammad.ramiz.confess.databinding.ItemNotifWordsBinding;
import in.mohammad.ramiz.confess.databinding.ItemNotificationBinding;
import in.mohammad.ramiz.confess.databinding.ItemNotificationSectionBinding;
import in.mohammad.ramiz.confess.ui.components.AuraAvatarView;
import in.mohammad.ramiz.confess.ui.components.Mentions;
import in.mohammad.ramiz.confess.ui.util.Motion;
import in.mohammad.ramiz.confess.ui.util.SimpleTextWatcher;

/**
 * The whole page as one list: the city, the filters, then Today / This week / Earlier, or what there is to
 * say when nothing is there. What's open in a row (everybody's faces, an answer being written) is kept here,
 * so it survives the list being drawn again.
 */
final class NotificationAdapter extends ListAdapter<NotificationAdapter.Row, NotificationAdapter.Holder> {

    interface Listener {
        void onOpen(@NonNull NotificationsViewModel.Echo e);

        void onPerson(@NonNull String alias);

        void onAnswer(@NonNull NotificationsViewModel.Echo e, @NonNull String text);

        void onFollow(@NonNull NotificationsViewModel.Echo e, boolean on);

        /** Its faces were opened: that's seeing it. */
        void onLooked(@NonNull NotificationsViewModel.Echo e);

        void onGuidelines();

        void onTurnOn();

        void onRetryMore();
    }

    /** What the page says instead of rows. */
    static final class Words {
        @StringRes final int title, body, action;
        final boolean main;
        final Runnable run;

        Words(@StringRes int title, @StringRes int body, @StringRes int action, boolean main, @NonNull Runnable run) {
            this.title = title;
            this.body = body;
            this.action = action;
            this.main = main;
            this.run = run;
        }
    }

    private static final int T_CITY = 0, T_FILTERS = 1, T_ASK = 2, T_SECTION = 3, T_ECHO = 4, T_LOADING = 5, T_WORDS = 6, T_END = 7;
    /** Six faces in a line, four lines at most. */
    private static final int LINE = 6, CROWD = 24;
    private static final int RAISED = 0xFF1E1C26, OLD_PAPER = 0xFFCFC8BD, OLD_LINE = 0xFFB9B4C0;

    static final class Row {
        final int type;
        @NonNull final String key, look;
        @Nullable NotificationsViewModel.Echo echo;
        @Nullable Words words;
        @Nullable NotificationsViewModel.Footer footer;

        Row(int type, @NonNull String key, @NonNull String look) {
            this.type = type;
            this.key = key;
            this.look = look;
        }
    }

    private final Listener listener;
    private final View city, filters;
    private final Set<String> opened = new HashSet<>();
    private final Map<String, String> drafts = new HashMap<>();
    @Nullable private String writing, sending;
    /** "Mark all": the rows sink one after another. */
    private boolean sweep;
    private int swept;

    NotificationAdapter(@NonNull Listener listener, @NonNull View city, @NonNull View filters) {
        super(DIFF);
        this.listener = listener;
        this.city = city;
        this.filters = filters;
    }

    // ── What's in it ──────────────────────────────────────────────────────────

    void submit(@NonNull Context c, boolean withFilters, boolean ask, boolean loading, @Nullable Words words,
                @NonNull List<NotificationsViewModel.Echo> echoes, @NonNull NotificationsViewModel.Footer footer, @Nullable Runnable done) {
        List<Row> rows = new ArrayList<>();
        rows.add(new Row(T_CITY, "city", ""));
        if (withFilters) rows.add(new Row(T_FILTERS, "filters", ""));
        if (ask) rows.add(new Row(T_ASK, "ask", ""));
        if (loading) {
            rows.add(new Row(T_LOADING, "loading", ""));
        } else if (words != null) {
            Row r = new Row(T_WORDS, "words", words.title + "");
            r.words = words;
            rows.add(r);
        } else {
            LocalDate today = LocalDate.now();
            int current = 0;
            for (NotificationsViewModel.Echo e : echoes) {
                int section = section(e.first().createdAt, today);
                if (section != current) {
                    current = section;
                    rows.add(new Row(T_SECTION, "section" + section, c.getString(section)));
                }
                Row r = new Row(T_ECHO, e.key, e.look());
                r.echo = e;
                rows.add(r);
            }
            Row end = new Row(T_END, "end", footer.name());
            end.footer = footer;
            rows.add(end);
        }
        submitList(rows, done);
    }

    @StringRes
    private static int section(@Nullable String iso, @NonNull LocalDate today) {
        OffsetDateTime t = Formats.parse(iso);
        if (t == null) return R.string.notif_earlier;
        LocalDate d = t.atZoneSameInstant(ZoneId.systemDefault()).toLocalDate();
        return d.equals(today) ? R.string.notif_today : d.isAfter(today.minusDays(7)) ? R.string.notif_week : R.string.notif_earlier;
    }

    int positionOf(@NonNull String key) {
        for (int i = 0; i < getItemCount(); i++) if (getItem(i).type == T_ECHO && getItem(i).key.equals(key)) return i;
        return -1;
    }

    /** Where the newest one is, or -1. */
    int firstEcho() {
        for (int i = 0; i < getItemCount(); i++) if (getItem(i).type == T_ECHO) return i;
        return -1;
    }

    boolean isRow(int position) {
        return position >= 0 && position < getItemCount() && getItem(position).type > T_FILTERS;
    }

    @Nullable
    String keyAt(int position) {
        return position < 0 || position >= getItemCount() || getItem(position).type != T_ECHO ? null : getItem(position).key;
    }

    void sweep(boolean on) {
        sweep = on;
        swept = 0;
    }

    /** The row somebody is answering in, or null. */
    @Nullable
    String writing() {
        return writing;
    }

    /** The answer went, or didn't: then the words are still there. */
    void sent(@NonNull RecyclerView list, @NonNull String key, boolean ok) {
        sending = null;
        if (ok) {
            drafts.remove(key);
            if (key.equals(writing)) writing = null;
            return;                                              // the row is drawn again with the answer under it
        }
        RecyclerView.ViewHolder h = list.findViewHolderForAdapterPosition(positionOf(key));
        if (h instanceof EchoHolder) ((EchoHolder) h).enable();
    }

    @Override
    public int getItemViewType(int position) {
        return getItem(position).type;
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
        LayoutInflater inf = LayoutInflater.from(parent.getContext());
        switch (type) {
            case T_CITY: return new Holder(alone(city));
            case T_FILTERS: return new Holder(alone(filters));
            case T_ASK: return new Holder(ItemNotifAskBinding.inflate(inf, parent, false));
            case T_SECTION: return new Holder(ItemNotificationSectionBinding.inflate(inf, parent, false));
            case T_LOADING: return new Holder(ItemNotifLoadingBinding.inflate(inf, parent, false));
            case T_WORDS: return new Holder(ItemNotifWordsBinding.inflate(inf, parent, false));
            case T_END: return new Holder(ItemNotifEndBinding.inflate(inf, parent, false));
            default: return new EchoHolder(ItemNotificationBinding.inflate(inf, parent, false));
        }
    }

    /** There is only one of these; it moves to whoever holds it now. */
    @NonNull
    private static View alone(@NonNull View v) {
        if (v.getParent() instanceof ViewGroup) ((ViewGroup) v.getParent()).removeView(v);
        return v;
    }

    @Override
    public void onBindViewHolder(@NonNull Holder h, int position) {
        Row row = getItem(position);
        switch (row.type) {
            case T_ASK:
                ((ItemNotifAskBinding) h.b).turnOn.setOnClickListener(v -> listener.onTurnOn());
                break;
            case T_SECTION:
                ((ItemNotificationSectionBinding) h.b).label.setText(row.look);
                break;
            case T_LOADING:
                ((ItemNotifLoadingBinding) h.b).shimmer.startShimmer();
                break;
            case T_WORDS:
                words((ItemNotifWordsBinding) h.b, row.words);
                break;
            case T_END: {
                ItemNotifEndBinding b = (ItemNotifEndBinding) h.b;
                NotificationsViewModel.Footer f = row.footer;
                b.loading.setVisibility(f == NotificationsViewModel.Footer.LOADING || f == NotificationsViewModel.Footer.NONE ? View.VISIBLE : View.GONE);
                b.retry.setVisibility(f == NotificationsViewModel.Footer.ERROR ? View.VISIBLE : View.GONE);
                b.end.setVisibility(f == NotificationsViewModel.Footer.END ? View.VISIBLE : View.GONE);
                b.retry.setOnClickListener(v -> listener.onRetryMore());
                break;
            }
            case T_ECHO:
                if (row.echo != null) ((EchoHolder) h).bind(row.echo);
                break;
            default:
        }
    }

    private static void words(@NonNull ItemNotifWordsBinding b, @Nullable Words w) {
        if (w == null) return;
        b.title.setText(w.title);
        b.body.setText(w.body);
        b.action.setVisibility(w.main ? View.VISIBLE : View.GONE);
        b.quietAction.setVisibility(w.main ? View.GONE : View.VISIBLE);
        TextView button = w.main ? b.action : b.quietAction;
        button.setText(w.action);
        button.setOnClickListener(v -> w.run.run());
    }

    @Override
    public void onViewRecycled(@NonNull Holder h) {
        if (h.b instanceof ItemNotifLoadingBinding) ((ItemNotifLoadingBinding) h.b).shimmer.stopShimmer();
        if (h instanceof EchoHolder) ((EchoHolder) h).rest();
    }

    static class Holder extends RecyclerView.ViewHolder {
        @Nullable final ViewBinding b;

        Holder(@NonNull View v) {
            super(v);
            b = null;
        }

        Holder(@NonNull ViewBinding b) {
            super(b.getRoot());
            this.b = b;
        }
    }

    // ── One notification ──────────────────────────────────────────────────────

    private final class EchoHolder extends Holder {
        final ItemNotificationBinding v;
        private final Context c;
        private final float dp;
        private final int ink, paper, text;
        private final Drawable plate;
        @Nullable private NotificationsViewModel.Echo e;
        /** 1 raised, 0 flat on the page. */
        private float raised;
        @Nullable private ValueAnimator sinking, turning;

        EchoHolder(@NonNull ItemNotificationBinding v) {
            super(v);
            this.v = v;
            c = v.getRoot().getContext();
            dp = c.getResources().getDisplayMetrics().density;
            ink = ContextCompat.getColor(c, R.color.ink);
            paper = ContextCompat.getColor(c, R.color.paper);
            text = ContextCompat.getColor(c, R.color.text_primary);
            plate = ContextCompat.getDrawable(c, R.drawable.bg_notif_new).mutate();
            v.card.setBackground(plate);
            v.card.setOnClickListener(x -> {
                if (e != null) listener.onOpen(e);
            });
            v.more.setOnClickListener(x -> crowd(!opened.contains(e == null ? "" : e.key)));
            v.input.addTextChangedListener(new SimpleTextWatcher(t -> {
                if (e != null && e.key.equals(writing)) drafts.put(e.key, t);
                v.send.setEnabled(!t.trim().isEmpty() && sending == null);
            }));
            v.send.setOnClickListener(x -> {
                String t = v.input.getText() == null ? "" : v.input.getText().toString().trim();
                if (e == null || t.isEmpty() || sending != null) return;
                sending = e.key;
                v.input.setEnabled(false);
                v.send.setEnabled(false);
                listener.onAnswer(e, t);
            });
        }

        void bind(@NonNull NotificationsViewModel.Echo now) {
            boolean same = e != null && e.key.equals(now.key);
            boolean had = same && e.answer != null, was = same && e.isNew();
            Boolean followed = same ? e.first().followedByMe : null;
            e = now;
            Notification n = now.first();
            String type = n.type;
            boolean felt = type.equals(Notification.TYPE_LIKE), ours = NotificationKind.ours(type);

            // Who: one face, or two behind each other
            List<Author> people = people(now);
            boolean two = felt && people.size() > 1;
            Author first = people.isEmpty() ? null : people.get(0);
            v.face.setVisibility(ours ? View.GONE : View.VISIBLE);
            v.face2.setVisibility(two ? View.VISIBLE : View.GONE);
            v.faceRing.setVisibility(two ? View.VISIBLE : View.GONE);
            v.sign.setVisibility(ours ? View.VISIBLE : View.GONE);
            size(v.face, two ? 36 : 48);
            if (ours) {
                v.sign.setImageResource(type.equals(Notification.TYPE_COVERED) ? R.drawable.ic_eye_off : R.drawable.ic_ban);
                v.face.setStoryAlias(null);
            } else {
                v.face.setAvatar(first == null ? null : first.avatar);
                v.face.setStoryAlias(two || first == null ? null : first.alias);
                if (two) v.face2.setAvatar(people.get(1).avatar);
            }
            v.badge.setImageResource(NotificationKind.icon(type));
            v.badge.setBackgroundTintList(ColorStateList.valueOf(NotificationKind.colour(type)));

            // What
            CharSequence line = line(type, now, people);
            v.line.setText(line);
            CharSequence when = Formats.ago(c, n.createdAt);
            v.time.setText(when);
            boolean reply = NotificationKind.reply(type), mention = type.equals(Notification.TYPE_MENTION);
            boolean echo = type.equals(Notification.TYPE_ECHO);
            String post = clean(n.postExcerpt), words = reply || echo ? clean(n.commentExcerpt) : mention ? post : "";
            boolean slip = !post.isEmpty() && !reply && !echo && !mention && !type.equals(Notification.TYPE_FOLLOW);
            v.slip.setVisibility(slip ? View.VISIBLE : View.GONE);
            v.slip.setText(slip ? post : null);
            v.said.setVisibility(words.isEmpty() ? View.GONE : View.VISIBLE);
            v.said.setText(mention ? names(words) : words);
            CharSequence under = (reply || echo) && !post.isEmpty() ? c.getString(R.string.notif_on, post)
                    : type.equals(Notification.TYPE_COVERED) ? c.getString(R.string.notif_covered_why)
                    : type.equals(Notification.TYPE_REMOVED) ? c.getString(R.string.notif_removed_why, c.getString(NotificationKind.reason(n.reason))) : null;
            v.context.setVisibility(under == null ? View.GONE : View.VISIBLE);
            v.context.setText(under);
            v.context.setMaxLines(reply || echo ? 1 : 6);
            v.card.setContentDescription(now.isNew() ? c.getString(R.string.notif_new_cd, line + ", " + when) : line + ", " + when);

            answer(now, reply && n.postId != null, type.equals(Notification.TYPE_REMOVED), same, had);
            follow(n, first, followed);

            boolean many = felt && now.people() > 1;
            v.more.setVisibility(many ? View.VISIBLE : View.GONE);
            if (turning != null) turning.cancel();
            v.more.setRotation(opened.contains(now.key) ? 180f : 0f);
            if (many && opened.contains(now.key)) faces(false); else v.crowd.removeAllViews();
            Fold.set(v.crowd, many && opened.contains(now.key));

            raise(now.isNew(), was && !now.isNew());
        }

        private String clean(@Nullable String t) {
            return t == null ? "" : t.trim();
        }

        private void size(@NonNull View face, int side) {
            ViewGroup.LayoutParams lp = face.getLayoutParams();
            int px = Math.round(side * dp);
            if (lp.width == px) return;
            lp.width = lp.height = px;
            face.setLayoutParams(lp);
        }

        // ── New and seen ──

        private void raise(boolean up, boolean sink) {
            if (sinking != null) sinking.cancel();
            sinking = null;
            if (!sink || !Motion.enabled()) {
                level(up ? 1f : 0f);
                return;
            }
            level(1f);
            sinking = ValueAnimator.ofFloat(1f, 0f);
            sinking.setDuration(500);
            sinking.setStartDelay(sweep ? 110L * Math.min(8, swept++) : 0);
            sinking.addUpdateListener(x -> level((float) x.getAnimatedValue()));
            sinking.start();
        }

        private void level(float p) {
            raised = p;
            plate.setAlpha(Math.round(255 * p));
            int under = ColorUtils.blendARGB(ink, RAISED, p);
            v.faceRing.setBackgroundTintList(ColorStateList.valueOf(under));
            v.badgeRing.setBackgroundTintList(ColorStateList.valueOf(under));
            v.slip.setBackgroundTintList(ColorStateList.valueOf(ColorUtils.blendARGB(OLD_PAPER, paper, p)));
            v.line.setTextColor(ColorUtils.blendARGB(OLD_LINE, text, p));
        }

        /** Off the screen: whatever was moving is where it should be. */
        void rest() {
            if (sinking != null) sinking.cancel();
            sinking = null;
            if (e != null) level(e.isNew() ? 1f : 0f);
            Fold.set(v.crowd, false);
            v.crowd.removeAllViews();
            v.input.clearFocus();
            e = null;
        }

        // ── Answering ──

        private void answer(@NonNull NotificationsViewModel.Echo now, boolean canAnswer, boolean guidelines, boolean same, boolean had) {
            boolean done = now.answer != null, open = canAnswer && !done && now.key.equals(writing);
            v.action.setText(guidelines ? R.string.notif_guidelines : R.string.notif_answer);
            v.action.setIconResource(guidelines ? 0 : R.drawable.ic_message);
            v.action.setOnClickListener(x -> {
                if (guidelines) listener.onGuidelines(); else write();
            });
            if (done) v.mine.setText(now.answer);
            boolean button = guidelines || canAnswer && !done && !open;
            if (same && done && !had) {                          // just sent: the field closes, my words stay under theirs
                Fold.to(v.writing, false, 400);
                Fold.to(v.answered, true, 400);
                Fold.set(v.actionBox, false);
                hideKeyboard();
                return;
            }
            Fold.set(v.actionBox, button);
            Fold.set(v.writing, open);
            Fold.set(v.answered, done);
            if (!open) return;
            String draft = drafts.get(now.key);
            if (!same || !v.input.getText().toString().equals(draft == null ? "" : draft)) v.input.setText(draft);
            enable();
        }

        void enable() {
            boolean busy = e != null && e.key.equals(sending);
            v.input.setEnabled(!busy);
            v.send.setEnabled(!busy && v.input.getText() != null && !v.input.getText().toString().trim().isEmpty());
        }

        private void write() {
            if (e == null) return;
            writing = e.key;
            v.input.setText(drafts.get(e.key));
            enable();
            Fold.to(v.actionBox, false, 360);
            Fold.to(v.writing, true, 400);
            v.input.requestFocus();
            androidx.core.view.WindowInsetsControllerCompat k = keyboard();
            if (k != null) k.show(WindowInsetsCompat.Type.ime());
        }

        private void hideKeyboard() {
            v.input.clearFocus();
            androidx.core.view.WindowInsetsControllerCompat k = keyboard();
            if (k != null) k.hide(WindowInsetsCompat.Type.ime());
        }

        @Nullable
        private androidx.core.view.WindowInsetsControllerCompat keyboard() {
            return c instanceof android.app.Activity
                    ? androidx.core.view.WindowCompat.getInsetsController(((android.app.Activity) c).getWindow(), v.input) : null;
        }

        // ── Following back ──

        private void follow(@NonNull Notification n, @Nullable Author who, @Nullable Boolean was) {
            boolean can = n.type.equals(Notification.TYPE_FOLLOW) && who != null && n.followedByMe != null;
            v.follow.setVisibility(can ? View.VISIBLE : View.GONE);
            if (!can) return;
            boolean on = n.followedByMe;
            String back = c.getString(R.string.notif_follow_back), following = c.getString(R.string.notif_following);
            v.follow.setMinWidth(Math.round(Math.max(v.follow.getPaint().measureText(back), v.follow.getPaint().measureText(following)) + 34 * dp));   // nothing jumps
            v.follow.setText(on ? following : back);
            v.follow.setOnClickListener(x -> {
                if (e != null) listener.onFollow(e, !on);
            });
            int ground = on ? 0x1AFFFFFF : paper, words = on ? 0xFFCFC9D4 : ContextCompat.getColor(c, R.color.paper_ink);
            if (turning != null) turning.cancel();
            if (was == null || was == on || !Motion.enabled()) {
                v.follow.setBackgroundTintList(ColorStateList.valueOf(ground));
                v.follow.setTextColor(words);
                return;
            }
            int from = on ? paper : 0x1AFFFFFF;
            v.follow.setTextColor(words);
            turning = ValueAnimator.ofFloat(0f, 1f);
            turning.setDuration(300);
            turning.addUpdateListener(x -> v.follow.setBackgroundTintList(ColorStateList.valueOf(
                    ColorUtils.blendARGB(from, ground, (float) x.getAnimatedValue()))));
            turning.start();
        }

        // ── Everybody who felt it ──

        private void crowd(boolean open) {
            if (e == null) return;
            if (open) opened.add(e.key); else opened.remove(e.key);
            v.more.animate().rotation(open ? 180f : 0f).setDuration(Motion.enabled() ? 360 : 0).setInterpolator(Motion.ARRIVE).start();
            if (open) faces(true);
            Fold.to(v.crowd, open, 400);
            if (open) listener.onLooked(e);
        }

        /** Their faces, six in a line; they come out from behind each other. */
        private void faces(boolean come) {
            if (e == null) return;
            List<Author> people = people(e);
            int shown = Math.min(CROWD, people.size()), more = Math.max(0, e.people() - shown);
            if (more > 0 && shown == CROWD) {
                shown--;
                more++;
            }
            v.crowd.removeAllViews();
            int side = Math.round(40 * dp), total = shown + (more > 0 ? 1 : 0);
            LinearLayout row = null;
            for (int i = 0; i < Math.ceil(total / (float) LINE) * LINE; i++) {
                if (i % LINE == 0) {
                    row = new LinearLayout(c);
                    row.setPadding(0, Math.round(10 * dp), 0, 0);
                    row.setClipChildren(false);
                    v.crowd.addView(row, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                }
                FrameLayout place = new FrameLayout(c);
                row.addView(place, new LinearLayout.LayoutParams(0, side, 1));
                if (i >= total) continue;
                View face;
                if (i < shown) {
                    AuraAvatarView a = new AuraAvatarView(c);
                    Author who = people.get(i);
                    a.setAvatar(who.avatar);
                    a.setContentDescription(who.alias);
                    a.setOnClickListener(x -> {
                        if (who.alias != null) listener.onPerson(who.alias);
                    });
                    face = a;
                } else {
                    TextView t = new TextView(c);
                    t.setText("+" + Formats.count(more));
                    t.setTextAppearance(R.style.TextAppearance_Confess_Support);
                    t.setTextColor(ContextCompat.getColor(c, R.color.text_secondary));
                    t.setGravity(Gravity.CENTER);
                    t.setBackgroundResource(R.drawable.bg_round);
                    t.setBackgroundTintList(ColorStateList.valueOf(0x14FFFFFF));
                    face = t;
                }
                place.addView(face, new FrameLayout.LayoutParams(side, side, Gravity.CENTER));
                if (!come || !Motion.enabled()) continue;
                face.setAlpha(0f);
                face.setTranslationX(-30 * dp);
                face.setTranslationY(-34 * dp);
                face.setScaleX(.5f);
                face.setScaleY(.5f);
                face.animate().alpha(1f).translationX(0f).translationY(0f).scaleX(1f).scaleY(1f).setStartDelay(60 + 26L * i)
                        .setDuration(420).setInterpolator(Motion.ARRIVE).start();
            }
        }

        // ── The words ──

        /** Everybody in the row, each once. */
        @NonNull
        private List<Author> people(@NonNull NotificationsViewModel.Echo of) {
            List<Author> out = new ArrayList<>();
            Set<String> seen = new HashSet<>();
            for (Notification x : of.all) if (x.actor != null && seen.add(String.valueOf(x.actor.alias))) out.add(x.actor);
            return out;
        }

        @NonNull
        private CharSequence line(@NonNull String type, @NonNull NotificationsViewModel.Echo of, @NonNull List<Author> people) {
            String a = name(people, 0), said;
            switch (type) {
                case Notification.TYPE_LIKE: {
                    int all = Math.max(of.people(), people.size()), rest = all - Math.min(2, people.size());
                    said = all <= 1 ? c.getString(R.string.notif_felt_one, a)
                            : people.size() < 2 ? c.getResources().getQuantityString(R.plurals.notif_felt_and, rest, a, rest)
                            : rest == 0 ? c.getString(R.string.notif_felt_two, a, name(people, 1))
                            : c.getResources().getQuantityString(R.plurals.notif_felt_many, rest, a, name(people, 1), rest);
                    break;
                }
                case Notification.TYPE_FOLLOW: said = c.getString(R.string.notif_followed, a); break;
                case Notification.TYPE_MENTION: said = c.getString(R.string.notif_mentioned, a); break;
                case Notification.TYPE_POST: said = c.getString(R.string.notif_wrote, a); break;
                case Notification.TYPE_ECHO: said = c.getString(R.string.notif_echo, a); break;
                case Notification.TYPE_UPDATE: said = c.getString(R.string.notif_update, a); break;
                case Notification.TYPE_COVERED: said = c.getString(R.string.notif_covered); break;
                case Notification.TYPE_REMOVED: said = c.getString(R.string.notif_removed); break;
                default: said = c.getString(R.string.notif_answered, a);
            }
            return Html.fromHtml(said, Html.FROM_HTML_MODE_COMPACT);
        }

        @NonNull
        private String name(@NonNull List<Author> people, int i) {
            String a = i < people.size() ? people.get(i).alias : null;
            return a == null ? c.getString(R.string.notif_someone) : Html.escapeHtml(a);
        }

        /** The names in their words, in amber (the whole row opens the confession). */
        @NonNull
        private CharSequence names(@NonNull String words) {
            Matcher m = Mentions.PATTERN.matcher(words);
            Spannable s = new SpannableString(words);
            while (m.find()) {
                s.setSpan(new ForegroundColorSpan(ContextCompat.getColor(c, R.color.amber_light)), m.start(), m.end(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            return s;
        }
    }

    private static final DiffUtil.ItemCallback<Row> DIFF = new DiffUtil.ItemCallback<Row>() {
        @Override
        public boolean areItemsTheSame(@NonNull Row a, @NonNull Row b) {
            return a.type == b.type && a.key.equals(b.key);
        }

        @Override
        public boolean areContentsTheSame(@NonNull Row a, @NonNull Row b) {
            return a.look.equals(b.look);
        }
    };
}
