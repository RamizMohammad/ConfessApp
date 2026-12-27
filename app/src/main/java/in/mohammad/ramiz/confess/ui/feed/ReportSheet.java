package in.mohammad.ramiz.confess.ui.feed;

import android.app.Dialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.FragmentManager;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.google.gson.JsonObject;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Haptics;
import in.mohammad.ramiz.confess.data.api.ApiCallback;
import in.mohammad.ramiz.confess.data.api.ApiException;
import in.mohammad.ramiz.confess.data.model.Author;
import in.mohammad.ramiz.confess.data.model.Comment;
import in.mohammad.ramiz.confess.data.model.Post;
import in.mohammad.ramiz.confess.data.repo.UserRepository;
import in.mohammad.ramiz.confess.databinding.SheetReportBinding;
import in.mohammad.ramiz.confess.ui.components.ConfessSheet;
import in.mohammad.ramiz.confess.ui.components.PaperTone;
import in.mohammad.ramiz.confess.ui.components.Say;

/**
 * Pick why a confession — a person ({@link #showUser}) or a response ({@link #showComment}) — is being reported.
 * The answer goes back to the parent fragment through the Fragment Result API, so it
 * survives rotation / process death.
 */
public class ReportSheet extends BottomSheetDialogFragment {

    public static final String RESULT = "report_result";
    public static final String KEY_POST_ID = "post_id";
    /** Set (instead of a post id) when a person is being reported. */
    public static final String KEY_ALIAS = "alias";
    /** Set (instead of a post id) when a response is being reported. */
    public static final String KEY_COMMENT_ID = "comment_id";
    /** Set (instead of a post id) when a book is being reported. */
    public static final String KEY_BOOK_ID = "book_id";
    public static final String KEY_REASON = "reason";
    private static final String TAG = "report_sheet";
    // What it's about, only to show it: their words on a slip of paper, or their face.
    private static final String SHOW_NAME = "show_name", SHOW_WORDS = "show_words", SHOW_FACE = "show_face";
    private static final String PICKED = "picked";

    private SheetReportBinding b;

    /** The same, with the confession's own words at the top. */
    public static void show(@NonNull FragmentManager fm, @NonNull Post p) {
        Bundle args = new Bundle();
        args.putString(KEY_POST_ID, p.postId);
        words(args, p.author, p.voice != null && (p.text == null || p.text.trim().isEmpty())
                ? in.mohammad.ramiz.confess.ConfessApp.getAppContext().getString(R.string.voice_a) : p.text);
        open(fm, args);
    }

    /** A person, with their face. */
    public static void showUser(@NonNull FragmentManager fm, @NonNull String alias, @Nullable String avatar) {
        Bundle args = new Bundle();
        args.putString(KEY_ALIAS, alias);
        args.putString(SHOW_FACE, avatar);
        open(fm, args);
    }

    /** A response, with its words. */
    public static void showComment(@NonNull FragmentManager fm, @NonNull Comment c) {
        Bundle args = new Bundle();
        args.putString(KEY_COMMENT_ID, c.commentId);
        words(args, c.author, c.text);
        open(fm, args);
    }

    private static void words(@NonNull Bundle args, @Nullable Author who, @Nullable String text) {
        if (text == null || text.trim().isEmpty()) return;
        String t = text.trim().replaceAll("\\s+", " ");
        args.putString(SHOW_WORDS, t.length() > 240 ? t.substring(0, 240) : t);        // two lines are shown
        args.putString(SHOW_NAME, who == null ? null : who.alias);
    }

    private static void open(@NonNull FragmentManager fm, @NonNull Bundle args) {
        if (fm.findFragmentByTag(TAG) != null || fm.isStateSaved()) return;
        ReportSheet sheet = new ReportSheet();
        sheet.setArguments(args);
        sheet.show(fm, TAG);
    }

    /** Report a book (its title / blurb). Listen like a post report; the screen hears {@link Outcome#bookReported}. */
    public static void showBook(@NonNull FragmentManager fm, @NonNull String bookId) {
        if (fm.findFragmentByTag(TAG) != null) return;
        ReportSheet sheet = new ReportSheet();
        Bundle args = new Bundle();
        args.putString(KEY_BOOK_ID, bookId);
        sheet.setArguments(args);
        sheet.show(fm, TAG);
    }

    /** What a screen does with a result: post reports go to its ViewModel, person reports are sent here. */
    public interface Outcome {
        void reportPost(@NonNull String postId, @NonNull String reason);

        /** A short message for the screen's snackbar. */
        void say(@NonNull String text);

        /** A response was reported — drop it from the list (it's hidden for me now). */
        default void commentReported(@NonNull String commentId) { }

        /** A book was reported — it's hidden for me now. */
        default void bookReported(@NonNull String bookId) { }
    }

