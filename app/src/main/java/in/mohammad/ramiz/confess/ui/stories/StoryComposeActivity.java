package in.mohammad.ramiz.confess.ui.stories;

import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.ArrayList;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Haptics;
import in.mohammad.ramiz.confess.data.api.ApiCallback;
import in.mohammad.ramiz.confess.data.api.ApiClient;
import in.mohammad.ramiz.confess.data.api.ApiException;
import in.mohammad.ramiz.confess.data.api.ErrorCode;
import in.mohammad.ramiz.confess.data.model.Gif;
import in.mohammad.ramiz.confess.data.model.Me;
import in.mohammad.ramiz.confess.data.model.Story;
import in.mohammad.ramiz.confess.data.model.StoryCanvas;
import in.mohammad.ramiz.confess.data.repo.StoryRepository;
import in.mohammad.ramiz.confess.data.session.SessionManager;
import in.mohammad.ramiz.confess.databinding.ActivityStoryComposeBinding;
import in.mohammad.ramiz.confess.ui.base.BaseActivity;
import in.mohammad.ramiz.confess.ui.components.ChoiceSheet;
import in.mohammad.ramiz.confess.ui.components.ReadingFonts;
import in.mohammad.ramiz.confess.ui.compose.Moderation;
import in.mohammad.ramiz.confess.ui.gif.GifPicker;
import in.mohammad.ramiz.confess.ui.stories.canvas.StoryCanvasView;
import in.mohammad.ramiz.confess.ui.stories.canvas.StoryPalette;
import in.mohammad.ramiz.confess.ui.stories.editor.HueBar;
import in.mohammad.ramiz.confess.ui.stories.editor.LocationPicker;
import in.mohammad.ramiz.confess.ui.stories.editor.Sheets;
import in.mohammad.ramiz.confess.ui.stories.editor.StickerForms;
import in.mohammad.ramiz.confess.ui.stories.editor.StickerTray;
import in.mohammad.ramiz.confess.ui.util.EdgeInsets;
import in.mohammad.ramiz.confess.ui.util.Motion;
import retrofit2.Call;

/**
 * The story editor, Instagram-style. Text (8 fonts, colours, fill, alignment, size), GIFs and GIPHY
 * stickers, Letty, your avatar, emoji, mentions, one interactive sticker (poll · questions · slider ·
 * quick reaction · countdown · add yours), drawing (pen · marker · neon · eraser) and backgrounds.
 * Drag to move, two fingers to resize / turn, hold for order, drop on the bin to delete.
 *
 * Also edits a live story ({@link #EXTRA_EDIT_ID}), joins an Add yours chain ({@link #EXTRA_CHAIN_ID})
 * and shares an answer to your question as a card ({@link #EXTRA_QA_Q}).
 */
public class StoryComposeActivity extends BaseActivity implements StoryCanvasView.EditListener {

    public static final String EXTRA_EDIT_ID = "edit_id";
    public static final String EXTRA_EDIT_CANVAS = "edit_canvas";
    public static final String EXTRA_EDIT_AUDIENCE = "edit_audience";
    public static final String EXTRA_CHAIN_ID = "chain_id";
    public static final String EXTRA_CHAIN_PROMPT = "chain_prompt";
    public static final String EXTRA_QA_Q = "qa_q";
    public static final String EXTRA_QA_A = "qa_a";
    /** Start from a confession in the feed: it goes on the story as a card. */
    public static final String EXTRA_POST_ID = "post_id";
    /** Start from a book's page: it goes on the story as a card. */
    public static final String EXTRA_BOOK_ID = "book_id";
    /** Result: the story as the server returned it (JSON). */
    public static final String RESULT_STORY = "story";

    private static final String STATE_CANVAS = "canvas", STATE_AUDIENCE = "audience", STATE_CHANGED = "changed";
    private static final String[] BRUSHES = {"pen", "marker", "neon", "eraser"};
    private static final int[] BRUSH_LABELS = {R.string.story_brush_pen, R.string.story_brush_marker,
            R.string.story_brush_neon, R.string.story_brush_eraser};
    private static final int[] BRUSH_ICONS = {R.drawable.ic_pencil, R.drawable.ic_highlighter,
            R.drawable.ic_sparkles, R.drawable.ic_eraser};

    private ActivityStoryComposeBinding b;
    private final StoryRepository repo = new StoryRepository();
    private StoryCanvas canvas;
    private String audience = StoryRepository.EVERYONE;
    @Nullable private String editId;
    @Nullable private String myAvatar;
    private boolean changed, working;
    @Nullable private Call<Story> pending;

    // Text editing
    @Nullable private StoryCanvas.Layer editing;
    private boolean editingIsNew;
    private String chosenColor = "#EDE6DA";

    // Drawing
    private String brush = "pen", drawColor = "#EDE6DA";

