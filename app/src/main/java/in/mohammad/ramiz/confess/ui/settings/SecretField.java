package in.mohammad.ramiz.confess.ui.settings;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.text.method.PasswordTransformationMethod;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.core.content.ContextCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.databinding.ViewRoomSecretBinding;
import in.mohammad.ramiz.confess.ui.util.Motion;

/** A password field on a plate: its name steps up when it's written in, and an eye shows what's there. */
final class SecretField extends FrameLayout {

    private static final int WARM = 0x12E8A04C;
    private static final float SMALL = .81f, UP = 12;

    final EditText input;
    private final ViewRoomSecretBinding b;
    private final Typeface letters;
    private boolean up, shown, wrong;

    SecretField(@NonNull Context c, @StringRes int name) {
        super(c);
        b = ViewRoomSecretBinding.inflate(LayoutInflater.from(c), this, true);
        input = b.input;
        letters = b.label.getTypeface();                            // a password field would take the phone's typewriter
        input.setTypeface(letters);
        input.setId(View.generateViewId());                         // there are three of them on the page
        b.label.setLabelFor(input.getId());
        rename(name);
        input.setOnFocusChangeListener((v, has) -> look(true));
        b.eye.setOnClickListener(v -> show(!shown));
        b.getRoot().setOnClickListener(v -> focus());
    }

    void rename(@StringRes int name) {
        b.label.setText(name);
    }

    @NonNull
    String text() {
        return input.getText().toString();
    }

    void focus() {
        input.requestFocus();
        WindowCompat.getInsetsController(((android.app.Activity) getContext()).getWindow(), input).show(WindowInsetsCompat.Type.ime());
    }

    /** Empty and hidden again. */
    void clear() {
        input.setText("");
        show(false);
        wrong = false;
        look(false);
    }

    private void show(boolean on) {
        shown = on;
        int from = input.getSelectionStart(), to = input.getSelectionEnd();
        input.setTransformationMethod(on ? null : PasswordTransformationMethod.getInstance());
        input.setTypeface(letters);
        if (from >= 0 && to >= 0) input.setSelection(from, to);
        b.eye.setImageResource(on ? R.drawable.ic_eye_off : R.drawable.ic_eye);
        b.eye.setImageTintList(ColorStateList.valueOf(ContextCompat.getColor(getContext(), on ? R.color.amber_light : R.color.text_secondary)));
        b.eye.setContentDescription(getContext().getString(on ? R.string.room_p_hide : R.string.room_p_show));
    }

    void setWrong(boolean on) {
        if (wrong == on) return;
        wrong = on;
        look(true);
    }

    /** How good it is: a word in its colour, or nothing. */
    void setWord(@Nullable CharSequence word, int color) {
        b.word.setVisibility(word == null ? GONE : VISIBLE);
        if (word == null) return;
        if (!word.toString().contentEquals(b.word.getText())) b.word.setText(word);
        b.word.setTextColor(color);
    }

    void setTick(boolean on) {
        if (on == (b.tick.getVisibility() == VISIBLE)) return;
        b.tick.animate().cancel();
        b.tick.setVisibility(on ? VISIBLE : GONE);
        boolean moves = on && Motion.enabled();
        b.tick.setAlpha(moves ? 0f : 1f);
        b.tick.setScaleX(moves ? .4f : 1f);
        b.tick.setScaleY(moves ? .4f : 1f);
        if (moves) b.tick.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(300).setInterpolator(Motion.SPRING).start();
    }

    /** After writing, or when the finger comes and goes. */
    void look(boolean animate) {
        boolean in = input.isFocused(), now = in || input.length() > 0;
        b.label.setTextColor(ContextCompat.getColor(getContext(), wrong ? R.color.brick_text : in ? R.color.amber_light : R.color.text_secondary));
        b.getRoot().setBackgroundColor(in ? WARM : 0);
        if (now == up && animate) return;
        up = now;
        float size = now ? SMALL : 1f, y = now ? -UP * getResources().getDisplayMetrics().density : 0f;
        b.label.setPivotX(getLayoutDirection() == LAYOUT_DIRECTION_RTL ? b.label.getWidth() : 0f);
        b.label.setPivotY(b.label.getHeight() / 2f);
        b.label.animate().cancel();
        if (animate && Motion.enabled()) {
            b.label.animate().scaleX(size).scaleY(size).translationY(y).setDuration(220).setInterpolator(Motion.ARRIVE).start();
        } else {
            b.label.setScaleX(size);
            b.label.setScaleY(size);
            b.label.setTranslationY(y);
        }
    }
}
