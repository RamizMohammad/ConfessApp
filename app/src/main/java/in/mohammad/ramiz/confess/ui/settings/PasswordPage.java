package in.mohammad.ramiz.confess.ui.settings;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.core.content.ContextCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.snackbar.Snackbar;
import com.google.gson.JsonObject;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Haptics;
import in.mohammad.ramiz.confess.core.push.Push;
import in.mohammad.ramiz.confess.data.api.ApiCallback;
import in.mohammad.ramiz.confess.data.api.ApiException;
import in.mohammad.ramiz.confess.data.api.ErrorCode;
import in.mohammad.ramiz.confess.data.model.Me;
import in.mohammad.ramiz.confess.data.repo.AuthRepository;
import in.mohammad.ramiz.confess.data.repo.UserRepository;
import in.mohammad.ramiz.confess.data.session.SessionManager;
import in.mohammad.ramiz.confess.ui.auth.Biometrics;
import in.mohammad.ramiz.confess.ui.base.Router;
import in.mohammad.ramiz.confess.ui.components.ConfessDialog;
import in.mohammad.ramiz.confess.ui.components.Note;
import in.mohammad.ramiz.confess.ui.components.Say;
import in.mohammad.ramiz.confess.ui.util.Motion;
import in.mohammad.ramiz.confess.ui.util.PasswordStrength;
import in.mohammad.ramiz.confess.ui.util.SimpleTextWatcher;

/**
 * S14 · Turn on the password lock, or change it: close to the door, with a bolt for each thing the password has
 * ({@link DoorBolts}). They stay in view over the keyboard.
 *   set     new + again            → POST users/me/password/set
 *   change  current + new + again  → POST users/me/password/change (401 WRONG_PASSWORD)
 * Forgetting the current one: with fingerprint unlock on, prove it's you first; then a link by email, and this phone is
 * signed out. Nothing written here outlives the page.
 */
final class PasswordPage extends RoomPage {

    private static final int[] RULES = {R.string.room_p_length, R.string.room_p_mix, R.string.room_p_symbol};
    /** The light runs over the bolts and the button says so, before one walks away. */
    private static final long SEEN_MS = 1000, GONE_MS = 700;

    private final UserRepository users = new UserRepository();
    private final TextView lead, currentWrong, freshWrong;
    private final LinearLayout now, fresh;
    private final SecretField current, first, again;
    private final Pip[] pips = new Pip[RULES.length];
    private final TextView[] rules = new TextView[RULES.length];
    private final MaterialButton save;
    private final Runnable clear = this::clear;
    private boolean change, working, saved;
    private int keys;
    /** What the server said about the new one; gone as soon as it's changed. */
    @Nullable private CharSequence refused;

    PasswordPage(@NonNull SettingsActivity a) {
        super(a, RoomView.PASSWORD);
        scroll.still = true;
        scroll.setFadingEdgeLength(px(12));

        lead = text(R.string.room_p_lead, R.style.TextAppearance_Confess_Support, R.color.text_soft);
        lead.setTextSize(14);
        lead.setPadding(px(4), 0, px(4), 0);
        add(lead);

        now = part();
        current = new SecretField(a, R.string.room_p_current);
        plate(now).addView(current);
        currentWrong = wrong(now);
        MaterialButton forgot = (MaterialButton) LayoutInflater.from(a).inflate(R.layout.view_room_link, now, false);
        forgot.setText(R.string.room_p_forgot);
        forgot.setOnClickListener(v -> confirmForgot());
        LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) forgot.getLayoutParams();
        lp.gravity = Gravity.START;
        lp.setMarginStart(px(-8));
        lp.bottomMargin = px(-10);
        now.addView(forgot);

