package in.mohammad.ramiz.confess.ui.components;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.TypedArray;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Matrix;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.graphics.drawable.Drawable;
import android.os.PowerManager;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.SoundEffectConstants;
import android.view.View;
import android.view.accessibility.AccessibilityEvent;
import android.view.animation.DecelerateInterpolator;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.bumptech.glide.Glide;
import com.bumptech.glide.request.target.CustomTarget;
import com.bumptech.glide.request.transition.Transition;

import java.util.Random;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.ui.stories.StoryRings;

/**
 * Circular generative avatar ("aura"). Usage:
 *
 * <pre>
 * &lt;in.mohammad.ramiz.confess.ui.components.AuraAvatarView
 *     android:layout_width="@dimen/avatar_sm"
 *     android:layout_height="@dimen/avatar_sm"
 *     app:aura="aura_04"
 *     app:auraSelected="false" /&gt;
 * </pre>
 *
 * In code: {@code avatarView.setAvatar(post.author.avatar)}.
 * An https value is an uploaded photo ({server}/media/avatars/<id>): it is
 * loaded with Glide (thumb or medium, by size) and drawn in the same circle;
 * a stable aura from the URL's hash shows while it loads or if it fails.
 *
 * Story ring: {@code avatarView.setStoryAlias(alias)} — while that person has a live
 * story the avatar shrinks a little inside a glowing amber ring (soft amber once
 * everything is seen), and tapping it opens their stories instead of the usual click.
 */
public class AuraAvatarView extends View implements StoryRings.Listener {

    private static final float RING_GAP_DP = 3f;
    private static final float RING_WIDTH_DP = 2f;

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint highlight = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint grain = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path clip = new Path();

    private Aura aura = Aura.AURA_04;
    private boolean selectedRing = false;
    private float[] grainPoints = new float[0];
    private int[] grainAlphas = new int[0];

    private float cx, cy, r;
    private final float density;

    // Uploaded photo
    private final Paint photoPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Matrix photoMatrix = new Matrix();
    @Nullable private String photoUrl;
    @Nullable private Bitmap photo;
    @Nullable private CustomTarget<Bitmap> photoTarget;
    /** Designed avatar, drawn by AvatarRenderer at this view's size. */
    @Nullable private AvatarSpec customSpec;

    // Moving backdrop (AvatarSpec.Part.MOTION): big avatars draw the backdrop and the person as two
    // layers with the motion live between them; small ones (lists) show one still frame.
    private static final float LIVE_MIN_DP = 56f;
    private static final long FRAME_MS = 33L;                  // ~30 fps is plenty for drifting stars
    private boolean live;
    private long liveStart;
    private final Paint liveBackPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint liveFigurePaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Runnable liveTick = this::invalidate;

    // Story ring
    private static final long STORY_ANIM_MS = 260;
    private final Paint storyPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    @Nullable private String storyAlias;
    private int storyState = StoryRings.NONE;      // what the tray says now
    private int drawnState = StoryRings.NONE;      // colours on screen (kept while fading out)
    private float storyProgress = 0f;              // 0 = no ring, 1 = full ring
    @Nullable private ValueAnimator storyAnim;
    private float storyStroke, storyRingR, storyScale = 1f;
    private boolean ownClick;

    public AuraAvatarView(Context context) {
        this(context, null);
    }

    public AuraAvatarView(Context context, @Nullable AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public AuraAvatarView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        density = getResources().getDisplayMetrics().density;

        rim.setStyle(Paint.Style.STROKE);
        rim.setStrokeWidth(Math.max(1f, density * 0.75f));
        rim.setColor(Color.argb(28, 255, 255, 255));

        ring.setStyle(Paint.Style.STROKE);
        ring.setStrokeWidth(RING_WIDTH_DP * density);
        ring.setColor(ContextCompat.getColor(context, R.color.amber));

        grain.setStyle(Paint.Style.FILL);
        storyPaint.setStyle(Paint.Style.STROKE);
        storyPaint.setStrokeCap(Paint.Cap.ROUND);

        if (attrs != null) {
            TypedArray a = context.obtainStyledAttributes(attrs, R.styleable.AuraAvatarView, defStyleAttr, 0);
            try {
                String id = a.getString(R.styleable.AuraAvatarView_aura);
                if (id != null) aura = Aura.resolve(id);
                selectedRing = a.getBoolean(R.styleable.AuraAvatarView_auraSelected, false);
            } finally {
                a.recycle();
            }
        }
        setContentDescription(aura.displayName);
    }

