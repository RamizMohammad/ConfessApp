package in.mohammad.ramiz.confess.ui.me;

import android.content.Context;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Formats;
import in.mohammad.ramiz.confess.data.api.ApiCallback;
import in.mohammad.ramiz.confess.data.api.ApiException;
import in.mohammad.ramiz.confess.data.local.LocalStore;
import in.mohammad.ramiz.confess.data.model.Author;
import in.mohammad.ramiz.confess.data.model.Me;
import in.mohammad.ramiz.confess.data.model.Notification;
import in.mohammad.ramiz.confess.data.model.NotificationPage;
import in.mohammad.ramiz.confess.data.repo.ActivityRepository;
import in.mohammad.ramiz.confess.data.repo.PostRepository;
import in.mohammad.ramiz.confess.databinding.ViewMeBackBinding;
import in.mohammad.ramiz.confess.ui.components.AuraAvatarView;
import in.mohammad.ramiz.confess.ui.nav.Nav;

/**
 * Me, "What came back": how often my letters were felt and by whom last, and the newest answer in its own
 * words. The numbers are my profile's; the faces and the words come from the notifications this phone
 * already has, or are asked for once when it has none. Without them the numbers stand alone.
 */
final class CameBack {

    private static final int FACES = 4;
    private static final long AGAIN_MS = 5 * 60_000;
    /** What was asked for here, for whom and when (this run of the app only). */
    @Nullable private static NotificationPage asked;
    @Nullable private static String askedFor;
    private static long askedAt;

    private final ViewMeBackBinding b;
    private final Context ctx;
    private final View[] seats;
    private final AuraAvatarView[] faces;
    @Nullable private Me me;
    private boolean felt, answers;

    CameBack(@NonNull ViewMeBackBinding b) {
        this.b = b;
        ctx = b.getRoot().getContext();
        seats = new View[]{b.seat1, b.seat2, b.seat3, b.seat4};
        faces = new AuraAvatarView[]{b.face1, b.face2, b.face3, b.face4};
        b.feltRow.setOnClickListener(v -> Nav.received(ctx, ReceivedActivity.MODE_FELT));
        b.answerRow.setOnClickListener(v -> Nav.received(ctx, ReceivedActivity.MODE_RESPONSES));
    }

    /** @return whether there is anything to show */
    boolean show(@NonNull Me me, boolean feltOn, boolean answersOn) {
        this.me = me;
        felt = feltOn && me.likesReceived + me.likesGiven > 0;
        answers = answersOn && me.commentsReceived + me.commentsMade > 0;
        b.feltRow.setVisibility(felt ? View.VISIBLE : View.GONE);
        b.answerRow.setVisibility(answers ? View.VISIBLE : View.GONE);
        if (!felt && !answers) return false;
        NotificationPage known = saved();
        fill(known);
        boolean wanted = me.likesReceived + me.commentsReceived > 0;
        if (known == null && wanted) ask();
        return true;
    }

    @Nullable
    private NotificationPage saved() {
        LocalStore l = LocalStore.get();
        NotificationPage p = l == null ? null : l.read("activity/" + PostRepository.SCOPE_ALL, NotificationPage.class);
        if (p != null && p.notifications != null && !p.notifications.isEmpty()) return p;
        return me != null && me.id != null && me.id.equals(askedFor) ? asked : null;
    }

    private void ask() {
        long now = android.os.SystemClock.uptimeMillis();
        String who = me == null ? null : me.id;
        if (who == null || who.equals(askedFor) && now - askedAt < AGAIN_MS) return;
        askedFor = who;
        askedAt = now;
        asked = null;
        new ActivityRepository().notifications(PostRepository.SCOPE_ALL, null, new ApiCallback<NotificationPage>() {
            @Override public void onSuccess(NotificationPage page) {
                if (page == null || page.notifications == null || !who.equals(askedFor)) return;
                asked = page;
                if (b.getRoot().isAttachedToWindow() && me != null && who.equals(me.id)) fill(page);
            }
            @Override public void onError(ApiException e) {
                askedAt = 0;                                  // quiet: the numbers stand alone, next time again
            }
        });
    }

    private void fill(@Nullable NotificationPage page) {
        if (me == null) return;
        List<Author> who = new ArrayList<>();
        Notification last = null;
        if (page != null) {
            for (Notification n : page.notifications) {
                if (n == null || n.actor == null || n.actor.alias == null) continue;
                if (Notification.TYPE_LIKE.equals(n.type) && !has(who, n.actor.alias)) who.add(n.actor);
                if (last == null && Notification.TYPE_COMMENT.equals(n.type)
                        && n.commentExcerpt != null && !n.commentExcerpt.trim().isEmpty()) last = n;
            }
        }
        if (felt) felt(me.likesReceived > 0 ? who : new ArrayList<>());
        if (answers) answer(me.commentsReceived > 0 ? last : null);
    }

    private static boolean has(@NonNull List<Author> l, @NonNull String alias) {
        for (Author a : l) if (alias.equals(a.alias)) return true;
        return false;
    }

    private void felt(@NonNull List<Author> who) {
        int n = me.likesReceived;
        b.feltTitle.setText(n > 0 ? ctx.getResources().getQuantityString(R.plurals.me_back_felt, n, Formats.count(n))
                : ctx.getString(R.string.me_card_felt));
        b.faces.setVisibility(who.isEmpty() ? View.GONE : View.VISIBLE);
        b.feltIcon.setVisibility(who.isEmpty() ? View.VISIBLE : View.GONE);
        for (int i = 0; i < FACES; i++) {
            boolean here = i < who.size();
            seats[i].setVisibility(here ? View.VISIBLE : View.GONE);
            if (here) faces[i].setAvatar(who.get(i).avatar);
        }
        b.feltSub.setText(n == 0 ? ctx.getString(R.string.me_back_given)
                : who.isEmpty() ? ctx.getString(R.string.me_back_letters)
                : who.size() == 1 ? who.get(0).alias
                : ctx.getString(who.size() == 2 ? R.string.me_back_two : R.string.me_back_many, who.get(0).alias, who.get(1).alias));
    }

    private void answer(@Nullable Notification last) {
        int n = me.commentsReceived;
        b.answer.setVisibility(last == null ? View.GONE : View.VISIBLE);
        b.answerFace.setVisibility(last == null ? View.GONE : View.VISIBLE);
        b.answerIcon.setVisibility(last == null ? View.VISIBLE : View.GONE);
        if (last == null) {
            b.answerSub.setText(n > 0 ? ctx.getResources().getQuantityString(R.plurals.me_back_answers, n, Formats.count(n))
                    : ctx.getString(R.string.me_back_wrote));
            return;
        }
        b.answer.setText(last.commentExcerpt.trim());
        b.answerFace.setAvatar(last.actor.avatar);
        b.answerSub.setText(n > 1 ? ctx.getResources().getQuantityString(R.plurals.me_back_more, n - 1, Formats.count(n - 1), last.actor.alias)
                : last.actor.alias);
    }
}
