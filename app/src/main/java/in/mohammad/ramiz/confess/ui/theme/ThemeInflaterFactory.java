package in.mohammad.ramiz.confess.ui.theme;

import android.content.Context;
import android.util.AttributeSet;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.LayoutInflaterCompat;

import in.mohammad.ramiz.confess.data.theme.ThemeTokens;

/**
 * Sits in front of AppCompat's view factory: every view inflated from XML on a screen (its layout,
 * fragments, list rows, sheets and dialogs — they all clone the screen's inflater) is created as
 * usual, then recoloured to the live theme ({@link Recolor}) and given theme texts ({@link ThemeCopy}).
 *
 * Fragment tags are left to the Activity (it has to attach the fragment). With no theme live this
 * only forwards to AppCompat.
 */
public final class ThemeInflaterFactory implements LayoutInflater.Factory2 {

    private static final String ANDROID_NS = "http://schemas.android.com/apk/res/android";
    private static final String[] PREFIXES = {"android.widget.", "android.webkit.", "android.app.", "android.view."};

    @NonNull private final AppCompatActivity activity;

    private ThemeInflaterFactory(@NonNull AppCompatActivity activity) {
        this.activity = activity;
    }

    /** Call before super.onCreate (AppCompat then sees a factory and leaves it in place). */
    public static void install(@NonNull AppCompatActivity activity) {
        LayoutInflater li = LayoutInflater.from(activity);
        if (li.getFactory() == null) {
            LayoutInflaterCompat.setFactory2(li, new ThemeInflaterFactory(activity));
        }
    }

    @Nullable
    @Override
    public View onCreateView(@Nullable View parent, @NonNull String name, @NonNull Context context,
                             @NonNull AttributeSet attrs) {
        View v = activity.getDelegate().createView(parent, name, context, attrs);
        // Recolour when anything remaps colours — a live theme or Super dark; theme texts only with a theme.
        boolean recolour = ThemeTokens.recolouring();
        if (v == null && recolour && !isFragment(name)) v = create(name, context, attrs);
        if (v != null && recolour) Recolor.view(v);
        if (v instanceof TextView && ThemeTokens.current() != null) texts((TextView) v, attrs);
        return v;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull String name, @NonNull Context context, @NonNull AttributeSet attrs) {
        return onCreateView(null, name, context, attrs);
    }

    private static boolean isFragment(@NonNull String name) {
        return "fragment".equals(name) || name.endsWith("FragmentContainerView") || name.endsWith("NavHostFragment");
    }

    /** What LayoutInflater would have built (so we can recolour layouts, cards, lists, custom views). */
    @Nullable
    private static View create(@NonNull String name, @NonNull Context context, @NonNull AttributeSet attrs) {
        LayoutInflater li = LayoutInflater.from(context);
        try {
            if (name.indexOf('.') >= 0) return li.createView(context, name, null, attrs);
            for (String p : PREFIXES) {
                try {
                    return li.createView(context, name, p, attrs);
                } catch (ClassNotFoundException ignored) {
                    // next prefix
                }
            }
        } catch (Exception ignored) {
            // let LayoutInflater do it the normal way
        }
        return null;
    }

    private static void texts(@NonNull TextView t, @NonNull AttributeSet attrs) {
        int text = attrs.getAttributeResourceValue(ANDROID_NS, "text", 0);
        if (text != 0) {
            String s = ThemeCopy.text(text);
            if (s != null) t.setText(s);
        }
        int hint = attrs.getAttributeResourceValue(ANDROID_NS, "hint", 0);
        if (hint != 0) {
            String s = ThemeCopy.text(hint);
            if (s != null) t.setHint(s);
        }
    }
}
