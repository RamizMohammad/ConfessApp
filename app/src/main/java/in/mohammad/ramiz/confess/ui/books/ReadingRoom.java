package in.mohammad.ramiz.confess.ui.books;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.BlendMode;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.Interpolator;
import android.view.animation.LinearInterpolator;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Random;

import in.mohammad.ramiz.confess.ui.util.Motion;

/**
 * Books, behind the page: a small library at night. A wall of books up to the ceiling, a ladder on a rail that rolls to
 * the shelf one looks at, and a table under a lamp. The books I'm reading stand on that table ({@link BooksOnTable});
 * they belong to the page over this.
 *
 * The drawing is 390 wide and 420 high, the table's edge is at y = 310. The wall is drawn once. The whole room is one
 * picture for the screen, so that scrolling only moves and fades it.
 */
public final class ReadingRoom extends FrameLayout {

    static final float WIDE = 390, HIGH = 420;
    private static final float LADDER_WIDE = 80, LADDER_TOP = 90, LADDER_HIGH = 334, LAMP_WIDE = 96, LAMP_HIGH = 92;
    private static final long LIGHT_MS = 900, ROLL_MS = 900, SWAY_MS = 1800;
    private static final Interpolator MOVE = new PathInterpolator(.4f, 0f, .2f, 1f);
    /** The books' backs, and how much of the lamp's light reaches the wall. */
    private static final int[] BACKS = {0xFF5A2E2C, 0xFF6E3F2C, 0xFF3D2C42, 0xFF2F3A4E, 0xFF3E4A3C, 0xFF7A5A38, 0xFF8A7458, 0xFF4A2A38, 0xFF62483A,
            0xFF9A8464, 0xFF2C2A3C, 0xFF703A34};
    private static final float ON_WALL = .62f, ON_LADDER = .78f;
    private static final int[] SHELVES = {46, 132, 218, 304};

    private final View wall, ladder, table, lamp;
    private final Light light;
    private float u = 1, side, glow = 1, at = Float.NaN;
    private int drop, sized;
    private boolean dark;
    @Nullable private ValueAnimator lighting, swaying;

    public ReadingRoom(@NonNull Context c) {
        this(c, null);
    }

