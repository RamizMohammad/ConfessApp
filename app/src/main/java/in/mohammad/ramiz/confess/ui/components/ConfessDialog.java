package in.mohammad.ramiz.confess.ui.components;

import android.animation.ObjectAnimator;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.text.InputFilter;
import android.text.InputType;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.core.content.ContextCompat;

import com.google.android.material.textfield.TextInputLayout;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Haptics;
import in.mohammad.ramiz.confess.databinding.DialogConfessBinding;
import in.mohammad.ramiz.confess.ui.util.Motion;
import in.mohammad.ramiz.confess.ui.util.SimpleTextWatcher;

/**
 * Every question in Confess, on the card that rises from the bottom ({@link Pop}). It shows what the
 * question is about: your own words on a slip of paper ({@link #quote}), a face ({@link #avatar}),
 * Letty ({@link #letty}) or a plain icon; then the question, a line about it, and two answers.
 *
 *   ConfessDialog.with(ctx).quote("Your confession", text).title(R.string.x).body(R.string.y).danger()
 *           .primary(R.string.delete, d -> { d.busy(true); … d.done(this::gone);  or  d.error("…"); })
 *           .secondary(R.string.keep, null).show();
 *
 * The main answer doesn't close it by itself, it says how it went:
 *   {@link #busy}   working: the button's name becomes a turning ring and the card can't be closed
 *   {@link #done}   it worked: a tick, the slip of paper lifts away, the card leaves, then your code
 *   {@link #letGo}  the same without the tick (the answer comes later)
 *   {@link #error}  it didn't: the field (or the line) says why and shakes
 *   {@link #dismiss} just close
 * The quiet answer closes it, then runs its callback.
 */
public final class ConfessDialog {

    public interface Action {
        void run(@NonNull ConfessDialog d);
    }

    /** Is what's typed enough to go on? */
    public interface Check {
        boolean ok(@NonNull String text);
    }

    private final Context ctx;
    @DrawableRes private int icon, pose;
    @Nullable private String avatar;
    @Nullable private CharSequence quoteName, quote;
    @Nullable private CharSequence title, body, primaryLabel, secondaryLabel;
    @StringRes private int hint;
    private boolean password;
    @Nullable private CharSequence typed;
    private int inputType, max;
    @Nullable private Check check;
    private boolean danger, hold, cancelable = true, single;
    @Nullable private Action primary;
    @Nullable private Runnable secondary, onDismiss;

    @Nullable private Pop pop;
    @Nullable private DialogConfessBinding v;
    @Nullable private ColorStateList nameColor;

    private ConfessDialog(@NonNull Context ctx) {
        this.ctx = ctx;
    }

    @NonNull
    public static ConfessDialog with(@NonNull Context ctx) {
        return new ConfessDialog(ctx);
    }

    // ── What it's about (one of these, or none) ──────────────────────────────

    @NonNull public ConfessDialog icon(@DrawableRes int res) { icon = res; return this; }

    /** Someone's face, big, with its moving backdrop. Null or empty = the icon instead. */
    @NonNull public ConfessDialog avatar(@Nullable String value) { avatar = value; return this; }

    /** Letty, in one of her poses (R.drawable.letty_pose_…). */
    @NonNull public ConfessDialog letty(@DrawableRes int res) { pose = res; return this; }

    /** Someone's own words on a slip of paper. Nothing is shown when there are none. */
    @NonNull
    public ConfessDialog quote(@Nullable CharSequence name, @Nullable CharSequence words) {
        quoteName = name;
        quote = words;
        return this;
    }

    // ── The words ────────────────────────────────────────────────────────────

    @NonNull public ConfessDialog title(@StringRes int res) { title = ctx.getString(res); return this; }
    @NonNull public ConfessDialog title(@NonNull CharSequence text) { title = text; return this; }
    @NonNull public ConfessDialog body(@StringRes int res) { body = ctx.getString(res); return this; }
    @NonNull public ConfessDialog body(@Nullable CharSequence text) { body = text; return this; }

    /** Adds a password field (focused, keyboard up); read it with {@link #text()}. */
    @NonNull public ConfessDialog password(@StringRes int hint) {
        this.hint = hint;
        password = true;
        inputType = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD;
        max = 64;
        return this;
    }

