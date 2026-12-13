package in.mohammad.ramiz.confess.ui.letty;

import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.AccelerateDecelerateInterpolator;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import in.mohammad.ramiz.confess.databinding.FragmentLettySoonBinding;
import in.mohammad.ramiz.confess.ui.util.EdgeInsets;

/**
 * The Letty tab in release builds, before she ships: "Confess's own AI · Coming soon" with Letty
 * gently bobbing (still when the phone has animations off). Nothing loads here.
 */
public class LettySoonFragment extends Fragment {

    private FragmentLettySoonBinding b;
    @Nullable private ObjectAnimator bob;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle state) {
        b = FragmentLettySoonBinding.inflate(inflater, container, false);
        EdgeInsets.padTop(b.root);
        return b.getRoot();
    }

    @Override
    public void onResume() {
        super.onResume();
        if (b == null || !ValueAnimator.areAnimatorsEnabled()) return;
        float dp = getResources().getDisplayMetrics().density;
        bob = ObjectAnimator.ofFloat(b.mascot, View.TRANSLATION_Y, 0f, -6 * dp);
        bob.setDuration(1400);
        bob.setRepeatMode(ValueAnimator.REVERSE);
        bob.setRepeatCount(ValueAnimator.INFINITE);
        bob.setInterpolator(new AccelerateDecelerateInterpolator());
        bob.start();
    }

    @Override
    public void onPause() {
        if (bob != null) bob.cancel();
        bob = null;
        if (b != null) b.mascot.setTranslationY(0f);
        super.onPause();
    }

    @Override
    public void onDestroyView() {
        b = null;
        super.onDestroyView();
    }
}
