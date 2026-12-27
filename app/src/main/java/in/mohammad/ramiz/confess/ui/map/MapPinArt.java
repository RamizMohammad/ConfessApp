package in.mohammad.ramiz.confess.ui.map;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.Typeface;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.ui.components.Aura;
import in.mohammad.ramiz.confess.ui.components.AvatarRenderer;
import in.mohammad.ramiz.confess.ui.components.AvatarSpec;
import in.mohammad.ramiz.confess.ui.components.Conmoji;

/**
 * A person's map pin: their avatar (designed avatar, or an aura with their initial) in a ring —
 * paper for me, amber for others — on a soft amber glow, plus their mood badge. Used by the live map
 * and by the Me page's map and graph card ({@link #card}), so both draw the same "me".
 */
public final class MapPinArt {

    private MapPinArt() { }

    @NonNull
    public static Bitmap bitmap(@NonNull Context ctx, @Nullable String avatar, @Nullable String alias,
                                @Nullable String mood, boolean me, float sizeDp) {
        float dp = ctx.getResources().getDisplayMetrics().density;
        int size = Math.round(sizeDp * dp);
        float c = size / 2f, face = size * 0.30f, ring = Math.max(2f, 2.5f * dp);
        int amber = ContextCompat.getColor(ctx, R.color.amber);
        Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(out);
        Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
        glow.setShader(new RadialGradient(c, c, c, new int[]{(amber & 0x00FFFFFF) | 0x66000000, (amber & 0x00FFFFFF)},
                new float[]{0.35f, 1f}, Shader.TileMode.CLAMP));
        cv.drawCircle(c, c, c, glow);
        face(ctx, cv, c, face, ring, avatar, alias, mood, me, false);
        return out;
    }

    /**
     * My pin on the Me page's map and graph card, {@code sizeDp} wide with its light: the light takes the
     * graph's colour. As a ghost my face fades to grey, a little ghost takes the mood's place and there is no light.
     */
    @NonNull
    public static Bitmap card(@NonNull Context ctx, @Nullable String avatar, @Nullable String alias,
                              @Nullable String mood, int light, boolean ghost, float sizeDp, float faceDp) {
        float dp = ctx.getResources().getDisplayMetrics().density;
        int size = Math.round(sizeDp * dp);
        float c = size / 2f;
        Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(out);
        if (!ghost) {
            Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
            int rgb = light & 0x00FFFFFF;
            glow.setShader(new RadialGradient(c, c, c, new int[]{rgb | 0x8C000000, rgb | 0x29000000, rgb},
                    new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
            cv.drawCircle(c, c, c, glow);
        }
        face(ctx, cv, c, faceDp * dp / 2f, 3f * dp, avatar, alias, mood, true, ghost);
        return out;
    }

    /** The face in its ring, with the badge at its lower right. */
    private static void face(@NonNull Context ctx, @NonNull Canvas cv, float c, float face, float ring,
                             @Nullable String avatar, @Nullable String alias, @Nullable String mood, boolean me, boolean ghost) {
        int amber = ContextCompat.getColor(ctx, R.color.amber);
        Paint ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        ringPaint.setColor(ghost ? 0xFF9A958E : me ? ContextCompat.getColor(ctx, R.color.paper) : amber);
        cv.drawCircle(c, c, face + ring, ringPaint);
        Paint facePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        if (ghost) {                                                      // grey and dim
            android.graphics.ColorMatrix grey = new android.graphics.ColorMatrix(), dim = new android.graphics.ColorMatrix();
            grey.setSaturation(0f);
            dim.setScale(0.62f, 0.62f, 0.62f, 1f);
            grey.postConcat(dim);
            facePaint.setColorFilter(new android.graphics.ColorMatrixColorFilter(grey));
        }
        if (AvatarSpec.isSpec(avatar) || Conmoji.isSpec(avatar)) {
            AvatarSpec spec = Conmoji.isSpec(avatar) ? Conmoji.parse(avatar).toAvatar() : AvatarSpec.parse(avatar);
            Bitmap art = AvatarRenderer.bitmap(spec, Math.round(face * 2));
            BitmapShader sh = new BitmapShader(art, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            android.graphics.Matrix mx = new android.graphics.Matrix();
            mx.setTranslate(c - face, c - face);
            sh.setLocalMatrix(mx);
            facePaint.setShader(sh);
            cv.drawCircle(c, c, face, facePaint);
        } else {
            Aura a = Aura.resolve(avatar);                               // aura presets (no photos on the map)
            facePaint.setShader(new RadialGradient(c - face * 0.3f, c - face * 0.3f, face * 1.4f,
                    new int[]{a.glow, a.mid, a.base}, new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
            cv.drawCircle(c, c, face, facePaint);
            Paint letter = new Paint(Paint.ANTI_ALIAS_FLAG);
            letter.setColor(Color.WHITE);
            letter.setTextAlign(Paint.Align.CENTER);
            letter.setTypeface(Typeface.DEFAULT_BOLD);
            letter.setTextSize(face * 0.95f);
            String initial = alias == null || alias.isEmpty() ? "?" : alias.substring(0, 1).toUpperCase();
            cv.drawText(initial, c, c - (letter.descent() + letter.ascent()) / 2f, letter);
        }
        String emoji = ghost ? null : MapMoods.emoji(mood);
        if (emoji != null || ghost) {                                     // the badge, bottom-right
            float r = face * 0.567f, bx = c + face * 0.78f, by = c + face * 0.78f;
            Paint chip = new Paint(Paint.ANTI_ALIAS_FLAG);
            chip.setColor(ContextCompat.getColor(ctx, R.color.paper));
            cv.drawCircle(bx, by, r, chip);
            android.graphics.drawable.Drawable boo = ghost ? androidx.appcompat.content.res.AppCompatResources.getDrawable(ctx, R.drawable.ic_ghost) : null;
            if (boo != null) {
                boo = boo.mutate();
                boo.setTint(ContextCompat.getColor(ctx, R.color.paper_ink));
                int s = Math.round(r * 0.62f);
                boo.setBounds(Math.round(bx) - s, Math.round(by) - s, Math.round(bx) + s, Math.round(by) + s);
                boo.draw(cv);
            }
            if (emoji == null) return;
            Paint em = new Paint(Paint.ANTI_ALIAS_FLAG);
            em.setTextAlign(Paint.Align.CENTER);
            em.setTextSize(r * 1.25f);
            cv.drawText(emoji, bx, by - (em.descent() + em.ascent()) / 2f, em);
        }
    }

    /** assets/map/confess_style.json, read whole (a compressed asset can come in pieces). */
    @NonNull
    public static String styleJson(@NonNull Context ctx) {
        try (java.io.InputStream in = ctx.getAssets().open("map/confess_style.json");
             java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream()) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            return out.toString("UTF-8");
        } catch (Exception e) {
            return "{\"version\":8,\"sources\":{},\"layers\":[{\"id\":\"bg\",\"type\":\"background\",\"paint\":{\"background-color\":\"#120F1C\"}}]}";
        }
    }
}