    // Location sticker: the open picker waits for the coarse-location answer
    @Nullable private LocationPicker locationPicker;
    private final ActivityResultLauncher<String> locationPermission = registerForActivityResult(
            new ActivityResultContracts.RequestPermission(), granted -> {
                if (locationPicker != null) locationPicker.permissionResult(granted);
            });
    private static final String[] LOCATION_LOOKS = {"amber", "paper", "night", "glass"};

    /** Sticker forms: a new sticker shows on the story while its form is open (these), until Done or cancel. */
    private final java.util.Set<StoryCanvas.Layer> previewing =
            java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
    private final StickerForms.Done formDone = new StickerForms.Done() {
        @Override public void on(@NonNull StoryCanvas.Layer l) {
            previewing.remove(l);
            addLayer(l);
        }

        @Override public void preview(@NonNull StoryCanvas.Layer l) {
            if (!canvas.layers.contains(l)) {
                if (!fits(l, false)) return;
                canvas.layers.add(l);
                previewing.add(l);
            }
            b.canvas.refreshLayer(l);
        }

        @Override public void cancel(@NonNull StoryCanvas.Layer l, @NonNull StoryCanvas.Layer before) {
            if (previewing.remove(l)) {                 // a new one: take it off again
                b.canvas.removeLayer(l);
                return;
            }
            int i = canvas.layers.indexOf(l);          // an edited one: back to how it was
            if (i < 0) return;
            canvas.layers.set(i, before);
            b.canvas.refreshLayer(before);
        }
    };

    /** What the Vibes panel has already shown here (its intro, which used tiles have crawled away). */
    private final StickerTray.State trayState = new StickerTray.State();

    @Override
    protected void onResume() {
        super.onResume();
        in.mohammad.ramiz.confess.ui.hints.DoodleHints.show(this,
                new in.mohammad.ramiz.confess.ui.hints.DoodleHints.Hint("compose_stickers", 30, () -> b.toolSticker, R.string.hint_compose_stickers).round());
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        b = ActivityStoryComposeBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());
        EdgeInsets.padTop(b.topBar);
        EdgeInsets.padTop(b.drawBar);
        EdgeInsets.padTop(b.textTop);
        EdgeInsets.padBottom(b.bottom, true);
        EdgeInsets.padBottom(b.textBottom, true);

        Me me = SessionManager.get().cachedMe();
        myAvatar = me != null ? me.avatar : null;
        b.myAvatar.setAvatar(myAvatar);
        Intent in = getIntent();
        editId = in.getStringExtra(EXTRA_EDIT_ID);
        if (savedInstanceState != null) {
            canvas = StoryCanvas.fromJson(savedInstanceState.getString(STATE_CANVAS));
            audience = savedInstanceState.getString(STATE_AUDIENCE, audience);
            changed = savedInstanceState.getBoolean(STATE_CHANGED, false);
        }
        boolean fresh = canvas == null;
        if (canvas == null) canvas = editId != null ? StoryCanvas.fromJson(in.getStringExtra(EXTRA_EDIT_CANVAS)) : null;
        if (canvas == null) canvas = new StoryCanvas();
        if (fresh && editId != null && in.getStringExtra(EXTRA_EDIT_AUDIENCE) != null) {
            audience = in.getStringExtra(EXTRA_EDIT_AUDIENCE);
        }
        if (fresh && editId == null) seed(in);

        b.canvas.setMode(StoryCanvasView.MODE_EDIT);
        b.canvas.setStory(canvas, myAvatar, null, true);
        b.canvas.setEditListener(this);

