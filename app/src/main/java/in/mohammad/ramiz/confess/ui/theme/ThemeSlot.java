package in.mohammad.ramiz.confess.ui.theme;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.content.res.ResourcesCompat;
import androidx.lifecycle.LifecycleOwner;

import com.google.android.material.appbar.AppBarLayout;
import com.google.android.material.card.MaterialCardView;

import java.util.List;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Haptics;
import in.mohammad.ramiz.confess.data.theme.Appearance;
import in.mohammad.ramiz.confess.data.theme.AppearanceRepo;
import in.mohammad.ramiz.confess.data.theme.ThemeAssets;

/**
 * A place on a screen where the live theme can put things: its greeting line and its banners
 * (feed_top · books_top · me_top · compose_top). Inserted in code just before an existing view,
 * so layouts don't change; empty (and gone) when no theme is live.
 *
 *   ThemeSlot.above(b.stories, "feed_top", "greeting", getViewLifecycleOwner());
 */
public final class ThemeSlot {

    private ThemeSlot() { }

    /**
     * Adds the slot to anchor's parent, right before anchor. The parent should be a vertical
     * LinearLayout (AppBarLayout counts: the slot then scrolls away with the content).
     */
    @Nullable
    public static LinearLayout above(@NonNull View anchor, @NonNull String slot, @Nullable String greetingKey,
                                     @NonNull LifecycleOwner owner) {
        if (!(anchor.getParent() instanceof ViewGroup)) return null;
        ViewGroup parent = (ViewGroup) anchor.getParent();
        Context ctx = anchor.getContext();
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setVisibility(View.GONE);
        ViewGroup.LayoutParams lp;
        if (parent instanceof AppBarLayout) {
            AppBarLayout.LayoutParams a = new AppBarLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            a.setScrollFlags(AppBarLayout.LayoutParams.SCROLL_FLAG_SCROLL);
            lp = a;
        } else {
            lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        parent.addView(box, parent.indexOfChild(anchor), lp);
        // A parent that already keeps the screen margin (Me, the composer) needs none of ours.
        int side = parent.getPaddingStart() > 0 ? 0 : ctx.getResources().getDimensionPixelSize(R.dimen.margin_screen);
        AppearanceRepo.get().live().observe(owner, a -> fill(box, a, slot, greetingKey, side));
        return box;
    }

    private static void fill(@NonNull LinearLayout box, @Nullable Appearance a, @NonNull String slot,
                             @Nullable String greetingKey, int side) {
        box.removeAllViews();
        if (a == null) {
            box.setVisibility(View.GONE);
            return;
        }
        Context ctx = box.getContext();
        String greeting = greetingKey == null ? null : a.copy(greetingKey);
        if (greeting != null) box.addView(greeting(ctx, greeting, side));
        List<Appearance.Banner> banners = a.banners(slot, System.currentTimeMillis());
        for (Appearance.Banner b : banners) {
            if (b.dismissible && AppearanceRepo.get().dismissed(a.id, b.id)) continue;
            box.addView(banner(ctx, a, b, side, () -> fill(box, a, slot, greetingKey, side)));
        }
        box.setVisibility(box.getChildCount() > 0 ? View.VISIBLE : View.GONE);
    }

    private static int dp(@NonNull Context c, float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, c.getResources().getDisplayMetrics()));
    }

    @NonNull
    private static TextView greeting(@NonNull Context ctx, @NonNull String text, int side) {
        TextView t = new TextView(ctx);
        t.setText(text);
        t.setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary));
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        t.setPadding(side, dp(ctx, 2), side, dp(ctx, 8));
        return t;
    }

    @NonNull
    private static View banner(@NonNull Context ctx, @NonNull Appearance a, @NonNull Appearance.Banner b, int side,
                               @NonNull Runnable afterDismiss) {
        int bg = b.background != null ? b.background : ContextCompat.getColor(ctx, R.color.surface_raised);
        int fg = b.textColor != null ? b.textColor : ContextCompat.getColor(ctx, R.color.text_primary);

        MaterialCardView card = new MaterialCardView(ctx);
        card.setRadius(ctx.getResources().getDimension(R.dimen.radius_card));
        card.setCardElevation(0);
        card.setCardBackgroundColor(bg);
        card.setStrokeWidth(b.background == null ? dp(ctx, 1) : 0);
        card.setStrokeColor(ContextCompat.getColor(ctx, R.color.hairline));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.setMargins(side, dp(ctx, 4), side, dp(ctx, 8));
        card.setLayoutParams(clp);

        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(ctx, 14), dp(ctx, 12), dp(ctx, 8), dp(ctx, 12));
        card.addView(row);

        Bitmap img = ThemeAssets.bitmap(ctx, b.image, dp(ctx, 112));
        if (img != null) {
            ImageView iv = new ImageView(ctx);
            iv.setImageBitmap(img);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setClipToOutline(true);
            GradientDrawable round = new GradientDrawable();
            round.setCornerRadius(dp(ctx, 12));
            iv.setBackground(round);
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(ctx, 52), dp(ctx, 52));
            ilp.setMarginEnd(dp(ctx, 12));
            row.addView(iv, ilp);
        }

        LinearLayout texts = new LinearLayout(ctx);
        texts.setOrientation(LinearLayout.VERTICAL);
        row.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView title = new TextView(ctx);
        title.setText(b.title);
        title.setTextColor(fg);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        Typeface bold = ResourcesCompat.getFont(ctx, R.font.manrope_bold);
        if (bold != null) title.setTypeface(bold);
        texts.addView(title);
        if (b.subtitle != null && !b.subtitle.isEmpty()) {
            TextView sub = new TextView(ctx);
            sub.setText(b.subtitle);
            sub.setTextColor(fg);
            sub.setAlpha(0.75f);
            sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            texts.addView(sub);
        }

        if (b.cta != null && !b.cta.isEmpty()) {
            TextView cta = new TextView(ctx);
            cta.setText(b.cta);
            cta.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            if (bold != null) cta.setTypeface(bold);
            cta.setTextColor(ContextCompat.getColor(ctx, R.color.paper_ink));
            GradientDrawable pill = new GradientDrawable();
            pill.setCornerRadius(dp(ctx, 999));
            pill.setColor(ContextCompat.getColor(ctx, R.color.amber));
            cta.setBackground(pill);
            cta.setPadding(dp(ctx, 14), dp(ctx, 7), dp(ctx, 14), dp(ctx, 7));
            LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            plp.setMarginStart(dp(ctx, 10));
            row.addView(cta, plp);
            cta.setOnClickListener(v -> ThemeLinks.open(ctx, b.link));
        }

        if (b.dismissible) {
            ImageView close = new ImageView(ctx);
            close.setImageResource(R.drawable.ic_close);
            close.setImageTintList(ColorStateList.valueOf(fg));
            close.setAlpha(0.6f);
            close.setPadding(dp(ctx, 8), dp(ctx, 8), dp(ctx, 8), dp(ctx, 8));
            close.setContentDescription(ctx.getString(android.R.string.cancel));
            close.setOnClickListener(v -> {
                Haptics.tick(ctx);
                AppearanceRepo.get().dismiss(a.id, b.id);
                afterDismiss.run();
            });
            row.addView(close, new LinearLayout.LayoutParams(dp(ctx, 36), dp(ctx, 36)));
        }

        if (b.link != null && !b.link.isEmpty()) card.setOnClickListener(v -> ThemeLinks.open(ctx, b.link));
        else card.setClickable(false);
        return card;
    }
}
