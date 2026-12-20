package in.mohammad.ramiz.confess.ui.stories.editor;

import android.content.Context;
import android.text.TextUtils;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.FragmentActivity;

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.datepicker.CalendarConstraints;
import com.google.android.material.datepicker.DateValidatorPointForward;
import com.google.android.material.datepicker.MaterialDatePicker;
import com.google.android.material.timepicker.MaterialTimePicker;
import com.google.android.material.timepicker.TimeFormat;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.data.api.ApiCallback;
import in.mohammad.ramiz.confess.data.api.ApiClient;
import in.mohammad.ramiz.confess.data.api.ApiException;
import in.mohammad.ramiz.confess.data.api.Calls;
import in.mohammad.ramiz.confess.data.model.Book;
import in.mohammad.ramiz.confess.data.model.BookPage;
import in.mohammad.ramiz.confess.data.model.StoryCanvas;
import in.mohammad.ramiz.confess.ui.components.MentionPopup;

/**
 * The little forms behind each sticker: what the poll asks, the slider's emoji, the countdown's
 * time… Each calls back with a filled-in layer (a new one, or the one being edited, changed).
 *
 * Live: while a form is open every change (typing, a colour, an emoji, the date) is copied onto the
 * layer and handed to {@link Done#preview}, so the sticker on the story updates as you go. Closing the
 * form without Done calls {@link Done#cancel} with how the layer was before, to put it back.
 */
public final class StickerForms {

    public interface Done {
        void on(@NonNull StoryCanvas.Layer layer);

        /** The layer changed while its form is open: show it now (a new one isn't on the story yet). */
        default void preview(@NonNull StoryCanvas.Layer layer) { }

        /** The form was closed without Done. before: a copy of the layer as it was when the form opened. */
        default void cancel(@NonNull StoryCanvas.Layer layer, @NonNull StoryCanvas.Layer before) { }
    }

    private StickerForms() { }

    @NonNull
    static StoryCanvas.Layer fresh(@Nullable StoryCanvas.Layer edit, @NonNull String type) {
        if (edit != null) return edit;
        StoryCanvas.Layer l = new StoryCanvas.Layer();
        l.id = Long.toString(System.nanoTime() & 0xFFFFFFFFFFL, 36);
        l.type = type;
        l.x = 0.5f;
        l.y = 0.34f;                                       // above the form, so it shows while you fill it in
        return l;
    }

    @NonNull
    private static StoryCanvas.Layer copyOf(@NonNull StoryCanvas.Layer l) {
        com.google.gson.Gson g = new com.google.gson.Gson();
        return g.fromJson(g.toJson(l), StoryCanvas.Layer.class);
    }

    /** Run the open form's live preview (set up by {@link #form}); nothing before that. */
    private static void live(@NonNull View col) {
        Object t = col.getTag();
        if (t instanceof Runnable) ((Runnable) t).run();
    }