    // ── Public API ──────────────────────────────────────────────────────────

    /**
     * Server avatar value: a designed avatar ("av1:…"), an old uploaded photo (https://…), or a
     * retired aura ("aura_01"…"aura_12", still drawn for people whose app hasn't swapped it yet).
     */
    public void setAvatar(@Nullable String value) {
        setAura(Aura.resolve(value));
        if (AvatarSpec.isSpec(value)) {                       // a designed avatar ("av1:…")
            AvatarSpec spec = AvatarSpec.parse(value);
            if (spec.equals(customSpec) && photo != null) return;
            cancelPhoto();
            photoUrl = null;
            customSpec = spec;
            renderCustom();
            invalidate();
            return;
        }
        if (customSpec != null) {
            customSpec = null;
            live = false;
            photo = null;
            updatePhotoShader();
        }
        String url = value != null && value.startsWith("https://") ? value.trim() : null;
        setPhoto(url);
    }

    /** Show a photo picked on this phone (Edit profile preview, before upload). */
    public void setLocalPhoto(@Nullable Bitmap bitmap) {
        customSpec = null;
        live = false;
        cancelPhoto();
        photoUrl = null;
        photo = bitmap;
        updatePhotoShader();
        invalidate();
    }

    public boolean hasPhoto() {
        return photo != null || photoUrl != null;
    }

    private void setPhoto(@Nullable String url) {
        if (url != null && url.equals(photoUrl)) return;     // recycled row, same image
        cancelPhoto();
        photoUrl = url;
        photo = null;
        updatePhotoShader();
        invalidate();
        if (url == null) return;
        // Small avatars use the thumb variant; profile-size ones use medium.
        float dp = Math.max(getWidth(), getLayoutParams() != null ? getLayoutParams().width : 0) / density;
        String variant = dp > 0 && dp <= 64 ? "thumb" : "medium";
        String full = url + (url.contains("?") ? "&" : "?") + "variant=" + variant;
        photoTarget = new CustomTarget<Bitmap>() {
            @Override
            public void onResourceReady(@NonNull Bitmap resource, @Nullable Transition<? super Bitmap> t) {
                if (!url.equals(photoUrl)) return;
                photo = resource;
                updatePhotoShader();
                invalidate();
            }

            @Override
            public void onLoadCleared(@Nullable Drawable placeholder) {
                photo = null;
                updatePhotoShader();
                invalidate();
            }
        };
        try {
            Glide.with(this).asBitmap().load(full).into(photoTarget);
        } catch (IllegalArgumentException ignored) {
            // Destroyed activity: keep the aura.
        }
    }

    private void renderCustom() {
        if (customSpec == null || r <= 0) return;
        int px = Math.round(r * 2);
        photo = AvatarRenderer.bitmap(customSpec, px);
        live = customSpec.moves() && px >= LIVE_MIN_DP * density && motionAllowed();
        if (live) {
            liveBackPaint.setShader(layerShader(AvatarRenderer.backdropBitmap(customSpec, px)));
            liveFigurePaint.setShader(layerShader(AvatarRenderer.figureBitmap(customSpec, px)));
            if (liveStart == 0L) liveStart = SystemClock.uptimeMillis();
        } else {
            liveBackPaint.setShader(null);
            liveFigurePaint.setShader(null);
            removeCallbacks(liveTick);
        }
        updatePhotoShader();
    }

