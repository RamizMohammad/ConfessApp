package in.mohammad.ramiz.confess.ui.components;

import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;

import androidx.annotation.NonNull;
import androidx.fragment.app.FragmentActivity;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.snackbar.Snackbar;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Haptics;
import in.mohammad.ramiz.confess.data.api.ApiCallback;
import in.mohammad.ramiz.confess.data.api.ApiException;
import in.mohammad.ramiz.confess.data.api.ErrorCode;
import in.mohammad.ramiz.confess.data.model.Me;
import in.mohammad.ramiz.confess.data.repo.UserRepository;
import in.mohammad.ramiz.confess.databinding.SheetDetailsBinding;

/**
 * Older accounts without a date of birth (server 4.7, DPDP Act 2023): on opening the app, a sheet
 * "One quick thing — add your date of birth" with the optional phone and the "?" explanations.
 * Once per app run until it's saved; "Later" closes it for this run. Waits for any other popup.
 */
public final class DetailsPrompt {

    private static boolean shownThisRun;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private DetailsPrompt() { }

    public static void maybeShow(@NonNull FragmentActivity a) {
        if (shownThisRun) return;
        // Ask the server (the cached profile may predate the date-of-birth field).
        new UserRepository().me(new ApiCallback<Me>() {
            @Override public void onSuccess(Me me) {
                if (me.dob == null && me.needsDob) MAIN.postDelayed(() -> show(a, 0), 1200);
            }
            @Override public void onError(ApiException e) { }
        });
    }

    private static void show(@NonNull FragmentActivity a, int tries) {
        if (shownThisRun || a.isFinishing() || a.isDestroyed()) return;
        if (!a.hasWindowFocus()) {                                  // another popup is up: wait our turn
            if (tries < 20) MAIN.postDelayed(() -> show(a, tries + 1), 1500);
            return;
        }
        shownThisRun = true;
        BottomSheetDialog d = new BottomSheetDialog(a);
        SheetDetailsBinding s = SheetDetailsBinding.inflate(LayoutInflater.from(a));
        // Save once there's a date of birth (18+) and the phone is empty or valid.
        DetailsForm[] holder = new DetailsForm[1];
        Runnable check = () -> s.save.setEnabled(holder[0] != null && holder[0].valid());
        DetailsForm live = new DetailsForm(a, s.form, check);
        holder[0] = live;
        s.later.setOnClickListener(v -> d.dismiss());
        s.save.setOnClickListener(v -> {
            s.save.setEnabled(false);
            String phone = live.phone();
            new UserRepository().saveDetails(live.dobToSend(), phone.isEmpty() ? null : phone, false, null,
                    new ApiCallback<Me>() {
                        @Override public void onSuccess(Me me) {
                            Haptics.click(a);
                            d.dismiss();
                            android.view.View root = a.findViewById(android.R.id.content);
                            if (root != null) Snackbar.make(root, R.string.details_saved, Snackbar.LENGTH_SHORT).show();
                        }

                        @Override public void onError(ApiException e) {
                            if (e.is(ErrorCode.AGE_RESTRICTED)) live.showUnder18();
                            else Snackbar.make(s.getRoot(), e.userMessage(a), Snackbar.LENGTH_LONG).show();
                            check.run();
                        }
                    });
        });
        d.setContentView(s.getRoot());
        d.setOnShowListener(x -> d.getBehavior().setState(BottomSheetBehavior.STATE_EXPANDED));
        d.show();
    }
}
