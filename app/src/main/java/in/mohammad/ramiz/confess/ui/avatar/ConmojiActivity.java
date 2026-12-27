package in.mohammad.ramiz.confess.ui.avatar;

import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.LinearLayout;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;


import java.util.ArrayList;
import java.util.List;

import in.mohammad.ramiz.confess.BuildConfig;
import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Haptics;
import in.mohammad.ramiz.confess.databinding.ActivityConmojiBinding;
import in.mohammad.ramiz.confess.databinding.ItemConmojiChoiceBinding;
import in.mohammad.ramiz.confess.ui.base.BaseActivity;
import in.mohammad.ramiz.confess.ui.components.AvatarRenderer;
import in.mohammad.ramiz.confess.ui.components.AvatarSpec;
import in.mohammad.ramiz.confess.ui.components.AvatarSpec.Part;
import in.mohammad.ramiz.confess.ui.components.ConfessDialog;
import in.mohammad.ramiz.confess.ui.components.Conmoji;
import in.mohammad.ramiz.confess.ui.conmoji.FaceScanActivity;
import in.mohammad.ramiz.confess.ui.util.EdgeInsets;

/**
 * Conmoji: an avatar matched from a selfie.
 *   1. a selfie (FaceScanActivity) or a photo → the closest face, skin, hair, brows, beard;
 *   2. pick your build (jaw, neck, shoulders): the selfie never decides that for anyone;
 *   3. the same face with several haircuts, next to the avatar you have now: tap the one like you;
 *   4. "Is this your skin tone?" (light changes it in a selfie), then fine-tune it in the avatar
 *      studio, or use it.
 * Returns a designed avatar ("av1:…") in {@link #EXTRA_SPEC}; the caller saves it.
 *
 * Release builds show "Coming soon" instead ({@link #READY}), with the avatar studio one tap away.
 */
public class ConmojiActivity extends BaseActivity {

    /**
     * Test (debug) builds only, until Conmoji ships. To launch it: make this true and move the camera
     * block from src/debug/AndroidManifest.xml back into src/main/AndroidManifest.xml.
     */
    public static final boolean READY = BuildConfig.DEBUG;

    public static final String EXTRA_SPEC = "avatar_spec";
    private static final String EXTRA_NO_SESSION = "no_session";
    private static final String STATE_LOOKS = "looks", STATE_PICKED = "picked", STATE_SHOWN = "shown",
            STATE_BEARD = "beard", STATE_CHOSE = "chose";
    private static final int FIRST = 6;

    private ActivityConmojiBinding b;
    /** The avatar they have now ("av1:…"), or null. */
    @Nullable private String current;
    /** Matched avatars, most likely first; empty before the selfie. */
    private final ArrayList<String> looks = new ArrayList<>();
    /** Index into looks; −1 = the current avatar. */
    private int picked;
    private int shown = FIRST;
    /** The beard the selfie showed: a feminine build goes without, the others get it back. */
    private int beard;
    /** They tapped a haircut themselves, so changing the build keeps it. */
    private boolean choseHair;
    private final List<ItemConmojiChoiceBinding> tiles = new ArrayList<>(), builds = new ArrayList<>();
    private float dp;

