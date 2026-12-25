package in.mohammad.ramiz.confess.ui.onboarding;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.GridLayout;
import android.widget.Toast;

import androidx.annotation.Nullable;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Haptics;
import in.mohammad.ramiz.confess.data.api.ApiCallback;
import in.mohammad.ramiz.confess.data.api.ApiException;
import in.mohammad.ramiz.confess.data.api.Pending;
import in.mohammad.ramiz.confess.data.api.ErrorCode;
import in.mohammad.ramiz.confess.data.model.Gender;
import in.mohammad.ramiz.confess.data.model.Me;
import in.mohammad.ramiz.confess.data.model.RegisterRequest;
import in.mohammad.ramiz.confess.data.repo.AuthRepository;
import in.mohammad.ramiz.confess.databinding.ActivityAvatarBinding;
import in.mohammad.ramiz.confess.databinding.ItemAuraTileBinding;
import in.mohammad.ramiz.confess.ui.auth.OnboardingDraft;
import in.mohammad.ramiz.confess.ui.base.BaseActivity;
import in.mohammad.ramiz.confess.ui.base.Router;
import in.mohammad.ramiz.confess.ui.avatar.AvatarStudioActivity;
import in.mohammad.ramiz.confess.ui.components.AvatarGallery;
import in.mohammad.ramiz.confess.ui.components.AvatarSpec;
import in.mohammad.ramiz.confess.ui.avatar.ConmojiActivity;
import in.mohammad.ramiz.confess.ui.util.EdgeInsets;
import in.mohammad.ramiz.confess.ui.util.Motion;

/**
 * S5 · Pick a face that isn't yours: a ready-made illustrated look (12 of them here, all in the
 * studio), a random one, or one designed from scratch. Saying Female or Male first (optional) narrows
 * the looks and the dice to those faces, and is saved privately as the account's gender. Auras were retired in 6.3.
 * Last onboarding step: creates the account (POST auth/register).
 *
 *   201            → session saved, unlocked → home
 *   ALIAS_TAKEN    → someone took it meanwhile → back to the alias step
 *   ALIAS_NOT_ALLOWED → the wording check said no → back to the alias step (it shows why)
 *   ACCOUNT_EXISTS → this Google account already registered → just log in
 *   CONTENT_FLAGGED (about) → inline error on the about field
 *   INVALID_CREDENTIALS → Google token expired (≈1h) → start again
 */
public class AvatarActivity extends BaseActivity {

    private ActivityAvatarBinding b;
    private final List<ItemAuraTileBinding> tiles = new ArrayList<>();
    private final AuthRepository auth = new AuthRepository();
    /** The looks shown in the grid (indexes into AvatarGallery), shuffled once per visit. */
    private final List<Integer> shown = new ArrayList<>();
    private final SecureRandom random = new SecureRandom();
    /** Who they say they are, and which faces to offer: 1 female, 2 male (the builds of AvatarSpec), 0 = not said. */
    private int build = 0;
    /** What will be sent: a designed avatar ("av1:…"). */
    private String chosen = AvatarGallery.spec(0);

    private final androidx.activity.result.ActivityResultLauncher<Intent> studio = registerForActivityResult(
            new androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult(), res -> {
                if (res.getResultCode() != RESULT_OK || res.getData() == null) return;
                String spec = res.getData().getStringExtra(AvatarStudioActivity.EXTRA_SPEC);
                if (AvatarSpec.isSpec(spec)) made(spec);
            });
    private final androidx.activity.result.ActivityResultLauncher<Intent> conmojiMaker = registerForActivityResult(
            new androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult(), res -> {
                if (res.getResultCode() != RESULT_OK || res.getData() == null) return;
                String spec = res.getData().getStringExtra(ConmojiActivity.EXTRA_SPEC);
                if (AvatarSpec.isSpec(spec)) made(spec);
            });
    @Nullable private Pending pending;
    private boolean working = false;

    @Override
    protected boolean requiresSession() {
        return false;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        b = ActivityAvatarBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());

        OnboardingDraft draft = OnboardingDraft.get();
        if (draft == null || draft.googleIdToken == null || draft.alias == null) {
            Toast.makeText(this, R.string.register_expired, Toast.LENGTH_LONG).show();
            Router.toWelcome(this);
            return;
        }

        EdgeInsets.padTop(b.stepBar.getRoot());
        EdgeInsets.padBottom(b.bottomBar, true);
        StepBar.bind(b.stepBar, this, 2, AliasActivity.TOTAL_STEPS);

