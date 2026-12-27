package in.mohammad.ramiz.confess.ui.entry;

import android.app.Dialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.FragmentManager;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;

import in.mohammad.ramiz.confess.BuildConfig;
import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Haptics;
import in.mohammad.ramiz.confess.data.api.ApiCallback;
import in.mohammad.ramiz.confess.data.api.ApiException;
import in.mohammad.ramiz.confess.data.api.ErrorCode;
import in.mohammad.ramiz.confess.data.model.Me;
import in.mohammad.ramiz.confess.data.repo.AuthRepository;
import in.mohammad.ramiz.confess.databinding.SheetSignInBinding;
import in.mohammad.ramiz.confess.ui.auth.GoogleAuth;
import in.mohammad.ramiz.confess.ui.auth.OnboardingDraft;
import in.mohammad.ramiz.confess.ui.base.Router;
import in.mohammad.ramiz.confess.ui.util.Motion;

/**
 * "Leave your name at the door": one button. It turns into a ring while Google and our server answer,
 * then into a tick.
 *   200            → someone we know → unlock / home
 *   NOT_REGISTERED → someone new → joining, on the page behind it ({@link Host}); the Google token stays in memory
 */
public class SignInSheet extends BottomSheetDialogFragment {

    /** The page behind it (WelcomeActivity). */
    public interface Host {
        /** This Google account is new: its token waits in the draft. */
        void startJoining();

        void signInClosed();
    }

    private static final String TAG = "sign_in_sheet";

    private SheetSignInBinding b;
    @Nullable private CancellationSignal googleCancel;
    private boolean working = false;

    public static void show(FragmentManager fm) {
        if (fm.findFragmentByTag(TAG) == null) new SignInSheet().show(fm, TAG);
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle state) {
        b = SheetSignInBinding.inflate(inflater, container, false);
        return b.getRoot();
    }

    @NonNull
    @Override
    public Dialog onCreateDialog(@Nullable Bundle state) {
        return new in.mohammad.ramiz.confess.ui.components.ConfessSheet(requireContext(), getTheme());
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle state) {
        b.google.setOnClickListener(v -> startGoogle());
        b.terms.setOnClickListener(v ->
                startActivity(new Intent(requireContext(), GuidelinesActivity.class)));
    }

    @Override
    public void onStart() {
        super.onStart();
        if (getDialog() instanceof BottomSheetDialog) {
            BottomSheetBehavior<?> behavior = ((BottomSheetDialog) getDialog()).getBehavior();
            behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
            behavior.setSkipCollapsed(true);
        }
    }

    private void startGoogle() {
        if (working) return;
        setWorking(true);
        b.error.setVisibility(View.GONE);
        googleCancel = GoogleAuth.signIn(requireActivity(), new GoogleAuth.Callback() {
            @Override
            public void onIdToken(@NonNull String idToken) {
                loginWithServer(idToken);
            }

            @Override
            public void onCancelled() {
                setWorking(false);
            }

            @Override
            public void onFailed(@NonNull String reason) {
                setWorking(false);
                // Debug builds show the real cause (logcat tag: ConfessAuth).
                showError(getString(R.string.signin_failed) + (BuildConfig.DEBUG ? "\n" + reason : ""));
            }
        });
    }

    private void loginWithServer(String idToken) {
        new AuthRepository().login(idToken, new ApiCallback<Me>() {
            @Override
            public void onSuccess(Me me) {
                if (!isAdded()) return;
                Haptics.click(requireContext());
                tick(() -> Router.toApp(requireActivity()));
            }

            @Override
            public void onError(ApiException error) {
                if (!isAdded()) return;
                if (error.is(ErrorCode.NOT_REGISTERED)) {
                    OnboardingDraft.start(idToken);
                    Haptics.click(requireContext());
                    tick(() -> {
                        Host host = host();
                        dismissAllowingStateLoss();
                        if (host != null) host.startJoining();
                    });
                    return;
                }
                setWorking(false);
                Haptics.reject(requireContext());
                showError(error.userMessage(requireContext())
                        + (BuildConfig.DEBUG ? "\n" + error.code + " (" + error.httpStatus + ") " + error.serverMessage : ""));
            }
        });
    }

    private void setWorking(boolean on) {
        working = on;
        if (b == null) return;
        b.google.setClickable(!on);
        b.google.setText(on ? "" : getString(R.string.signin_google));
        b.google.setContentDescription(on ? getString(R.string.signin_working) : null);
        if (on) b.google.setIcon(null); else b.google.setIconResource(R.drawable.ic_google);
        b.checking.setAlpha(1f);
        b.checking.setVisibility(on ? View.VISIBLE : View.GONE);
        setCancelable(!on);
    }

    /** They're through: the ring becomes a tick for a moment. */
    private void tick(@NonNull Runnable then) {
        if (b == null) return;
        b.checking.animate().alpha(0f).setDuration(120).start();
        b.opened.setAlpha(0f);
        b.opened.setScaleX(.4f);
        b.opened.setScaleY(.4f);
        b.opened.setVisibility(View.VISIBLE);
        b.opened.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(200).setInterpolator(Motion.SPRING).start();
        b.getRoot().postDelayed(() -> {
            if (isAdded()) then.run();
        }, 380);
    }

    @Nullable
    private Host host() {
        return getActivity() instanceof Host ? (Host) getActivity() : null;
    }

    @Override
    public void onDismiss(@NonNull DialogInterface d) {
        super.onDismiss(d);
        Host host = host();
        if (host != null && !requireActivity().isChangingConfigurations()) host.signInClosed();
    }

    private void showError(String message) {
        if (b == null) return;
        b.error.setText(message);
        b.error.setVisibility(View.VISIBLE);
    }

    @Override
    public void onDestroyView() {
        if (googleCancel != null) googleCancel.cancel();
        b = null;
        super.onDestroyView();
    }
}
