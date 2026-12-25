package in.mohammad.ramiz.confess.ui.avatar;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import in.mohammad.ramiz.confess.ui.components.AvatarRenderer;
import in.mohammad.ramiz.confess.ui.components.AvatarSpec;

/**
 * A studio choice tile: the avatar zoomed in on what that part changes (eye tiles show eyes,
 * mouth tiles show mouths), cropped to a rounded square. It renders only its own tile-sized
 * bitmap, off the main thread; the last picture stays until the new one is ready.
 */
public class AvatarTileView extends View {

    /** Where a tile looks: focus (x, y) in the avatar's 100 × 100 box, and how far in. */
    public enum Frame {
        FULL(50, 50, 1f), HAIR(50, 40, 1.25f), FACE(50, 52, 1.6f), EYES(50, 46f, 2.5f),
        BROWS(50, 41f, 2.4f), NOSE(50, 53f, 3.3f), MOUTH(50, 65f, 3f), GLASSES(50, 47f, 1.95f),
        EARS(50, 54f, 1.8f), BEARD(50, 65f, 1.9f), BODY(50, 95f, 1.75f), SCENE(50, 50, 1f);

        final float x, y, zoom;

        Frame(float x, float y, float zoom) {
            this.x = x;
            this.y = y;
            this.zoom = zoom;
        }
    }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF bounds = new RectF();
    private final float radius;
    @Nullable private AvatarSpec spec;
    private Frame frame = Frame.FULL;
    @Nullable private volatile String wantedKey;                      // read by the worker too

    public AvatarTileView(Context context) {
        this(context, null);
    }

    public AvatarTileView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        radius = 14 * context.getResources().getDisplayMetrics().density;
    }

    public void setAvatar(@NonNull AvatarSpec spec, @NonNull Frame frame) {
        if (frame != this.frame) paint.setShader(null);               // another kind of tile: don't flash the old one
        this.spec = spec;
        this.frame = frame;
        render();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        render();
    }

    private void render() {
        final int w = getWidth(), h = getHeight();
        if (spec == null || w <= 0 || h <= 0) return;
        final AvatarSpec s = spec;
        final Frame f = frame;
        final String key = s.encode() + "|" + f + "|" + w + "x" + h;
        if (key.equals(wantedKey)) return;
        wantedKey = key;
        final Bitmap[] out = new Bitmap[1];
        AvatarRenderer.background(() -> {
            if (key.equals(wantedKey)) out[0] = picture(s, f, w, h);  // scrolled away already? skip it
        }, () -> {
            if (out[0] == null || !key.equals(wantedKey)) return;
            paint.setShader(new BitmapShader(out[0], Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
            invalidate();
        });
    }

    private static Bitmap picture(AvatarSpec s, Frame f, int w, int h) {
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        float size = Math.max(w, h) * f.zoom;                         // the whole avatar, this big
        // Focus in the middle, but never past an edge (the tile is always fully covered)
        c.translate(clamp(w / 2f - f.x / 100f * size, w - size, 0), clamp(h / 2f - f.y / 100f * size, h - size, 0));
        c.scale(size / 100f, size / 100f);
        AvatarRenderer.draw(c, s, f == Frame.SCENE, Math.round(size));
        return bmp;
    }

    private static float clamp(float v, float min, float max) {
        return Math.max(min, Math.min(max, v));
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        if (paint.getShader() == null) return;
        bounds.set(0, 0, getWidth(), getHeight());
        canvas.drawRoundRect(bounds, radius, radius, paint);
    }
}
