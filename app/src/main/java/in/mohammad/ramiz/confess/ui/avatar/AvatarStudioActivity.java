package in.mohammad.ramiz.confess.ui.avatar;

import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.chip.Chip;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.security.SecureRandom;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Haptics;
import in.mohammad.ramiz.confess.databinding.ActivityAvatarStudioBinding;
import in.mohammad.ramiz.confess.databinding.ItemAvatarOptionBinding;
import in.mohammad.ramiz.confess.ui.base.BaseActivity;
import in.mohammad.ramiz.confess.ui.components.AvatarGallery;
import in.mohammad.ramiz.confess.ui.components.AvatarRenderer;
import in.mohammad.ramiz.confess.ui.components.AvatarSpec;
import in.mohammad.ramiz.confess.ui.components.AvatarSpec.Part;
import in.mohammad.ramiz.confess.ui.util.EdgeInsets;

/**
 * Build an illustrated avatar: start from a ready-made look or pick parts one by one, see it live
 * (moving backdrops play in the preview). Shuffle for a random look. Returns the spec string
 * ("av1:…") in {@link #EXTRA_SPEC}; nothing is saved here — the caller saves it with the profile.
 */
public class AvatarStudioActivity extends BaseActivity {

    public static final String EXTRA_SPEC = "avatar_spec";
    /** Onboarding has no session yet. */
    public static final String EXTRA_NO_SESSION = "no_session";
    /** Open on the ready-made looks instead of the parts. */
    public static final String EXTRA_LOOKS = "looks";
    private static final String STATE_SPEC = "spec";
    private static final String STATE_PART = "part";
    /** STATE_PART value for the Looks tab. */
    private static final int LOOKS = -1;

    private ActivityAvatarStudioBinding b;
    private AvatarSpec spec;
    private String startedFrom;
    /** The part being edited, or null on the Looks tab. */
    @Nullable private Part part = Part.HAIR;
    private final OptionAdapter adapter = new OptionAdapter();
    private final SecureRandom random = new SecureRandom();
    @Nullable private Chip hairColourChip;

    public static Intent intent(@NonNull Context ctx, @Nullable String current, boolean noSession) {
        return new Intent(ctx, AvatarStudioActivity.class)
                .putExtra(EXTRA_SPEC, current)
                .putExtra(EXTRA_NO_SESSION, noSession);
    }

    /** Opens on the ready-made looks. */
    public static Intent looks(@NonNull Context ctx, @Nullable String current, boolean noSession) {
        return intent(ctx, current, noSession).putExtra(EXTRA_LOOKS, true);
    }

    @Override
    protected boolean requiresSession() {
        return !getIntent().getBooleanExtra(EXTRA_NO_SESSION, false);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        b = ActivityAvatarStudioBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());
        EdgeInsets.padTop(b.topBar);
        EdgeInsets.padBottom(b.bottom, false);

        String given = getIntent().getStringExtra(EXTRA_SPEC);
        AvatarSpec initial = AvatarSpec.isSpec(given) ? AvatarSpec.parse(given) : AvatarSpec.random(random);
        startedFrom = initial.encode();
        spec = initial;
        if (getIntent().getBooleanExtra(EXTRA_LOOKS, false)) part = null;
        if (savedInstanceState != null) {
            String s = savedInstanceState.getString(STATE_SPEC);
            if (AvatarSpec.isSpec(s)) spec = AvatarSpec.parse(s);
            int p = savedInstanceState.getInt(STATE_PART, Part.HAIR.ordinal());
            part = p == LOOKS || p >= Part.values().length ? null : Part.values()[p];
        }

        buildPartChips();
        b.options.setLayoutManager(new GridLayoutManager(this, 4));
        b.options.setAdapter(adapter);
        b.options.setItemAnimator(null);
        renderPreview(false);

