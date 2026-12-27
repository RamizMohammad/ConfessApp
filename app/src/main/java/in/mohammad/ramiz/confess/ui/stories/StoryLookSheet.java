package in.mohammad.ramiz.confess.ui.stories;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;

import com.google.android.material.bottomsheet.BottomSheetBehavior;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Haptics;
import in.mohammad.ramiz.confess.databinding.SheetStoryLookBinding;
import in.mohammad.ramiz.confess.ui.components.ConfessSheet;

/**
 * Settings → Stories on Home: both ways as a small picture of Home at this hour. A tap picks one, saves it, and shows
 * how it moves.
 */
public final class StoryLookSheet {

    private StoryLookSheet() { }

    /** @param changed after every tap that changes it */
    public static void show(@NonNull Context c, @NonNull Runnable changed) {
        ConfessSheet d = new ConfessSheet(c);
        SheetStoryLookBinding s = SheetStoryLookBinding.inflate(d.getLayoutInflater());
        s.ropePicture.setRope(true);
        s.simplePicture.setRope(false);
        mark(s);
        s.rope.setOnClickListener(v -> pick(s, true, changed));
        s.simple.setOnClickListener(v -> pick(s, false, changed));
        s.done.setOnClickListener(v -> d.dismiss());
        d.setContentView(s.getRoot());
        d.getBehavior().setState(BottomSheetBehavior.STATE_EXPANDED);
        d.getBehavior().setSkipCollapsed(true);
        d.show();
        StoryLookView now = StoryLook.rope(c) ? s.ropePicture : s.simplePicture;
        now.postDelayed(now::play, 420);                          // once the card is up
    }

    private static void pick(@NonNull SheetStoryLookBinding s, boolean rope, @NonNull Runnable changed) {
        Context c = s.getRoot().getContext();
        (rope ? s.ropePicture : s.simplePicture).play();
        if (StoryLook.rope(c) == rope) return;
        Haptics.tick(c);
        StoryLook.setRope(c, rope);
        mark(s);
        changed.run();
    }

    private static void mark(@NonNull SheetStoryLookBinding s) {
        boolean rope = StoryLook.rope(s.getRoot().getContext());
        mark(s.rope, s.ropeFrame, s.ropeName, rope);
        mark(s.simple, s.simpleFrame, s.simpleName, !rope);
    }

    /** The picked one has a ring around its picture. */
    private static void mark(@NonNull View all, @NonNull View frame, @NonNull android.widget.TextView name, boolean on) {
        Context c = all.getContext();
        float dp = c.getResources().getDisplayMetrics().density;
        GradientDrawable ring = new GradientDrawable();
        ring.setCornerRadius(20 * dp);
        if (on) ring.setStroke(Math.round(2 * dp), ContextCompat.getColor(c, R.color.amber));
        frame.setBackground(ring);
        name.setTextColor(ContextCompat.getColor(c, on ? R.color.text_primary : R.color.text_secondary));
        all.setSelected(on);
    }
}