        b.previewAlias.setText("@" + draft.alias);
        build = draft.avatarBuild;
        b.femaleFace.setAvatar(FEMALE);
        b.maleFace.setAvatar(MALE);
        b.female.setOnClickListener(v -> pickBuild(1));
        b.male.setOnClickListener(v -> pickBuild(2));
        markBuild();
        if (AvatarSpec.isSpec(draft.avatar)) chosen = AvatarSpec.parse(draft.avatar).encode();
        buildGrid();
        if (AvatarSpec.isSpec(draft.avatar)) selectDesigned(draft.avatar, false);      // came back to this step
        else selectDesigned(AvatarGallery.spec(shown.get(0)), false);
        b.design.setOnClickListener(v -> studio.launch(AvatarStudioActivity.intent(this,
                AvatarSpec.isSpec(chosen) ? chosen : null, true).putExtra(AvatarStudioActivity.EXTRA_BUILD, build)));
        b.allLooks.setOnClickListener(v -> studio.launch(AvatarStudioActivity.looks(this,
                AvatarSpec.isSpec(chosen) ? chosen : null, true).putExtra(AvatarStudioActivity.EXTRA_BUILD, build)));
        if (!ConmojiActivity.READY) b.conmoji.setText(R.string.cm_make_soon);
        b.conmoji.setOnClickListener(v -> conmojiMaker.launch(ConmojiActivity.intent(this, chosen, true)));
        b.aboutInput.setText(draft.about);