    public ReadingRoom(@NonNull Context c, @Nullable AttributeSet a) {
        super(c, a);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        setLayerType(LAYER_TYPE_HARDWARE, null);
        setClipChildren(false);
        wall = new Wall(c);
        ladder = new Ladder(c);
        light = new Light(c);
        table = new Table(c);
        lamp = new Lamp(c);
        for (View v : new View[]{wall, ladder, light, table, lamp}) addView(v, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
    }

    // ── Where things are ─────────────────────────────────────────────────────

    /** Pixels of one unit of the drawing on a screen this wide. A tablet's room isn't blown up. */
    static float unit(int wide, float density) {
        return Math.min(wide / WIDE, density * 1.25f);
    }

    /** How far down the room starts, for a bar that ends at {@code bar}. */
    static int drop(int bar, float unit) {
        return Math.max(0, bar - Math.round(92 * unit));
    }

    public void setDrop(int px) {
        if (drop == px) return;
        drop = px;
        sized = 0;
        requestLayout();
    }

    private void size(int w) {
        sized = w;
        u = unit(w, getResources().getDisplayMetrics().density);
        side = (w - WIDE * u) / 2f;
        box(ladder, 0, LADDER_TOP, LADDER_WIDE, LADDER_HIGH);
        box(lamp, 147, -6, LAMP_WIDE, LAMP_HIGH);
        lamp.setPivotX(LAMP_WIDE * u / 2f);
        lamp.setPivotY(-drop);                                     // it hangs from the ceiling
        if (!Float.isNaN(at)) ladder.setTranslationX(side + at * u);
        for (View v : new View[]{wall, ladder, light, table, lamp}) v.invalidate();
    }

    private void box(@NonNull View v, float x, float y, float w, float h) {
        LayoutParams lp = (LayoutParams) v.getLayoutParams();
        lp.gravity = android.view.Gravity.LEFT | android.view.Gravity.TOP;
        lp.width = Math.round(w * u);
        lp.height = Math.round(h * u);
        lp.leftMargin = Math.round(x == 0 ? 0 : side + x * u);
        lp.topMargin = drop + Math.round(y * u);
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int w = MeasureSpec.getSize(widthSpec);
        if (w > 0 && w != sized) size(w);
        super.onMeasure(widthSpec, MeasureSpec.makeMeasureSpec(drop + Math.round(HIGH * u), MeasureSpec.EXACTLY));
    }

    // ── Moving ───────────────────────────────────────────────────────────────

    /** Before one comes in: the lamp is off. */
    void unlit() {
        glow = .08f;
        light.invalidate();
        lamp.invalidate();
    }

    /** The lamp goes on, and still moves a little from the hand. */
    void lightUp() {
        float from = glow;
        if (lighting != null) lighting.cancel();
        if (!Motion.enabled()) {
            glow = 1;
            light.invalidate();
            lamp.invalidate();
            return;
        }
        lighting = ValueAnimator.ofFloat(from, 1f);
        lighting.setDuration(LIGHT_MS);
        lighting.addUpdateListener(v -> {
            glow = (float) v.getAnimatedValue();
            light.invalidate();
            lamp.invalidate();
        });
        lighting.start();
        sway(4);
    }

    void sway(float degrees) {
        if (!Motion.enabled() || !isAttachedToWindow()) return;
        float now = lamp.getRotation(), push = degrees * 1.3f, all = SWAY_MS / 1000f;
        if (swaying != null) swaying.cancel();
        swaying = ValueAnimator.ofFloat(0f, all);
        swaying.setDuration(SWAY_MS);
        swaying.setInterpolator(new LinearInterpolator());
        swaying.addUpdateListener(v -> {
            float t = (float) v.getAnimatedValue();
            double less = Math.exp(-2.4 * t) * Math.min(1, (all - t) / .3f);
            lamp.setRotation((float) (less * (now * Math.cos(9 * t) + push * Math.sin(9 * t))));
        });
        swaying.start();
    }

    /** The ladder rolls to the shelf: 0 Library, 1 Updated, 2 New. */
    void ladderTo(int shelf, boolean animate) {
        float to = shelf == 0 ? -2.5f : shelf == 1 ? 62 : 263;
        if (at == to) return;
        at = to;
        ladder.animate().cancel();
        float x = side + to * u;
        if (animate && Motion.enabled() && sized > 0) ladder.animate().translationX(x).setDuration(ROLL_MS).setInterpolator(MOVE).start();
        else ladder.setTranslationX(x);
    }

    /** Super dark: hardly any light. */
    void setDark(boolean on) {
        if (dark == on) return;
        dark = on;
        lamp.invalidate();
        setForeground(on ? new android.graphics.drawable.ColorDrawable(0x94000000) : null);
    }

    @Override
    protected void onDetachedFromWindow() {
        if (lighting != null) lighting.end();
        if (swaying != null) swaying.end();
        super.onDetachedFromWindow();
    }

    // ── Drawing ──────────────────────────────────────────────────────────────

    private static int less(int color, float light) {
        return 0xFF000000 | Math.round((color >> 16 & 255) * light) << 16 | Math.round((color >> 8 & 255) * light) << 8 | Math.round((color & 255) * light);
    }

    private abstract class Piece extends View {
        final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), line = new Paint(Paint.ANTI_ALIAS_FLAG);

        Piece(@NonNull Context c) {
            super(c);
            line.setStyle(Paint.Style.STROKE);
        }

        void color(int c) {
            fill.setShader(null);
            fill.setColor(c);
        }
    }

    /** Four shelves of books, bay beside bay for as wide as the screen is, and the rail the ladder hangs on. */
    private final class Wall extends Piece {
        Wall(@NonNull Context c) {
            super(c);
        }

