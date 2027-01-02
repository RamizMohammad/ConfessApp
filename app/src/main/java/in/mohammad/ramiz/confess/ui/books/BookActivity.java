package in.mohammad.ramiz.confess.ui.books;

import android.content.res.ColorStateList;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.material.snackbar.Snackbar;

import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Formats;
import in.mohammad.ramiz.confess.core.Haptics;
import in.mohammad.ramiz.confess.data.api.ApiCallback;
import in.mohammad.ramiz.confess.data.api.ApiException;
import in.mohammad.ramiz.confess.data.api.ErrorCode;
import in.mohammad.ramiz.confess.data.books.ReadingShelf;
import in.mohammad.ramiz.confess.data.model.Book;
import in.mohammad.ramiz.confess.data.model.BookDetail;
import in.mohammad.ramiz.confess.data.model.ChapterEntry;
import in.mohammad.ramiz.confess.data.model.Me;
import in.mohammad.ramiz.confess.data.repo.BookRepository;
import in.mohammad.ramiz.confess.data.session.SessionManager;
import in.mohammad.ramiz.confess.databinding.ActivityBookBinding;
import in.mohammad.ramiz.confess.ui.base.BaseActivity;
import in.mohammad.ramiz.confess.ui.components.Note;
import in.mohammad.ramiz.confess.ui.components.PaperTone;
import in.mohammad.ramiz.confess.ui.feed.ReportSheet;
import in.mohammad.ramiz.confess.ui.nav.Nav;
import in.mohammad.ramiz.confess.ui.nav.Travel;
import in.mohammad.ramiz.confess.ui.util.EdgeInsets;
import in.mohammad.ramiz.confess.ui.util.Motion;

/**
 * A book's page: cover, writer, three numbers, the writer's words, the chapters (a tick on the ones
 * I've opened), and Read / My library always at the bottom. Reading opens the cover
 * ({@link BookOpening}). My own book shows the writer's desk instead of the library button.
 */
public class BookActivity extends BaseActivity implements ReportSheet.Outcome {

    public static final String EXTRA_BOOK_ID = "book_id";

