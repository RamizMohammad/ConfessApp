package in.mohammad.ramiz.confess.ui.components;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.util.AttributeSet;
import android.view.LayoutInflater;
import android.view.View;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

import in.mohammad.ramiz.confess.databinding.ViewIdCardBinding;
import in.mohammad.ramiz.confess.ui.util.Motion;

/**
 * The paper card of who someone is here: their face, their name and since when. It fills in while
 * they join, turns over for what only they see (their birthday), and carries the wax seal when they
 * put a password on it. Coming back, the right password breaks that seal ({@link #seal}).
 */
public class IdCardView extends FrameLayout {

    private static final PathInterpolator TURN = new PathInterpolator(.4f, 0f, .2f, 1f);

    private final ViewIdCardBinding b;
    @Nullable private ValueAnimator turning;
    private float turned;
    @Nullable private String face;

    public IdCardView(@NonNull Context c) {
        this(c, null);
    }

    public IdCardView(@NonNull Context c, @Nullable AttributeSet a) {
        super(c, a);
        setClipChildren(false);
        // Fading in as one picture would cut off what hangs over its edge (the seal, the shadow) until the last frame
        forceHasOverlappingRendering(false);
        b = ViewIdCardBinding.inflate(LayoutInflater.from(c), this, true);
        float far = 9000 * getResources().getDisplayMetrics().density;
        b.idCardTurn.setCameraDistance(far);
        b.idCardBack.setCameraDistance(far);
        b.idCardMonth.setText(month(YearMonth.now()));
        b.idCardSeal.set(false);
    }

    @NonNull
    public WaxSeal seal() {
        return b.idCardSeal;
    }

    public void name(@Nullable String alias) {
        b.idCardName.setText(alias == null ? "" : alias);
    }

    /** Joined on this day (the server's time), or nothing when it isn't known. */
    public void since(@Nullable String created) {
        try {
            b.idCardMonth.setText(month(YearMonth.from(OffsetDateTime.parse(created == null ? "" : created))));
            b.idCardSince.setVisibility(VISIBLE);
        } catch (RuntimeException e) {
            b.idCardSince.setVisibility(INVISIBLE);
        }
    }

    public void born(@Nullable String day) {
        b.idCardBorn.setText(day == null ? "" : day);
    }

    /** Their face, or null while there is none yet. {@code pop}: it lands on the card. */
    public void face(@Nullable String avatar, boolean pop) {
        boolean first = face == null;
        face = avatar;
        b.idCardNoFace.setVisibility(avatar == null ? VISIBLE : INVISIBLE);
        b.idCardFace.setVisibility(avatar == null ? INVISIBLE : VISIBLE);
        if (avatar == null) return;
        b.idCardFace.setAvatar(avatar);
        b.idCardFace.animate().cancel();
        if (!pop || !Motion.enabled()) {
            b.idCardFace.setScaleX(1f);
            b.idCardFace.setScaleY(1f);
            return;
        }
        float from = first ? .6f : .86f;
        b.idCardFace.setScaleX(from);
        b.idCardFace.setScaleY(from);
        b.idCardFace.animate().scaleX(1f).scaleY(1f).setDuration(first ? 420 : 260).setInterpolator(Motion.SPRING).start();
    }

    /** Their face is drawn, or there is none: nothing on the card changes by itself any more. */
    public boolean ready() {
        return face == null || b.idCardFace.ready();
    }

    /** Turn it over: {@code back} is the side only they see. */
    public void turn(boolean back, boolean animate) {
        float to = back ? 180f : 0f;
        if (turning != null) turning.cancel();
        turning = null;
        if (!animate || !Motion.enabled() || turned == to) {
            at(to);
            return;
        }
        ValueAnimator a = ValueAnimator.ofFloat(turned, to);
        a.setDuration(700);
        a.setInterpolator(TURN);
        a.addUpdateListener(x -> at((float) x.getAnimatedValue()));
        turning = a;
        a.start();
    }

    private void at(float angle) {
        turned = angle;
        b.idCardTurn.setRotationY(angle);
        boolean front = angle < 90f;
        b.idCardFront.setVisibility(front ? VISIBLE : INVISIBLE);
        b.idCardBack.setVisibility(front ? INVISIBLE : VISIBLE);
    }

    /** Where the seal belongs. */
    @NonNull
    public View seat() {
        return b.idCardSeal;
    }

    /** The seal is on it, or isn't. */
    public void sealed(boolean on) {
        b.idCardSeal.setVisibility(on ? VISIBLE : INVISIBLE);
        b.idCardSeal.set(on);
    }

    /** Press the seal onto it: the card gives a little under it. */
    public void press(@NonNull Runnable touched) {
        b.idCardSeal.setVisibility(VISIBLE);
        b.idCardSeal.press(() -> {
            touched.run();
            if (!Motion.enabled()) return;
            View t = b.idCardTurn;
            t.animate().translationY(4 * getResources().getDisplayMetrics().density).scaleX(.985f).scaleY(.985f).setDuration(90)
                    .withEndAction(() -> t.animate().translationY(0f).scaleX(1f).scaleY(1f).setDuration(210).setInterpolator(Motion.ARRIVE).start()).start();
        });
    }

    /** The right password: the seal breaks and falls off. */
    public void open(@NonNull Runnable gone) {
        b.idCardSeal.crack(() -> {
            b.idCardSeal.setVisibility(INVISIBLE);
            gone.run();
        });
    }

    /** A wrong one: the card shakes its head. */
    public void no() {
        if (!Motion.enabled()) return;
        float d = getResources().getDisplayMetrics().density;
        ValueAnimator a = ValueAnimator.ofFloat(0f, 1f);
        a.setDuration(360);
        a.addUpdateListener(x -> {
            float p = (float) x.getAnimatedValue();
            b.idCardTurn.setTranslationX((float) (Math.sin(p * Math.PI * 5) * 7 * d * (1f - p)));
        });
        a.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(@NonNull Animator x) {
                b.idCardTurn.setTranslationX(0f);
            }
        });
        a.start();
    }

    @Override
    protected void onDetachedFromWindow() {
        if (turning != null) turning.cancel();
        super.onDetachedFromWindow();
    }

    @NonNull
    private String month(@NonNull YearMonth m) {
        Locale l = getResources().getConfiguration().getLocales().get(0);
        return DateTimeFormatter.ofPattern("LLLL yyyy", l).format(m);
    }
}
