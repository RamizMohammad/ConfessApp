package in.mohammad.ramiz.confess.ui.onboarding;

import android.view.View;
import android.widget.LinearLayout;

import androidx.activity.ComponentActivity;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.databinding.ViewStepBarBinding;
import in.mohammad.ramiz.confess.ui.theme.Recolor;

/** Fills the onboarding top bar: back button, "Step n of m", and one bar for each step (done = lit). */
final class StepBar {

    private StepBar() { }

    static void bind(ViewStepBarBinding bar, ComponentActivity activity, int step, int total) {
        bar.stepText.setText(activity.getString(R.string.onb_step, step, total));
        bar.back.setOnClickListener(v -> activity.getOnBackPressedDispatcher().onBackPressed());
        bar.steps.removeAllViews();
        float d = activity.getResources().getDisplayMetrics().density;
        for (int i = 1; i <= total; i++) {
            View piece = new View(activity);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f);
            if (i > 1) lp.setMarginStart(Math.round(6 * d));
            piece.setLayoutParams(lp);
            piece.setBackgroundResource(i <= step ? R.drawable.bg_tab_line : R.drawable.step_bar);
            Recolor.drawable(piece.getBackground().mutate());
            bar.steps.addView(piece);
        }
    }
}