        b.close.setOnClickListener(v -> leave());
        b.shuffle.setOnClickListener(v -> {
            spec = AvatarSpec.random(random);
            Haptics.tick(this);
            b.shuffle.animate().rotationBy(180f).setDuration(260).start();
            renderPreview(true);
            adapter.notifyDataSetChanged();
        });
        b.save.setOnClickListener(v -> {
            Haptics.click(this);
            setResult(RESULT_OK, new Intent().putExtra(EXTRA_SPEC, spec.encode()));
            finish();
        });
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override public void handleOnBackPressed() { leave(); }
        });
    }

    private void buildPartChips() {
        addChip(getString(R.string.avs_looks), null);
        for (Part p : Part.values()) {
            Chip chip = addChip(getString(p.label), p);
            if (p == Part.HAIR_COLOR) hairColourChip = chip;
        }
        updateHairColourLabel();
    }

    private Chip addChip(@NonNull String text, @Nullable Part p) {
        Chip chip = new Chip(this, null, com.google.android.material.R.attr.chipStyle);
        chip.setId(View.generateViewId());
        chip.setText(text);
        chip.setCheckable(true);
        chip.setCheckedIconVisible(false);
        chip.setChecked(p == part);
        chip.setOnClickListener(v -> {
            if (part == p) return;
            Haptics.tick(this);
            part = p;
            adapter.notifyDataSetChanged();
            b.options.scrollToPosition(0);
        });
        b.parts.addView(chip);
        return chip;
    }

    /** Under a hijab or turban the hair colour picks the cloth instead. */
    private boolean hairCovered() {
        int hat = spec.get(Part.HAT);
        return hat == 7 || hat == 8;
    }

    private void updateHairColourLabel() {
        if (hairColourChip != null) {
            hairColourChip.setText(hairCovered() ? R.string.avs_cloth_color : R.string.avs_hair_color);
        }
    }

    private void choose(int value) {
        if (part == null || spec.get(part) == value) return;
        int old = spec.get(part);
        boolean wasCovered = hairCovered();
        spec = spec.with(part, value);
        Haptics.tick(this);
        renderPreview(true);
        adapter.notifyItemChanged(old);
        adapter.notifyItemChanged(value);
        if (wasCovered != hairCovered()) updateHairColourLabel();
    }

    private void chooseLook(int i) {
        AvatarSpec look = AvatarSpec.parse(AvatarGallery.spec(i));
        if (look.equals(spec)) return;
        int old = AvatarGallery.indexOf(spec.encode());
        spec = look;
        Haptics.tick(this);
        renderPreview(true);
        if (old >= 0) adapter.notifyItemChanged(old);
        adapter.notifyItemChanged(i);
        updateHairColourLabel();
    }

    private void renderPreview(boolean bounce) {
        b.preview.setAvatar(spec.encode());
        int look = AvatarGallery.indexOf(spec.encode());
        b.lookName.setText(look >= 0 ? AvatarGallery.name(this, look) : "");
        if (!bounce) return;
        b.preview.animate().cancel();
        b.preview.setScaleX(0.94f);
        b.preview.setScaleY(0.94f);
        b.preview.animate().scaleX(1f).scaleY(1f).setDuration(220)
                .setInterpolator(new android.view.animation.OvershootInterpolator(2.5f)).start();
    }

    private void leave() {
        if (spec.encode().equals(startedFrom)) { finish(); return; }
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.avs_discard_title)
                .setNegativeButton(R.string.action_cancel, null)
                .setPositiveButton(R.string.edit_discard_confirm, (d, w) -> finish())
                .show();
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle out) {
        super.onSaveInstanceState(out);
        out.putString(STATE_SPEC, spec.encode());
        out.putInt(STATE_PART, part == null ? LOOKS : part.ordinal());
    }

    // ── Choices grid ─────────────────────────────────────────────────────────

    private final class OptionAdapter extends RecyclerView.Adapter<OptionAdapter.Holder> {

        @Override
        public int getItemCount() {
            return part == null ? AvatarGallery.size() : part.count;
        }

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new Holder(ItemAvatarOptionBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull Holder h, int i) {
            if (part == null) {                                            // a ready-made look
                String look = AvatarGallery.spec(i);
                h.b.tile.setSelected(AvatarSpec.parse(look).equals(spec));
                h.b.tile.setContentDescription(AvatarGallery.name(AvatarStudioActivity.this, i));
                h.b.tile.setOnClickListener(v -> chooseLook(i));
                h.b.swatch.setVisibility(View.GONE);
                h.b.face.setVisibility(View.VISIBLE);
                h.b.face.setAvatar(look);
                return;
            }
            Part p = part;
            boolean selected = spec.get(p) == i;
            h.b.tile.setSelected(selected);
            h.b.tile.setContentDescription(getString(R.string.avs_option_cd, getString(p.label), i + 1));
            h.b.tile.setOnClickListener(v -> choose(i));
            if (p.swatch()) {
                h.b.face.setVisibility(View.GONE);
                h.b.swatch.setVisibility(View.VISIBLE);
                GradientDrawable dot = new GradientDrawable();
                dot.setShape(GradientDrawable.OVAL);
                dot.setColor(swatchColor(p, i));
                dot.setStroke(Math.round(getResources().getDisplayMetrics().density), getColor(R.color.hairline));
                h.b.swatch.setBackground(dot);
            } else {
                h.b.swatch.setVisibility(View.GONE);
                h.b.face.setVisibility(View.VISIBLE);
                // Only the Motion tiles move: a grid of twenty moving skies is just noise.
                AvatarSpec tile = spec.with(p, i);
                if (p != Part.MOTION) tile = tile.with(Part.MOTION, 0);
                h.b.face.setAvatar(tile.encode());
            }
        }

        final class Holder extends RecyclerView.ViewHolder {
            final ItemAvatarOptionBinding b;

            Holder(ItemAvatarOptionBinding b) {
                super(b.getRoot());
                this.b = b;
            }
        }
    }

    private int swatchColor(Part p, int i) {
        switch (p) {
            case SKIN: return AvatarRenderer.SKIN[i];
            case HAIR_COLOR: return hairCovered() ? AvatarRenderer.CLOTH[i] : AvatarRenderer.HAIR[i];
            case EYE_COLOR: return AvatarRenderer.EYE[i];
            default: return AvatarRenderer.OUTFIT[i];
        }
    }
}
