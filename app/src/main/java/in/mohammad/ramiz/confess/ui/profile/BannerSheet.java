package in.mohammad.ramiz.confess.ui.profile;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.ArrayRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.core.content.ContextCompat;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.List;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Haptics;
import in.mohammad.ramiz.confess.data.api.ApiCallback;
import in.mohammad.ramiz.confess.data.api.ApiException;
import in.mohammad.ramiz.confess.data.model.Me;
import in.mohammad.ramiz.confess.data.repo.UserRepository;
import in.mohammad.ramiz.confess.databinding.ItemBannerPatternBinding;
import in.mohammad.ramiz.confess.databinding.SheetBannerBinding;
import in.mohammad.ramiz.confess.ui.components.AvatarRenderer;
import in.mohammad.ramiz.confess.ui.components.Banner;
import in.mohammad.ramiz.confess.ui.util.Motion;

/**
 * Pick my Me page / profile background: a live preview with my avatar on it, then
 *   pattern (20, each drawn in the current colour) · colour (24) · blend with a second colour ·
 *   mood (deep, bright, midnight) · pattern strength · motion · "Match my avatar".
 * Saves with POST users/me/banner and refreshes my cached profile. Choices that fit the original
 * form are saved as bn1 so phones that haven't updated still draw them (Banner.spec()).
 */
public final class BannerSheet {

    public interface Saved {
        void onSaved(@NonNull String spec);
    }

    /** One row of pills: Mood, Pattern strength or Motion. */
    private interface Pick {
        @NonNull Banner apply(@NonNull Banner b, int value);
    }

    private final Context ctx;
    private final Me me;
    private final SheetBannerBinding s;
    private final BottomSheetDialog d;
    private final List<ItemBannerPatternBinding> patterns = new ArrayList<>();
    private final List<View> colours = new ArrayList<>(), blends = new ArrayList<>();
    private final List<List<TextView>> pillRows = new ArrayList<>();
    private final String original;
    private final float dp;
    @NonNull private Banner chosen;
    private boolean saving;

    private BannerSheet(@NonNull Context ctx, @NonNull Me me) {
        this.ctx = ctx;
        this.me = me;
        dp = ctx.getResources().getDisplayMetrics().density;
        original = me.banner == null ? "" : me.banner;
        chosen = Banner.resolve(original, me.avatar, me.alias);
        d = new BottomSheetDialog(ctx);
        s = SheetBannerBinding.inflate(LayoutInflater.from(ctx));
    }

    public static void show(@NonNull Context ctx, @Nullable Me me, @Nullable Saved saved) {
        if (me == null) return;
        new BannerSheet(ctx, me).open(saved);
    }

    private void open(@Nullable Saved saved) {
        s.preview.setCornerRadius(20 * dp);
        s.preview.setFadeToInk(false);
        s.preview.setAnimated(true);
        s.avatar.setAvatar(me.avatar);

        String[] names = ctx.getResources().getStringArray(R.array.banner_patterns);
        for (int p = 0; p < Banner.PATTERNS; p++) {
            ItemBannerPatternBinding t = ItemBannerPatternBinding.inflate(LayoutInflater.from(ctx), s.patterns, false);
            t.thumb.setCornerRadius(12 * dp);
            t.thumb.setFadeToInk(false);
            String name = p < names.length ? names[p] : "";
            t.name.setText(name);
            t.getRoot().setContentDescription(name);
            final int pattern = p;
            t.getRoot().setOnClickListener(v -> pick(chosen.withPattern(pattern)));
            patterns.add(t);
            s.patterns.addView(t.getRoot());
        }
        String[] colourNames = ctx.getResources().getStringArray(R.array.banner_colours);
        for (int c = 0; c < Banner.COLOURS; c++) {
            final int colour = c;
            String name = c < colourNames.length ? colourNames[c] : "";
            colours.add(addDot(s.colours, c, 40, name, () -> pick(chosen.withColour(colour))));
        }
        blends.add(addNone(s.blends));
        for (int c = 0; c < Banner.COLOURS; c++) {
            final int colour = c;
            String name = c < colourNames.length ? colourNames[c] : "";
            blends.add(addDot(s.blends, c, 32, name, () -> pick(chosen.withBlend(colour))));
        }
        addPills(R.string.banner_mood, R.array.banner_moods, (b, v) -> b.withTone(v));
        addPills(R.string.banner_strength, R.array.banner_strengths, (b, v) -> b.withStrength(v));
        addPills(R.string.banner_motion, R.array.banner_motions, (b, v) -> b.withMotion(v));

        s.auto.setOnClickListener(v -> pick(Banner.automatic(me.avatar, me.alias)));
        s.cancel.setOnClickListener(v -> d.dismiss());
        s.save.setOnClickListener(v -> save(saved));
        render(false);

        d.setContentView(s.getRoot());
        d.getBehavior().setState(BottomSheetBehavior.STATE_EXPANDED);
        d.getBehavior().setSkipCollapsed(true);
        d.show();
        // Scroll the chosen pattern / colours into view once laid out.
        s.getRoot().post(() -> {
            View p = patterns.get(chosen.pattern).getRoot();
            s.patternScroll.smoothScrollTo(Math.max(0, p.getLeft() - p.getWidth()), 0);
            View c = colours.get(chosen.colour);
            s.colourScroll.smoothScrollTo(Math.max(0, c.getLeft() - c.getWidth() * 2), 0);
            View x = blends.get(chosen.blend + 1);
            s.blendScroll.smoothScrollTo(Math.max(0, x.getLeft() - x.getWidth() * 2), 0);
        });
    }

