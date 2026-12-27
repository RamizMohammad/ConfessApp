package in.mohammad.ramiz.confess.ui.unlock;

import android.os.Bundle;
import android.os.CountDownTimer;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.android.material.snackbar.Snackbar;
import com.google.gson.JsonObject;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Haptics;
import in.mohammad.ramiz.confess.core.ResetNotice;
import in.mohammad.ramiz.confess.core.push.Push;
import in.mohammad.ramiz.confess.data.api.ApiCallback;
import in.mohammad.ramiz.confess.data.api.ApiException;
import in.mohammad.ramiz.confess.data.api.ErrorCode;
import in.mohammad.ramiz.confess.data.model.MatchResult;
import in.mohammad.ramiz.confess.data.model.Me;
import in.mohammad.ramiz.confess.data.repo.AuthRepository;
import in.mohammad.ramiz.confess.data.repo.UserRepository;
import in.mohammad.ramiz.confess.data.session.SessionManager;
import in.mohammad.ramiz.confess.databinding.ActivityUnlockBinding;
import in.mohammad.ramiz.confess.ui.auth.Biometrics;
import in.mohammad.ramiz.confess.ui.base.BaseActivity;
import in.mohammad.ramiz.confess.ui.base.Router;
import in.mohammad.ramiz.confess.ui.components.CardPanel;
import in.mohammad.ramiz.confess.ui.components.ConfessDialog;
import in.mohammad.ramiz.confess.ui.components.DuskView;
import in.mohammad.ramiz.confess.ui.components.Note;
import in.mohammad.ramiz.confess.ui.components.SealOpening;
import in.mohammad.ramiz.confess.ui.util.Motion;
import in.mohammad.ramiz.confess.ui.util.SimpleTextWatcher;
import java.util.Objects;

import retrofit2.Call;

/**
 * Unlock: the evening, late now, and their card closed with the wax seal. The right password or their
 * finger breaks it, the light comes out, and the app is behind it.
 *
 *  - password → POST users/me/password/verify; on match the session is unlocked
 *  - biometric (if turned on for the account AND available on this phone) opens
 *    automatically, like the old app; it unlocks locally. It opens from the switch saved on this
 *    phone as soon as the page stands still — no waiting for the network (that's what made it lag
 *    on a slow connection). The server is asked then too, and its answer follows quietly: if fingerprint unlock was switched off
 *    meanwhile (a password reset), the sheet is closed and the password asked for instead. The sheet's
 *    "Use password" button drops straight into the password field
 *  - 5 wrong passwords → 30 s pause (the server also rate-limits)
 *  - "Forgot password?" → emails a reset link to the signed-in Google account
 *  - "Not you? Sign out"
 *
 * Two entry modes:
 *  - from the launcher: success → home
 *  - EXTRA_RELOCK (app came back after 5 min away): success → just close, revealing
 *    the screen the user was on
 */
public class UnlockActivity extends BaseActivity {

    public static final String EXTRA_RELOCK = "relock";

    private static final int MAX_TRIES = 5;
    private static final long COOLDOWN_MS = 30_000;

    /** The panel and the card over it, as on every page of the evening. */
    private static final CardPanel.Stand STAND = new CardPanel.Stand(376, 234, 1f, -2f);

