package in.mohammad.ramiz.confess.ui.groups;

import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.text.TextUtils;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Locale;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Formats;
import in.mohammad.ramiz.confess.data.model.Groups;
import in.mohammad.ramiz.confess.databinding.ItemGroupCardBinding;
import in.mohammad.ramiz.confess.ui.components.MoodColors;
import in.mohammad.ramiz.confess.ui.components.PaperTone;
import in.mohammad.ramiz.confess.ui.components.PopMenu;

/** A group on the feed's plain paper: what it's for, its name and line, its fire, who sits there. Nobody's name. */
public final class GroupCards {

    public interface Listener {
        void comeIn(@NonNull Groups.Card g);

        void menu(@NonNull Groups.Card g, @NonNull View anchor);
    }

    private GroupCards() { }

    public static void bind(@NonNull ItemGroupCardBinding b, @NonNull Groups.Card g, @Nullable Listener l) {
        Context c = b.getRoot().getContext();
        b.mood.setText(c.getString(R.string.group_card_mood, c.getString(GroupUi.mood(g.mood)).toLowerCase(Locale.getDefault())));
        b.time.setText(g.toldAt == null ? c.getString(R.string.ago_now) : Formats.ago(c, g.toldAt));
        b.name.setText(g.name);
        b.line.setText(g.line);
        b.line.setVisibility(TextUtils.isEmpty(g.line) ? View.GONE : View.VISIBLE);
        b.tile.setClipToOutline(true);
        b.tileFire.setMood(g.mood, false);
        b.tileGlow.setMood(g.mood, false);
        b.people.setText(GroupUi.people(c, g.people, g.awake, true));
        b.in.setText(g.inside ? R.string.group_go_in : R.string.group_come_in);
        // The paper follows the reader's tone, like the confessions around it
        int paper = PaperTone.paper(c);
        b.card.setCardBackgroundColor(paper);
        b.card.setStrokeColor(0x1FFFFFFF);
        b.card.setStrokeWidth(in.mohammad.ramiz.confess.data.theme.ThemeTokens.superDark()
                ? Math.max(1, Math.round(c.getResources().getDisplayMetrics().density)) : 0);
        PaperTone.apply(b.card);
        b.mood.setTextColor(MoodColors.moodInk(c, g.mood));
        b.in.setBackgroundTintList(ColorStateList.valueOf(PaperTone.ink(c)));
        b.in.setTextColor(paper);
        GroupUi.faces(b.faces, g.faces, 30, paper);
        b.more.setVisibility(l == null ? View.INVISIBLE : View.VISIBLE);
        if (l == null) {                              // only to look at (TellFeed)
            b.card.setClickable(false);
            b.in.setClickable(false);
            return;
        }
        b.card.setOnClickListener(v -> l.comeIn(g));
        b.in.setOnClickListener(v -> l.comeIn(g));
        b.more.setOnClickListener(v -> l.menu(g, v));
    }

    /** The arrow on the card. */
    public static void menu(@NonNull Activity a, @NonNull Groups.Card g, @NonNull View anchor, @NonNull Runnable gone) {
        PopMenu.at(anchor).danger(R.drawable.ic_flag, R.string.group_card_report, () -> GroupUi.report(a, g.id, null, null, gone)).show();
    }
}
