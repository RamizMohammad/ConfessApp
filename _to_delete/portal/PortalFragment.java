package in.mohammad.ramiz.confess.ui.home;

import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import in.mohammad.ramiz.confess.R;

/**
 * A stand-in page for a bar tab that opens its own screen (Whispers, Letty). Swiping onto it shows
 * the tab's icon and name for a moment; when the swipe settles, Home opens the real screen and
 * slips the pager back to where the reader was ({@link HomeActivity}). Nothing loads here.
 */
public class PortalFragment extends Fragment {

    private static final String ARG_TAB = "tab";

    @NonNull
    static PortalFragment of(@NonNull String tab) {
        PortalFragment f = new PortalFragment();
        Bundle a = new Bundle();
        a.putString(ARG_TAB, tab);
        f.setArguments(a);
        return f;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle state) {
        String tab = requireArguments().getString(ARG_TAB, NavBar.MESSAGES);
        float dp = getResources().getDisplayMetrics().density;

        FrameLayout root = new FrameLayout(requireContext());
        root.setBackgroundColor(requireContext().getColor(R.color.ink));

        LinearLayout col = new LinearLayout(requireContext());
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);

        ImageView icon = new ImageView(requireContext());
        icon.setImageResource(NavBar.icon(tab));
        icon.setColorFilter(requireContext().getColor(R.color.amber));
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        col.addView(icon, new LinearLayout.LayoutParams(Math.round(40 * dp), Math.round(40 * dp)));

        TextView name = new TextView(requireContext());
        name.setText(NavBar.name(tab));
        name.setTextAppearance(R.style.TextAppearance_Confess_Meta);
        name.setTextColor(requireContext().getColor(R.color.text_secondary));
        name.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Math.round(10 * dp);
        col.addView(name, lp);

        root.addView(col, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        return root;
    }
}
