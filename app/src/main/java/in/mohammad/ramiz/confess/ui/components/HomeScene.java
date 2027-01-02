package in.mohammad.ramiz.confess.ui.components;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.data.theme.PageLight;
import in.mohammad.ramiz.confess.data.theme.ThemeTokens;

/**
 * Outside, behind the top of Home: the valley at the hour it really is (morning, day, evening, night
 * by the phone's clock), melting into the page before the first confession ends.
 *
 * One still picture, kept on the GPU: Home only moves and fades the whole view while it scrolls, so
 * nothing here is drawn again until the hour, Super dark or the page's own colours change
 * ({@link #refresh}). The drawing is 390 wide and 360 tall, for a status bar of 44; {@link #setBar}
 * moves it to the real one.
 */
public class HomeScene extends View {

    private static final int MORNING = 0, DAY = 1, EVENING = 2, NIGHT = 3;
    private static final int INK = 0xFF0F0E13;
    /** The sky from top to horizon, and where each colour stands (of 360). */
    private static final int[][] SKY = {
            {0xFF211A33, 0xFF4C324F, 0xFF93586A, 0xFFD98E78, 0xFFF5C48C},
            {0xFF16263A, 0xFF234561, 0xFF3C6E8C, 0xFF74A3B0, 0xFFB9CDBF},
            {0xFF150E18, 0xFF2C1722, 0xFF653328, 0xFFB5663A, 0xFFE79C56},
            {0xFF090810, 0xFF11101C, 0xFF1E1A30, 0xFF2A2140, 0xFF33284A}};
    private static final float[][] AT = {
            {0f, .22f, .45f, .64f, .8f}, {0f, .24f, .48f, .68f, .82f}, {0f, .2f, .43f, .62f, .78f}, {0f, .28f, .55f, .68f, .8f}};
    /** Far mountains, near mountains (each top and foot), forest, field (top and lower). */
    private static final int[][] LAND = {
            {0xFF9A5E70, 0xFFD08F80, 0xFF64405A, 0xFF8F5C68, 0xFF3C2638, 0xFF3A2537, 0xFF18121D},
            {0xFF3F6E82, 0xFF78A0A4, 0xFF2A4B5E, 0xFF45707C, 0xFF1C3440, 0xFF203640, 0xFF11161D},
            {0xFF8E4A3C, 0xFFC67A4C, 0xFF5E3038, 0xFF8E4F42, 0xFF3A1F2A, 0xFF38202A, 0xFF17101A},
            {0xFF2A2440, 0xFF3A3054, 0xFF1E1A30, 0xFF2A2440, 0xFF14111F, 0xFF17131F, 0xFF100E17}};
    private static final float[] STAR = {.15f, 0f, .75f, 1f}, WINDOW = {.35f, 0f, 1f, 1f};
    /** x, y, radius and strength of each star, in tenths. */
    private static final int[] STARS = {
            142, 180, 8, 9, 402, 306, 6, 6, 688, 112, 10, 7, 930, 420, 5, 8, 1210, 196, 7, 5, 1462, 88, 9, 9, 1684, 352, 6, 7,
            1905, 214, 11, 6, 2148, 96, 6, 9, 2386, 402, 8, 5, 2604, 168, 7, 8, 2870, 288, 10, 7, 3092, 74, 6, 6, 3344, 236, 8, 9,
            3568, 398, 6, 5, 3752, 142, 9, 8, 260, 562, 7, 5, 612, 688, 6, 7, 1022, 604, 9, 4, 1398, 742, 6, 6, 1788, 590, 7, 8,
            2208, 726, 8, 4, 2690, 612, 6, 7, 3174, 708, 9, 5, 3622, 624, 6, 6, 82, 860, 6, 4, 846, 934, 7, 5, 1610, 968, 6, 4,
            2434, 902, 7, 6, 3420, 948, 6, 4, 1140, 1180, 6, 3, 2050, 1224, 7, 3, 2946, 1160, 6, 4, 3790, 1210, 6, 3};
    /** Middle, height, width and strength of each long cloud. */
    private static final float[][] CLOUDS = {{70, 96, 150, .20f}, {300, 84, 170, .16f}, {210, 150, 190, .22f}, {20, 164, 170, .2f}};
    /** The houses at the right: x, y of the ground, size, and a second window or not. */
    private static final float[][] HOUSES = {{290.6f, 97.6f, 11.2f, 0}, {312f, 100f, 13.8f, 1}, {337.4f, 96.4f, 11.9f, 0}, {362.7f, 99.5f, 13.8f, 1}};

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), rub = new Paint();
    private final float dp;
    private float bar = 44f;
    private int hour = -1;
    private boolean dim;
    /** A picture of the evening by itself, down to its last line (a card to share): no clock, no theme, no melting. */
    private boolean still;
    /** Only what is far away: the sky, the mountains and the forest. Another view draws the ground in front (the Journey). */
    private boolean far;
    /** My banner's colours when this was painted (0 = the scene's own). */
    private long light;
    /** The scene's colours as they are now: sky, land, clouds, and the light of the hour. */
    private int[] sky, land;
    private int cloud, shine;

    public HomeScene(@NonNull Context c) {
        this(c, null);
    }

    public HomeScene(@NonNull Context c, @Nullable AttributeSet a) {
        super(c, a);
        dp = getResources().getDisplayMetrics().density;
        rub.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_OUT));
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        setLayerType(LAYER_TYPE_HARDWARE, null);
        refresh();
    }

    /** Is it another part of the day, or did Super dark change? Then paint it again. */
    public void refresh() {
        if (still) return;
        int h = java.time.LocalTime.now().getHour();
        int now = h >= 5 && h < 9 ? MORNING : h >= 9 && h < 17 ? DAY : h >= 17 && h < 21 ? EVENING : NIGHT;
        boolean dark = ThemeTokens.superDark();
        long mine = PageLight.on(getContext()) ? ThemeTokens.pageLight() : 0;
        if (now == hour && dark == dim && mine == light) return;
        hour = now;
        dim = dark;
        light = mine;
        mix();
        invalidate();
    }

    /** Always this evening, in its own colours, as tall as the view is: for a picture that leaves the app. */
    public void picture() {
        still = true;
        hour = EVENING;
        dim = false;
        light = 0;
        bar = 104f;                                          // more sky: words stand in it
        setLayerType(LAYER_TYPE_NONE, null);                 // drawn at the size of the picture, not of the view
        mix();
        requestLayout();
        invalidate();
    }

    /** Without the field and the houses, and not melting: something else stands in front of it. */
    public void onlyFar() {
        far = true;
        invalidate();
    }

    /** The forest, at this hour. */
    public int forest() {
        return land[4];
    }

    /** A colour of the ground in front, the way everything outside looks now: my banner's light, Super dark. */
    public int dress(int color) {
        int c = light == 0 ? color : hue(color, ContextCompat.getColor(getContext(), R.color.light_ember) | 0xFF000000, .7f);
        return dim ? ColorUtils.blendARGB(c, 0xFF000000, .55f) : c;
    }

    /** The colours of this hour; with "Use in the whole app" everything outside takes my banner's two. */
    private void mix() {
        sky = SKY[hour].clone();
        land = LAND[hour].clone();
        cloud = hour == DAY ? 0xFFE8F0EE : hour == NIGHT ? 0xFF8E84A8 : 0xFFF9C689;
        shine = hour == MORNING ? 0x9EFFE0A6 : hour == EVENING ? 0x6BFFE0A6 : 0x47CFC6E8;
        if (light == 0) return;
        int high = ContextCompat.getColor(getContext(), R.color.light_ember) | 0xFF000000;
        int low = ContextCompat.getColor(getContext(), R.color.light_ember_low) | 0xFF000000;
        for (int i = 1; i < sky.length; i++) {
            float t = i / (sky.length - 1f);
            sky[i] = ColorUtils.blendARGB(sky[i], ColorUtils.blendARGB(sky[0], ColorUtils.blendARGB(high, low, t), t), .7f);
        }
        for (int i = 0; i < land.length; i++) land[i] = hue(land[i], i == 1 || i == 3 ? low : high, .7f);
        cloud = hue(cloud, low, .7f);
        shine = (shine & 0xFF000000) | (hue(shine | 0xFF000000, low, .7f) & 0x00FFFFFF);
    }

    /** As light or dark as it was, in the hue of another colour. */
    private static int hue(int c, int of, float much) {
        float[] a = new float[3], b = new float[3];
        ColorUtils.colorToHSL(c, a);
        ColorUtils.colorToHSL(of, b);
        b[1] = Math.min(b[1], Math.max(.3f, a[1]));
        b[2] = a[2];
        return ColorUtils.blendARGB(c, ColorUtils.HSLToColor(b), much);
    }

    /**
     * The light a story lamp throws on the air around it: the sky right behind the lamps, only brighter,
     * with a little of the lamp's own warmth. So it belongs to every hour, and to my banner's colours.
     */
    public int lampLight() {
        float[] at = AT[hour], hsl = new float[3];
        float y = .42f;                                      // where the lamps hang, of the drawing's height
        int i = 1;
        while (i < at.length - 1 && at[i] < y) i++;
        int behind = ColorUtils.blendARGB(sky[i - 1], sky[i], (y - at[i - 1]) / (at[i] - at[i - 1]));
        ColorUtils.colorToHSL(ColorUtils.blendARGB(behind, shine | 0xFF000000, .25f), hsl);
        hsl[1] = Math.max(.28f, Math.min(.62f, hsl[1]));
        hsl[2] = hour == NIGHT ? .6f : .66f;
        int warm = ColorUtils.blendARGB(ColorUtils.HSLToColor(hsl), 0xFFFFC470, light == 0 ? .22f : .1f);
        float strong = hour == NIGHT ? .5f : hour == DAY ? .46f : .56f;
        return ColorUtils.setAlphaComponent(warm, Math.round(255 * strong * (dim ? .6f : 1f)));
    }

    /** Seen from further down in the valley: this many units of the drawing are above the screen, in pixels. */
    public float above(int units, int width) {
        return units * up(width);
    }

    /** How tall the status bar is, in pixels. */
    public void setBar(int px) {
        float to = px / dp;
        if (to == bar) return;
        bar = to;
        requestLayout();
        invalidate();
    }

    /** One unit of the drawing upwards: as wide as the page asks, but never a wall of sky on a tablet. */
    private float up(int width) {
        return Math.min(width / 390f, 1.2f * dp);
    }

    @Override
    protected void onMeasure(int ws, int hs) {
        int w = MeasureSpec.getSize(ws);
        if (still) {
            setMeasuredDimension(w, MeasureSpec.getSize(hs));
            return;
        }
        setMeasuredDimension(w, Math.max(1, Math.round(360 * up(w) + (bar - 44) * dp)));
    }

    @Override
    protected void onDraw(@NonNull Canvas c) {
        float sx = getWidth() / 390f, sy = up(getWidth());
        c.translate(0, (bar - 44) * dp);
        c.save();
        c.scale(sx, sy);

        fill.setColor(INK);                                  // whole: a gradient takes the paint's own alpha
        fill.setShader(new LinearGradient(0, 0, 0, 360, sky, AT[hour], Shader.TileMode.CLAMP));
        c.drawRect(0, -80, 390, 360, fill);
        fill.setShader(null);

        for (int i = 0; STAR[hour] > 0f && i < STARS.length; i += 4) {
            fill.setColor(ColorUtils.setAlphaComponent(0xFFFFF4DE, Math.round(25.5f * STARS[i + 3] * STAR[hour])));
            c.drawCircle(STARS[i] / 10f, STARS[i + 1] / 10f, STARS[i + 2] / 10f, fill);
        }
        lightOfTheHour(c, sy / sx);
        clouds(c);

        c.save();
        c.translate(0, 116);
        hills(c, R.string.path_dusk_m1, 22, land[0], land[1]);
        hills(c, R.string.path_dusk_m2, 58, land[2], land[3]);
        c.translate(0, 28);
        fill.setColor(land[4]);
        c.drawPath(outline(R.string.path_dusk_forest), fill);
        if (far) {
            c.drawRect(0, 117, 390, 216, fill);
        } else {
            fill.setColor(INK);
            fill.setShader(new LinearGradient(0, 70, 0, 170, land[5], land[6], Shader.TileMode.CLAMP));
            c.drawPath(outline(R.string.path_dusk_field), fill);
            fill.setShader(null);
            for (float[] h : HOUSES) house(c, h);
        }
        c.restore();

        if (dim) {
            fill.setColor(0x99000000);
            c.drawRect(0, -80, 390, 360, fill);
        }
        // A little darker behind the bar, and gone before the first confession ends
        fill.setColor(INK);
        fill.setShader(new LinearGradient(0, 0, 0, 108, 0x590F0E13, 0x000F0E13, Shader.TileMode.CLAMP));
        c.drawRect(0, -80, 390, 108, fill);
        fill.setShader(null);
        if (still || far) {
            c.restore();
            return;
        }
        rub.setShader(new LinearGradient(0, 222, 0, 330, 0x00000000, 0xFF000000, Shader.TileMode.CLAMP));
        c.drawRect(0, 222, 390, 361, rub);
        c.restore();
    }

    /** The sun just up, the glow where it went down, or the moon. */
    private void lightOfTheHour(@NonNull Canvas c, float round) {
        if (hour == DAY) return;
        float x = hour == MORNING ? 82 : hour == EVENING ? 292 : 226, y = hour == MORNING ? far ? 176 : 134 : hour == EVENING ? 186 : 68;
        float reach = hour == MORNING ? 130 : hour == EVENING ? 150 : 80;
        fill.setColor(INK);
        fill.setShader(new RadialGradient(x, y, reach, shine, shine & 0x00FFFFFF, Shader.TileMode.CLAMP));
        c.drawCircle(x, y, reach, fill);
        fill.setShader(null);
        if (hour == EVENING) return;                         // names stand here: the sun itself has just set
        c.save();
        c.scale(round, 1f, x, y);
        fill.setColor(hour == MORNING ? 0xFFFFE3B0 : 0xFFF4E8CF);
        c.drawCircle(x, y, hour == MORNING ? 20 : 13, fill);
        c.restore();
    }

    private void clouds(@NonNull Canvas c) {
        Path p = new Path();
        for (float[] k : CLOUDS) {
            float x = k[0], y = k[1], w = k[2];
            p.rewind();
            p.moveTo(x - w / 2, y);
            p.quadTo(x - w * .2f, y - 7, x, y - 6);
            p.quadTo(x + w * .24f, y - 10, x + w / 2, y);
            p.quadTo(x + w * .2f, y + 4, x, y + 3);
            p.quadTo(x - w * .25f, y + 4, x - w / 2, y);
            p.close();
            fill.setColor(ColorUtils.setAlphaComponent(cloud, Math.round(255 * k[3])));
            c.drawPath(p, fill);
        }
    }

    private void hills(@NonNull Canvas c, int path, float top, int high, int low) {
        fill.setColor(INK);
        fill.setShader(new LinearGradient(0, top, 0, top + 105, high, low, Shader.TileMode.CLAMP));
        c.drawPath(outline(path), fill);
        fill.setShader(null);
    }

    private void house(@NonNull Canvas c, @NonNull float[] h) {
        float x = h[0], y = h[1], s = h[2], t = s * .62f;
        fill.setColor(0xFF2A1824);
        c.drawRect(x - s / 2, y - t, x + s / 2, y, fill);
        Path roof = new Path();
        roof.moveTo(x - s * .62f, y - t);
        roof.lineTo(x - s * .1f, y - t - s * .46f);
        roof.lineTo(x + s * .62f, y - t);
        roof.close();
        fill.setColor(0xFF1C1019);
        c.drawPath(roof, fill);
        float lit = WINDOW[hour];
        if (lit == 0f) return;
        fill.setColor(INK);
        fill.setShader(new RadialGradient(x - s * .12f, y - t * .5f, s * 1.05f, ColorUtils.setAlphaComponent(0xFFFFC870, Math.round(140 * lit)), 0x00FFC870, Shader.TileMode.CLAMP));
        c.drawCircle(x - s * .12f, y - t * .5f, s * 1.05f, fill);
        fill.setShader(null);
        fill.setColor(ColorUtils.setAlphaComponent(0xFFFFD890, Math.round(255 * lit)));
        c.drawRect(x - s * .24f, y - t * .74f, x - s * .02f, y - t * .3f, fill);
        if (h[3] > 0) c.drawRect(x + s * .14f, y - t * .74f, x + s * .3f, y - t * .3f, fill);
    }

    /** A lit window of the house at the far right, in this view's pixels: a new letter leaves from here. */
    @NonNull
    public float[] window() {
        float[] h = HOUSES[3];
        return new float[]{(h[0] - 2) * getWidth() / 390f, (144 + h[1] - 5) * up(getWidth()) + (bar - 44) * dp};
    }

    @NonNull
    private Path outline(int res) {
        return BannerScenes.outline(getContext().getString(res));
    }
}
