package in.mohammad.ramiz.confess.ui.components;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;

import androidx.annotation.NonNull;
import androidx.annotation.StyleRes;
import androidx.core.widget.NestedScrollView;

import com.google.android.material.bottomsheet.BottomSheetDialog;

import in.mohammad.ramiz.confess.databinding.SheetHostBinding;
import in.mohammad.ramiz.confess.ui.util.Motion;

/**
 * Material's bottom sheet in Confess's clothes, for the taller ones (GIFs, stickers, a book's
 * chapters, the map's moods…): the same floating card as {@link Pop}, with its own way in and out
 * (Animation.Confess.Sheet). Use it wherever a BottomSheetDialog would be used.
 */
public class ConfessSheet extends BottomSheetDialog {

    private ViewGroup column;

    public ConfessSheet(@NonNull Context ctx) {
        super(ctx);
    }

    public ConfessSheet(@NonNull Context ctx, @StyleRes int theme) {
        super(ctx, theme);
    }

    @Override
    public void setContentView(@NonNull View content) {
        super.setContentView(dress(content, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    @Override
    public void setContentView(@NonNull View content, ViewGroup.LayoutParams lp) {
        super.setContentView(dress(content, lp == null ? ViewGroup.LayoutParams.WRAP_CONTENT : lp.height));
    }

    @Override
    public void show() {
        super.show();
        if (column != null) Motion.settle(column);
        column = null;                                        // only the first time, not on every return to the app
    }

    @NonNull
    private View dress(@NonNull View content, int height) {
        SheetHostBinding host = SheetHostBinding.inflate(LayoutInflater.from(getContext()));
        host.sheetCard.setClipToOutline(true);
        if (height > 0) {
            ViewGroup.LayoutParams card = host.sheetCard.getLayoutParams();
            card.height = height;
            host.sheetCard.setLayoutParams(card);
        }
        host.sheetCard.addView(content, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                height > 0 ? 0 : ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        View c = content;
        while (c instanceof ScrollView || c instanceof NestedScrollView) {
            if (((ViewGroup) c).getChildCount() == 0) break;
            c = ((ViewGroup) c).getChildAt(0);
        }
        column = c instanceof ViewGroup ? (ViewGroup) c : null;
        return host.getRoot();
    }
}
