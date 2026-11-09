package in.mohammad.ramiz.confess.ui.theme;

import android.content.res.ColorStateList;
import android.content.res.Resources;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import in.mohammad.ramiz.confess.data.theme.ThemeTokens;

/**
 * Resources that answer with the live theme: colours read in code (getColor / ContextCompat)
 * and the few theme-replaceable texts. Shares the AssetManager, so everything else is identical.
 * When no theme is live it behaves exactly like the original.
 */
@SuppressWarnings("deprecation")       // the (AssetManager, DisplayMetrics, Configuration) constructor
final class ThemedResources extends Resources {

    ThemedResources(@NonNull Resources base) {
        super(base.getAssets(), base.getDisplayMetrics(), base.getConfiguration());
    }

    @Override
    public int getColor(int id, @Nullable Theme theme) throws NotFoundException {
        return ThemeTokens.remap(super.getColor(id, theme));
    }

    @NonNull
    @Override
    public ColorStateList getColorStateList(int id, @Nullable Theme theme) throws NotFoundException {
        ColorStateList csl = ThemeTokens.remap(super.getColorStateList(id, theme));
        return csl == null ? super.getColorStateList(id, theme) : csl;
    }

    @NonNull
    @Override
    public CharSequence getText(int id) throws NotFoundException {
        String t = ThemeCopy.text(id);
        return t != null ? t : super.getText(id);
    }

    @NonNull
    @Override
    public String getString(int id) throws NotFoundException {
        String t = ThemeCopy.text(id);
        return t != null ? t : super.getString(id);
    }
}