        @Override
        protected void onDraw(@NonNull Canvas c) {
            c.drawColor(less(0xFF160E10, ON_WALL));
            c.translate(side, drop);
            c.scale(u, u);
            int first = (int) Math.floor((-side / u + 4) / 136), last = (int) Math.floor((390 + side / u + 4) / 136);
            Random r = new Random(11);
            RectF box = new RectF();
            for (int i = -1; i < SHELVES.length; i++) {
                int foot = i < 0 ? SHELVES[0] - 86 : SHELVES[i];     // over the ceiling line of the drawing, under a tall status bar
                if (i < 0 && drop < 40) continue;
                for (int bay = first; bay <= last; bay++) books(c, r, box, -4 + 136 * bay, 122 + 136 * bay, foot);
                float l = -side / u - 2, w = 394 + 2 * side / u;
                color(less(0xFF2E1B16, ON_WALL));
                c.drawRect(l, foot, l + w, foot + 8, fill);
                color(less(0xFF794F32, ON_WALL));
                c.drawRect(l, foot, l + w, foot + 1.4f, fill);
                color(0x47000000);
                c.drawRect(l, foot + 8, l + w, foot + 17, fill);
            }
            for (int bay = first; bay <= last; bay++) {
                float x = 122 + 136 * bay;
                color(less(0xFF2A1814, ON_WALL));
                c.drawRect(x, -drop / u, x + 10, 312, fill);
                color(less(0xFF623F29, ON_WALL));
                c.drawRect(x, -drop / u, x + 1.3f, 312, fill);
            }
            color(0xFF6E4A2C);
            c.drawRect(-side / u, 100, 390 + side / u, 104, fill);
            color(0xB3E0AE70);
            c.drawRect(-side / u, 100, 390 + side / u, 101.2f, fill);
        }

        private void books(@NonNull Canvas c, @NonNull Random r, @NonNull RectF box, float from, float to, float foot) {
            float x = from;
            while (x < to - 9) {
                if (r.nextFloat() < .07f && x < to - 30) {          // one leans on its neighbour
                    int h = 50 + r.nextInt(11);
                    color(less(BACKS[r.nextInt(BACKS.length)], ON_WALL));
                    c.save();
                    c.rotate(12, x + 4, foot);
                    c.drawRoundRect(x + 4, foot - h, x + 15, foot, 1.5f, 1.5f, fill);
                    c.restore();
                    x += 26;
                    continue;
                }
                if (r.nextFloat() < .05f) {                         // one is lent
                    x += 12 + r.nextInt(9);
                    continue;
                }
                int[] wide = {8, 9, 10, 11, 12, 14, 17};
                float w = Math.min(wide[r.nextInt(wide.length)], to - x);
                int h = 48 + r.nextInt(21);
                color(less(BACKS[r.nextInt(BACKS.length)], ON_WALL));
                box.set(x, foot - h, x + w - .8f, foot);
                c.drawRoundRect(box, 1.5f, 1.5f, fill);
                if (r.nextFloat() < .6f) {                          // gold on its back
                    line.setColor(less(0xFFF1D9A8, ON_WALL) & 0x57FFFFFF);
                    line.setStrokeWidth(1.1f);
                    c.drawLine(x + 1.6f, foot - h + 7, x + w - 2.4f, foot - h + 7, line);
                    c.drawLine(x + 1.6f, foot - 9, x + w - 2.4f, foot - 9, line);
                }
                x += w;
            }
        }
    }

    private final class Ladder extends Piece {
        Ladder(@NonNull Context c) {
            super(c);
            line.setStrokeCap(Paint.Cap.ROUND);
        }

        private void rail(@NonNull Canvas c, float x, float to, float width, int color) {
            line.setStrokeWidth(width);
            line.setColor(color);
            c.drawLine(x, 6, x, to, line);
        }

        @Override
        protected void onDraw(@NonNull Canvas c) {
            c.scale(u, u);
            c.translate(14, 4);
            line.setStrokeWidth(9);                                 // its shadow on the wall
            line.setColor(0x52000000);
            c.drawLine(-1, 14, -1, 330, line);
            c.drawLine(43, 14, 43, 330, line);
            int dark = less(0xFF2A1710, ON_LADDER), wood = less(0xFFA46C3E, ON_LADDER);
            rail(c, 10, 326, 8, dark);
            rail(c, 54, 326, 8, dark);
            rail(c, 9, 326, 5, wood);
            rail(c, 53, 326, 5, wood);
            rail(c, 8, 326, 1.2f, less(0xFFD79A5E, ON_LADDER) & 0xCCFFFFFF);
            rail(c, 52, 326, 1.2f, less(0xFFD79A5E, ON_LADDER) & 0xCCFFFFFF);
            for (int y = 34; y < 320; y += 38) {
                line.setStrokeWidth(7);
                line.setColor(dark);
                c.drawLine(11, y, 52, y, line);
                line.setStrokeWidth(4.4f);
                line.setColor(wood);
                c.drawLine(11, y - .6f, 52, y - .6f, line);
            }
            color(less(0xFFC98842, ON_LADDER));
            c.drawCircle(9, 8, 6, fill);
            c.drawCircle(53, 8, 6, fill);
        }
    }

