package in.mohammad.ramiz.confess.ui.groups;

import android.content.Context;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.data.model.Groups;
import in.mohammad.ramiz.confess.ui.components.AuraAvatarView;
import in.mohammad.ramiz.confess.ui.util.Motion;

/**
 * Everybody around the fire. Whoever sits in front is a little bigger, whoever is awake is in the light. My place is in
 * front. At most twelve places: with more people the ones who are awake sit there.
 */
public class RingView extends ViewGroup {

    public interface Tapped {
        void person(@NonNull Groups.Person p);
    }

    private static final int PLACES = 12;

    private final GlowView glow;
    private final FireView fire;
    private final List<View> faces = new ArrayList<>();
    private final float dp;
    @Nullable private View mine;
    @Nullable private Tapped tapped;
    private int places = PLACES;

    public RingView(@NonNull Context c) {
        this(c, null);
    }

    public RingView(@NonNull Context c, @Nullable AttributeSet a) {
        super(c, a);
        dp = getResources().getDisplayMetrics().density;
        setClipChildren(false);
        glow = new GlowView(c);
        fire = new FireView(c);
        addView(glow);
        addView(fire);
    }

    @NonNull
    public FireView fire() { return fire; }

    @NonNull
    public GlowView glow() { return glow; }

    public void onTapped(@Nullable Tapped t) { tapped = t; }

    public void setMood(@Nullable String mood) {
        fire.setMood(mood, false);
        glow.setMood(mood, false);
    }

    /** @param me my own id in this group, or null when only the others are there */
    public void show(@NonNull List<Groups.Person> people, @Nullable String me) {
        for (View f : faces) removeView(f);
        faces.clear();
        mine = null;
        List<Groups.Person> others = new ArrayList<>();
        Groups.Person self = null;
        for (Groups.Person p : people) {
            if (p.id != null && p.id.equals(me)) self = p; else others.add(p);
        }
        others.sort((x, y) -> Boolean.compare(y.awake, x.awake));               // stable: then as they came
        if (others.size() > PLACES - 1) others = new ArrayList<>(others.subList(0, PLACES - 1));
        // Between somebody who's awake there may sit somebody who isn't
        List<Groups.Person> mixed = new ArrayList<>();
        for (int i = 0, z = others.size() - 1; i <= z; ) {
            mixed.add(others.get(i++));
            if (i <= z) mixed.add(others.get(z--));
        }
        places = Math.max(6, Math.min(PLACES, mixed.size() + 1));
        add(self, true);
        for (Groups.Person p : mixed) add(p, false);
        requestLayout();
    }

    private void add(@Nullable Groups.Person p, boolean self) {
        if (p == null) {
            faces.add(null);
            return;
        }
        AuraAvatarView v = new AuraAvatarView(getContext());
        v.setAvatar(p.face);
        v.setContentDescription(getContext().getString(p.awake || self ? R.string.group_face_awake : R.string.group_face_asleep, p.name));
        v.setAlpha(self || p.awake ? 1f : .42f);
        if (tapped != null) v.setOnClickListener(x -> tapped.person(p));
        if (self) {
            mine = v;
            v.setBackgroundResource(R.drawable.bg_group_me);
            int edge = Math.round(3 * dp);
            v.setPadding(edge, edge, edge, edge);
        }
        faces.add(v);
        addView(v);
    }

    /** They come up one after another, then I take my place and the fire looks up. */
    public void comeIn(@NonNull Runnable there) {
        if (!Motion.enabled() || getHeight() == 0) {
            there.run();
            return;
        }
        int n = 0;
        for (View v : faces) {
            if (v == null || v == mine) continue;
            float whole = v.getAlpha();
            v.setAlpha(0f);
            v.setScaleX(.7f);
            v.setScaleY(.7f);
            v.animate().alpha(whole).scaleX(1f).scaleY(1f).setStartDelay(80 + 45L * n++).setDuration(420).setInterpolator(Motion.SPRING).start();
        }
        if (mine == null) {
            there.run();
            return;
        }
        View me = mine;
        me.setTranslationY(330 * dp);
        me.setAlpha(0f);
        me.animate().translationY(0f).alpha(1f).setStartDelay(620).setDuration(720).setInterpolator(Motion.BACK).withEndAction(() -> {
            fire.flare();
            glow.animate().scaleX(1.16f).scaleY(1.16f).setDuration(260).withEndAction(() ->
                    glow.animate().scaleX(1f).scaleY(1f).setDuration(420).start()).start();
            there.run();
        }).start();
    }

    @Override
    protected void onMeasure(int w, int h) {
        setMeasuredDimension(MeasureSpec.getSize(w), MeasureSpec.getSize(h));
        lay(false);
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        lay(true);
    }

    /** Everything goes by the height: the ring takes two thirds of it, the fire stands in the middle. */
    private void lay(boolean place) {
        float w = getMeasuredWidth(), h = getMeasuredHeight();
        if (w == 0 || h == 0) return;
        float base = Math.min(h, 340 * dp), ry = Math.min(h * .345f, 136 * dp), rx = Math.min(w / 2f - 34 * dp, ry * 1.42f), cx = w / 2f, cy = h * .53f;
        int f = Math.round(Math.min(h * .38f, 128 * dp)), g = Math.round(f * 4f);
        put(place, glow, cx, cy - f * .1f, g, g);
        put(place, fire, cx, cy - f * .25f, f, Math.round(f * 1.1f));
        for (int i = 0; i < faces.size(); i++) {
            View v = faces.get(i);
            if (v == null) continue;
            double a = Math.PI / 2 + i * 2 * Math.PI / places;
            float front = ((float) Math.sin(a) + 1) / 2f;
            int s = Math.round((base * .125f + base * .055f * front) * (v == mine ? 1.08f : 1f));
            put(place, v, cx + rx * (float) Math.cos(a), cy + ry * (float) Math.sin(a), s, s);
            v.setElevation((v == mine ? 3 : front > .55f ? 2 : 0) * dp);
        }
        fire.setElevation(1 * dp);
    }

    private static void put(boolean place, @NonNull View v, float cx, float cy, int w, int h) {
        if (place) v.layout(Math.round(cx - w / 2f), Math.round(cy - h / 2f), Math.round(cx - w / 2f) + w, Math.round(cy - h / 2f) + h);
        else v.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY));
    }
}
