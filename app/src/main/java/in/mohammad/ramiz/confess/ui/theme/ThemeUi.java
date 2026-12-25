package in.mohammad.ramiz.confess.ui.theme;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.drawable.BitmapDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import in.mohammad.ramiz.confess.data.theme.Appearance;
import in.mohammad.ramiz.confess.data.theme.ThemeAssets;
import in.mohammad.ramiz.confess.data.theme.ThemeTokens;

/**
 * Small theme touches on existing views: the ornament on confession cards, the like-burst
 * particle, Letty's costume and the feed's header art. Each is a no-op without a live theme.
 */
public final class ThemeUi {

    private static final Object COSTUME_TAG = new Object();

    private ThemeUi() { }

    private static int dp(@NonNull Context c, float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, c.getResources().getDisplayMetrics()));
    }

    // ── Confessions ─────────────────────────────────────────────────────────────

    @Nullable
    private static String ornamentEmoji(@NonNull String o) {
        switch (o) {
            case "diya_corner": return "🪔";
            case "crescent_corner": return "🌙";
            case "lantern_corner": return "🏮";
            case "holly_corner": return "🌿";
            case "star_corner": return "⭐";
            case "rangoli_edge": return "✿";
            case "confetti_edge": return "🎊";
            case "snow_edge": return "❄";
            case "marigold_edge": return "🌼";
            case "tricolour_edge": return "🇮🇳";
            default: return null;
        }
    }

    /** The theme's ornament, small, beside a confession's mood (or nothing). */
    public static void ornament(@NonNull TextView slot) {
        Appearance a = ThemeTokens.current();
        String e = a == null ? null : ornamentEmoji(a.ornament());
        if (e != null) slot.setText(e);
        slot.setVisibility(e == null ? View.GONE : View.VISIBLE);
    }

    /** The like-burst particle for the sparks, or null for the built-in amber hearts. */
    @Nullable
    public static String burstEmoji() {
        Appearance a = ThemeTokens.current();
        if (a == null) return null;
        switch (a.burst()) {
            case "diya": return "🪔";
            case "star": return "⭐";
            case "snow": return "❄️";
            case "confetti": return "🎊";
            case "petals": return "🌸";
            case "colours": return "🎨";
            default: return null;
        }
    }

    // ── Feed top bar ──────────────────────────────────────────────────────

    @Nullable
    private static String costumeEmoji(@NonNull String c) {
        switch (c) {
            case "diya": return "🪔";
            case "crescent": return "🌙";
            case "lantern": return "🏮";
            case "santa_hat": return "🎅";
            case "party_hat": return "🥳";
            case "gulal": return "🎨";
            case "star": return "⭐";
            case "kite": return "🪁";
            case "flag": return "🇮🇳";
            default: return null;
        }
    }

    /**
     * The feed's Letty mark: the theme's own mark image (art.appBarMark) if it has one, else the
     * built-in mark with Letty's costume as a small badge. `original` is restored without a theme.
     */
    public static void mark(@NonNull ImageView mark, int originalRes) {
        Context ctx = mark.getContext();
        Appearance a = ThemeTokens.current();
        Bitmap own = a == null ? null : ThemeAssets.bitmap(ctx, a.art("appBarMark"), dp(ctx, 120));
        if (own != null) mark.setImageBitmap(own); else mark.setImageResource(originalRes);

        if (!(mark.getParent() instanceof FrameLayout)) return;
        FrameLayout frame = (FrameLayout) mark.getParent();
        View old = frame.findViewWithTag(COSTUME_TAG);
        String e = a == null || own != null ? null : costumeEmoji(a.costume());
        if (e == null) {
            if (old != null) frame.removeView(old);
            return;
        }
        TextView t = old instanceof TextView ? (TextView) old : new TextView(ctx);
        t.setTag(COSTUME_TAG);
        t.setText(e);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        t.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        if (t.getParent() == null) {
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.START | Gravity.TOP);
            frame.addView(t, lp);
        }
        // Sit on the mark's top-right shoulder.
        mark.post(() -> {
            t.setTranslationX(mark.getLeft() + mark.getWidth() - dp(ctx, 10));
            t.setTranslationY(mark.getTop() - dp(ctx, 8));
        });
    }

    /** The feed header art behind the top bar (art.feedHeader); the bar's own background without it. */
    public static void header(@NonNull View topBar, @Nullable android.graphics.drawable.Drawable original) {
        Context ctx = topBar.getContext();
        Appearance a = ThemeTokens.current();
        Bitmap bm = a == null ? null : ThemeAssets.bitmap(ctx, a.art("feedHeader"), dp(ctx, 480));
        if (bm == null) {
            topBar.setBackground(original);
            return;
        }
        BitmapDrawable d = new BitmapDrawable(ctx.getResources(), bm);
        d.setGravity(Gravity.FILL);
        topBar.setBackground(d);
    }
}
