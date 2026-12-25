package in.mohammad.ramiz.confess.ui.theme;

import android.content.res.ColorStateList;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.DrawableWrapper;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.View;
import android.widget.CompoundButton;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.shape.MaterialShapeDrawable;

import in.mohammad.ramiz.confess.data.theme.ThemeTokens;

/**
 * Recolours one freshly created view (and the drawables it holds) to the live theme: every colour
 * that is one of the built-in theme colours becomes the theme's, keeping its alpha. Colours the
 * theme doesn't change — and every colour when no theme is live — are left alone.
 * Never throws: a view it can't handle simply keeps its built-in colours.
 */
public final class Recolor {

    private Recolor() { }

    public static void view(@NonNull View v) {
        if (!ThemeTokens.recolouring()) return;
        try {
            Drawable bg = v.getBackground();
            if (bg != null && drawable(bg.mutate())) v.invalidate();
            ColorStateList bt = v instanceof MaterialButton ? null : v.getBackgroundTintList();
            if (bt != null) v.setBackgroundTintList(ThemeTokens.remap(bt));
            Drawable fg = v.getForeground();
            if (fg != null) drawable(fg.mutate());

            if (v instanceof MaterialCardView) {
                MaterialCardView c = (MaterialCardView) v;
                c.setCardBackgroundColor(ThemeTokens.remap(c.getCardBackgroundColor()));
                ColorStateList s = c.getStrokeColorStateList();
                if (s != null) c.setStrokeColor(ThemeTokens.remap(s));
            }
            if (v instanceof MaterialButton) {
                MaterialButton b = (MaterialButton) v;
                if (b.getBackgroundTintList() != null) b.setBackgroundTintList(ThemeTokens.remap(b.getBackgroundTintList()));
                if (b.getIconTint() != null) b.setIconTint(ThemeTokens.remap(b.getIconTint()));
                if (b.getStrokeColor() != null) b.setStrokeColor(ThemeTokens.remap(b.getStrokeColor()));
                if (b.getRippleColor() != null) b.setRippleColor(ThemeTokens.remap(b.getRippleColor()));
            }
            if (v instanceof TextView) {
                TextView t = (TextView) v;
                t.setTextColor(ThemeTokens.remap(t.getTextColors()));
                if (t.getHintTextColors() != null) t.setHintTextColor(ThemeTokens.remap(t.getHintTextColors()));
                if (t.getLinkTextColors() != null) t.setLinkTextColor(ThemeTokens.remap(t.getLinkTextColors()));
                if (t.getCompoundDrawableTintList() != null)
                    t.setCompoundDrawableTintList(ThemeTokens.remap(t.getCompoundDrawableTintList()));
                t.setHighlightColor(ThemeTokens.remap(t.getHighlightColor()));
            }
            if (v instanceof CompoundButton) {
                CompoundButton cb = (CompoundButton) v;
                if (cb.getButtonTintList() != null) cb.setButtonTintList(ThemeTokens.remap(cb.getButtonTintList()));
            }
            if (v instanceof android.widget.Switch) {
                android.widget.Switch sw = (android.widget.Switch) v;
                if (sw.getThumbTintList() != null) sw.setThumbTintList(ThemeTokens.remap(sw.getThumbTintList()));
                if (sw.getTrackTintList() != null) sw.setTrackTintList(ThemeTokens.remap(sw.getTrackTintList()));
            }
            if (v instanceof androidx.appcompat.widget.SwitchCompat) {
                androidx.appcompat.widget.SwitchCompat sw = (androidx.appcompat.widget.SwitchCompat) v;
                if (sw.getThumbTintList() != null) sw.setThumbTintList(ThemeTokens.remap(sw.getThumbTintList()));
                if (sw.getTrackTintList() != null) sw.setTrackTintList(ThemeTokens.remap(sw.getTrackTintList()));
            }
            if (v instanceof ImageView) {
                ImageView iv = (ImageView) v;
                if (iv.getImageTintList() != null) iv.setImageTintList(ThemeTokens.remap(iv.getImageTintList()));
            }
            if (v instanceof ProgressBar) {
                ProgressBar p = (ProgressBar) v;
                if (p.getProgressTintList() != null) p.setProgressTintList(ThemeTokens.remap(p.getProgressTintList()));
                if (p.getIndeterminateTintList() != null)
                    p.setIndeterminateTintList(ThemeTokens.remap(p.getIndeterminateTintList()));
            }
        } catch (RuntimeException ignored) {
            // A view we can't recolour keeps the built-in look.
        }
    }

    /** Recolours a (mutated) drawable tree in place. True if anything changed. */
    public static boolean drawable(@Nullable Drawable d) {
        if (d == null || !ThemeTokens.recolouring()) return false;
        try {
            if (d instanceof ColorDrawable) {
                ColorDrawable c = (ColorDrawable) d;
                int to = ThemeTokens.remap(c.getColor());
                if (to == c.getColor()) return false;
                c.setColor(to);
                return true;
            }
            if (d instanceof MaterialShapeDrawable) {
                MaterialShapeDrawable m = (MaterialShapeDrawable) d;
                if (m.getFillColor() != null) m.setFillColor(ThemeTokens.remap(m.getFillColor()));
                if (m.getStrokeColor() != null) m.setStrokeColor(ThemeTokens.remap(m.getStrokeColor()));
                return true;
            }
            if (d instanceof GradientDrawable) {
                GradientDrawable g = (GradientDrawable) d;
                ColorStateList c = g.getColor();
                if (c != null) {
                    ColorStateList to = ThemeTokens.remap(c);
                    if (to != c) { g.setColor(to); return true; }
                    return false;
                }
                int[] ends = g.getColors();                           // a gradient: each colour on its own
                if (ends == null) return false;
                boolean moved = false;
                for (int i = 0; i < ends.length; i++) {
                    int to = ThemeTokens.remap(ends[i]);
                    moved |= to != ends[i];
                    ends[i] = to;
                }
                // Spreads the colours evenly again: a middle colour off centre isn't kept (none of ours is).
                if (moved) g.setColors(ends);
                return moved;
            }
            boolean changed = false;
            if (d instanceof LayerDrawable) {                         // includes RippleDrawable
                LayerDrawable l = (LayerDrawable) d;
                for (int i = 0; i < l.getNumberOfLayers(); i++) changed |= drawable(l.getDrawable(i));
                return changed;
            }
            if (d instanceof StateListDrawable) {
                StateListDrawable s = (StateListDrawable) d;
                for (int i = 0; i < s.getStateCount(); i++) changed |= drawable(s.getStateDrawable(i));
                return changed;
            }
            if (d instanceof DrawableWrapper) {                       // Inset / Scale / Clip / Rotate
                return drawable(((DrawableWrapper) d).getDrawable());
            }
        } catch (RuntimeException ignored) {
            // leave it
        }
        return false;
    }
}