    private final ActivityResultLauncher<Intent> selfie = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), res -> {
                if (res.getResultCode() != RESULT_OK || res.getData() == null) return;
                ArrayList<String> specs = res.getData().getStringArrayListExtra(FaceScanActivity.EXTRA_SPECS);
                if (specs == null || specs.isEmpty()) return;
                looks.clear();
                looks.addAll(specs);
                picked = 0;
                shown = FIRST;
                choseHair = false;
                beard = AvatarSpec.parse(looks.get(0)).get(Part.BEARD);
                fitBuild(AvatarSpec.parse(looks.get(0)).get(Part.BODY));
                showResult(true);
            });

    private final ActivityResultLauncher<Intent> studio = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), res -> {
                if (res.getResultCode() != RESULT_OK || res.getData() == null) return;
                String spec = res.getData().getStringExtra(AvatarStudioActivity.EXTRA_SPEC);
                if (AvatarSpec.isSpec(spec)) finishWith(spec);
            });

    /** @param avatar the person's avatar now (any value), or null */
    @NonNull
    public static Intent intent(@NonNull Context ctx, @Nullable String avatar, boolean noSession) {
        return new Intent(ctx, ConmojiActivity.class).putExtra(EXTRA_SPEC, avatar).putExtra(EXTRA_NO_SESSION, noSession);
    }

    private boolean noSession() {
        return getIntent().getBooleanExtra(EXTRA_NO_SESSION, false);
    }

    @Override
    protected boolean requiresSession() {
        return !noSession();
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        b = ActivityConmojiBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());
        dp = getResources().getDisplayMetrics().density;
        EdgeInsets.padTop(b.topBar);
        EdgeInsets.padBottom(b.bottom, false);
        EdgeInsets.padBottom(b.intro, false);
        EdgeInsets.padBottom(b.soon, false);

        String given = getIntent().getStringExtra(EXTRA_SPEC);
        if (Conmoji.isSpec(given)) given = Conmoji.parse(given).toAvatar().encode();
        current = AvatarSpec.isSpec(given) ? AvatarSpec.parse(given).encode() : null;
        b.preview.setTurnable(true);
        b.preview.setSmoothUpdates(true);
        b.close.setOnClickListener(v -> leave());
        if (!READY) {
            showSoon();
            return;
        }

        if (savedInstanceState != null) {
            ArrayList<String> l = savedInstanceState.getStringArrayList(STATE_LOOKS);
            if (l != null) looks.addAll(l);
            picked = savedInstanceState.getInt(STATE_PICKED);
            shown = savedInstanceState.getInt(STATE_SHOWN, FIRST);
            beard = savedInstanceState.getInt(STATE_BEARD);
            choseHair = savedInstanceState.getBoolean(STATE_CHOSE);
        }

        b.selfie.setOnClickListener(v -> takeSelfie(false));
        b.photo.setOnClickListener(v -> takeSelfie(true));
        b.retake.setOnClickListener(v -> takeSelfie(false));
        b.byHand.setOnClickListener(v -> studio.launch(AvatarStudioActivity.intent(this, current, noSession())));
        b.tune.setOnClickListener(v -> studio.launch(AvatarStudioActivity.intent(this, chosen(), noSession())));
        b.use.setOnClickListener(v -> finishWith(chosen()));
        b.more.setOnClickListener(v -> {
            shown = looks.size();
            buildChoices();
        });
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override public void handleOnBackPressed() { leave(); }
        });

        if (looks.isEmpty()) showIntro(); else showResult(false);
    }

    private void takeSelfie(boolean photo) {
        Haptics.tick(this);
        selfie.launch(FaceScanActivity.intent(this, current, photo, noSession()));
    }

    // ── Release builds, until it ships ───────────────────────────────────────

    private void showSoon() {
        b.intro.setVisibility(View.GONE);
        b.soon.setVisibility(View.VISIBLE);
        b.preview.setAvatar(current != null ? current : EXAMPLE);
        b.soonAvatar.setOnClickListener(v -> studio.launch(AvatarStudioActivity.intent(this, current, noSession())));
    }

    // ── Before the selfie ────────────────────────────────────────────────────

    private void showIntro() {
        b.intro.setVisibility(View.VISIBLE);
        b.result.setVisibility(View.GONE);
        b.bottom.setVisibility(View.GONE);
        b.retake.setVisibility(View.GONE);
        b.preview.setAvatar(current != null ? current : EXAMPLE);
    }

    /** Shown on the intro for people without a designed avatar yet. */
    private static final String EXAMPLE = "av1:k2.a0.h3.c1.e0.i1.b0.n0.m1.s0.f0.r0.g0.x0.y2.o4.d18.p0.z0.u6";

    // ── After it: pick the one like you ──────────────────────────────────────

    private void showResult(boolean fresh) {
        b.intro.setVisibility(View.GONE);
        b.result.setVisibility(View.VISIBLE);
        b.bottom.setVisibility(View.VISIBLE);
        b.retake.setVisibility(View.VISIBLE);
        buildBuilds();
        buildChoices();
        buildSkins();
        showPicked(false);
        if (!fresh) return;
        b.result.scrollTo(0, 0);
        b.preview.setScaleX(0.7f);
        b.preview.setScaleY(0.7f);
        b.preview.setAlpha(0f);
        b.preview.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(420)
                .setInterpolator(new android.view.animation.OvershootInterpolator(1.8f)).start();
    }

    @NonNull
    private String chosen() {
        if (picked < 0 && current != null) return current;
        return looks.get(Math.max(0, Math.min(picked, looks.size() - 1)));
    }

    private void buildChoices() {
        b.choices.removeAllViews();
        tiles.clear();
        if (current != null) addChoice(current, -1);
        for (int i = 0; i < Math.min(shown, looks.size()); i++) addChoice(looks.get(i), i);
        b.more.setVisibility(shown < looks.size() ? View.VISIBLE : View.GONE);
        markChoices();
    }

    private void addChoice(@NonNull String spec, int index) {
        ItemConmojiChoiceBinding t = ItemConmojiChoiceBinding.inflate(LayoutInflater.from(this), b.choices, false);
        t.avatar.setAvatar(spec);
        t.now.setVisibility(index < 0 ? View.VISIBLE : View.GONE);
        t.getRoot().setTag(index);
        t.getRoot().setContentDescription(index < 0 ? getString(R.string.cm_now) : getString(R.string.cm_option, index + 1));
        t.getRoot().setOnClickListener(v -> {
            if (index >= 0) choseHair = true;
            if (picked == index) return;
            Haptics.tick(this);
            picked = index;
            markChoices();
            markBuilds();
            markSkins();
            showPicked(true);
        });
        GridLayout.LayoutParams lp = new GridLayout.LayoutParams(
                GridLayout.spec(GridLayout.UNDEFINED), GridLayout.spec(GridLayout.UNDEFINED, 1f));
        lp.width = 0;
        int m = Math.round(4 * dp);
        lp.setMargins(m, m, m, m);
        b.choices.addView(t.getRoot(), lp);
        tiles.add(t);
    }

    private void markChoices() {
        for (ItemConmojiChoiceBinding t : tiles) {
            boolean on = (int) t.getRoot().getTag() == picked;
            t.getRoot().setSelected(on);
            t.check.setVisibility(on ? View.VISIBLE : View.GONE);
        }
    }

    private void showPicked(boolean animate) {
        b.preview.setAvatar(chosen());
        if (!animate) return;
        b.preview.animate().cancel();
        b.preview.setAlpha(1f);
        b.preview.setScaleX(0.94f);
        b.preview.setScaleY(0.94f);
        b.preview.animate().scaleX(1f).scaleY(1f).setDuration(220)
                .setInterpolator(new android.view.animation.OvershootInterpolator(2.5f)).start();
    }

    // ── Build ────────────────────────────────────────────────────────────────

    private void buildBuilds() {
        b.builds.removeAllViews();
        builds.clear();
        int face = Math.round(64 * dp);
        for (int value : AvatarSpec.BUILDS) {
            ItemConmojiChoiceBinding t = ItemConmojiChoiceBinding.inflate(LayoutInflater.from(this), b.builds, false);
            t.avatar.getLayoutParams().width = t.avatar.getLayoutParams().height = face;
            t.getRoot().setTag(value);
            t.getRoot().setContentDescription(getString(R.string.cm_build_option, builds.size() + 1));
            t.getRoot().setOnClickListener(v -> setBuild(value));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.setMarginEnd(Math.round(8 * dp));
            b.builds.addView(t.getRoot(), lp);
            builds.add(t);
        }
        showBuilds();
        markBuilds();
    }

    /** The build strip shows the matched face itself, once per build. */
    private void showBuilds() {
        AvatarSpec s = AvatarSpec.parse(looks.get(Math.max(0, picked)));
        for (ItemConmojiChoiceBinding t : builds) {
            t.avatar.setAvatar(dressed(s, (int) t.getRoot().getTag()).encode());
        }
    }

    private void markBuilds() {
        int on = AvatarSpec.parse(chosen()).get(Part.BODY);
        for (ItemConmojiChoiceBinding t : builds) {
            boolean me = (int) t.getRoot().getTag() == on;
            t.getRoot().setSelected(me);
            t.check.setVisibility(me ? View.VISIBLE : View.GONE);
        }
    }

    private void setBuild(int value) {
        if (picked >= 0 && AvatarSpec.parse(looks.get(0)).get(Part.BODY) == value) return;
        Haptics.tick(this);
        fitBuild(value);
        buildChoices();
        showBuilds();
        markBuilds();
        markSkins();
        showPicked(true);
    }

    /** This build for every option, the haircuts it mostly wears first, and the beard only where it belongs. */
    private void fitBuild(int value) {
        int build = AvatarSpec.build(value), hair = AvatarSpec.parse(looks.get(Math.max(0, picked))).get(Part.HAIR);
        List<AvatarSpec> all = new ArrayList<>();
        for (String look : looks) all.add(dressed(AvatarSpec.parse(look), value));
        all.sort((x, y) -> Boolean.compare(!AvatarSpec.suits(x.get(Part.HAIR), build), !AvatarSpec.suits(y.get(Part.HAIR), build)));
        looks.clear();
        picked = 0;
        for (int i = 0; i < all.size(); i++) {
            looks.add(all.get(i).encode());
            if (choseHair && all.get(i).get(Part.HAIR) == hair) picked = i;
        }
        if (picked >= shown) shown = looks.size();
    }

    private AvatarSpec dressed(@NonNull AvatarSpec s, int body) {
        return s.with(Part.BODY, body).with(Part.BEARD, AvatarSpec.build(body) == 1 ? 0 : beard);
    }

    // ── Skin tone ────────────────────────────────────────────────────────────

    /** Palette numbers from lightest to deepest (new tones are added at the end of the palette). */
    private static List<Integer> skinsByLight() {
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < Part.SKIN.count; i++) order.add(i);
        order.sort((x, y) -> Double.compare(light(AvatarRenderer.SKIN[y]), light(AvatarRenderer.SKIN[x])));
        return order;
    }

    private static double light(int c) {
        return androidx.core.graphics.ColorUtils.calculateLuminance(c);
    }

    private void buildSkins() {
        b.skins.removeAllViews();
        int size = Math.round(34 * dp), ring = Math.round(42 * dp);
        for (int value : skinsByLight()) {
            FrameLayout holder = new FrameLayout(this);
            View dot = new View(this);
            GradientDrawable fill = new GradientDrawable();
            fill.setShape(GradientDrawable.OVAL);
            fill.setColor(AvatarRenderer.SKIN[value]);
            fill.setStroke(Math.max(1, Math.round(dp)), getColor(R.color.hairline));
            dot.setBackground(fill);
            holder.addView(dot, new FrameLayout.LayoutParams(size, size, Gravity.CENTER));
            holder.setTag(value);
            holder.setContentDescription(getString(R.string.cm_skin_option, b.skins.getChildCount() + 1));
            holder.setOnClickListener(v -> setSkin(value));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ring, ring);
            lp.setMarginEnd(Math.round(4 * dp));
            b.skins.addView(holder, lp);
        }
        markSkins();
    }

    /** The tone is the person's, so every matched option gets it. */
    private void setSkin(int value) {
        if (AvatarSpec.parse(looks.get(0)).get(Part.SKIN) == value && picked >= 0) return;
        Haptics.tick(this);
        for (int i = 0; i < looks.size(); i++) {
            looks.set(i, AvatarSpec.parse(looks.get(i)).with(Part.SKIN, value).encode());
        }
        if (picked < 0) picked = 0;
        for (ItemConmojiChoiceBinding t : tiles) {
            int i = (int) t.getRoot().getTag();
            if (i >= 0) t.avatar.setAvatar(looks.get(i));
        }
        showBuilds();
        markBuilds();
        markChoices();
        markSkins();
        showPicked(true);
    }

    private void markSkins() {
        int on = AvatarSpec.parse(chosen()).get(Part.SKIN);
        for (int i = 0; i < b.skins.getChildCount(); i++) {
            View holder = b.skins.getChildAt(i);
            if ((int) holder.getTag() != on) { holder.setBackground(null); continue; }
            GradientDrawable r = new GradientDrawable();
            r.setShape(GradientDrawable.OVAL);
            r.setStroke(Math.round(2 * dp), getColor(R.color.amber));
            holder.setBackground(r);
            b.skinsScroll.post(() -> b.skinsScroll.smoothScrollTo(
                    Math.max(0, holder.getLeft() - b.skinsScroll.getWidth() / 2), 0));
        }
    }

    // ── Leaving ──────────────────────────────────────────────────────────────

    private void finishWith(@NonNull String spec) {
        Haptics.click(this);
        setResult(RESULT_OK, new Intent().putExtra(EXTRA_SPEC, AvatarSpec.parse(spec).encode()));
        finish();
    }

    private void leave() {
        if (looks.isEmpty()) { finish(); return; }
        ConfessDialog.with(this)
                .icon(R.drawable.ic_trash)
                .title(R.string.cm_discard_title)
                .danger()
                .primary(R.string.edit_discard_confirm, d -> {
                    d.dismiss();
                    finish();
                })
                .secondary(R.string.pop_keep_editing, null)
                .show();
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle out) {
        super.onSaveInstanceState(out);
        out.putStringArrayList(STATE_LOOKS, looks);
        out.putInt(STATE_PICKED, picked);
        out.putInt(STATE_SHOWN, shown);
        out.putInt(STATE_BEARD, beard);
        out.putBoolean(STATE_CHOSE, choseHair);
    }
}