    /** Preview on every keystroke in these fields. */
    private static void watch(@NonNull View v, @NonNull Runnable live) {
        if (v instanceof EditText) {
            ((EditText) v).addTextChangedListener(new android.text.TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
                @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
                @Override public void afterTextChanged(android.text.Editable e) { live.run(); }
            });
        } else if (v instanceof android.view.ViewGroup) {
            android.view.ViewGroup g = (android.view.ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) watch(g.getChildAt(i), live);
        }
    }

    @NonNull
    private static String trim(@NonNull EditText e) {
        return e.getText() == null ? "" : e.getText().toString().trim().replaceAll("\\s+", " ");
    }

    /**
     * Title + fields + a tint row + Done, with the live preview: apply copies the fields onto the layer
     * (no checks — Done does those) and the sticker redraws on every change.
     */
    private static BottomSheetDialog form(@NonNull Context ctx, @NonNull String title, @Nullable String note,
                                          @NonNull LinearLayout fields, @NonNull StoryCanvas.Layer l, boolean tint,
                                          @NonNull Runnable done, @NonNull LinearLayout col,
                                          @NonNull Done cb, @NonNull Runnable apply) {
        StoryCanvas.Layer before = copyOf(l);
        Runnable live = () -> {
            apply.run();
            cb.preview(l);
        };
        col.addView(Sheets.title(ctx, title));
        if (note != null) col.addView(Sheets.note(ctx, note));
        col.addView(fields, Sheets.gap(ctx, 4));
        if (tint) {
            col.addView(Sheets.label(ctx, ctx.getString(R.string.sticker_form_colour)));
            col.addView(Sheets.swatches(ctx, l.tint, hex -> {
                l.tint = hex;
                live.run();
            }));
        }
        MaterialButton ok = Sheets.primary(ctx, ctx.getString(R.string.sticker_form_done));
        col.addView(ok, Sheets.gap(ctx, 20));
        BottomSheetDialog d = Sheets.sheet(ctx, col);
        ok.setOnClickListener(v -> done.run());
        watch(fields, live);
        col.setTag(live);
        d.setOnCancelListener(x -> cb.cancel(l, before));
        if (d.getWindow() != null) d.getWindow().setDimAmount(0.12f);   // keep the story in view
        live.run();                                                     // a new one shows straight away
        return d;
    }

    // ── Poll ─────────────────────────────────────────────────────────────────

    public static void poll(@NonNull Context ctx, @Nullable StoryCanvas.Layer edit, @NonNull Done cb) {
        StoryCanvas.Layer l = fresh(edit, StoryCanvas.POLL);
        LinearLayout col = Sheets.column(ctx), fields = new LinearLayout(ctx);
        fields.setOrientation(LinearLayout.VERTICAL);
        EditText q = Sheets.field(ctx, ctx.getString(R.string.sticker_poll_q_hint), l.q, 80, false);
        fields.addView(q);
        List<EditText> opts = new ArrayList<>();
        LinearLayout optBox = new LinearLayout(ctx);
        optBox.setOrientation(LinearLayout.VERTICAL);
        fields.addView(optBox);
        MaterialButton more = Sheets.ghost(ctx, ctx.getString(R.string.sticker_poll_add_choice));
        Runnable addOpt = () -> {
            int i = opts.size();
            String text = l.opts != null && i < l.opts.size() ? l.opts.get(i) : null;
            EditText e = Sheets.field(ctx, ctx.getString(R.string.sticker_poll_choice_hint, i + 1),
                    text != null ? text : i == 0 ? ctx.getString(R.string.sticker_poll_yes) : i == 1 ? ctx.getString(R.string.sticker_poll_no) : null,
                    25, false);
            opts.add(e);
            optBox.addView(e, Sheets.gap(ctx, 10));
            more.setVisibility(opts.size() >= 4 ? View.GONE : View.VISIBLE);
        };
        int start = Math.max(2, l.opts == null ? 2 : Math.min(4, l.opts.size()));
        for (int i = 0; i < start; i++) addOpt.run();
        more.setOnClickListener(v -> {
            addOpt.run();
            watch(opts.get(opts.size() - 1), () -> live(col));
            live(col);
        });
        fields.addView(more);
        final BottomSheetDialog[] d = new BottomSheetDialog[1];
        d[0] = form(ctx, ctx.getString(R.string.sticker_poll), null, fields, l, true, () -> {
            List<String> out = new ArrayList<>();
            for (EditText e : opts) {
                String t = trim(e);
                if (!t.isEmpty()) out.add(t);
            }
            if (out.size() < 2) {
                Toast.makeText(ctx, R.string.sticker_poll_need_two, Toast.LENGTH_SHORT).show();
                return;
            }
            for (int i = 0; i < out.size(); i++) for (int j = i + 1; j < out.size(); j++) {
                if (out.get(i).equalsIgnoreCase(out.get(j))) {
                    Toast.makeText(ctx, R.string.sticker_poll_same, Toast.LENGTH_SHORT).show();
                    return;
                }
            }
            l.q = trim(q);
            l.opts = out;
            d[0].dismiss();
            cb.on(l);
        }, col, cb, () -> {
            l.q = trim(q);
            List<String> out = new ArrayList<>();
            for (EditText e : opts) {
                String t = trim(e);
                out.add(t.isEmpty() ? "…" : t);
            }
            l.opts = out;
        });
        d[0].show();
    }

    // ── Slider ───────────────────────────────────────────────────────────────

    public static void slider(@NonNull Context ctx, @Nullable StoryCanvas.Layer edit, @NonNull Done cb) {
        StoryCanvas.Layer l = fresh(edit, StoryCanvas.SLIDER);
        if (l.e == null) l.e = "😍";
        LinearLayout col = Sheets.column(ctx), fields = new LinearLayout(ctx);
        fields.setOrientation(LinearLayout.VERTICAL);
        EditText q = Sheets.field(ctx, ctx.getString(R.string.sticker_slider_q_hint), l.q, 80, false);
        fields.addView(q);
        TextView chosen = Sheets.label(ctx, ctx.getString(R.string.sticker_slider_emoji, l.e));
        fields.addView(chosen);
        fields.addView(Sheets.emojiGrid(ctx, e -> {
            l.e = e;
            chosen.setText(ctx.getString(R.string.sticker_slider_emoji, e));
            live(col);
        }));
        final BottomSheetDialog[] d = new BottomSheetDialog[1];
        d[0] = form(ctx, ctx.getString(R.string.sticker_slider), null, fields, l, true, () -> {
            l.q = trim(q);
            d[0].dismiss();
            cb.on(l);
        }, col, cb, () -> l.q = trim(q));
        d[0].show();
    }

    // ── Question ─────────────────────────────────────────────────────────────

    public static void question(@NonNull Context ctx, @Nullable StoryCanvas.Layer edit, @NonNull Done cb) {
        StoryCanvas.Layer l = fresh(edit, StoryCanvas.QUESTION);
        LinearLayout col = Sheets.column(ctx), fields = new LinearLayout(ctx);
        fields.setOrientation(LinearLayout.VERTICAL);
        EditText q = Sheets.field(ctx, ctx.getString(R.string.sticker_question_q_hint),
                l.q != null ? l.q : ctx.getString(R.string.sticker_question_default), 80, true);
        fields.addView(q);
        final BottomSheetDialog[] d = new BottomSheetDialog[1];
        d[0] = form(ctx, ctx.getString(R.string.sticker_question), ctx.getString(R.string.sticker_question_note),
                fields, l, true, () -> {
                    String t = trim(q);
                    if (t.isEmpty()) {
                        q.setError(ctx.getString(R.string.sticker_form_empty));
                        return;
                    }
                    l.q = t;
                    d[0].dismiss();
                    cb.on(l);
                }, col, cb, () -> {
                    String t = trim(q);
                    l.q = t.isEmpty() ? ctx.getString(R.string.sticker_question_default) : t;
                });
        d[0].show();
    }

    // ── Countdown ────────────────────────────────────────────────────────────

    public static void countdown(@NonNull FragmentActivity act, @Nullable StoryCanvas.Layer edit, @NonNull Done cb) {
        StoryCanvas.Layer l = fresh(edit, StoryCanvas.COUNTDOWN);
        ZoneId zone = ZoneId.systemDefault();
        final ZonedDateTime[] when = {null};
        try {
            if (l.at != null) when[0] = OffsetDateTime.parse(l.at).atZoneSameInstant(zone);
        } catch (Exception ignored) { }
        if (when[0] == null) when[0] = ZonedDateTime.now(zone).plusDays(1).withMinute(0).withSecond(0).withNano(0);
        final String[] book = {l.book};

        LinearLayout col = Sheets.column(act), fields = new LinearLayout(act);
        fields.setOrientation(LinearLayout.VERTICAL);
        EditText title = Sheets.field(act, act.getString(R.string.sticker_countdown_name_hint), l.title, 40, false);
        fields.addView(title);
        MaterialButton date = Sheets.ghost(act, "");
        MaterialButton time = Sheets.ghost(act, "");
        Runnable render = () -> {
            date.setText(when[0].format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)));
            time.setText(when[0].format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)));
        };
        render.run();
        LinearLayout row = new LinearLayout(act);
        row.addView(date);
        row.addView(time);
        fields.addView(Sheets.label(act, act.getString(R.string.sticker_countdown_ends)));
        fields.addView(row);
        date.setOnClickListener(v -> {
            long now = System.currentTimeMillis();
            MaterialDatePicker<Long> p = MaterialDatePicker.Builder.datePicker()
                    .setSelection(when[0].toLocalDate().atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
                    .setCalendarConstraints(new CalendarConstraints.Builder()
                            .setStart(now).setEnd(now + 30L * 86_400_000L)
                            .setValidator(DateValidatorPointForward.now()).build())
                    .build();
            p.addOnPositiveButtonClickListener(sel -> {
                LocalDate d = Instant.ofEpochMilli(sel).atZone(ZoneOffset.UTC).toLocalDate();
                when[0] = when[0].with(d);
                render.run();
                live(col);
            });
            p.show(act.getSupportFragmentManager(), "countdown-date");
        });
        time.setOnClickListener(v -> {
            MaterialTimePicker p = new MaterialTimePicker.Builder()
                    .setTimeFormat(android.text.format.DateFormat.is24HourFormat(act) ? TimeFormat.CLOCK_24H : TimeFormat.CLOCK_12H)
                    .setHour(when[0].getHour()).setMinute(when[0].getMinute()).build();
            p.addOnPositiveButtonClickListener(x -> {
                when[0] = when[0].with(LocalTime.of(p.getHour(), p.getMinute()));
                render.run();
                live(col);
            });
            p.show(act.getSupportFragmentManager(), "countdown-time");
        });

        // Optional: point it at one of my books (a chapter on its way)
        fields.addView(Sheets.label(act, act.getString(R.string.sticker_countdown_book)));
        LinearLayout books = new LinearLayout(act);
        books.setOrientation(LinearLayout.VERTICAL);
        fields.addView(books);
        Calls.enqueue(ApiClient.api().myBooks(), new ApiCallback<BookPage>() {
            @Override public void onSuccess(BookPage page) {
                List<TextView> chips = new ArrayList<>();
                TextView none = Sheets.chip(act, act.getString(R.string.sticker_countdown_no_book), book[0] == null);
                chips.add(none);
                books.addView(none, wrapGap(act));
                none.setOnClickListener(v -> {
                    book[0] = null;
                    for (TextView c : chips) Sheets.chipState(act, c, c == v);
                    live(col);
                });
                for (Book b : page.books) {
                    if (b.bookId == null || Book.DRAFT.equals(b.status)) continue;
                    TextView c = Sheets.chip(act, b.title, b.bookId.equals(book[0]));
                    chips.add(c);
                    books.addView(c, wrapGap(act));
                    c.setOnClickListener(v -> {
                        book[0] = b.bookId;
                        if (TextUtils.isEmpty(trim(title))) title.setText(act.getString(R.string.sticker_countdown_chapter, b.title));
                        for (TextView x : chips) Sheets.chipState(act, x, x == v);
                        live(col);
                    });
                }
                if (chips.size() == 1) none.setText(R.string.sticker_countdown_no_books);
            }
            @Override public void onError(ApiException e) { }
        });

        final BottomSheetDialog[] d = new BottomSheetDialog[1];
        d[0] = form(act, act.getString(R.string.sticker_countdown), null, fields, l, true, () -> {
            String t = trim(title);
            if (t.isEmpty()) {
                title.setError(act.getString(R.string.sticker_form_empty));
                return;
            }
            ZonedDateTime w = when[0];
            if (!w.isAfter(ZonedDateTime.now(zone).plusMinutes(1)) || w.isAfter(ZonedDateTime.now(zone).plusDays(30))) {
                Toast.makeText(act, R.string.sticker_countdown_range, Toast.LENGTH_SHORT).show();
                return;
            }
            l.title = t;
            l.at = w.toOffsetDateTime().withNano(0).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME);
            l.book = book[0];
            d[0].dismiss();
            cb.on(l);
        }, col, cb, () -> {
            String t = trim(title);
            l.title = t.isEmpty() ? act.getString(R.string.sticker_countdown) : t;
            l.at = when[0].toOffsetDateTime().withNano(0).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME);
            l.book = book[0];
        });
        d[0].show();
    }

    private static LinearLayout.LayoutParams wrapGap(@NonNull Context ctx) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Sheets.dp(ctx, 8);
        return lp;
    }

    // ── Add yours ────────────────────────────────────────────────────────────

    public static void addYours(@NonNull Context ctx, @Nullable StoryCanvas.Layer edit, @NonNull Done cb) {
        StoryCanvas.Layer l = fresh(edit, StoryCanvas.ADD_YOURS);
        boolean joined = l.chain != null;                   // joining someone's: the prompt is theirs
        LinearLayout col = Sheets.column(ctx), fields = new LinearLayout(ctx);
        fields.setOrientation(LinearLayout.VERTICAL);
        EditText p = Sheets.field(ctx, ctx.getString(R.string.sticker_addyours_hint), l.prompt, 80, true);
        p.setEnabled(!joined);
        fields.addView(p);
        final BottomSheetDialog[] d = new BottomSheetDialog[1];
        d[0] = form(ctx, ctx.getString(R.string.sticker_addyours), ctx.getString(joined
                ? R.string.sticker_addyours_note_joined : R.string.sticker_addyours_note), fields, l, true, () -> {
            String t = trim(p);
            if (t.isEmpty()) {
                p.setError(ctx.getString(R.string.sticker_form_empty));
                return;
            }
            if (!joined) l.prompt = t;
            d[0].dismiss();
            cb.on(l);
        }, col, cb, () -> {
            if (!joined) l.prompt = trim(p);
        });
        d[0].show();
    }

    // ── Quick reaction · emoji sticker ───────────────────────────────────────

    public static void react(@NonNull Context ctx, @Nullable StoryCanvas.Layer edit, @NonNull Done cb) {
        StoryCanvas.Layer l = fresh(edit, StoryCanvas.REACT);
        LinearLayout col = Sheets.column(ctx);
        col.addView(Sheets.title(ctx, ctx.getString(R.string.sticker_react)));
        col.addView(Sheets.note(ctx, ctx.getString(R.string.sticker_react_note)));
        BottomSheetDialog d = Sheets.sheet(ctx, col);
        col.addView(Sheets.emojiGrid(ctx, e -> {
            l.e = e;
            d.dismiss();
            cb.on(l);
        }));
        d.show();
    }

    public static void emoji(@NonNull Context ctx, @NonNull Done cb) {
        StoryCanvas.Layer l = fresh(null, StoryCanvas.EMOJI);
        LinearLayout col = Sheets.column(ctx);
        col.addView(Sheets.title(ctx, ctx.getString(R.string.sticker_emoji)));
        BottomSheetDialog d = Sheets.sheet(ctx, col);
        col.addView(Sheets.emojiGrid(ctx, e -> {
            l.e = e;
            d.dismiss();
            cb.on(l);
        }));
        d.show();
    }

    // ── Mention ──────────────────────────────────────────────────────────────

    public static void mention(@NonNull Context ctx, @Nullable StoryCanvas.Layer edit, @NonNull Done cb) {
        StoryCanvas.Layer l = fresh(edit, StoryCanvas.MENTION);
        LinearLayout col = Sheets.column(ctx), fields = new LinearLayout(ctx);
        fields.setOrientation(LinearLayout.VERTICAL);
        EditText e = Sheets.field(ctx, ctx.getString(R.string.sticker_mention_hint), l.alias != null ? "@" + l.alias : "@", 16, false);
        fields.addView(e);
        MentionPopup.attach(e);
        final BottomSheetDialog[] d = new BottomSheetDialog[1];
        d[0] = form(ctx, ctx.getString(R.string.sticker_mention), ctx.getString(R.string.sticker_mention_note), fields, l,
                true, () -> {
                    String a = trim(e).replace("@", "").trim();
                    if (!a.matches("[A-Za-z0-9_]{3,15}")) {
                        e.setError(ctx.getString(R.string.sticker_mention_bad));
                        return;
                    }
                    l.alias = a;
                    d[0].dismiss();
                    cb.on(l);
                }, col, cb, () -> l.alias = trim(e).replace("@", "").trim());
        d[0].show();
        e.requestFocus();
    }

    /** "Ask me anything" answer → a reply card on a new story (EXTRA_QA). */
    @NonNull
    public static StoryCanvas.Layer qa(@NonNull String q, @NonNull String a) {
        StoryCanvas.Layer l = fresh(null, StoryCanvas.QA);
        l.q = q;
        l.a = a;
        l.y = 0.42f;
        return l;
    }

    /** Pretty "when" for the countdown sticker's accessibility label. */
    @NonNull
    static String when(@Nullable String iso) {
        try {
            return OffsetDateTime.parse(iso).atZoneSameInstant(ZoneId.systemDefault())
                    .format(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT).withLocale(Locale.getDefault()));
        } catch (Exception e) {
            return "";
        }
    }
}