        b.random.setOnClickListener(v -> {
            b.random.animate().rotationBy(180f).setDuration(Motion.PAGE).start();
            selectDesigned((build == 0 ? AvatarSpec.random(random) : AvatarSpec.random(random, build)).encode(), true);
        });
        b.enter.setOnClickListener(v -> register());
    }

    // ── Female or male ───────────────────────────────────────────────────────

    /** The faces on the two cards: same skin and backdrop, so the difference is the person. */
    private static final String FEMALE = "av1:k3.a0.h13.c1.e0.i0.b0.n0.m11.s0.f0.r1.g0.x0.y0.o8.d13.p0.z0.u3";
    private static final String MALE = "av1:k3.a4.h2.c0.e0.i0.b0.n0.m11.s0.f7.r0.g0.x0.y2.o3.d13.p0.z0.u6";

    /** Tapping the picked card again shows everyone. The avatar only changes if it's the other one. */
    private void pickBuild(int tapped) {
        if (working) return;
        setBuild(build == tapped ? 0 : tapped);
        AvatarSpec now = AvatarSpec.parse(chosen);
        boolean fits = build == 0 || AvatarSpec.build(now.get(AvatarSpec.Part.BODY)) == build;
        if (fits) selectDesigned(chosen, false);
        else if (AvatarGallery.indexOf(chosen) >= 0) selectDesigned(AvatarGallery.spec(shown.get(0)), false);
        else selectDesigned(now.as(build).encode(), false);                    // their own design: keep what they made
        Haptics.tick(this);
    }

    private void setBuild(int value) {
        build = value;
        OnboardingDraft draft = OnboardingDraft.get();
        if (draft != null) draft.avatarBuild = build;
        markBuild();
        buildGrid();
    }

    private void markBuild() {
        b.female.setSelected(build == 1);
        b.male.setSelected(build == 2);
        b.femaleLabel.setTextColor(getColor(build == 1 ? R.color.amber : R.color.text_primary));
        b.maleLabel.setTextColor(getColor(build == 2 ? R.color.amber : R.color.text_primary));
        b.femaleCheck.setVisibility(build == 1 ? View.VISIBLE : View.GONE);
        b.maleCheck.setVisibility(build == 2 ? View.VISIBLE : View.GONE);
    }

    /** Back from the studio or Conmoji. Any build is fine there: the face never changes what they said about themselves. */
    private void made(String spec) {
        selectDesigned(spec, true);
    }

    // ── Ready-made looks ─────────────────────────────────────────────────────

    private void buildGrid() {
        b.grid.removeAllViews();
        tiles.clear();
        shown.clear();
        List<Integer> all = new ArrayList<>();
        for (int i = 0; i < AvatarGallery.size(); i++) if (build == 0 || AvatarGallery.build(i) == build) all.add(i);
        java.util.Collections.shuffle(all, random);
        Integer mine = AvatarGallery.indexOf(chosen);
        if (build != 0 && all.remove(mine)) all.add(0, mine);                  // the one they have stays in sight
        shown.addAll(all.subList(0, Math.min(12, all.size())));
        for (int look : shown) {
            ItemAuraTileBinding tile = ItemAuraTileBinding.inflate(LayoutInflater.from(this), b.grid, false);
            String name = AvatarGallery.name(this, look);
            tile.aura.setAvatar(AvatarGallery.spec(look));
            tile.label.setText(name);
            tile.getRoot().setContentDescription(name);
            GridLayout.LayoutParams lp = new GridLayout.LayoutParams(
                    GridLayout.spec(GridLayout.UNDEFINED), GridLayout.spec(GridLayout.UNDEFINED, 1f));
            lp.width = 0;
            int m = Math.round(5 * getResources().getDisplayMetrics().density);
            lp.setMargins(m, m, m, m);
            tile.getRoot().setLayoutParams(lp);
            tile.getRoot().setOnClickListener(v -> selectDesigned(AvatarGallery.spec(look), true));
            tiles.add(tile);
            b.grid.addView(tile.getRoot());
        }
    }

    /** Any designed avatar: a look from the grid, a random one, or one from the studio. */
    private void selectDesigned(String spec, boolean fromUser) {
        chosen = AvatarSpec.parse(spec).encode();
        int look = AvatarGallery.indexOf(chosen);
        for (int i = 0; i < tiles.size(); i++) {
            boolean on = shown.get(i) == look;
            ItemAuraTileBinding t = tiles.get(i);
            t.getRoot().setSelected(on);
            t.check.setVisibility(on ? View.VISIBLE : View.GONE);
            t.label.setTextColor(getColor(on ? R.color.amber : R.color.text_secondary));
        }
        b.preview.setAvatar(chosen);
        b.previewName.setText(look >= 0 ? AvatarGallery.name(this, look) : getString(R.string.avs_name));
        b.design.setText(look >= 0 ? R.string.avs_make_it_yours : R.string.avs_edit);
        if (fromUser) {
            Haptics.tick(this);
            b.preview.setScaleX(0.9f);
            b.preview.setScaleY(0.9f);
            b.preview.animate().scaleX(1f).scaleY(1f).setDuration(Motion.SMALL).start();
        }
        OnboardingDraft draft = OnboardingDraft.get();
        if (draft != null) draft.avatar = chosen;
    }

    // ── Register ─────────────────────────────────────────────────────────────

    private String about() {
        return b.aboutInput.getText() == null ? "" : b.aboutInput.getText().toString().trim().replaceAll("\\s+", " ");
    }

    private void register() {
        OnboardingDraft draft = OnboardingDraft.get();
        if (working || draft == null || draft.googleIdToken == null) return;
        draft.about = about();
        setWorking(true);
        b.error.setVisibility(View.GONE);
        b.aboutLayout.setError(null);

        RegisterRequest body = new RegisterRequest(draft.googleIdToken, draft.alias, chosen,
                draft.about, draft.password, draft.biometricEnabled);
        body.dob = draft.dob;
        body.phone = draft.phone == null || draft.phone.isEmpty() ? null : draft.phone;
        body.gender = build == 1 ? Gender.FEMALE : build == 2 ? Gender.MALE : null;
        pending = auth.register(body, new ApiCallback<Me>() {
            @Override
            public void onSuccess(Me me) {
                Haptics.click(AvatarActivity.this);
                OnboardingDraft.clear();
                Router.toApp(AvatarActivity.this);
            }

            @Override
            public void onError(ApiException e) {
                setWorking(false);
                handleError(e, draft);
            }
        });
    }

    private void handleError(ApiException e, OnboardingDraft draft) {
        Haptics.reject(this);
        if (e.is(ErrorCode.ALIAS_TAKEN) || e.is(ErrorCode.ALIAS_NOT_ALLOWED)) {
            Toast.makeText(this, e.is(ErrorCode.ALIAS_TAKEN) ? R.string.register_alias_taken
                    : R.string.register_alias_not_allowed, Toast.LENGTH_LONG).show();
            draft.alias = null;
            startActivity(new Intent(this, AliasActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
            finish();
        } else if (e.is(ErrorCode.ACCOUNT_EXISTS)) {
            // Registered from another phone/tab meanwhile — just sign in.
            setWorking(true);
            auth.login(draft.googleIdToken, new ApiCallback<Me>() {
                @Override
                public void onSuccess(Me me) {
                    OnboardingDraft.clear();
                    Router.toApp(AvatarActivity.this);
                }

                @Override
                public void onError(ApiException err) {
                    setWorking(false);
                    showError(err.userMessage(AvatarActivity.this));
                }
            });
        } else if (e.is(ErrorCode.AGE_RESTRICTED)) {
            // Under 18 (DPDP Act 2023): nothing was created, and the account can't be.
            showError(getString(R.string.details_under_18));
            b.enter.setEnabled(false);
        } else if (e.is(ErrorCode.CONTENT_FLAGGED)) {
            b.aboutLayout.setError(e.userMessage(this));
            b.scroll.post(() -> b.scroll.smoothScrollTo(0, b.aboutLayout.getTop()));
        } else if (e.is(ErrorCode.INVALID_CREDENTIALS) || e.is(ErrorCode.UNAUTHORIZED)) {
            Toast.makeText(this, R.string.register_expired, Toast.LENGTH_LONG).show();
            OnboardingDraft.clear();
            Router.toWelcome(this);
        } else {
            showError(e.userMessage(this));
        }
    }

    private void setWorking(boolean on) {
        working = on;
        b.enter.setEnabled(!on);
        b.enter.setText(on ? R.string.avatar_creating : R.string.avatar_enter);
        b.random.setEnabled(!on);
        b.design.setEnabled(!on);
        b.allLooks.setEnabled(!on);
        b.female.setEnabled(!on);
        b.male.setEnabled(!on);
        b.stepBar.back.setEnabled(!on);
    }

    private void showError(String message) {
        b.error.setText(message);
        b.error.setVisibility(View.VISIBLE);
    }

    @Override
    protected void onDestroy() {
        if (pending != null) pending.cancel();
        super.onDestroy();
    }
}
