package in.mohammad.ramiz.confess.ui.home;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * The quiet night behind Home's page: sky, a few stars, a low moon, two hills. It's drawn once and only slides
 * (SidePanel keeps it as one picture while it's on screen). The sky is as wide as the phone; the hills stand on
 * the bottom edge. All numbers are for a screen 390 wide.
 */
public final class NightView extends View {

    /** The size the picture was drawn at. */
    private static final float WIDE = 390, TALL = 844;
    /** x, y, radius, how bright. */
    private static final float[] STARS = {49.5f, 152f, .84f, .42f, 64.8f, 172.5f, .97f, .44f, 151.5f, 61.2f, .4f, .37f, 175.6f, 27.9f, .96f, .3f,
            69.8f, 22.5f, 1.1f, .55f, 262.5f, 137.2f, .42f, .34f, 149.3f, 37.2f, 1.07f, .36f, 46.4f, 177.5f, .49f, .64f, 135.9f, 124.4f, .64f, .42f,
            56.1f, 21.4f, 1.01f, .3f, 234.1f, 55.7f, 1.08f, .63f, 226.4f, 166.6f, .81f, .54f, 36.7f, 109.3f, .98f, .28f, 277f, 191.5f, .69f, .36f,
            135.4f, 91.2f, 1.1f, .37f, 8.1f, 32.7f, .9f, .68f, 148.8f, 112.3f, .79f, .55f, 66.6f, 135.8f, .79f, .49f, 54.2f, 48f, .64f, .64f,
            104f, 133.4f, .61f, .23f, 19.7f, 176.7f, .94f, .37f, 205f, 149.2f, 1.03f, .66f, 122.1f, 211.8f, 1.07f, .48f, 265f, 112.2f, .66f, .3f,
            262.8f, 46.5f, .45f, .58f, 232.2f, 110.6f, .99f, .21f};

    private final Paint sky = new Paint(), star = new Paint(Paint.ANTI_ALIAS_FLAG), moon = new Paint(Paint.ANTI_ALIAS_FLAG),
            glow = new Paint(Paint.ANTI_ALIAS_FLAG), hill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path far = new Path(), near = new Path();

    public NightView(@NonNull Context c) {
        this(c, null);
    }

    public NightView(@NonNull Context c, @Nullable AttributeSet a) {
        super(c, a);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        moon.setColor(0xFFF8D5A0);
        glow.setShader(new RadialGradient(244, 86, 58, 0x4DF6C98A, 0x00F6C98A, Shader.TileMode.CLAMP));
        // It slides in from 26 to the left: both hills go on past the edges
        far.moveTo(-40, 714);
        far.lineTo(0, 706);
        far.quadTo(60, 672, 126, 690);
        far.quadTo(192, 708, 270, 676);
        far.quadTo(330, 658, 390, 690);
        far.lineTo(440, 684);
        far.lineTo(440, TALL + 2);
        far.lineTo(-40, TALL + 2);
        far.close();
        near.moveTo(-40, 734);
        near.lineTo(0, 726);
        near.quadTo(80, 704, 170, 720);
        near.quadTo(280, 740, 390, 708);
        near.lineTo(440, 706);
        near.lineTo(440, TALL + 2);
        near.lineTo(-40, TALL + 2);
        near.close();
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        sky.setShader(new LinearGradient(0, 0, 0, h, new int[]{0xFF121019, 0xFF1D1723, 0xFF3D2832, 0xFF4E3236},
                new float[]{0f, .5f, .82f, 1f}, Shader.TileMode.CLAMP));
    }

    /** How big one unit of the drawing is; a tablet's night isn't blown up. */
    float unit() {
        return Math.min(getWidth() / WIDE, getResources().getDisplayMetrics().density * 1.15f);
    }

    @Override
    protected void onDraw(@NonNull Canvas c) {
        int w = getWidth(), h = getHeight();
        if (w == 0) return;
        float u = unit();
        c.drawRect(0, 0, w, h, sky);
        c.save();
        c.scale(u, u);
        for (int i = 0; i < STARS.length; i += 4) {
            star.setColor(0x00FFF2DC | Math.round(255 * STARS[i + 3]) << 24);
            c.drawCircle(STARS[i], STARS[i + 1], STARS[i + 2], star);
        }
        c.drawCircle(244, 86, 58, glow);
        c.drawCircle(244, 86, 13, moon);
        c.restore();

        c.save();
        c.translate(0, h - TALL * u);
        c.scale(w / WIDE, u);                                      // as wide as the screen, also on a tablet
        hill.setColor(0xFF2A1C2A);
        c.drawPath(far, hill);
        hill.setColor(0xFF1C131F);
        c.drawPath(near, hill);
        c.restore();
    }
}