    private ActivityBookBinding b;
    private final BookRepository books = new BookRepository();
    private String bookId;
    @Nullable private BookDetail detail;
    private boolean busy = false;
    private boolean shown = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        b = ActivityBookBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());
        EdgeInsets.padTop(b.topBar);
        EdgeInsets.padBottom(b.scroll, false);
        EdgeInsets.padBottom(b.actions, false);
        b.scroll.setOnScrollChangeListener((androidx.core.widget.NestedScrollView.OnScrollChangeListener) (v, x, y, ox, oy) -> {
            b.soft.setScrolled(y);
            float past = y - b.title.getBottom() + 24 * getResources().getDisplayMetrics().density;
            b.barTitle.setAlpha(Math.max(0f, Math.min(1f, past / (24 * getResources().getDisplayMetrics().density))));
        });

        bookId = getIntent().getStringExtra(EXTRA_BOOK_ID);
        if (bookId == null) {
            finish();
            return;
        }
        b.back.setOnClickListener(v -> getOnBackPressedDispatcher().onBackPressed());
        b.more.setOnClickListener(this::showMenu);
        b.read.setOnClickListener(v -> {
            Haptics.click(this);
            BookOpening.read(this, b.cover, bookId, 0);
        });
        b.library.setOnClickListener(v -> toggleLibrary());
        getSupportFragmentManager().setFragmentResultListener(ReportSheet.RESULT, this,
                (key, result) -> ReportSheet.deliver(this, result, this));
        Travel.Carried from = arrives(savedInstanceState, () -> b.scroll.getVisibility() == View.VISIBLE ? b.cover : null);
        BookDetail saved = BookRepository.savedDetail(bookId);   // as it was last time, at once
        if (saved != null) {
            detail = saved;
            shown = from != null;
            render(saved);
        } else if (from != null && from.cover != null) {         // the cover and its title are known already
            b.cover.copy(from.cover);
            b.title.setText(from.cover.title());
            b.progress.setVisibility(View.GONE);
            b.scroll.setVisibility(View.VISIBLE);
            shown = waiting = true;
            for (int i = 2; i < b.column.getChildCount(); i++) b.column.getChildAt(i).setAlpha(0f);
        }
    }

    /** Only the cover and the title are here (it travelled from the shelf); the rest fades in once loaded. */
    private boolean waiting;

    private void fillIn() {
        waiting = false;
        for (int i = 2; i < b.column.getChildCount(); i++) {
            b.column.getChildAt(i).animate().alpha(1f).setDuration(240).setInterpolator(Motion.ARRIVE).start();
        }
        b.actions.setAlpha(0f);
        b.actions.animate().alpha(1f).setDuration(240).start();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (detail != null) render(detail);        // back from the reader: my place, from the phone
        BookOpening.back(this, () -> b.cover);
        // Fresh contents unless it was fetched seconds ago (my own book: always — the desk edits it).
        if (detail == null || detail.book.isMine || BookRepository.detailAge(bookId) > 30_000) load();
    }

    private void load() {
        books.book(bookId, new ApiCallback<BookDetail>() {
            @Override
            public void onSuccess(BookDetail d) {
                if (isFinishing()) return;
                detail = d;
                render(d);
            }

            @Override
            public void onError(ApiException e) {
                if (isFinishing()) return;
                b.progress.setVisibility(View.GONE);
                if (detail != null) {
                    if (e.isOffline()) return;     // offline: the saved page stands, quietly
                    Note.bad(b.root, BookUi.error(BookActivity.this, e), Snackbar.LENGTH_SHORT).setAnchorView(b.actions).show();
                    return;
                }
                if (e.is(ErrorCode.NOT_FOUND)) forget();
                b.scroll.setVisibility(View.INVISIBLE);     // only a cover that came along: not a page
                b.error.setVisibility(View.VISIBLE);
                b.error.setText(e.is(ErrorCode.NOT_FOUND) ? getString(R.string.book_gone) : BookUi.error(BookActivity.this, e));
            }
        });
    }

    private void forget() {
        Me me = SessionManager.get().cachedMe();
        ReadingShelf.get(this, me == null ? null : me.id).remove(bookId);
    }

    private void render(@NonNull BookDetail d) {
        Book book = d.book;
        b.progress.setVisibility(View.GONE);
        b.error.setVisibility(View.GONE);
        b.scroll.setVisibility(View.VISIBLE);
        b.actions.setVisibility(View.VISIBLE);

        b.cover.bind(book);
        b.title.setText(book.title);
        b.barTitle.setText(book.title);
        String alias = book.author != null ? book.author.alias : "";
        b.alias.setText(alias);
        b.avatar.setAvatar(book.author != null ? book.author.avatar : null);
        String views = Formats.views(this, book.views);
        b.views.setText(views);
        b.views.setVisibility(views.isEmpty() ? View.GONE : View.VISIBLE);
        b.authorRow.setOnClickListener(v -> Nav.profile(this, alias));

        b.chapters.setText(Formats.count(book.chapterCount));
        b.chaptersLabel.setText(getResources().getQuantityText(R.plurals.book_stat_chapters, book.chapterCount));
        b.libraries.setText(Formats.count(book.followerCount));
        b.librariesLabel.setText(getResources().getQuantityText(R.plurals.book_stat_libraries, book.followerCount));
        b.status.setText(book.isCompleted() ? R.string.book_finished : book.isDraft() ? R.string.book_draft : R.string.book_ongoing);
        String since = month(book.isCompleted() ? book.lastReleaseAt : book.publishedAt);
        b.statusLabel.setText(book.isDraft() ? getString(R.string.book_draft_sub) : since.isEmpty() ? ""
                : getString(book.isCompleted() ? R.string.book_finished_in : R.string.book_since, since));
        b.blurb.setVisibility(book.blurb == null || book.blurb.isEmpty() ? View.GONE : View.VISIBLE);
        b.blurb.setText(book.blurb);
        b.blurb.setBackgroundTintList(ColorStateList.valueOf(PaperTone.paper(this)));
        b.blurb.setTextColor(PaperTone.ink(this));
        b.hiddenNote.setVisibility(Boolean.TRUE.equals(book.hidden) ? View.VISIBLE : View.GONE);

        // Start / Continue / Read again — from my place on this phone, else the server's furthest chapter.
        Me me = SessionManager.get().cachedMe();
        ReadingShelf.Entry here = ReadingShelf.get(this, me == null ? null : me.id).find(book.bookId);
        Integer at = here != null ? Integer.valueOf(here.chapterNo) : book.lastReadChapter;
        int released = 0;
        int lastNo = 0;
        for (ChapterEntry c : d.chapters) {
            if (c.isReleased()) {
                released++;
                lastNo = c.chapterNo;
            }
        }
        b.read.setEnabled(released > 0 || book.isMine);
        if (at == null || released == 0) {
            b.read.setText(R.string.book_start);
        } else if (book.isCompleted() && at >= lastNo && here != null && here.chapterProgress >= 0.98f) {
            b.read.setText(R.string.book_read_again);
        } else {
            b.read.setText(getString(R.string.book_continue, at));
        }

        if (book.isMine) {
            b.library.setContentDescription(getString(R.string.book_open_desk));
            b.library.setIconResource(R.drawable.ic_feather);
            b.library.setOnClickListener(v -> Nav.bookEditor(this, book.bookId));
        } else {
            b.library.setContentDescription(getString(book.following ? R.string.book_in_library : R.string.book_add_library));
            b.library.setIconTint(ColorStateList.valueOf(getColor(book.following ? R.color.amber : R.color.text_primary)));
            b.library.setIconResource(book.following ? R.drawable.ic_library_check : R.drawable.ic_library_add);
            b.library.setOnClickListener(v -> toggleLibrary());
        }

        // Contents
        b.contents.removeAllViews();
        LayoutInflater inf = getLayoutInflater();
        int furthest = book.lastReadChapter != null ? book.lastReadChapter : 0;
        boolean any = false;
        int done = 0;
        for (ChapterEntry c : d.chapters) {
            if (!book.isMine && !c.isReleased()) continue;
            boolean read = c.chapterNo <= furthest || (here != null && c.chapterNo < here.chapterNo);
            final int no = c.chapterNo;
            boolean current = here != null && here.chapterNo == no;
            if (read && !current && c.isReleased()) done++;
            View row = BookUi.contentsRow(inf, b.contents, c, read, current, current ? here.chapterProgress : -1f,
                    v -> {
                        if (c.isReleased()) BookOpening.read(this, b.cover, book.bookId, no);
                        else Nav.chapterEditor(this, book.bookId, no);
                    });
            if (!c.isReleased()) row.setAlpha(0.6f);
            b.contents.addView(row);
            any = true;
        }
        b.contents.setVisibility(any ? View.VISIBLE : View.GONE);
        b.noChapters.setVisibility(any ? View.GONE : View.VISIBLE);
        b.readCount.setVisibility(done > 0 ? View.VISIBLE : View.GONE);
        b.readCount.setText(getString(R.string.book_read_count, done, released));

        if (waiting) fillIn();
        if (!shown) {
            shown = true;
            Motion.enterStack(b.column);
        }
    }

    /** "October", or "October 2025" when it wasn't this year. */
    @NonNull
    private static String month(@Nullable String iso) {
        OffsetDateTime t = Formats.parse(iso);
        if (t == null) return "";
        ZonedDateTime z = t.atZoneSameInstant(ZoneId.systemDefault());
        boolean thisYear = z.getYear() == ZonedDateTime.now().getYear();
        return z.format(DateTimeFormatter.ofPattern(thisYear ? "MMMM" : "MMM yyyy", Locale.getDefault()));
    }

    private void toggleLibrary() {
        if (detail == null || busy || detail.book.isMine) return;
        busy = true;
        Haptics.click(this);
        boolean on = !detail.book.following;
        books.setInLibrary(bookId, on, new ApiCallback<Book>() {
            @Override
            public void onSuccess(Book book) {
                busy = false;
                if (isFinishing() || detail == null) return;
                detail.book = book;
                render(detail);
                Note.tell(b.root, on ? R.string.book_added : R.string.book_removed, Snackbar.LENGTH_SHORT).setAnchorView(b.actions).show();
            }

            @Override
            public void onError(ApiException e) {
                busy = false;
                if (!isFinishing()) Note.bad(b.root, BookUi.error(BookActivity.this, e), Snackbar.LENGTH_SHORT).setAnchorView(b.actions).show();
            }
        });
    }

    private void showMenu(@NonNull View anchor) {
        if (detail == null) return;
        // Share to story: once it's out (not a draft, not hidden)
        boolean shareable = !detail.book.isDraft() && !Boolean.TRUE.equals(detail.book.hidden);
        in.mohammad.ramiz.confess.ui.components.PopMenu menu = in.mohammad.ramiz.confess.ui.components.PopMenu.at(anchor);
        if (shareable) menu.item(R.drawable.ic_story_add, R.string.book_share_story, () -> Nav.bookToStory(this, bookId));
        if (detail.book.isMine) {
            menu.item(R.drawable.ic_feather, R.string.book_open_desk, () -> Nav.bookEditor(this, bookId));
        } else {
            menu.danger(R.drawable.ic_flag, R.string.book_report, () -> ReportSheet.showBook(getSupportFragmentManager(), bookId));
        }
        menu.show();
    }

    // ── ReportSheet.Outcome ───────────────────────────────────────────────

    @Override
    public void reportPost(@NonNull String postId, @NonNull String reason) { }

    @Override
    public void say(@NonNull String text) {
        Note.tell(b.root, text, Snackbar.LENGTH_LONG).setAnchorView(b.actions).show();
    }

    @Override
    public void bookReported(@NonNull String id) {
        forget();
        BookRepository.forget(id);
        finish();                                  // hidden for me now
    }
}