        fresh = part();
        LinearLayout p = plate(fresh);
        first = new SecretField(a, R.string.room_p_new);
        p.addView(first);
        View line = new View(a);
        line.setBackgroundColor(0x0FFFFFFF);
        p.addView(line, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, px(1))));
        again = new SecretField(a, R.string.room_p_again);
        p.addView(again);
        freshWrong = wrong(fresh);
        ChipGroup all = new ChipGroup(a);                          // three short lines that go on to the next row when they must
        all.setChipSpacingHorizontal(px(14));
        all.setChipSpacingVertical(px(6));
        for (int i = 0; i < RULES.length; i++) all.addView(rule(i));
        lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(px(4), px(13), px(4), 0);
        fresh.addView(all, lp);

        save = (MaterialButton) LayoutInflater.from(a).inflate(R.layout.view_room_amber, column, false);
        save.setOnClickListener(v -> save());
        add(save);
        ((LinearLayout.LayoutParams) save.getLayoutParams()).topMargin = px(18);
        save.getLayoutParams().height = px(52);

        TextView note = text(R.string.room_p_note, R.style.TextAppearance_Confess_Support, R.color.text_secondary);
        note.setPadding(px(4), 0, px(4), 0);
        add(note);

        for (SecretField f : new SecretField[]{current, first, again}) {
            f.input.addTextChangedListener(new SimpleTextWatcher(t -> {
                f.look(true);
                if (f == current) say(currentWrong, current, null);
                else refused = null;
                update();
            }));
            View.OnFocusChangeListener look = f.input.getOnFocusChangeListener();
            f.input.setOnFocusChangeListener((v, has) -> {
                look.onFocusChange(v, has);
                if (has) aim();
            });
        }
        for (SecretField f : new SecretField[]{current, first}) f.input.setImeOptions(EditorInfo.IME_ACTION_NEXT | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        again.input.setImeOptions(EditorInfo.IME_ACTION_DONE | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        current.input.setOnEditorActionListener((v, action, e) -> next(first));
        first.input.setOnEditorActionListener((v, action, e) -> next(again));
        again.input.setOnEditorActionListener((v, action, e) -> {
            if (save.isEnabled()) save();
            else hideKeys();
            return true;
        });

        // Opened by its own name (Letty, a link): there's a lock already, or there isn't
        Me me = SessionManager.get().cachedMe();
        String mode = a.getIntent() == null ? null : a.getIntent().getStringExtra(PasswordActivity.EXTRA_MODE);
        start(mode == null ? me != null && me.hasPassword : PasswordActivity.MODE_CHANGE.equals(mode));
    }

    // ── Pieces ───────────────────────────────────────────────────────────────

    @NonNull
    private LinearLayout part() {
        LinearLayout l = new LinearLayout(a);
        l.setOrientation(LinearLayout.VERTICAL);
        add(l);
        return l;
    }

    @NonNull
    private LinearLayout plate(@NonNull LinearLayout in) {
        LinearLayout p = new LinearLayout(a);
        p.setOrientation(LinearLayout.VERTICAL);
        p.setBackgroundResource(R.drawable.bg_room_plate);
        p.setClipToOutline(true);
        in.addView(p, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return p;
    }

    /** What is wrong, right under the plate it's about. */
    @NonNull
    private TextView wrong(@NonNull LinearLayout in) {
        TextView t = text(0, R.style.TextAppearance_Confess_Support, R.color.brick_text);
        t.setTextSize(14);
        t.setPadding(px(4), px(8), px(4), 0);
        t.setVisibility(View.GONE);
        t.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        in.addView(t);
        return t;
    }

    @NonNull
    private View rule(int i) {
        LinearLayout l = new LinearLayout(a);
        l.setGravity(Gravity.CENTER_VERTICAL);
        pips[i] = new Pip(a);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(px(18), px(7));
        lp.setMarginEnd(px(8));
        l.addView(pips[i], lp);
        rules[i] = text(RULES[i], R.style.TextAppearance_Confess_Support, R.color.text_secondary);
        l.addView(rules[i]);
        return l;
    }

    private void say(@NonNull TextView where, @NonNull SecretField about, @Nullable CharSequence what) {
        where.setVisibility(what == null ? View.GONE : View.VISIBLE);
        if (what != null && !what.toString().contentEquals(where.getText())) where.setText(what);
        about.setWrong(what != null);
    }

    // ── Coming and going ─────────────────────────────────────────────────────

    @Override
    protected float stays() {
        return 270;
    }

    @Override
    @StringRes
    protected int name() {
        return change ? R.string.room_lock_change : R.string.room_p_set;
    }

    /** Before one walks here: {@code change} a password, or set the first one. */
    void start(boolean change) {
        this.change = change;
        scroll.removeCallbacks(clear);
        clear();
        lead.setVisibility(change ? View.GONE : View.VISIBLE);
        now.setVisibility(change ? View.VISIBLE : View.GONE);
        first.rename(change ? R.string.room_p_new : R.string.room_p_first);
    }

    private void clear() {
        working = saved = false;
        refused = null;
        for (SecretField f : new SecretField[]{current, first, again}) {
            f.clear();
            f.input.setEnabled(true);
        }
        say(currentWrong, current, null);
        update();
    }

    @Override
    void leave(boolean animate) {
        hideKeys();
        keys = 0;
        scroll.setPadding(0, 0, 0, 0);
        super.leave(animate);
        scroll.postDelayed(clear, GONE_MS);                        // the bolts go back when nobody sees them
    }

    private boolean next(@NonNull SecretField f) {
        f.input.requestFocus();
        return true;
    }

    private void hideKeys() {
        for (SecretField f : new SecretField[]{current, first, again}) f.input.clearFocus();
        WindowCompat.getInsetsController(a.getWindow(), scroll).hide(WindowInsetsCompat.Type.ime());
    }

    @Override
    protected void keyboard(int tall) {
        keys = tall;
        scroll.setPadding(0, 0, 0, tall);
        aim();
    }

    /** What's being written in stands right under the bolts, with what belongs to it above the keyboard. */
    private void aim() {
        if (a.at() != id) return;
        boolean onFresh = first.input.isFocused() || again.input.isFocused();
        a.lift(keys, px(!onFresh ? 130 : 12) + (onFresh ? fresh.getHeight() + save.getHeight() + px(30) : 0));
        scroll.post(() -> {
            if (a.at() != id) return;
            int to = keys > 0 && onFresh ? fresh.getTop() - px(12) : 0;
            if (Motion.enabled()) scroll.smoothScrollTo(0, to);
            else scroll.scrollTo(0, to);
        });
    }

    // ── While one writes ─────────────────────────────────────────────────────

    private void update() {
        String pw = first.text(), more = again.text();
        boolean[] has = {PasswordStrength.longEnough(pw), PasswordStrength.hasMix(pw), PasswordStrength.hasSymbol(pw)};
        boolean here = a.at() == id, slid = false;
        for (int i = 0; i < has.length; i++) {
            slid |= a.room().setBolt(i, has[i], here) && has[i];
            pips[i].set(has[i], here);
            rules[i].setTextColor(ContextCompat.getColor(a, has[i] ? R.color.text_primary : R.color.text_secondary));
            ViewCompat.setStateDescription(rules[i], a.getString(has[i] ? R.string.room_p_met : R.string.room_p_not_met));
        }
        if (slid && here) Haptics.tick(a);

        int s = PasswordStrength.score(pw);
        first.setWord(s == 0 ? null : a.getString(s == 1 ? R.string.strength_weak : s == 2 ? R.string.strength_fair : R.string.strength_strong),
                s == 1 ? ContextCompat.getColor(a, R.color.brick_text) : s == 2 ? ContextCompat.getColor(a, R.color.amber_light) : 0xFF86C296);
        boolean same = !more.isEmpty() && more.equals(pw);
        again.setTick(same);
        // Only once it can't become the same any more by writing on
        boolean differ = !more.isEmpty() && !pw.startsWith(more);
        say(freshWrong, refused != null ? first : again, refused != null ? refused : differ ? a.getString(R.string.room_p_differ) : null);
        (refused != null ? again : first).setWrong(false);

        boolean ok = has[0] && pw.length() <= PasswordStrength.MAX && same && (!change || !current.text().isEmpty());
        save.setEnabled(saved || ok && !working);
        if (saved) return;
        save.setIcon(null);
        save.setText(working ? R.string.room_p_saving : change ? R.string.room_lock_change : R.string.room_p_turn_on);
    }

    // ── Saving ───────────────────────────────────────────────────────────────

    private void save() {
        if (working || saved) return;
        String old = current.text(), pw = first.text();
        if (change && old.equals(pw)) {
            refuse(a.getString(R.string.room_p_same));
            return;
        }
        working(true);
        hideKeys();
        ApiCallback<JsonObject> cb = new ApiCallback<JsonObject>() {
            @Override public void onSuccess(JsonObject data) {
                SessionManager.get().markUnlocked();               // don't lock the person who just set it
                if (a.isDestroyed()) return;
                Haptics.click(a);
                done();
            }

            @Override public void onError(ApiException e) {
                if (a.isDestroyed()) return;
                working(false);
                if (e.is(ErrorCode.PASSWORD_ALREADY_SET) || e.is(ErrorCode.PASSWORD_NOT_SET)) {
                    a.refresh();                                   // it changed on another phone: back to the lock as it is now
                    if (a.at() == id) a.leave();
                    return;
                }
                Haptics.reject(a);
                if (a.at() == id) a.room().rattle();
                if (e.is(ErrorCode.WRONG_PASSWORD)) {
                    say(currentWrong, current, a.getString(R.string.room_p_wrong));
                    current.focus();
                } else if (e.is(ErrorCode.VALIDATION_ERROR)) {
                    refuse(e.userMessage(a));
                } else {
                    Note.bad(a.root(), e.userMessage(a), Snackbar.LENGTH_LONG).show();
                }
            }
        };
        if (change) users.changePassword(old, pw, cb);
        else users.setPassword(pw, cb);
    }

    private void refuse(@NonNull CharSequence why) {
        refused = why;
        update();
    }

    private void working(boolean on) {
        working = on;
        for (SecretField f : new SecretField[]{current, first, again}) f.input.setEnabled(!on);
        update();
    }

    /** The bolts catch the light, the button says so, and one walks back to the lock. */
    private void done() {
        working = false;
        saved = true;
        boolean changed = change;
        a.locked();
        save.setEnabled(true);
        save.setText(changed ? R.string.room_p_changed : R.string.room_p_locked);
        save.setIconResource(R.drawable.ic_check);
        if (a.at() == id) a.room().shine();
        scroll.postDelayed(() -> {
            if (a.isDestroyed()) return;
            Say.ok(a, changed ? R.string.room_p_done : R.string.room_p_done_set);
            if (a.at() == id) a.leave();
        }, Motion.enabled() ? SEEN_MS : 0);
    }

    // ── Forgot it ────────────────────────────────────────────────────────────

    private void confirmForgot() {
        if (working || saved) return;
        Me me = SessionManager.get().cachedMe();
        if (me == null || !me.biometricEnabled || me.biometricResetPending || !Biometrics.available(a)) {
            showForgot();
            return;
        }
        Biometrics.prompt(a, a.getString(R.string.forgot_verify_title), a.getString(R.string.forgot_verify_sub), new Biometrics.Callback() {
            @Override public void onSuccess() { showForgot(); }

            @Override public void onFailure(@NonNull CharSequence reason) {
                Haptics.reject(a);
                Note.bad(a.root(), R.string.forgot_verify_failed, Snackbar.LENGTH_LONG).show();
            }

            @Override public void onNegative() { }
        });
    }

    private void showForgot() {
        ConfessDialog.with(a)
                .icon(R.drawable.ic_mail_open)
                .title(R.string.forgot_title)
                .body(R.string.forgot_logout_body)
                .danger()
                .primary(R.string.forgot_logout_confirm, d -> {
                    d.busy(true);
                    new AuthRepository().forgotPassword(new ApiCallback<JsonObject>() {
                        @Override public void onSuccess(JsonObject data) {
                            d.dismiss();
                            Say.ok(a, R.string.forgot_signed_out);
                            Push.signOut(a);
                            Router.toWelcome(a);
                        }

                        @Override public void onError(ApiException e) {
                            d.error(e.userMessage(a));
                        }
                    });
                })
                .show();
    }

    /** A small bolt beside a rule: it slides in when the rule is met. */
    private static final class Pip extends View {

        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path round = new Path();
        private boolean on;
        private float in;
        @Nullable private ValueAnimator sliding;

        Pip(@NonNull Context c) {
            super(c);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        void set(boolean now, boolean animate) {
            if (on == now) return;
            on = now;
            if (sliding != null) sliding.cancel();
            float to = now ? 1f : 0f;
            if (!animate || !Motion.enabled() || !isAttachedToWindow()) {
                in = to;
                invalidate();
                return;
            }
            sliding = ValueAnimator.ofFloat(in, to);
            sliding.setDuration(320);
            sliding.setInterpolator(Motion.ARRIVE);
            sliding.addUpdateListener(v -> {
                in = (float) v.getAnimatedValue();
                invalidate();
            });
            sliding.start();
        }

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            round.reset();
            round.addRoundRect(0, 0, w, h, h / 2f, h / 2f, Path.Direction.CW);
        }

        @Override
        protected void onDraw(@NonNull Canvas c) {
            fill.setColor(0x1FFFFFFF);
            c.drawPath(round, fill);
            if (in <= 0f) return;
            c.clipPath(round);
            c.translate(getWidth() * (in - 1f), 0);
            fill.setColor(0xFFE8A04C);
            c.drawPath(round, fill);
        }

        @Override
        protected void onDetachedFromWindow() {
            if (sliding != null) sliding.end();
            super.onDetachedFromWindow();
        }
    }
}