    /** The dark of the room, and the lamp's light in it. */
    private final class Light extends Piece {
        private final Shader dusk = new LinearGradient(0, 0, 0, HIGH, new int[]{0xCC0F0C10, 0x570F0C10, 0x2E0F0C10, 0x800F0C10, 0x800F0C10},
                new float[]{0, 100 / HIGH, 190 / HIGH, 316 / HIGH, 1}, Shader.TileMode.CLAMP);
        private final Shader round = new RadialGradient(195, 180, 236, new int[]{0x9EFFD28C, 0x4DF0A552, 0x14E28846, 0x00E28846},
                new float[]{0, .34f, .7f, 1}, Shader.TileMode.CLAMP);
        private final Shader cone = new LinearGradient(0, 82, 0, 330, 0x57FFE3AE, 0x00FFE3AE, Shader.TileMode.CLAMP);
        private final Path beam = new Path();
        private final Paint shine = new Paint(Paint.ANTI_ALIAS_FLAG);

        Light(@NonNull Context c) {
            super(c);
            shine.setBlendMode(BlendMode.SCREEN);
            beam.moveTo(168, 82);
            beam.lineTo(58, 330);
            beam.lineTo(332, 330);
            beam.lineTo(222, 82);
            beam.close();
        }

        @Override
        protected void onDraw(@NonNull Canvas c) {
            c.translate(side, drop);
            c.scale(u, u);
            fill.setShader(dusk);
            c.drawRect(-side / u, -drop / u, 390 + side / u, HIGH, fill);
            shine.setAlpha(Math.round(255 * glow));
            shine.setShader(round);
            c.drawCircle(195, 180, 236, shine);
            shine.setShader(cone);
            c.drawPath(beam, shine);
        }
    }

    private final class Table extends Piece {
        private final Shader wood = new LinearGradient(0, 310, 0, HIGH, new int[]{0xFF8A5636, 0xFF5E3A26, 0xFF472B1F, 0xFF1D1315, 0xFF0F0E13, 0xFF0F0E13},
                new float[]{0, 3 / 110f, 14 / 110f, 62 / 110f, 100 / 110f, 1}, Shader.TileMode.CLAMP);
        private final Shader spot = new RadialGradient(0, 0, 1, 0x5CFFCE86, 0x00FFCE86, Shader.TileMode.CLAMP);

        Table(@NonNull Context c) {
            super(c);
        }

        @Override
        protected void onDraw(@NonNull Canvas c) {
            c.translate(side, drop);
            c.scale(u, u);
            fill.setShader(wood);
            c.drawRect(-side / u - 1, 310, 391 + side / u, HIGH + 1, fill);
            c.translate(195, 329);
            c.scale(140, 18);
            fill.setShader(spot);
            c.drawCircle(0, 0, 1, fill);
        }
    }

    private final class Lamp extends Piece {
        private final Path shade = new Path(), shine = new Path();

        Lamp(@NonNull Context c) {
            super(c);
            shade.moveTo(34, 51);
            shade.lineTo(62, 51);
            shade.cubicTo(78, 58, 86, 70, 88, 82);
            shade.lineTo(8, 82);
            shade.cubicTo(10, 70, 18, 58, 34, 51);
            shade.close();
            shine.moveTo(34, 51);
            shine.lineTo(62, 51);
            shine.cubicTo(70, 54.5f, 76, 59, 80, 65);
            shine.cubicTo(62, 57, 40, 57, 20, 62);
            shine.cubicTo(24, 57, 29, 53, 34, 51);
            shine.close();
        }

        @Override
        protected void onDraw(@NonNull Canvas c) {
            c.scale(u, u);
            line.setColor(0xFF1A0F0C);
            line.setStrokeWidth(2.4f);
            c.drawLine(48, -4 - drop / u, 48, 46, line);
            color(0xFFB07A40);
            c.drawRoundRect(42, 42, 54, 51, 2, 2, fill);
            color(0xFF3E5A48);
            c.drawPath(shade, fill);
            color(0xB37E9C82);
            c.drawPath(shine, fill);
            color(0xFFC98842);
            c.drawRoundRect(6, 80, 90, 84, 2, 2, fill);
            color(0xFFFFE9BE);
            fill.setAlpha(Math.round(255 * glow));
            c.drawOval(28, 80, 68, 88, fill);
        }
    }
}