    /** One layer of a moving avatar, laid over this view's circle. */
    private BitmapShader layerShader(@NonNull Bitmap layer) {
        BitmapShader shader = new BitmapShader(layer, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        Matrix m = new Matrix();
        float scale = r * 2f / layer.getWidth();
        m.setScale(scale, scale);
        m.postTranslate(cx - r, cy - r);
        shader.setLocalMatrix(m);
        return shader;
    }

    /** Still when the phone's animations are off or battery saver is on. */
    private boolean motionAllowed() {
        if (!ValueAnimator.areAnimatorsEnabled()) return false;
        PowerManager pm = getContext().getSystemService(PowerManager.class);
        return pm == null || !pm.isPowerSaveMode();
    }

    private void cancelPhoto() {
        if (photoTarget != null) {
            try {
                Glide.with(this).clear(photoTarget);
            } catch (IllegalArgumentException ignored) {
                // Destroyed activity.
            }
            photoTarget = null;
        }
    }

    private void updatePhotoShader() {
        if (photo == null || r <= 0) {
            photoPaint.setShader(null);
            return;
        }
        BitmapShader shader = new BitmapShader(photo, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        float d = r * 2f;
        float scale = Math.max(d / photo.getWidth(), d / photo.getHeight());      // centre-crop
        photoMatrix.reset();
        photoMatrix.setScale(scale, scale);
        photoMatrix.postTranslate(cx - photo.getWidth() * scale / 2f, cy - photo.getHeight() * scale / 2f);
        shader.setLocalMatrix(photoMatrix);
        photoPaint.setShader(shader);
    }

    // ── Story ring ──────────────────────────────────────────────────────────

    /** Whose stories this avatar stands for (null = never show a ring). Cheap to call on every bind. */
    public void setStoryAlias(@Nullable String alias) {
        String a = alias == null || alias.trim().isEmpty() ? null : alias.trim();
        storyAlias = a;
        if (isAttachedToWindow()) {
            if (a != null) StoryRings.addListener(this);
            else StoryRings.removeListener(this);
        }
        applyStoryState(false);                      // recycled rows snap, never animate
    }

    @Override
    public void onStoryRingsChanged() {
        applyStoryState(true);
    }

    private void applyStoryState(boolean animate) {
        int s = selectedRing ? StoryRings.NONE : StoryRings.state(storyAlias);
        boolean changed = s != storyState;
        storyState = s;
        if (s != StoryRings.NONE) drawnState = s;
        updateClickable();
        float target = s == StoryRings.NONE ? 0f : 1f;
        if (!changed && storyAnim == null && storyProgress == target) return;   // same as drawn
        if (storyAnim != null) {
            storyAnim.cancel();
            storyAnim = null;
        }
        if (!animate || !isAttachedToWindow() || !isShown()) {
            storyProgress = target;
            if (target == 0f) drawnState = StoryRings.NONE;
            layoutStoryRing();
            invalidate();
            return;
        }
        ValueAnimator a = ValueAnimator.ofFloat(storyProgress, target);
        a.setDuration(STORY_ANIM_MS);
        a.setInterpolator(new DecelerateInterpolator());
        a.addUpdateListener(v -> {
            storyProgress = (float) v.getAnimatedValue();
            layoutStoryRing();
            invalidate();
        });
        a.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator animation) {
                if (storyAnim != animation) return;
                storyAnim = null;
                if (storyProgress == 0f) {
                    drawnState = StoryRings.NONE;
                    invalidate();
                }
            }
        });
        storyAnim = a;
        a.start();
    }

    /** Ring size scales with the avatar so 28dp rows and the 112dp profile both look right. */
    private void layoutStoryRing() {
        if (r <= 0 || drawnState == StoryRings.NONE) {
            storyScale = 1f;
            return;
        }
        float outer = r;                                       // no selection ring when a story ring shows
        float stroke = Math.max(1.5f * density, outer * 0.07f);
        float gap = Math.max(1f * density, outer * 0.05f);
        float glowPad = Math.max(1.5f * density, outer * 0.08f);
        storyRingR = outer - glowPad - stroke / 2f;
        float avatarR = storyRingR - stroke / 2f - gap;
        storyScale = 1f - storyProgress * (1f - avatarR / outer);
        storyStroke = drawnState == StoryRings.UNSEEN || drawnState == StoryRings.CLOSE ? stroke : Math.max(1f * density, stroke * 0.7f);
        updateStoryPaint(glowPad);
    }

    private void updateStoryPaint(float glowPad) {
        int amber = ContextCompat.getColor(getContext(), R.color.amber);
        storyPaint.setStrokeWidth(storyStroke);
        if (drawnState == StoryRings.UNSEEN || drawnState == StoryRings.CLOSE) {
            boolean close = drawnState == StoryRings.CLOSE;
            int base = close ? ContextCompat.getColor(getContext(), R.color.sage) : amber;
            int gold = close ? 0xFF3F8F63 : ContextCompat.getColor(getContext(), R.color.story_gold);
            SweepGradient sweep = new SweepGradient(cx, cy,
                    new int[]{base, gold, base, gold, base}, null);
            Matrix m = new Matrix();
            m.setRotate(-90f, cx, cy);
            sweep.setLocalMatrix(m);
            storyPaint.setShader(sweep);
            storyPaint.setShadowLayer(glowPad * 1.4f, 0f, 0f, (base & 0x00FFFFFF) | (Math.round(0xC0 * storyProgress) << 24));
            storyPaint.setAlpha(Math.round(255 * storyProgress));
        } else {
            storyPaint.setShader(null);
            storyPaint.clearShadowLayer();
            storyPaint.setColor(amber);
            storyPaint.setAlpha(Math.round(0x70 * storyProgress));
        }
    }

    @Override
    public void setOnClickListener(@Nullable OnClickListener l) {
        super.setOnClickListener(l);
        ownClick = l != null;
        updateClickable();
    }

    private void updateClickable() {
        setClickable(ownClick || storyState != StoryRings.NONE);
    }

    @Override
    public boolean performClick() {
        if (storyState != StoryRings.NONE && storyAlias != null && StoryRings.open(getContext(), storyAlias)) {
            sendAccessibilityEvent(AccessibilityEvent.TYPE_VIEW_CLICKED);
            playSoundEffect(SoundEffectConstants.CLICK);
            return true;
        }
        return super.performClick();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (storyAlias != null) {
            StoryRings.addListener(this);
            applyStoryState(false);
        }
    }

    @Override
    public void onVisibilityAggregated(boolean isVisible) {
        super.onVisibilityAggregated(isVisible);
        if (!isVisible) removeCallbacks(liveTick);
        else if (live) invalidate();                     // picks the motion up again
    }

    @Override
    protected void onDetachedFromWindow() {
        removeCallbacks(liveTick);
        StoryRings.removeListener(this);
        if (storyAnim != null) {
            storyAnim.cancel();
            storyAnim = null;
            storyProgress = storyState == StoryRings.NONE ? 0f : 1f;
            if (storyProgress == 0f) drawnState = StoryRings.NONE;
        }
        super.onDetachedFromWindow();
    }

    public void setAura(@NonNull Aura aura) {
        if (this.aura == aura) return;
        this.aura = aura;
        setContentDescription(aura.displayName);
        rebuild();
        invalidate();
    }

    @NonNull
    public Aura getAura() {
        return aura;
    }

    /** Amber selection ring (avatar picker). */
    public void setAuraSelected(boolean selected) {
        if (selectedRing == selected) return;
        selectedRing = selected;
        rebuild();
        applyStoryState(false);
        invalidate();
    }

    public boolean isAuraSelected() {
        return selectedRing;
    }

    // ── Layout + drawing ────────────────────────────────────────────────────

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        // Always square: the smaller of the two measured sides.
        super.onMeasure(widthMeasureSpec, heightMeasureSpec);
        int size = Math.min(getMeasuredWidth(), getMeasuredHeight());
        if (size == 0) size = Math.max(getMeasuredWidth(), getMeasuredHeight());
        setMeasuredDimension(size, size);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        rebuild();
    }

    @Override
    public void setPadding(int left, int top, int right, int bottom) {
        super.setPadding(left, top, right, bottom);
        rebuild();
        invalidate();
    }

    private void rebuild() {
        // View's constructor can trigger padding/size callbacks before our fields exist.
        if (fill == null || aura == null) return;
        int w = getWidth() - getPaddingLeft() - getPaddingRight();
        int h = getHeight() - getPaddingTop() - getPaddingBottom();
        if (w <= 0 || h <= 0) return;
        cx = getPaddingLeft() + w / 2f;
        cy = getPaddingTop() + h / 2f;
        float outer = Math.min(w, h) / 2f;
        r = selectedRing ? outer - (RING_GAP_DP + RING_WIDTH_DP) * density : outer;

        float fx = cx + aura.focusX * r;
        float fy = cy + aura.focusY * r;
        fill.setShader(new RadialGradient(fx, fy, r * 1.15f,
                new int[]{aura.glow, aura.mid, aura.base},
                new float[]{0f, 0.36f, 1f},
                Shader.TileMode.CLAMP));

        highlight.setShader(new RadialGradient(cx - r * 0.35f, cy - r * 0.42f, r * 0.7f,
                new int[]{Color.argb(40, 255, 255, 255), Color.argb(0, 255, 255, 255)},
                null, Shader.TileMode.CLAMP));

        clip.reset();
        clip.addCircle(cx, cy, r, Path.Direction.CW);
        if (customSpec != null) renderCustom();
        updatePhotoShader();

        // Film grain: deterministic per aura so it never "shimmers" between frames.
        Random rnd = new Random(aura.id.hashCode() * 31L + (long) r);
        int count = Math.max(24, (int) (r * r / (9f * density)));
        grainPoints = new float[count * 2];
        grainAlphas = new int[count];
        for (int i = 0; i < count; i++) {
            double ang = rnd.nextDouble() * Math.PI * 2;
            double dist = Math.sqrt(rnd.nextDouble()) * r;
            grainPoints[i * 2] = cx + (float) (Math.cos(ang) * dist);
            grainPoints[i * 2 + 1] = cy + (float) (Math.sin(ang) * dist);
            grainAlphas[i] = 10 + rnd.nextInt(26);
        }
        layoutStoryRing();
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        super.onDraw(canvas);
        if (r <= 0) return;

        boolean showStory = drawnState != StoryRings.NONE && storyProgress > 0f;
        int scaled = canvas.save();
        if (showStory) canvas.scale(storyScale, storyScale, cx, cy);
        drawAvatar(canvas);
        canvas.restoreToCount(scaled);
        if (showStory) canvas.drawCircle(cx, cy, storyRingR, storyPaint);
    }

    private void drawAvatar(@NonNull Canvas canvas) {
        if (live && customSpec != null && liveBackPaint.getShader() != null && liveFigurePaint.getShader() != null) {
            canvas.drawCircle(cx, cy, r, liveBackPaint);
            int save = canvas.save();
            canvas.clipPath(clip);
            canvas.translate(cx - r, cy - r);
            canvas.scale(r * 2f / 100f, r * 2f / 100f);
            float t = (SystemClock.uptimeMillis() - liveStart) / 1000f;
            AvatarMotion.draw(canvas, customSpec.get(AvatarSpec.Part.MOTION), customSpec.hashCode(),
                    AvatarRenderer.lightBackdrop(customSpec.get(AvatarSpec.Part.BACKDROP)), t);
            canvas.restoreToCount(save);
            canvas.drawCircle(cx, cy, r, liveFigurePaint);
            canvas.drawCircle(cx, cy, r - rim.getStrokeWidth() / 2f, rim);
            if (selectedRing) {
                float ringR = r + (RING_GAP_DP + RING_WIDTH_DP / 2f) * density;
                canvas.drawCircle(cx, cy, ringR, ring);
            }
            removeCallbacks(liveTick);
            if (isAttachedToWindow() && isShown()) postOnAnimationDelayed(liveTick, FRAME_MS);
            return;
        }
        if (photo != null && photoPaint.getShader() != null) {
            canvas.drawCircle(cx, cy, r, photoPaint);
            canvas.drawCircle(cx, cy, r - rim.getStrokeWidth() / 2f, rim);
            if (selectedRing) {
                float ringR = r + (RING_GAP_DP + RING_WIDTH_DP / 2f) * density;
                canvas.drawCircle(cx, cy, ringR, ring);
            }
            return;
        }

        canvas.drawCircle(cx, cy, r, fill);

        int save = canvas.save();
        canvas.clipPath(clip);
        canvas.drawCircle(cx, cy, r, highlight);
        float dot = Math.max(1f, density * 0.6f);
        for (int i = 0; i < grainAlphas.length; i++) {
            grain.setColor(i % 2 == 0
                    ? Color.argb(grainAlphas[i], 255, 255, 255)
                    : Color.argb(grainAlphas[i], 0, 0, 0));
            canvas.drawCircle(grainPoints[i * 2], grainPoints[i * 2 + 1], dot, grain);
        }
        canvas.restoreToCount(save);

        canvas.drawCircle(cx, cy, r - rim.getStrokeWidth() / 2f, rim);

        if (selectedRing) {
            float ringR = r + (RING_GAP_DP + RING_WIDTH_DP / 2f) * density;
            canvas.drawCircle(cx, cy, ringR, ring);
        }
    }
}