    // ── Building ─────────────────────────────────────────────────────────────

    /** A colour dot: the backdrop's own glow, as on avatars. Returns the holder (it carries the ring). */
    private View addDot(@NonNull LinearLayout row, int colour, int sizeDp, @NonNull String name, @NonNull Runnable onTap) {
        int size = Math.round(sizeDp * dp), ring = size + Math.round(10 * dp);
        FrameLayout holder = new FrameLayout(ctx);
        View dot = new View(ctx);
        int[] c = AvatarRenderer.backdropColours(colour);
        GradientDrawable fill = new GradientDrawable();
        fill.setShape(GradientDrawable.OVAL);
        fill.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        fill.setGradientRadius(size * 0.62f);
        fill.setGradientCenter(0.38f, 0.32f);
        fill.setColors(new int[]{c[0], c[1], c[2]});
        fill.setStroke(Math.max(1, Math.round(dp)), ContextCompat.getColor(ctx, R.color.hairline));
        dot.setBackground(fill);
        holder.addView(dot, new FrameLayout.LayoutParams(size, size, Gravity.CENTER));
        holder.setContentDescription(name);
        holder.setOnClickListener(v -> onTap.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ring, ring);
        lp.setMarginEnd(Math.round(2 * dp));
        row.addView(holder, lp);
        return holder;
    }

    /** "None" at the start of the blend row. */
    private View addNone(@NonNull LinearLayout row) {
        TextView none = new TextView(ctx);
        none.setText(R.string.banner_blend_none);
        none.setTextAppearance(R.style.TextAppearance_Confess_Meta);
        none.setBackgroundResource(R.drawable.bg_studio_subtab);
        none.setGravity(Gravity.CENTER);
        int h = Math.round(14 * dp), v = Math.round(6 * dp);
        none.setPadding(h, v, h, v);
        none.setOnClickListener(x -> pick(chosen.withBlend(-1)));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMarginEnd(Math.round(6 * dp));
        lp.setMarginStart(Math.round(4 * dp));
        row.addView(none, lp);
        return none;
    }

