package in.mohammad.ramiz.confess.ui.components;

import android.annotation.SuppressLint;
import android.content.Context;
import android.text.Layout;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.style.ClickableSpan;
import android.view.MotionEvent;
import android.view.View;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.ui.nav.Nav;

/**
 * "@alias" in a confession → a tappable link to that profile.
 *
 * <p>Same rule as the server (app/services/mention_service.py): 3-15 of A-Z a-z 0-9 _, not glued
 * to a word or an e-mail before it. The taps are caught by {@link #clickable(TextView)}, which only
 * takes a touch that starts on a mention, so a tap anywhere else still reaches the card (open it,
 * double-tap to feel it).
 */
public final class Mentions {

    public static final Pattern PATTERN = Pattern.compile("(?<![A-Za-z0-9_@.])@([A-Za-z0-9_]{3,15})(?![A-Za-z0-9_])");

    private Mentions() { }

    /** The text with every @alias made a link (plain text back if there are none). */
    @NonNull
    public static CharSequence linkify(@NonNull Context ctx, @Nullable String text) {
        String t = text == null ? "" : text;
        Matcher m = PATTERN.matcher(t);
        if (!m.find()) return t;
        SpannableString s = new SpannableString(t);
        int color = ContextCompat.getColor(ctx, R.color.mention_yellow);
        do {
            String alias = m.group(1);
            s.setSpan(new Link(alias, color), m.start(), m.end(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        } while (m.find());
        return s;
    }

    /** A mention: bold yellow, no underline; opens the profile. */
    static final class Link extends ClickableSpan {
        final String alias;
        private final int color;

        Link(String alias, int color) {
            this.alias = alias;
            this.color = color;
        }

        @Override
        public void onClick(@NonNull View widget) {
            Nav.profile(widget.getContext(), alias);
        }

        @Override
        public void updateDrawState(@NonNull TextPaint ds) {
            ds.setColor(color);
            ds.setUnderlineText(false);
            // Fake bold keeps the card's own font (a real bold weight may not exist for it).
            ds.setFakeBoldText(true);
        }
    }

    /**
     * Lets mentions be tapped without making the whole TextView swallow taps (as
     * LinkMovementMethod would): a touch that starts on a mention is ours, anything else goes on to
     * the parent.
     */
    @SuppressLint("ClickableViewAccessibility")
    public static void clickable(@NonNull TextView tv) {
        tv.setOnTouchListener((v, e) -> {
            TextView t = (TextView) v;
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: {
                    Link l = at(t, e);
                    t.setTag(R.id.tag_mention_down, l);
                    return l != null;
                }
                case MotionEvent.ACTION_UP: {
                    Link down = (Link) t.getTag(R.id.tag_mention_down);
                    t.setTag(R.id.tag_mention_down, null);
                    if (down == null) return false;
                    if (at(t, e) == down) down.onClick(t);
                    return true;
                }
                case MotionEvent.ACTION_CANCEL:
                    t.setTag(R.id.tag_mention_down, null);
                    return false;
                default:
                    return t.getTag(R.id.tag_mention_down) != null;
            }
        });
    }

    @Nullable
    private static Link at(@NonNull TextView t, @NonNull MotionEvent e) {
        CharSequence text = t.getText();
        Layout layout = t.getLayout();
        if (!(text instanceof Spanned) || layout == null) return null;
        int x = (int) e.getX() - t.getTotalPaddingLeft() + t.getScrollX();
        int y = (int) e.getY() - t.getTotalPaddingTop() + t.getScrollY();
        if (y < 0 || y > layout.getHeight()) return null;
        int line = layout.getLineForVertical(y);
        if (x < layout.getLineLeft(line) || x > layout.getLineRight(line)) return null;
        int off = layout.getOffsetForHorizontal(line, x);
        Link[] links = ((Spanned) text).getSpans(off, off, Link.class);
        if (links.length == 0) return null;
        // getSpans(off, off) also returns a link ending exactly at off; make sure we're inside it.
        Spanned sp = (Spanned) text;
        for (Link l : links) {
            if (off >= sp.getSpanStart(l) && off < sp.getSpanEnd(l)) return l;
        }
        return null;
    }
}
