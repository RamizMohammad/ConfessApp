package in.mohammad.ramiz.confess.ui.me;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

import java.time.Instant;
import java.util.List;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Formats;
import in.mohammad.ramiz.confess.data.drafts.Drafts;
import in.mohammad.ramiz.confess.data.model.Book;
import in.mohammad.ramiz.confess.databinding.ItemMeBookBinding;
import in.mohammad.ramiz.confess.databinding.ItemMeNewBookBinding;
import in.mohammad.ramiz.confess.databinding.ItemMeSlipBinding;
import in.mohammad.ramiz.confess.ui.components.PaperTone;
import in.mohammad.ramiz.confess.ui.nav.Nav;

/** Me, "Still with you": drafts as slips of paper and my books, standing on one ledge. */
final class MeShelf {

    /** More drafts than this wait behind "All 9 drafts". */
    private static final int SLIPS = 4;
    private static final float[] LEAN = {-2f, 1.5f, -1f, 2f, -1.5f};

    private final LinearLayout shelf;
    private final View ledge;
    private final Context ctx;
    /** What it was last filled with: coming back to Me doesn't build it again. */
    @Nullable private String drawn;

    MeShelf(@NonNull LinearLayout shelf, @NonNull HorizontalScrollView scroll, @NonNull View ledge) {
        this.shelf = shelf;
        this.ledge = ledge;
        ctx = shelf.getContext();
        // The ledge runs under what stands on it, whatever the letter size of the names below
        shelf.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            View item = shelf.getChildAt(0);
            View label = item == null ? null : item.findViewById(R.id.label);
            if (label != null) ledge.setTranslationY(scroll.getTop() + shelf.getTop() + item.getTop() + label.getTop() - 17 * density());
        });
    }

    /** @return whether anything stands on it */
    boolean show(@NonNull List<Drafts.Draft> drafts, @Nullable List<Book> books) {
        boolean any = !drafts.isEmpty() || books != null && !books.isEmpty();
        StringBuilder is = new StringBuilder().append(PaperTone.stamp(ctx)).append(books != null).append(java.time.LocalDate.now());
        for (Drafts.Draft d : drafts) is.append(d.id).append(d.updatedAt);
        if (books != null) for (Book k : books) is.append(k.bookId).append(k.title).append(k.cover).append(k.chapterCount).append(k.status);
        if (is.toString().equals(drawn)) return any;
        drawn = is.toString();
        shelf.removeAllViews();
        if (!any) return false;
        LayoutInflater inf = LayoutInflater.from(ctx);
        int slips = drafts.size() > SLIPS ? SLIPS - 1 : drafts.size();
        for (int i = 0; i < slips; i++) {
            Drafts.Draft d = drafts.get(i);
            slip(inf, d.text.trim(), ctx.getString(R.string.me_draft_when, when(d.updatedAt)), i, v -> Nav.composeDraft(ctx, d.id));
        }
        if (slips < drafts.size()) {
            slip(inf, drafts.get(slips).text.trim(), ctx.getString(R.string.me_drafts_all, drafts.size()), slips, v -> Nav.drafts(ctx));
        }
        if (books == null) return true;
        for (Book k : books) {
            ItemMeBookBinding b = ItemMeBookBinding.inflate(inf, shelf, false);
            b.cover.bind(k);
            int n = k.chapterCount;
            b.label.setText(k.isDraft() || n == 0 ? ctx.getString(R.string.me_book_waiting)
                    : ctx.getResources().getQuantityString(R.plurals.books_chapters, n, n));
            b.getRoot().setContentDescription((k.title == null ? "" : k.title) + ", " + b.label.getText());
            b.getRoot().setOnClickListener(v -> Nav.bookEditor(ctx, k.bookId));
            shelf.addView(b.getRoot());
        }
        ItemMeNewBookBinding add = ItemMeNewBookBinding.inflate(inf, shelf, false);
        add.getRoot().setContentDescription(add.label.getText());
        add.getRoot().setOnClickListener(v -> Nav.bookSetup(ctx, null));
        shelf.addView(add.getRoot());
        return true;
    }

    private void slip(@NonNull LayoutInflater inf, @NonNull String text, @NonNull String label, int i, @NonNull View.OnClickListener open) {
        ItemMeSlipBinding b = ItemMeSlipBinding.inflate(inf, shelf, false);
        TextView s = b.slip;
        s.setText(text);
        int paper = PaperTone.paper(ctx);
        ((GradientDrawable) s.getBackground().mutate()).setColor(ColorUtils.blendARGB(paper, Color.BLACK, .065f));
        s.setTextColor(PaperTone.ink(ctx));
        s.setPivotX(63 * density());
        s.addOnLayoutChangeListener((v, l, t, r, bt, ol, ot, or, ob) -> v.setPivotY(bt - t));
        s.setRotation(LEAN[i % LEAN.length]);
        b.label.setText(label);
        b.getRoot().setContentDescription(label + ". " + text);
        b.getRoot().setOnClickListener(open);
        shelf.addView(b.getRoot());
    }

    /** "yesterday", "3 hours ago", "Tuesday": in the middle of a line. */
    @NonNull
    private String when(long at) {
        String s = Formats.ago(ctx, Instant.ofEpochMilli(at).toString()).toString();
        boolean word = s.equals(ctx.getString(R.string.ago_now)) || s.equals(ctx.getString(R.string.ago_yesterday));
        return word ? s.toLowerCase(java.util.Locale.getDefault()) : s;
    }

    private float density() {
        return ctx.getResources().getDisplayMetrics().density;
    }
}