    /** Call from the RESULT listener. */
    public static void deliver(@NonNull Context ctx, @NonNull Bundle result, @NonNull Outcome o) {
        String reason = result.getString(KEY_REASON);
        if (reason == null) return;
        String alias = result.getString(KEY_ALIAS);
        if (alias != null) {
            Context app = ctx.getApplicationContext();
            new UserRepository().reportUser(alias, reason, new ApiCallback<JsonObject>() {
                @Override public void onSuccess(JsonObject data) { o.say(app.getString(R.string.reported_user)); }
                @Override public void onError(ApiException e) { o.say(e.userMessage(app)); }
            });
            return;
        }
        String bookId = result.getString(KEY_BOOK_ID);
        if (bookId != null) {
            Context app = ctx.getApplicationContext();
            new in.mohammad.ramiz.confess.data.repo.BookRepository().report(bookId, reason, new ApiCallback<JsonObject>() {
                @Override public void onSuccess(JsonObject data) {
                    Say.ok(app, R.string.reported_book);
                    o.bookReported(bookId);
                }
                @Override public void onError(ApiException e) { o.say(e.userMessage(app)); }
            });
            return;
        }
        String commentId = result.getString(KEY_COMMENT_ID);
        if (commentId != null) {
            Context app = ctx.getApplicationContext();
            o.commentReported(commentId);
            new in.mohammad.ramiz.confess.data.repo.PostRepository().reportComment(commentId, reason,
                    new ApiCallback<JsonObject>() {
                        @Override public void onSuccess(JsonObject data) { o.say(app.getString(R.string.reported_response)); }
                        @Override public void onError(ApiException e) { o.say(e.userMessage(app)); }
                    });
            return;
        }
        String postId = result.getString(KEY_POST_ID);
        if (postId != null) o.reportPost(postId, reason);
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle state) {
        b = SheetReportBinding.inflate(inflater, container, false);
        return b.getRoot();
    }

    @NonNull
    @Override
    public Dialog onCreateDialog(@Nullable Bundle state) {
        return new ConfessSheet(requireContext(), getTheme());
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle state) {
        Bundle args = requireArguments();
        if (args.getString(KEY_ALIAS) != null) {
            b.title.setText(R.string.report_user_title);
            b.subtitle.setText(R.string.report_user_subtitle);
            b.send.setText(R.string.report_user_send);
        } else if (args.getString(KEY_BOOK_ID) != null) {
            b.title.setText(R.string.report_book_title);
            b.subtitle.setText(R.string.report_book_subtitle);
        } else if (args.getString(KEY_COMMENT_ID) != null) {
            b.title.setText(R.string.report_response_title);
            b.subtitle.setText(R.string.report_response_subtitle);
        }
        String words = args.getString(SHOW_WORDS), face = args.getString(SHOW_FACE);
        if (words != null) {
            Context ctx = requireContext();
            b.slip.setVisibility(View.VISIBLE);
            b.slip.setBackgroundTintList(ColorStateList.valueOf(PaperTone.paper(ctx)));
            b.slipText.setTextColor(PaperTone.ink(ctx));
            b.slipName.setTextColor(PaperTone.ink(ctx));
            b.slipText.setText(words);
            String name = args.getString(SHOW_NAME);
            if (name == null) b.slipName.setVisibility(View.GONE);
            else b.slipName.setText(name);
        } else if (face != null && !face.isEmpty()) {
            b.face.setVisibility(View.VISIBLE);
            b.face.setAvatar(face);
        }
        for (int label : LABELS) b.reasons.add(0, getText(label), null, false);
        b.reasons.onTap(i -> {
            Haptics.tick(requireContext());
            b.reasons.pick(i);
            b.send.setEnabled(true);
        });
        int before = state == null ? -1 : state.getInt(PICKED, -1);
        if (before >= 0) {
            b.reasons.pick(before);
            b.send.setEnabled(true);
        }
        b.cancel.setOnClickListener(v -> dismiss());
        b.send.setOnClickListener(v -> {
            int i = b.reasons.picked();
            if (i < 0) return;
            Bundle result = new Bundle();
            result.putString(KEY_POST_ID, args.getString(KEY_POST_ID));
            result.putString(KEY_ALIAS, args.getString(KEY_ALIAS));
            result.putString(KEY_COMMENT_ID, args.getString(KEY_COMMENT_ID));
            result.putString(KEY_BOOK_ID, args.getString(KEY_BOOK_ID));
            result.putString(KEY_REASON, CODES[i]);
            getParentFragmentManager().setFragmentResult(RESULT, result);
            Haptics.click(requireContext());
            dismiss();
        });
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle out) {
        super.onSaveInstanceState(out);
        if (b != null) out.putInt(PICKED, b.reasons.picked());
    }

    private static final int[] LABELS = {R.string.report_hate, R.string.report_personal, R.string.report_threat,
            R.string.report_sexual_minor, R.string.report_spam, R.string.report_other};
    /** Short machine-friendly reason codes for the moderators' queue (sexual_or_minor is reviewed first). */
    private static final String[] CODES = {"hate_or_harassment", "reveals_identity", "threat_or_self_harm",
            "sexual_or_minor", "spam", "other"};

    @Override
    public void onStart() {
        super.onStart();
        if (getDialog() instanceof BottomSheetDialog) {
            BottomSheetBehavior<?> behavior = ((BottomSheetDialog) getDialog()).getBehavior();
            behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
            behavior.setSkipCollapsed(true);
        }
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        b = null;
    }
}