    private ActivityUnlockBinding b;
    private CardPanel panel;
    private final UserRepository users = new UserRepository();
    private boolean relock;
    private boolean bioAllowed;
    private int wrongTries = 0;
    private boolean working = false;
    @Nullable private CountDownTimer cooldown;
    @Nullable private Call<MatchResult> pending;
    private boolean unlocking = false;
    /** What the page shows now; an answer that says the same changes nothing. */
    @Nullable private Me shown;
    /** Frames since the page was made, and when that was: it comes in once the first ones are drawn. */
    private int frames;
    private long since;
    @Nullable private androidx.biometric.BiometricPrompt bioPrompt;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        b = ActivityUnlockBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());
        relock = getIntent().getBooleanExtra(EXTRA_RELOCK, false);

        // Nothing to unlock (lock removed elsewhere, or already unlocked) → move on.
        if (!SessionManager.get().needsUnlock()) {
            done();
            return;
        }

        b.dusk.set(DuskView.COMING_BACK);
        SealOpening opening = savedInstanceState == null ? SealOpening.take(this) : null;
        b.card.sealed(opening == null);                       // from the splash: its seal is on the way
        panel = new CardPanel(b.panel, b.steps, b.card, 0);
        ViewCompat.setOnApplyWindowInsetsListener(b.root, (v, all) -> {
            Insets bars = all.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            panel.insets(bars.top, bars.bottom, all.getInsets(WindowInsetsCompat.Type.ime()).bottom);
            return all;
        });
        // Face, alias and the fingerprint switch as saved on this phone.
        render(SessionManager.get().cachedMe());
        b.panel.post(() -> {                                  // its height is known now
            if (opening != null) {
                panel.stand(STAND, b.column, b.bottom, false);
                b.card.setVisibility(View.VISIBLE);
                opening.card(b.card.seat(), b.card.getRotation() - 8f, b.card::ready, () -> b.card.sealed(true), this::arrived);
                return;
            }
            if (savedInstanceState == null) {
                since = SystemClock.uptimeMillis();
                comeIn();
                return;
            }
            panel.stand(STAND, b.column, b.bottom, false);
            b.card.setVisibility(View.VISIBLE);
            ask(false);
        });

        b.passwordInput.addTextChangedListener(new SimpleTextWatcher(t -> {
            b.passwordLayout.setError(null);
            updateButton();
        }));
        b.passwordInput.setOnEditorActionListener((v, action, event) -> {
            boolean go = action == EditorInfo.IME_ACTION_GO
                    || (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER);
            if (go && b.unlock.isEnabled()) verify();
            return go;
        });
        b.unlock.setOnClickListener(v -> verify());
        b.biometric.setOnClickListener(v -> promptBiometric());
        b.forgot.setOnClickListener(v -> confirmForgot());
        b.signOut.setOnClickListener(v -> confirmSignOut());

        // Never let "back" bypass the lock: leave the app instead.
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override public void handleOnBackPressed() { moveTaskToBack(true); }
        });

    }

    /**
     * The panel and the card come up in one go: after the evening behind them has been drawn (its first frame
     * is the heavy one) and their face is on the card, and with nothing else to do meanwhile.
     */
    private void comeIn() {
        if (isFinishing() || isDestroyed()) return;
        if (frames++ < 2 || !b.card.ready() && SystemClock.uptimeMillis() - since < 300) {
            b.root.postOnAnimation(this::comeIn);
            return;
        }
        panel.stand(STAND, b.column, b.bottom, true);
        panel.deal();
        b.root.postDelayed(this::arrived, Motion.enabled() ? 660 : 0);
    }

    /** The page stands still. */
    private void arrived() {
        if (isFinishing() || isDestroyed() || unlocking) return;
        promptBiometric();
        ask(true);
    }

    /** Fresh alias, avatar and fingerprint switch, quietly. {@code prompt}: open the sheet if it was switched on meanwhile. */
    private void ask(boolean prompt) {
        users.me(new ApiCallback<Me>() {
            @Override public void onSuccess(Me me) {
                if (isFinishing() || isDestroyed() || unlocking) return;
                if (!me.hasPassword) { SessionManager.get().markUnlocked(); done(); return; }
                if (looksTheSame(me)) return;
                boolean was = bioAllowed;
                render(me);
                if (was && !bioAllowed) cancelBiometric();                   // switched off elsewhere
                else if (!was && bioAllowed && prompt) promptBiometric();
            }
            @Override public void onError(ApiException e) { }               // offline: the saved switch stands
        });
    }

    private boolean looksTheSame(@NonNull Me me) {
        Me s = shown;
        return s != null && Objects.equals(s.alias, me.alias) && Objects.equals(s.avatar, me.avatar) && Objects.equals(s.createdAt, me.createdAt)
                && s.biometricEnabled == me.biometricEnabled && s.biometricResetPending == me.biometricResetPending;
    }

    private void render(@Nullable Me me) {
        shown = me;
        boolean justReset = ResetNotice.justReset(this);
        if (me != null) {
            b.card.face(me.avatar, false);
            b.card.name(me.alias);
            b.card.since(me.createdAt);
            bioAllowed = me.biometricEnabled && !me.biometricResetPending && !justReset && Biometrics.available(this);
        }
        b.biometric.setVisibility(bioAllowed ? View.VISIBLE : View.GONE);

        // "Your password was just reset" — and why the fingerprint button is gone.
        boolean bioOff = me != null && me.biometricResetPending;
        b.resetNotice.setVisibility(justReset || bioOff ? View.VISIBLE : View.GONE);
        b.resetNoticeBody.setText(bioOff ? R.string.reset_notice_bio : R.string.reset_notice_plain);
        if (panel != null) panel.again();
    }

    private String password() {
        return b.passwordInput.getText() == null ? "" : b.passwordInput.getText().toString();
    }

    private void updateButton() {
        b.unlock.setEnabled(working || (cooldown == null && !password().isEmpty()));
    }

    // ── Password ─────────────────────────────────────────────────────────────

    private void verify() {
        if (working || cooldown != null) return;
        setWorking(true);
        pending = users.verifyPassword(password(), new ApiCallback<MatchResult>() {
            @Override
            public void onSuccess(MatchResult r) {
                if (!r.match) setWorking(false);           // right: the ring turns into the tick
                if (r.match) {
                    Haptics.click(UnlockActivity.this);
                    ticked();
                } else {
                    wrong();
                }
            }

            @Override
            public void onError(ApiException e) {
                setWorking(false);
                if (e.is(ErrorCode.PASSWORD_NOT_SET)) {          // lock was removed elsewhere
                    SessionManager.get().markUnlocked();
                    done();
                } else if (e.is(ErrorCode.RATE_LIMITED)) {
                    startCooldown();
                } else {
                    Haptics.reject(UnlockActivity.this);
                    b.passwordLayout.setError(e.userMessage(UnlockActivity.this));
                }
            }
        });
    }

    private void wrong() {
        wrongTries++;
        Haptics.reject(this);
        shake(b.passwordLayout);
        b.card.no();
        b.passwordInput.setText("");
        int left = MAX_TRIES - wrongTries;
        if (left <= 0) {
            startCooldown();
        } else {
            b.passwordLayout.setError(left <= 2
                    ? getString(R.string.unlock_wrong_left, left)
                    : getString(R.string.unlock_wrong));
        }
    }

    private void startCooldown() {
        wrongTries = 0;
        if (cooldown != null) cooldown.cancel();
        cooldown = new CountDownTimer(COOLDOWN_MS, 1000) {
            @Override public void onTick(long ms) {
                b.passwordLayout.setError(getString(R.string.unlock_cooldown, (int) Math.ceil(ms / 1000.0)));
            }
            @Override public void onFinish() {
                cooldown = null;
                b.passwordLayout.setError(null);
                updateButton();
            }
        }.start();
        updateButton();
    }

    private void setWorking(boolean on) {
        working = on;
        b.unlock.setText(on ? "" : getString(R.string.unlock_button));
        b.unlock.setContentDescription(on ? getString(R.string.unlock_checking) : null);
        b.checking.setVisibility(on ? View.VISIBLE : View.GONE);
        b.passwordInput.setEnabled(!on);
        updateButton();
    }

    private void shake(View v) {
        v.animate().translationX(18f).setDuration(50).withEndAction(() ->
                v.animate().translationX(-14f).setDuration(50).withEndAction(() ->
                        v.animate().translationX(8f).setDuration(50).withEndAction(() ->
                                v.animate().translationX(0f).setDuration(50).start()).start()).start()).start();
    }

    // ── Biometric ────────────────────────────────────────────────────────────

    private void promptBiometric() {
        if (!bioAllowed || unlocking || isFinishing()) return;
        bioPrompt = Biometrics.prompt(this, getString(R.string.unlock_bio_title), getString(R.string.unlock_bio_subtitle),
                getString(R.string.unlock_bio_use_password),
                new Biometrics.Callback() {
                    @Override public void onSuccess() {
                        Haptics.click(UnlockActivity.this);
                        SessionManager.get().markUnlocked();
                        open();
                    }
                    @Override public void onFailure(@NonNull CharSequence reason) {
                        b.passwordInput.requestFocus();    // fall back to the password
                    }
                    @Override public void onNegative() {   // "Use password"
                        b.passwordInput.requestFocus();
                        WindowCompat.getInsetsController(getWindow(), b.passwordInput)
                                .show(WindowInsetsCompat.Type.ime());
                    }
                });
    }

    /** The server says fingerprint unlock is off now: close the sheet, the password it is. */
    private void cancelBiometric() {
        androidx.biometric.BiometricPrompt p = bioPrompt;
        bioPrompt = null;
        if (p != null) p.cancelAuthentication();
    }

    /** The password was right: the ring in the button becomes a tick, then the card opens. */
    private void ticked() {
        if (unlocking) return;
        b.checking.animate().alpha(0f).setDuration(120).start();
        b.opened.setVisibility(View.VISIBLE);
        b.opened.setAlpha(0f);
        b.opened.setScaleX(0.4f);
        b.opened.setScaleY(0.4f);
        b.opened.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(200).setInterpolator(Motion.SPRING).start();
        open();
    }

    /** The seal breaks, and the light comes out from under it. */
    private void open() {
        if (unlocking) return;
        unlocking = true;
        if (b.getRoot().getWidth() == 0) {
            done();
            return;
        }
        WindowCompat.getInsetsController(getWindow(), b.root).hide(WindowInsetsCompat.Type.ime());
        b.card.open(() -> { });
        b.getRoot().postDelayed(() -> {
            if (isFinishing()) return;
            // From the seal; from the button when the keyboard left no room for the card
            View from = b.card.getAlpha() > .5f ? b.card.seal() : b.unlock;
            int[] at = new int[2], here = new int[2];
            from.getLocationInWindow(at);
            b.light.getLocationInWindow(here);
            b.light.from(at[0] - here[0] + from.getWidth() / 2f, at[1] - here[1] + from.getHeight() / 2f, 420, () -> {
                if (!isFinishing()) done();
            });
        }, Motion.enabled() ? 230 : 0);
    }

    // ── Forgot / sign out ────────────────────────────────────────────────────

    /**
     * "Forgot password?": with fingerprint unlock on, prove it's you first — so someone holding
     * the phone can't send a reset link to the account's email — then the reset popup.
     */
    private void confirmForgot() {
        if (!bioAllowed) {
            showForgot();
            return;
        }
        Biometrics.prompt(this, getString(R.string.forgot_verify_title), getString(R.string.forgot_verify_sub),
                new Biometrics.Callback() {
                    @Override public void onSuccess() { showForgot(); }
                    @Override public void onFailure(@NonNull CharSequence reason) {
                        Haptics.reject(UnlockActivity.this);
                        Note.bad(b.getRoot(), R.string.forgot_verify_failed, Snackbar.LENGTH_LONG).show();
                    }
                    @Override public void onNegative() { }   // cancelled: nothing sent
                });
    }

    private void showForgot() {
        in.mohammad.ramiz.confess.ui.components.ConfessDialog.with(this)
                .icon(R.drawable.ic_mail_open)
                .title(R.string.forgot_title)
                .body(R.string.forgot_body)
                .primary(R.string.forgot_send, d -> {
                    d.dismiss();
                    sendReset();
                })
                .show();
    }

    private void sendReset() {
        new AuthRepository().forgotPassword(new ApiCallback<JsonObject>() {
            @Override public void onSuccess(JsonObject data) {
                Note.ok(b.getRoot(), R.string.forgot_sent, Snackbar.LENGTH_LONG).show();
            }
            @Override public void onError(ApiException e) {
                Note.bad(b.getRoot(), e.userMessage(UnlockActivity.this), Snackbar.LENGTH_LONG).show();
            }
        });
    }

    private void confirmSignOut() {
        ConfessDialog.with(this)
                .icon(R.drawable.ic_log_out)
                .title(R.string.signout_title)
                .body(R.string.signout_body)
                .danger()
                .primary(R.string.signout_confirm, d -> {
                    d.dismiss();
                    Push.signOut(this);
                    Router.toWelcome(this);
                })
                .secondary(R.string.action_cancel, null)
                .show();
    }

    // ── Exit ─────────────────────────────────────────────────────────────────

    private void done() {
        if (!SessionManager.get().needsUnlock()) ResetNotice.clear(this);
        if (relock) {
            finish();
            overridePendingTransition(R.anim.stay, R.anim.light_out);
        } else {
            Router.toApp(this);
        }
    }

    @Override
    protected void onDestroy() {
        if (cooldown != null) cooldown.cancel();
        if (pending != null) pending.cancel();
        super.onDestroy();
    }
}