    /** Adds a text field. {@code max} letters at most (0 = no limit), counted under it when there's a limit. */
    @NonNull
    public ConfessDialog input(@StringRes int hint, @Nullable CharSequence text, int inputType, int max) {
        this.hint = hint;
        this.typed = text;
        this.inputType = inputType;
        this.max = max;
        return this;
    }

    /** The main answer stays off until this says yes. */
    @NonNull public ConfessDialog needs(@NonNull Check c) { check = c; return this; }

    // ── The answers ──────────────────────────────────────────────────────────

    @NonNull
    public ConfessDialog primary(@StringRes int label, @NonNull Action action) {
        primaryLabel = ctx.getString(label);
        primary = action;
        return this;
    }

    @NonNull
    public ConfessDialog primary(@NonNull CharSequence label, @NonNull Action action) {
        primaryLabel = label;
        primary = action;
        return this;
    }

    /** It removes something: the main answer is brick red. */
    @NonNull public ConfessDialog danger() { danger = true; return this; }

    /** It can't be taken back at all: the main answer has to be held down until it fills. */
    @NonNull public ConfessDialog hold() { hold = true; danger = true; return this; }

    @NonNull
    public ConfessDialog secondary(@StringRes int label, @Nullable Runnable action) {
        secondaryLabel = ctx.getString(label);
        secondary = action;
        return this;
    }

    /** Nothing to choose, only something to know: one button. */
    @NonNull public ConfessDialog single() { single = true; return this; }

    /** False: only the buttons close it (no back, pulling down or tapping outside). */
    @NonNull public ConfessDialog cancelable(boolean c) { cancelable = c; return this; }

    /** Runs the moment it starts to leave, before whatever comes after {@link #dismiss}. */
    @NonNull public ConfessDialog onDismiss(@Nullable Runnable r) { onDismiss = r; return this; }

    @NonNull
    public ConfessDialog show() {
        DialogConfessBinding b = DialogConfessBinding.inflate(LayoutInflater.from(ctx));
        v = b;
        about(b);
        b.title.setText(title);
        androidx.core.view.ViewCompat.setAccessibilityPaneTitle(b.getRoot(), title);
        if (body != null && body.length() > 0) {
            b.body.setVisibility(View.VISIBLE);
            b.body.setText(body);
        }
        if (hint != 0) field(b);
        answers(b);

        Pop p = new Pop(ctx, b.getRoot()).cancelable(cancelable).onClosed(onDismiss);
        pop = p;
        p.show(null, hint != 0);
        if (Motion.enabled()) {                               // the paper, then the lines, then the buttons
            Motion.rise(b.words);
            for (View one : new View[]{b.slip, b.buttons}) {
                if (one.getVisibility() != View.VISIBLE) continue;
                one.setAlpha(0f);
                one.setTranslationY(dp(16));
                one.animate().alpha(1f).translationY(0f).setStartDelay(one == b.slip ? 40 : 160).setDuration(320)
                        .setInterpolator(Motion.ARRIVE).start();
            }
        }
        if (hint != 0) {
            b.field.requestFocus();
            if (b.field.getText() != null) b.field.setSelection(b.field.getText().length());
            b.field.postDelayed(() -> {
                InputMethodManager imm = (InputMethodManager) ctx.getSystemService(Context.INPUT_METHOD_SERVICE);
                if (imm != null && isShowing()) imm.showSoftInput(b.field, InputMethodManager.SHOW_IMPLICIT);
            }, 150);
        }
        return this;
    }