        b.close.setOnClickListener(v -> leave());
        b.toolText.setOnClickListener(v -> startText(null));
        b.toolSticker.setOnClickListener(v -> StickerTray.show(this, canvas, trayState, this::onSticker));
        b.toolDraw.setOnClickListener(v -> enterDraw());
        b.toolBg.setOnClickListener(v -> backgroundSheet());
        b.audience.setOnClickListener(v -> audienceSheet());
        b.share.setOnClickListener(v -> share());
        b.shareLabel.setText(editId != null ? R.string.story_save_short : R.string.story_share_short);
        renderAudience();
        buildTextTools();
        buildDrawTools();

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override public void handleOnBackPressed() {
                if (editing != null) finishText();
                else if (b.canvas.isDrawing()) exitDraw();
                else leave();
            }
        });

        // A brand-new story opens on the keyboard, like the old composer did.
        if (savedInstanceState == null && editId == null && canvas.isEmpty()) {
            b.canvas.post(() -> {
                if (!isFinishing()) startText(null);
            });
        }
    }

    /** Joining an Add yours chain, or sharing an answer: start with that sticker on the canvas. */
    private void seed(@NonNull Intent in) {
        canvas.bg.style = (int) (Math.random() * StoryStyles.COUNT);
        String chain = in.getStringExtra(EXTRA_CHAIN_ID);
        if (chain != null) {
            StoryCanvas.Layer l = new StoryCanvas.Layer();
            l.id = "addyours";
            l.type = StoryCanvas.ADD_YOURS;
            l.chain = chain;
            l.prompt = in.getStringExtra(EXTRA_CHAIN_PROMPT);
            l.y = 0.7f;
            canvas.layers.add(l);
        }
        String q = in.getStringExtra(EXTRA_QA_Q), a = in.getStringExtra(EXTRA_QA_A);
        if (q != null && a != null) canvas.layers.add(StickerForms.qa(q, a));
        String pid = in.getStringExtra(EXTRA_POST_ID);
        if (pid != null) {
            StoryCanvas.Layer l = new StoryCanvas.Layer();
            l.id = "post";
            l.type = StoryCanvas.POST;
            l.pid = pid;
            l.look = "paper";
            l.x = 0.5f;
            l.y = 0.46f;
            l.s = 1.05f;
            canvas.layers.add(l);
            canvas.bg.style = 0;                            // night behind the paper card
        }
        String bid = in.getStringExtra(EXTRA_BOOK_ID);
        if (bid != null) {
            StoryCanvas.Layer l = new StoryCanvas.Layer();
            l.id = "book";
            l.type = StoryCanvas.BOOK;
            l.bid = bid;
            l.look = "paper";
            l.x = 0.5f;
            l.y = 0.46f;
            l.s = 1.1f;
            canvas.layers.add(l);
            canvas.bg.style = 0;
        }
    }

    // ── Editor callbacks ─────────────────────────────────────────────────────

    @Override
    public void onLayerTap(@NonNull StoryCanvas.Layer l) {
        Haptics.tick(this);
        switch (l.type) {
            case StoryCanvas.TEXT: startText(l); break;
            case StoryCanvas.POLL: StickerForms.poll(this, l, formDone); break;
            case StoryCanvas.SLIDER: StickerForms.slider(this, l, formDone); break;
            case StoryCanvas.QUESTION: StickerForms.question(this, l, formDone); break;
            case StoryCanvas.COUNTDOWN: StickerForms.countdown(this, l, formDone); break;
            case StoryCanvas.ADD_YOURS: StickerForms.addYours(this, l, formDone); break;
            case StoryCanvas.REACT: StickerForms.react(this, l, formDone); break;
            case StoryCanvas.MENTION: StickerForms.mention(this, l, formDone); break;
            case StoryCanvas.AVATAR:
                l.look = "cut".equals(l.look) ? "round" : "cut";       // tap: round ↔ cut-out
                b.canvas.refreshLayer(l);
                changed = true;
                break;
            case StoryCanvas.BOOK:
            case StoryCanvas.POST:                                        // tap: paper ↔ night card
                l.look = "night".equals(l.look) ? "paper" : "night";
                b.canvas.refreshLayer(l);
                changed = true;
                break;
            case StoryCanvas.LOCATION: {                                 // tap: amber → paper → night → glass
                int i = 0;
                for (int k = 0; k < LOCATION_LOOKS.length; k++) if (LOCATION_LOOKS[k].equals(l.look)) i = k;
                l.look = LOCATION_LOOKS[(i + 1) % LOCATION_LOOKS.length];
                b.canvas.refreshLayer(l);
                changed = true;
                break;
            }
            default:
                b.canvas.bringLayerToFront(l);
        }
    }

    @Override
    public void onLayerHold(@NonNull StoryCanvas.Layer l) {
        Haptics.click(this);
        ChoiceSheet.with(this)
                .option(R.drawable.ic_arrow_up, R.string.story_layer_front, 0, false, () -> {
                    b.canvas.bringLayerToFront(l);
                    changed = true;
                })
                .option(R.drawable.ic_chevron_down, R.string.story_layer_back, 0, false, () -> {
                    b.canvas.sendLayerBack(l);
                    changed = true;
                })
                .danger(R.drawable.ic_trash, getString(R.string.story_layer_delete), null, () -> {
                    b.canvas.removeLayer(l);
                    changed = true;
                })
                .show();
    }

    @Override
    public void onEmptyTap() {
        startText(null);
    }

    @Override
    public void onDrag(boolean dragging, boolean overBin) {
        b.topBar.animate().alpha(dragging ? 0f : 1f).setDuration(Motion.TOUCH).start();
        b.bottom.animate().alpha(dragging ? 0f : 1f).setDuration(Motion.TOUCH).start();
        b.bin.setVisibility(dragging ? View.VISIBLE : View.GONE);
        b.bin.animate().scaleX(overBin ? 1.3f : 1f).scaleY(overBin ? 1.3f : 1f).setDuration(Motion.TOUCH).start();
        if (overBin) Haptics.tick(this);
    }

    @Override
    public void onRemoved(@NonNull StoryCanvas.Layer layer) {
        Haptics.click(this);
        changed = true;
    }

    @Override
    public void onChanged() {
        changed = true;
        b.error.setVisibility(View.GONE);
    }

    // ── Stickers ─────────────────────────────────────────────────────────────

    private void onSticker(@NonNull String kind, @NonNull String extra) {
        if (StoryCanvas.isInteractive(kind)) {
            // Up to five per story, each a different kind (the server checks the same).
            if (canvas.interactive(kind) != null) {
                Toast.makeText(this, R.string.story_interactive_dup, Toast.LENGTH_LONG).show();
                return;
            }
            if (canvas.interactiveCount() >= StoryCanvas.MAX_INTERACTIVE) {
                Toast.makeText(this, R.string.story_interactive_full, Toast.LENGTH_LONG).show();
                return;
            }
        }
        switch (kind) {
            case StoryCanvas.LOCATION:
                locationPicker = LocationPicker.show(this,
                        () -> locationPermission.launch(android.Manifest.permission.ACCESS_COARSE_LOCATION),
                        l -> {
                            locationPicker = null;
                            addLayer(l);
                        });
                break;
            case StoryCanvas.MENTION: StickerForms.mention(this, null, formDone); break;
            case StoryCanvas.POLL: StickerForms.poll(this, null, formDone); break;
            case StoryCanvas.QUESTION: StickerForms.question(this, null, formDone); break;
            case StoryCanvas.SLIDER: StickerForms.slider(this, null, formDone); break;
            case StoryCanvas.REACT: StickerForms.react(this, null, formDone); break;
            case StoryCanvas.COUNTDOWN: StickerForms.countdown(this, null, formDone); break;
            case StoryCanvas.ADD_YOURS: StickerForms.addYours(this, null, formDone); break;
            case StoryCanvas.EMOJI: StickerForms.emoji(this, formDone); break;
            case StoryCanvas.AVATAR: {
                StoryCanvas.Layer l = layer(StoryCanvas.AVATAR);
                l.look = "round";
                addLayer(l);
                break;
            }
            case StoryCanvas.LETTY: {
                StoryCanvas.Layer l = layer(StoryCanvas.LETTY);
                l.pose = extra;
                addLayer(l);
                break;
            }
            case StickerTray.GIFS:
                GifPicker.show(this, g -> addGif(g, "gif"));
                break;
            case StickerTray.STICKERS:
                GifPicker.showStickers(this, g -> addGif(g, "sticker"), null);
                break;
            default:
        }
    }

    @NonNull
    private StoryCanvas.Layer layer(@NonNull String type) {
        StoryCanvas.Layer l = new StoryCanvas.Layer();
        l.id = Long.toString(System.nanoTime() & 0xFFFFFFFFFFL, 36);
        l.type = type;
        l.x = 0.5f;
        l.y = 0.5f;
        return l;
    }

    private void addGif(@NonNull Gif g, @NonNull String kind) {
        StoryCanvas.Layer l = layer(StoryCanvas.GIF);
        l.gid = g.id;
        l.w = Math.max(1, g.width);
        l.h = Math.max(1, g.height);
        l.kind = kind;
        addLayer(l);
    }

    private int count(@NonNull String type) {
        int n = 0;
        for (StoryCanvas.Layer l : canvas.layers) if (type.equals(l.type)) n++;
        return n;
    }

    /** Whether a new layer still fits the server's limits (tell = say why not). */
    private boolean fits(@NonNull StoryCanvas.Layer l, boolean tell) {
        int limit = StoryCanvas.TEXT.equals(l.type) ? 10 : StoryCanvas.GIF.equals(l.type) ? 6
                : StoryCanvas.MENTION.equals(l.type) ? 5 : StoryCanvas.LOCATION.equals(l.type) ? 2
                : l.isInteractive() ? 1 : Integer.MAX_VALUE;
        boolean ok = canvas.layers.size() < 24 && count(l.type) < limit
                && !(l.isInteractive() && canvas.interactiveCount() >= StoryCanvas.MAX_INTERACTIVE);
        if (!ok && tell) Toast.makeText(this, R.string.story_too_much, Toast.LENGTH_SHORT).show();
        return ok;
    }

    /** New → added on top; an edited one → redrawn where it is. Keeps the server's limits. */
    private void addLayer(@NonNull StoryCanvas.Layer l) {
        if (!canvas.layers.contains(l)) {
            int limit = StoryCanvas.TEXT.equals(l.type) ? 10 : StoryCanvas.GIF.equals(l.type) ? 6
                    : StoryCanvas.MENTION.equals(l.type) ? 5 : StoryCanvas.LOCATION.equals(l.type) ? 2
                    : l.isInteractive() ? 1 : Integer.MAX_VALUE;
            if (l.isInteractive() && canvas.interactiveCount() >= StoryCanvas.MAX_INTERACTIVE) {
                Toast.makeText(this, R.string.story_interactive_full, Toast.LENGTH_SHORT).show();
                return;
            }
            if (canvas.layers.size() >= 24 || count(l.type) >= limit) {
                Toast.makeText(this, R.string.story_too_much, Toast.LENGTH_SHORT).show();
                return;
            }
            canvas.layers.add(l);
        }
        b.canvas.refreshLayer(l);
        changed = true;
        b.error.setVisibility(View.GONE);
    }

    // ── Text ─────────────────────────────────────────────────────────────────

    private void startText(@Nullable StoryCanvas.Layer l) {
        if (b.canvas.isDrawing()) exitDraw();
        editingIsNew = l == null;
        if (l == null) {
            l = layer(StoryCanvas.TEXT);
            l.y = 0.42f;
            l.font = ReadingFonts.MANROPE;
            int bg = StoryStyles.background(this, canvas.bg.style != null ? canvas.bg.style : 0);
            l.color = canvas.bg.colors == null ? StoryPalette.hex(StoryPalette.inkOn(bg)) : "#EDE6DA";
            l.fill = 0;
            l.align = "c";
            l.size = 0.07f;
        }
        editing = l;
        chosenColor = l.fill != null && l.fill > 0 ? (l.fillColor != null ? l.fillColor : "#0F0E13")
                : (l.color != null ? l.color : "#EDE6DA");
        View v = b.canvas.viewOf(l);
        if (v != null) v.setVisibility(View.INVISIBLE);
        b.textInput.setText(l.t);
        b.textInput.setSelection(b.textInput.getText().length());
        b.textSize.setValue(l.size == null ? 0.07f : l.size);
        b.textColors.setSelected(chosenColor);
        showTextRow(false);
        renderFonts();
        applyTextStyle();
        b.topBar.setVisibility(View.GONE);
        b.bottom.setVisibility(View.GONE);
        b.textOverlay.setVisibility(View.VISIBLE);
        b.textOverlay.setAlpha(0f);
        b.textOverlay.animate().alpha(1f).setDuration(Motion.SMALL).start();
        b.textInput.requestFocus();
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) imm.showSoftInput(b.textInput, InputMethodManager.SHOW_IMPLICIT);
    }

    private void finishText() {
        StoryCanvas.Layer l = editing;
        if (l == null) return;
        editing = null;
        String raw = b.textInput.getText() == null ? "" : b.textInput.getText().toString();
        StringBuilder t = new StringBuilder();
        int lines = 0;
        for (String line : raw.split("\n")) {
            String s = line.trim().replaceAll("\\s+", " ");
            if (s.isEmpty() || lines >= 6) continue;
            if (t.length() > 0) t.append('\n');
            t.append(s);
            lines++;
        }
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(b.textInput.getWindowToken(), 0);
        b.textOverlay.setVisibility(View.GONE);
        b.topBar.setVisibility(View.VISIBLE);
        b.bottom.setVisibility(View.VISIBLE);
        if (t.length() == 0) {
            if (!editingIsNew) {
                b.canvas.removeLayer(l);
                changed = true;
            }
            return;
        }
        l.t = t.toString();
        if (editingIsNew && count(StoryCanvas.TEXT) >= 10) {
            Toast.makeText(this, R.string.story_too_much, Toast.LENGTH_SHORT).show();
            return;
        }
        addLayer(l);
        View v = b.canvas.viewOf(l);
        if (v != null) v.setVisibility(View.VISIBLE);
    }

    private void buildTextTools() {
        b.textColors.setListener(hex -> {
            chosenColor = hex;
            applyTextStyle();
        });
        b.textSize.setRange(0.035f, 0.16f);
        b.textSize.setListener(value -> {
            if (editing != null) {
                editing.size = value;
                applyTextStyle();
            }
        });
        b.textFonts.setOnClickListener(v -> showTextRow(false));
        b.textColorBtn.setOnClickListener(v -> showTextRow(b.textColors.getVisibility() != View.VISIBLE));
        b.textAlign.setOnClickListener(v -> {
            if (editing == null) return;
            editing.align = "c".equals(editing.align) ? "l" : "l".equals(editing.align) ? "r" : "c";
            applyTextStyle();
        });
        b.textFill.setOnClickListener(v -> {
            if (editing == null) return;
            editing.fill = ((editing.fill == null ? 0 : editing.fill) + 1) % 3;
            applyTextStyle();
        });
        b.textDone.setOnClickListener(v -> finishText());
        for (int id : ReadingFonts.ORDER) {
            TextView chip = Sheets.chip(this, getString(ReadingFonts.name(id)), false);
            chip.setTypeface(ReadingFonts.typeface(this, id));
            chip.setTag(id);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.setMarginEnd(Sheets.dp(this, 8));
            chip.setOnClickListener(v -> {
                if (editing == null) return;
                Haptics.tick(this);
                editing.font = id;
                renderFonts();
                applyTextStyle();
            });
            b.fonts.addView(chip, lp);
        }
    }

    /** The row above the keyboard: colours, or fonts (the default). */
    private void showTextRow(boolean colours) {
        b.textColors.setVisibility(colours ? View.VISIBLE : View.GONE);
        b.fontsScroll.setVisibility(colours ? View.GONE : View.VISIBLE);
        b.textFonts.setBackgroundResource(colours ? R.drawable.bg_story_tool : R.drawable.bg_story_tool_on);
        b.textFonts.setColorFilter(colours ? 0xFFEDE6DA : 0xFF1B1A20);
    }

    private void renderFonts() {
        int current = editing != null && editing.font != null ? editing.font : ReadingFonts.MANROPE;
        for (int i = 0; i < b.fonts.getChildCount(); i++) {
            TextView c = (TextView) b.fonts.getChildAt(i);
            Sheets.chipState(this, c, Integer.valueOf(current).equals(c.getTag()));
        }
    }

    /** Make the text field look exactly like the layer will (same font, size, colour, fill). */
    private void applyTextStyle() {
        StoryCanvas.Layer l = editing;
        if (l == null) return;
        int fill = l.fill == null ? 0 : l.fill;
        if (fill > 0) {
            l.fillColor = chosenColor;
            l.color = StoryPalette.hex(StoryPalette.inkOn(StoryPalette.parse(chosenColor, 0xFF0F0E13)));
        } else {
            l.color = chosenColor;
            l.fillColor = null;
        }
        int fontId = l.font == null ? ReadingFonts.MANROPE : l.font;
        float fw = b.canvas.frameWidth() > 0 ? b.canvas.frameWidth() : getResources().getDisplayMetrics().widthPixels;
        float size = (l.size == null ? 0.07f : l.size) * fw * ReadingFonts.scale(fontId) * Math.max(0.2f, l.s);
        b.textInput.setTypeface(ReadingFonts.typeface(this, fontId));
        b.textInput.setTextSize(TypedValue.COMPLEX_UNIT_PX, size);
        int color = StoryPalette.parse(l.color, 0xFFEDE6DA);
        b.textInput.setTextColor(color);
        b.textInput.setHintTextColor(ColorUtils.setAlphaComponent(color, 128));
        String a = l.align == null ? "c" : l.align;
        b.textInput.setGravity(("l".equals(a) ? Gravity.START : "r".equals(a) ? Gravity.END : Gravity.CENTER_HORIZONTAL)
                | Gravity.CENTER_VERTICAL);
        b.textAlign.setImageResource("l".equals(a) ? R.drawable.ic_align_left : "r".equals(a) ? R.drawable.ic_align_right
                : R.drawable.ic_align_center);
        // The colour button: a disc of the chosen colour in a white ring
        GradientDrawable swatch = new GradientDrawable();
        swatch.setShape(GradientDrawable.OVAL);
        swatch.setColor(StoryPalette.parse(chosenColor, 0xFFEDE6DA));
        swatch.setStroke(Sheets.dp(this, 2.5f), 0xFFFFFFFF);
        b.textColorBtn.setBackground(swatch);
        if (fill > 0) {
            GradientDrawable bg = new GradientDrawable();
            int fc = StoryPalette.parse(l.fillColor, 0xFF0F0E13);
            bg.setColor(fill == 2 ? ColorUtils.setAlphaComponent(fc, 150) : fc);
            bg.setCornerRadius(size * 0.35f);
            b.textInput.setBackground(bg);
            int ph = Math.round(size * 0.45f), pv = Math.round(size * 0.22f);
            b.textInput.setPadding(ph, pv, ph, pv);
        } else {
            b.textInput.setBackground(null);
            b.textInput.setPadding(0, 0, 0, 0);
        }
        b.textFill.setBackgroundResource(fill == 0 ? R.drawable.bg_story_tool : R.drawable.bg_story_tool_on);
        b.textFill.setAlpha(fill == 2 ? 0.75f : 1f);
        b.textFill.setTextColor(fill == 0 ? 0xFFEDE6DA : 0xFF1B1A20);
    }

    // ── Drawing ──────────────────────────────────────────────────────────────

    private void buildDrawTools() {
        int size = Sheets.dp(this, 40), pad = Sheets.dp(this, 10);
        for (int i = 0; i < BRUSHES.length; i++) {
            android.widget.ImageButton btn = new android.widget.ImageButton(this);
            btn.setImageResource(BRUSH_ICONS[i]);
            btn.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
            btn.setPadding(pad, pad, pad, pad);
            btn.setContentDescription(getString(BRUSH_LABELS[i]));
            btn.setTag(BRUSHES[i]);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(size, size);
            lp.setMarginStart(Sheets.dp(this, 5));
            lp.setMarginEnd(Sheets.dp(this, 5));
            String key = BRUSHES[i];
            btn.setOnClickListener(v -> {
                Haptics.tick(this);
                brush = key;
                renderBrushes();
                applyBrush();
            });
            b.brushes.addView(btn, lp);
        }
        renderBrushes();
        b.drawColors.setSelected(drawColor);
        b.drawColors.setListener(hex -> {
            drawColor = hex;
            if ("eraser".equals(brush)) {
                brush = "pen";
                renderBrushes();
            }
            applyBrush();
        });
        b.drawWidth.setRange(0.004f, 0.05f);
        b.drawWidth.setValue(0.012f);
        b.drawWidth.setListener(v -> applyBrush());
        b.drawUndo.setOnClickListener(v -> {
            if (b.canvas.undoStroke()) changed = true;
        });
        b.drawDone.setOnClickListener(v -> exitDraw());
    }

    /** The picked brush is a paper disc with an ink icon; the rest are dark discs. */
    private void renderBrushes() {
        for (int j = 0; j < b.brushes.getChildCount(); j++) {
            android.widget.ImageButton c = (android.widget.ImageButton) b.brushes.getChildAt(j);
            boolean on = brush.equals(c.getTag());
            c.setBackgroundResource(on ? R.drawable.bg_story_tool_on : R.drawable.bg_story_tool);
            c.setColorFilter(on ? 0xFF1B1A20 : 0xFFEDE6DA);
        }
    }

    private void applyBrush() {
        boolean eraser = "eraser".equals(brush);
        b.canvas.setBrush(eraser ? "pen" : brush, drawColor, b.drawWidth.getValue(), eraser);
    }

    private void enterDraw() {
        Haptics.tick(this);
        applyBrush();
        b.canvas.setDrawing(true);
        b.topBar.setVisibility(View.GONE);
        b.shareRow.setVisibility(View.GONE);
        b.drawBar.setVisibility(View.VISIBLE);
        b.drawWidth.setVisibility(View.VISIBLE);
        b.drawColors.setVisibility(View.VISIBLE);
    }

    private void exitDraw() {
        b.canvas.setDrawing(false);
        b.topBar.setVisibility(View.VISIBLE);
        b.shareRow.setVisibility(View.VISIBLE);
        b.drawBar.setVisibility(View.GONE);
        b.drawWidth.setVisibility(View.GONE);
        b.drawColors.setVisibility(View.GONE);
    }

    // ── Background ───────────────────────────────────────────────────────────

    private void backgroundSheet() {
        LinearLayout col = Sheets.column(this);
        col.addView(Sheets.title(this, getString(R.string.story_bg_title)));
        BottomSheetDialog d = Sheets.sheet(this, col);
        int size = Sheets.dp(this, 48), gap = Sheets.dp(this, 10);

        col.addView(Sheets.label(this, getString(R.string.story_bg_colours)));
        LinearLayout styles = new LinearLayout(this);
        for (int i = 0; i < StoryStyles.COUNT; i++) {
            View dot = new View(this);
            dot.setBackground(StoryStyles.card(this, i, size / 2f));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(size, size);
            lp.setMarginEnd(gap);
            int style = i;
            dot.setContentDescription(getString(R.string.story_style_cd, i + 1));
            dot.setOnClickListener(v -> {
                canvas.bg = new StoryCanvas.Bg();
                canvas.bg.style = style;
                backgroundChanged();
            });
            styles.addView(dot, lp);
        }
        col.addView(styles);

        col.addView(Sheets.label(this, getString(R.string.story_bg_washes)));
        android.widget.HorizontalScrollView scroll = new android.widget.HorizontalScrollView(this);
        scroll.setHorizontalScrollBarEnabled(false);
        LinearLayout washes = new LinearLayout(this);
        for (String[] pair : StoryPalette.GRADIENTS) {
            View dot = new View(this);
            GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                    new int[]{StoryPalette.parse(pair[0], 0), StoryPalette.parse(pair[1], 0)});
            g.setCornerRadius(size / 2f);
            dot.setBackground(g);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(size, size);
            lp.setMarginEnd(gap);
            dot.setOnClickListener(v -> {
                canvas.bg = new StoryCanvas.Bg();
                canvas.bg.style = null;
                canvas.bg.colors = new ArrayList<>(java.util.Arrays.asList(pair));
                backgroundChanged();
            });
            washes.addView(dot, lp);
        }
        scroll.addView(washes);
        col.addView(scroll);

        col.addView(Sheets.label(this, getString(R.string.story_bg_any)));
        col.addView(new HueBar(this, (hex, done) -> {
            canvas.bg = new StoryCanvas.Bg();
            canvas.bg.style = null;
            canvas.bg.colors = new ArrayList<>(java.util.Collections.singletonList(hex));
            backgroundChanged();
        }));
        d.show();
    }

    private void backgroundChanged() {
        Haptics.tick(this);
        b.canvas.invalidateBackground();
        changed = true;
    }

    // ── Audience ─────────────────────────────────────────────────────────────

    private void renderAudience() {
        int label, icon;
        switch (audience) {
            case StoryRepository.FOLLOWERS: label = R.string.story_audience_followers; icon = R.drawable.ic_user; break;
            case StoryRepository.CLOSE: label = R.string.story_audience_close; icon = R.drawable.ic_star; break;
            default: label = R.string.story_audience_everyone; icon = R.drawable.ic_users;
        }
        b.audienceLabel.setText(label);
        b.audienceBadge.setImageResource(icon);
    }

    private void audienceSheet() {
        ChoiceSheet.with(this)
                .title(R.string.story_audience_title)
                .option(R.drawable.ic_users, R.string.story_audience_everyone, R.string.story_audience_everyone_sub,
                        StoryRepository.EVERYONE.equals(audience), () -> setAudience(StoryRepository.EVERYONE))
                .option(R.drawable.ic_user, R.string.story_audience_followers, R.string.story_audience_followers_sub,
                        StoryRepository.FOLLOWERS.equals(audience), () -> setAudience(StoryRepository.FOLLOWERS))
                .option(R.drawable.ic_star, R.string.story_audience_close, R.string.story_audience_close_sub,
                        StoryRepository.CLOSE.equals(audience), () -> setAudience(StoryRepository.CLOSE))
                .option(R.drawable.ic_pencil, R.string.story_close_friends_edit, 0, false,
                        () -> startActivity(new Intent(this, CloseFriendsActivity.class)))
                .show();
    }

    private void setAudience(@NonNull String a) {
        if (!a.equals(audience)) changed = true;
        audience = a;
        renderAudience();
    }

    // ── Share ────────────────────────────────────────────────────────────────

    private void share() {
        if (working) return;
        if (editing != null) finishText();
        if (canvas.isEmpty()) {
            showError(getString(R.string.story_empty));
            return;
        }
        working = true;
        Haptics.click(this);
        b.busy.setVisibility(View.VISIBLE);
        StoryCanvas send = canvas.copy();
        ApiCallback<Story> cb = new ApiCallback<Story>() {
            @Override public void onSuccess(Story s) {
                Toast.makeText(StoryComposeActivity.this, editId != null ? R.string.story_edited : R.string.story_shared,
                        Toast.LENGTH_SHORT).show();
                setResult(RESULT_OK, new Intent().putExtra(RESULT_STORY, ApiClient.gson().toJson(s)));
                changed = false;
                finish();
            }
            @Override public void onError(ApiException e) {
                working = false;
                b.busy.setVisibility(View.GONE);
                Haptics.reject(StoryComposeActivity.this);
                String msg;
                if (e.is(ErrorCode.CONTENT_FLAGGED)) msg = getString(Moderation.reason(e));
                else if (e.is(ErrorCode.VALIDATION_ERROR) && e.serverMessage != null && e.serverMessage.contains("up to 10"))
                    msg = getString(R.string.story_too_many);
                else if (e.is(ErrorCode.VALIDATION_ERROR) && !TextUtils.isEmpty(e.serverMessage))
                    msg = e.serverMessage.replaceFirst("^Story: ", "");
                else msg = e.userMessage(StoryComposeActivity.this);
                showError(msg);
            }
        };
        pending = editId != null ? repo.edit(editId, send, audience, cb) : repo.create(send, audience, cb);
    }

    private void showError(@NonNull String msg) {
        b.error.setText(msg);
        b.error.setVisibility(View.VISIBLE);
    }

    private void leave() {
        if (working) return;
        if (!changed && (editId != null || canvas.isEmpty())) {
            finish();
            return;
        }
        new MaterialAlertDialogBuilder(this)
                .setTitle(editId != null ? R.string.story_discard_edit_title : R.string.story_discard_title)
                .setNegativeButton(R.string.action_cancel, null)
                .setPositiveButton(R.string.compose_leave_discard, (d, w) -> finish())
                .show();
    }

    @Override
    public void finish() {
        super.finish();
        overridePendingTransition(R.anim.stay, R.anim.slide_down_out);
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle out) {
        super.onSaveInstanceState(out);
        if (editing != null) {
            String raw = b.textInput.getText() == null ? "" : b.textInput.getText().toString().trim();
            if (!raw.isEmpty()) editing.t = raw;
        }
        out.putString(STATE_CANVAS, canvas.toJson());
        out.putString(STATE_AUDIENCE, audience);
        out.putBoolean(STATE_CHANGED, changed);
    }

    @Override
    protected void onDestroy() {
        if (pending != null && !isChangingConfigurations()) pending.cancel();
        super.onDestroy();
    }

    /** Small helper for the viewer: open the editor on my live story. */
    public static Intent editIntent(@NonNull Context ctx, @NonNull Story s, @NonNull String inkHex) {
        StoryCanvas c = s.isCanvas() ? s.canvas : StoryCanvas.fromText(s.text, s.style, inkHex);
        return new Intent(ctx, StoryComposeActivity.class)
                .putExtra(EXTRA_EDIT_ID, s.id)
                .putExtra(EXTRA_EDIT_CANVAS, c.toJson())
                .putExtra(EXTRA_EDIT_AUDIENCE, s.audience != null ? s.audience : StoryRepository.EVERYONE);
    }
}