    private void addPills(@StringRes int title, @ArrayRes int labels, @NonNull Pick pick) {
        TextView head = new TextView(ctx, null, 0, R.style.Confess_SectionLabel);
        head.setText(title);
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hp.topMargin = Math.round(16 * dp);                     // layout_* in a style don't apply from code
        hp.bottomMargin = Math.round(8 * dp);
        s.choices.addView(head, hp);
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        List<TextView> pills = new ArrayList<>();
        String[] names = ctx.getResources().getStringArray(labels);
        for (int i = 0; i < names.length; i++) {
            final int value = i;
            TextView pill = new TextView(ctx);
            pill.setText(names[i]);
            pill.setTextAppearance(R.style.TextAppearance_Confess_Meta);
            pill.setBackgroundResource(R.drawable.bg_studio_subtab);
            pill.setGravity(Gravity.CENTER);
            int v = Math.round(8 * dp);
            pill.setPadding(0, v, 0, v);
            pill.setOnClickListener(x -> pick(pick.apply(chosen, value)));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) lp.setMarginStart(Math.round(8 * dp));
            row.addView(pill, lp);
            pills.add(pill);
        }
        s.choices.addView(row);
        pillRows.add(pills);
    }

    // ── Choosing ─────────────────────────────────────────────────────────────

    private void pick(@NonNull Banner b) {
        if (saving || b.equals(chosen)) return;
        Haptics.tick(ctx);
        boolean newPatternLook = b.colour != chosen.colour || b.tone != chosen.tone || b.blend != chosen.blend
                || b.strength != chosen.strength;
        chosen = b;
        render(true);
        if (!newPatternLook) return;
        // the thumbnails show every pattern with the current colour, mood, blend and strength
        for (int p = 0; p < patterns.size(); p++) patterns.get(p).thumb.setBanner(thumb(p));
    }

    @NonNull
    private Banner thumb(int p) {
        return Banner.of(p, chosen.colour).withBlend(chosen.blend).withTone(chosen.tone)
                .withStrength(chosen.strength).withMotion(Banner.STILL);
    }

    private void render(boolean pop) {
        s.preview.setBanner(chosen);
        String[] names = ctx.getResources().getStringArray(R.array.banner_patterns);
        String[] colourNames = ctx.getResources().getStringArray(R.array.banner_colours);
        String name = chosen.pattern < names.length ? names[chosen.pattern] : "";
        String colour = chosen.colour < colourNames.length ? colourNames[chosen.colour] : "";
        s.previewLabel.setText(chosen.automatic
                ? ctx.getString(R.string.banner_auto_on)
                : ctx.getString(R.string.banner_label, name, colour));
        int amber = ContextCompat.getColor(ctx, R.color.amber), plain = ContextCompat.getColor(ctx, R.color.text_secondary),
                primary = ContextCompat.getColor(ctx, R.color.text_primary);
        for (int p = 0; p < patterns.size(); p++) {
            ItemBannerPatternBinding t = patterns.get(p);
            boolean on = p == chosen.pattern;
            if (t.thumb.getBanner().pattern != p || !pop) t.thumb.setBanner(thumb(p));
            t.frame.setSelected(on);
            t.name.setTextColor(on ? amber : plain);
        }
        for (int c = 0; c < colours.size(); c++) ring(colours.get(c), c == chosen.colour);
        View none = blends.get(0);
        none.setSelected(chosen.blend < 0);
        ((TextView) none).setTextColor(chosen.blend < 0 ? primary : plain);
        for (int c = 1; c < blends.size(); c++) ring(blends.get(c), c - 1 == chosen.blend);
        int[] values = {chosen.tone, chosen.strength, chosen.motion};
        for (int r = 0; r < pillRows.size(); r++) {
            List<TextView> row = pillRows.get(r);
            for (int i = 0; i < row.size(); i++) {
                boolean on = i == values[r];
                row.get(i).setSelected(on);
                row.get(i).setTextColor(on ? primary : plain);
            }
        }
        s.auto.setEnabled(!chosen.automatic);
        s.save.setEnabled(!saving && !chosen.spec().equals(original));
        if (pop) {
            s.preview.setAlpha(0.6f);
            s.preview.animate().alpha(1f).setDuration(Motion.SMALL).start();
        }
    }

    private void ring(@NonNull View holder, boolean on) {
        if (!on) {
            holder.setBackground(null);
            return;
        }
        GradientDrawable r = new GradientDrawable();
        r.setShape(GradientDrawable.OVAL);
        r.setStroke(Math.round(2 * dp), ContextCompat.getColor(ctx, R.color.amber));
        holder.setBackground(r);
    }

    private void save(@Nullable Saved saved) {
        if (saving) return;
        String spec = chosen.spec();
        saving = true;
        s.save.setText(R.string.edit_saving);
        s.save.setEnabled(false);
        UserRepository users = new UserRepository();
        users.updateBanner(spec, new ApiCallback<JsonObject>() {
            @Override public void onSuccess(JsonObject data) {
                me.banner = spec;                            // the cached copy shows it at once
                users.me(new ApiCallback<Me>() {
                    @Override public void onSuccess(Me m) { done(); }
                    @Override public void onError(ApiException e) { done(); }
                });
            }

            private void done() {
                Haptics.click(ctx);
                Toast.makeText(ctx, R.string.banner_saved, Toast.LENGTH_SHORT).show();
                d.dismiss();
                if (saved != null) saved.onSaved(spec);
            }

            @Override public void onError(ApiException e) {
                saving = false;
                Haptics.reject(ctx);
                s.save.setText(R.string.banner_save);
                render(false);
                Toast.makeText(ctx, e.userMessage(ctx), Toast.LENGTH_LONG).show();
            }
        });
    }
}