    private void about(@NonNull DialogConfessBinding b) {
        if (quote != null && quote.toString().trim().length() > 0) {
            b.slip.setVisibility(View.VISIBLE);
            b.slip.setBackgroundTintList(ColorStateList.valueOf(PaperTone.paper(ctx)));
            b.slipName.setTextColor(PaperTone.ink(ctx));
            b.slipText.setTextColor(PaperTone.ink(ctx));
            if (quoteName != null && quoteName.length() > 0) b.slipName.setText(quoteName);
            else b.slipName.setVisibility(View.GONE);
            b.slipText.setText(quote.toString().trim().replaceAll("\\s+", " "));
            b.iconDisc.setVisibility(View.GONE);
            return;
        }
        View big = null;
        int size = 0;
        if (avatar != null && !avatar.isEmpty()) {
            AuraAvatarView face = new AuraAvatarView(ctx);
            face.setAvatar(avatar);
            big = face;
            size = 88;
        } else if (pose != 0) {
            android.widget.ImageView letty = new android.widget.ImageView(ctx);
            letty.setImageResource(pose);
            big = letty;
            size = 124;
        }
        if (big != null) {                                    // someone to look at: everything goes to the middle
            b.iconDisc.removeAllViews();
            b.iconDisc.setBackground(null);
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) b.iconDisc.getLayoutParams();
            lp.width = lp.height = Math.round(dp(size));
            lp.gravity = Gravity.CENTER_HORIZONTAL;
            b.iconDisc.setLayoutParams(lp);
            b.iconDisc.addView(big, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));
            b.title.setGravity(Gravity.CENTER_HORIZONTAL);
            b.body.setGravity(Gravity.CENTER_HORIZONTAL);
        } else if (icon != 0) {
            b.icon.setImageResource(icon);
            if (danger) {
                b.iconDisc.setBackgroundResource(R.drawable.bg_dialog_icon_brick);
                b.icon.setImageTintList(ColorStateList.valueOf(ContextCompat.getColor(ctx, R.color.brick_text)));
            }
        } else {
            b.iconDisc.setVisibility(View.GONE);
        }
    }

    private void field(@NonNull DialogConfessBinding b) {
        b.fieldLayout.setVisibility(View.VISIBLE);
        b.fieldLayout.setHint(hint);
        b.field.setHint(hint);
        b.field.setInputType(inputType);
        if (password) b.fieldLayout.setEndIconMode(TextInputLayout.END_ICON_PASSWORD_TOGGLE);
        if (max > 0) {
            b.field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(max)});
            if (!password) {
                b.fieldLayout.setCounterMaxLength(max);
                b.fieldLayout.setCounterEnabled(true);
            }
        }
        if ((inputType & InputType.TYPE_TEXT_FLAG_MULTI_LINE) != 0) {       // a few lines, not a name
            b.field.setMinLines(3);
            b.field.setMaxLines(7);
            b.field.setGravity(Gravity.TOP | Gravity.START);
        }
        if (typed != null) b.field.setText(typed);
        b.field.addTextChangedListener(new SimpleTextWatcher(t -> {
            b.fieldLayout.setError(null);
            allow();
        }));
        b.field.setOnEditorActionListener((tv, id, ev) -> {
            if (id != EditorInfo.IME_ACTION_DONE) return false;
            if (!hold && b.primary.isEnabled()) b.primary.performClick();
            return true;
        });
    }

    private void answers(@NonNull DialogConfessBinding b) {
        TextView main = hold ? b.hold : b.primary;
        main.setText(primaryLabel);
        if (hold) {
            b.primary.setVisibility(View.GONE);
            b.hold.setVisibility(View.VISIBLE);
            b.hold.onHeld(this::go);
        } else {
            b.primary.setOnClickListener(x -> {
                if (password && text().isEmpty()) {
                    shake();
                    return;
                }
                Haptics.click(ctx);
                go();
            });
        }
        if (danger) {
            int on = ContextCompat.getColor(ctx, R.color.on_brick);
            b.primary.setBackgroundResource(R.drawable.bg_button_delete);
            b.primary.setTextColor(ContextCompat.getColorStateList(ctx, R.color.sl_button_delete_text));
            b.working.setIndicatorColor(on);
            b.tick.setImageTintList(ColorStateList.valueOf(on));
        }
        nameColor = main.getTextColors();
        if (secondaryLabel != null) b.secondary.setText(secondaryLabel);
        if (single) b.secondary.setVisibility(View.GONE);
        b.secondary.setOnClickListener(x -> {
            dismiss();
            if (secondary != null) secondary.run();
        });
        allow();
    }

    private void go() {
        if (primary != null) primary.run(this);
        else dismiss();
    }

    private void allow() {
        if (v == null || check == null) return;
        (hold ? v.hold : v.primary).setEnabled(check.ok(text()));
    }

    // ── How it's going ───────────────────────────────────────────────────────

    public boolean isShowing() {
        return pop != null && pop.isShowing();
    }

    /** What's in the field. */
    @NonNull
    public String text() {
        return v == null || v.field.getText() == null ? "" : v.field.getText().toString();
    }

    /** Working on it: a ring in place of the button's name; nothing else can be pressed. */
    public void busy(boolean on) {
        if (v == null) return;
        TextView main = hold ? v.hold : v.primary;
        main.setClickable(!on);
        if (hold) {
            v.hold.setEnabled(true);
            if (!on) v.hold.reset();
        }
        if (on) main.setTextColor(Color.TRANSPARENT);
        else if (nameColor != null) main.setTextColor(nameColor);
        v.working.setVisibility(on ? View.VISIBLE : View.GONE);
        v.secondary.setEnabled(!on);
        v.secondary.animate().alpha(on ? 0.4f : 1f).setDuration(120).start();
        v.field.setEnabled(!on);
        if (pop != null && cancelable) pop.cancelable(!on);
        if (!on) allow();
    }

    /** It worked: a tick, the slip of paper lifts away, the card leaves, and then {@code after}. */
    public void done(@Nullable Runnable after) {
        if (v == null || !isShowing()) {
            if (after != null) after.run();
            return;
        }
        busy(true);
        v.working.setVisibility(View.GONE);
        v.tick.setVisibility(View.VISIBLE);
        if (Motion.enabled()) {
            v.tick.setScaleX(0.4f);
            v.tick.setScaleY(0.4f);
            v.tick.animate().scaleX(1f).scaleY(1f).setDuration(200).setInterpolator(Motion.SPRING).start();
        }
        Haptics.tick(ctx);
        leave(420, after);
    }

    /** The slip of paper lifts away and the card leaves; the answer will show on the page itself. */
    public void letGo(@Nullable Runnable after) {
        if (v == null || !isShowing()) {
            if (after != null) after.run();
            return;
        }
        if (v.slip.getVisibility() != View.VISIBLE || !Motion.enabled()) {
            dismiss();
            if (after != null) after.run();
            return;
        }
        if (pop != null) pop.cancelable(false);
        v.primary.setClickable(false);
        v.secondary.setClickable(false);
        leave(0, after);
    }

    private void leave(long wait, @Nullable Runnable after) {
        if (v == null) return;
        boolean paper = v.slip.getVisibility() == View.VISIBLE && Motion.enabled();
        if (paper) {
            v.slip.animate().translationY(dp(-150)).rotation(-5f).scaleX(0.9f).scaleY(0.9f).alpha(0f)
                    .setStartDelay(wait / 3).setDuration(460).setInterpolator(Motion.LEAVE).start();
        }
        v.getRoot().postDelayed(() -> {
            dismiss();
            if (after != null) after.run();
        }, paper ? Math.max(wait, 440 + wait / 3) : wait);
    }

    /** Say what went wrong (under the field when there is one) and shake it. */
    public void error(@NonNull CharSequence message) {
        if (v == null) return;
        busy(false);
        if (v.fieldLayout.getVisibility() == View.VISIBLE) {
            v.fieldLayout.setError(message);
            v.field.requestFocus();
            v.field.selectAll();
        } else {
            v.body.setVisibility(View.VISIBLE);
            v.body.setText(message);
            v.body.setTextColor(ContextCompat.getColor(ctx, R.color.brick_text));
        }
        shake();
    }

    public void dismiss() {
        if (pop != null) pop.dismiss();
    }

    private void shake() {
        if (v == null) return;
        Haptics.reject(ctx);
        if (!Motion.enabled()) return;
        View what = v.fieldLayout.getVisibility() == View.VISIBLE ? v.fieldLayout : v.body;
        ObjectAnimator.ofFloat(what, View.TRANSLATION_X, 0f, dp(-10), dp(8), dp(-4), 0f).setDuration(300).start();
    }

    private float dp(float x) {
        return x * ctx.getResources().getDisplayMetrics().density;
    }
}
