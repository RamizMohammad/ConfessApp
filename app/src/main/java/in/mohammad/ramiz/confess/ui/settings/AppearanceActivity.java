package in.mohammad.ramiz.confess.ui.settings;

import android.annotation.SuppressLint;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Haptics;
import in.mohammad.ramiz.confess.databinding.ActivitySettingsAppearanceBinding;
import in.mohammad.ramiz.confess.databinding.ItemMeSectionBinding;
import in.mohammad.ramiz.confess.ui.me.MePage;
import in.mohammad.ramiz.confess.ui.base.BaseActivity;
import in.mohammad.ramiz.confess.ui.util.EdgeInsets;

/**
 * Settings → Appearance: the paper tone (bright → charcoal) and text tone (Auto, or dark ink →
 * light cream) used by confession cards, the composer and book pages — with a live preview —
 * how bursts look in the feed (slider · stack · one by one, with the animated chooser), and the
 * Me page (its sections' order and which show; Settings always stays last). The bottom bar has
 * its own screen ({@link NavBarSettingsActivity}). "Arrange this page" on Me opens this
 * screen at that section ({@link #EXTRA_SECTION}).
 */
public class AppearanceActivity extends BaseActivity {

    /** Scroll to a section on open: {@link #SECTION_ME}. */
    public static final String EXTRA_SECTION = "section";
    public static final String SECTION_ME = "me";

    private ActivitySettingsAppearanceBinding b;

    private final List<String> meOrder = new ArrayList<>();
    private MeAdapter meAdapter;
    private ItemTouchHelper meDrag;


    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        b = ActivitySettingsAppearanceBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());
        EdgeInsets.padTop(b.topBar);
        EdgeInsets.padBottom(b.scroll, false);
        b.back.setOnClickListener(v -> getOnBackPressedDispatcher().onBackPressed());
        setUpSuperDark();
        setUpPaperTone();
        setUpCardText();
        setUpBursts();
        setUpMePage();
        if (SECTION_ME.equals(getIntent().getStringExtra(EXTRA_SECTION))) {
            b.scroll.post(() -> b.scroll.smoothScrollTo(0, Math.max(0, b.meSectionLabel.getTop() - b.topBar.getHeight())));
        }
    }

    // ── Super dark ────────────────────────────────────────────────────────

    /** Pure black backgrounds. This screen redraws at once; the others as you go back to them. */
    private void setUpSuperDark() {
        b.superDark.setChecked(in.mohammad.ramiz.confess.data.theme.SuperDark.on(this));
        setUpSuperDarkAuto();
        b.superDarkRow.setOnClickListener(v -> b.superDark.toggle());
        b.superDark.setOnCheckedChangeListener((sw, on) -> {
            if (on == in.mohammad.ramiz.confess.data.theme.SuperDark.on(this)) return;
            in.mohammad.ramiz.confess.core.Haptics.click(this);
            in.mohammad.ramiz.confess.data.theme.SuperDark.set(this, on);
            // Let the switch finish its slide, then redraw: the new look opens from the switch
            b.superDark.postDelayed(() -> {
                if (isFinishing() || isDestroyed()) return;
                in.mohammad.ramiz.confess.ui.base.ThemeSwitch.recreate(this, b.superDark);
            }, 220);
        });
    }

    /** "Pause in bright light": only with a light sensor; only means something while super dark is on. */
    private void setUpSuperDarkAuto() {
        boolean sensor = in.mohammad.ramiz.confess.data.theme.SuperDark.hasLightSensor(this);
        b.superDarkAutoRow.setVisibility(sensor ? android.view.View.VISIBLE : android.view.View.GONE);
        if (!sensor) return;
        boolean on = in.mohammad.ramiz.confess.data.theme.SuperDark.on(this);
        b.superDarkAuto.setChecked(in.mohammad.ramiz.confess.data.theme.SuperDark.autoBright(this));
        b.superDarkAuto.setEnabled(on);
        b.superDarkAutoRow.setAlpha(on ? 1f : 0.5f);
        b.superDarkAutoSub.setText(on && in.mohammad.ramiz.confess.data.theme.SuperDark.paused()
                ? R.string.super_dark_auto_paused_now : R.string.super_dark_auto_sub);
        b.superDarkAutoRow.setOnClickListener(v -> { if (b.superDark.isChecked()) b.superDarkAuto.toggle(); });
        b.superDarkAuto.setOnCheckedChangeListener((sw, auto) -> {
            in.mohammad.ramiz.confess.core.Haptics.tick(this);
            boolean wasPaused = in.mohammad.ramiz.confess.data.theme.SuperDark.paused();
            in.mohammad.ramiz.confess.data.theme.SuperDark.setAutoBright(this, auto);
            if (wasPaused && !auto) {                        // it was paused: back to super dark now
                b.superDarkAuto.postDelayed(() -> {
                    if (!isFinishing() && !isDestroyed()) in.mohammad.ramiz.confess.ui.base.ThemeSwitch.recreate(this, b.superDarkAuto);
                }, 220);
            }
        });
    }

    // ── Appearance: Me page ───────────────────────────────────────────────

    private void setUpMePage() {
        meOrder.clear();
        meOrder.addAll(MePage.order(this));
        meAdapter = new MeAdapter();
        b.meOrder.setLayoutManager(new LinearLayoutManager(this));
        b.meOrder.setAdapter(meAdapter);
        meDrag = new ItemTouchHelper(new MeDrag());
        meDrag.attachToRecyclerView(b.meOrder);
        b.meReset.setOnClickListener(v -> {
            MePage.reset(this);
            meOrder.clear();
            meOrder.addAll(MePage.order(this));
            meAdapter.notifyDataSetChanged();
            Haptics.tick(this);
        });
    }

    private final class MeDrag extends ItemTouchHelper.Callback {

        @Override
        public int getMovementFlags(@NonNull RecyclerView rv, @NonNull RecyclerView.ViewHolder vh) {
            return makeMovementFlags(ItemTouchHelper.UP | ItemTouchHelper.DOWN, 0);
        }

        @Override
        public boolean onMove(@NonNull RecyclerView rv, @NonNull RecyclerView.ViewHolder from, @NonNull RecyclerView.ViewHolder to) {
            int a = from.getBindingAdapterPosition(), z = to.getBindingAdapterPosition();
            if (a < 0 || z < 0) return false;
            Collections.swap(meOrder, a, z);
            meAdapter.notifyItemMoved(a, z);
            Haptics.tick(AppearanceActivity.this);
            return true;
        }

        @Override
        public void onSwiped(@NonNull RecyclerView.ViewHolder vh, int direction) { }

        @Override
        public void onSelectedChanged(@Nullable RecyclerView.ViewHolder vh, int state) {
            super.onSelectedChanged(vh, state);
            if (state == ItemTouchHelper.ACTION_STATE_DRAG && vh != null) {
                vh.itemView.setTranslationZ(12f);
            }
        }

        @Override
        public void clearView(@NonNull RecyclerView rv, @NonNull RecyclerView.ViewHolder vh) {
            super.clearView(rv, vh);
            vh.itemView.setTranslationZ(0f);
            MePage.setOrder(AppearanceActivity.this, meOrder);
        }
    }

    private final class MeAdapter extends RecyclerView.Adapter<MeAdapter.Holder> {

        final class Holder extends RecyclerView.ViewHolder {
            final ItemMeSectionBinding row;

            Holder(ItemMeSectionBinding row) {
                super(row.getRoot());
                this.row = row;
            }
        }

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new Holder(ItemMeSectionBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false));
        }

        @SuppressLint("ClickableViewAccessibility")
        @Override
        public void onBindViewHolder(@NonNull Holder h, int position) {
            String key = meOrder.get(position);
            String name = getString(MePage.name(key));
            boolean shown = MePage.shown(AppearanceActivity.this, key);
            h.row.icon.setImageResource(MePage.icon(key));
            h.row.name.setText(name);
            h.row.shown.setOnCheckedChangeListener(null);
            h.row.shown.setChecked(shown);
            h.row.shown.setContentDescription(getString(R.string.cd_show_section, name));
            showState(h, shown, false);
            h.row.shown.setOnCheckedChangeListener((v, on) -> {
                MePage.setShown(AppearanceActivity.this, key, on);
                Haptics.tick(AppearanceActivity.this);
                showState(h, on, true);
            });
            h.row.grip.setContentDescription(getString(R.string.cd_drag_tab, name));
            h.row.grip.setOnTouchListener((v, ev) -> {
                if (ev.getActionMasked() == MotionEvent.ACTION_DOWN) meDrag.startDrag(h);
                return false;
            });
        }

        /** A hidden section's row fades back, so what's on the page stands out. */
        private void showState(@NonNull Holder h, boolean shown, boolean animate) {
            h.row.state.setText(shown ? R.string.mepage_shown : R.string.mepage_hidden);
            float a = shown ? 1f : 0.45f;
            if (animate) {
                h.row.tile.animate().alpha(a).setDuration(180).start();
                h.row.texts.animate().alpha(a).setDuration(180).start();
            } else {
                h.row.tile.setAlpha(a);
                h.row.texts.setAlpha(a);
            }
        }

        @Override
        public int getItemCount() {
            return meOrder.size();
        }
    }

    // ── Appearance: paper + text tone ─────────────────────────────────────

    /**
     * Paper: bright → charcoal. Text: Auto (dark or light, whichever reads best on that paper)
     * or a fixed tone dark ink → light cream. The little note previews both.
     */
    private void setUpPaperTone() {
        b.paperTone.setValue(Math.round(in.mohammad.ramiz.confess.ui.components.PaperTone.get(this) / 5f) * 5f);
        int text = in.mohammad.ramiz.confess.ui.components.PaperTone.text(this);
        b.textAuto.setChecked(text == in.mohammad.ramiz.confess.ui.components.PaperTone.AUTO);
        b.textTone.setValue(text == in.mohammad.ramiz.confess.ui.components.PaperTone.AUTO ? 0f : Math.round(text / 5f) * 5f);
        b.textTone.setEnabled(text != in.mohammad.ramiz.confess.ui.components.PaperTone.AUTO);
        previewTone();
        b.paperTone.addOnChangeListener((slider, value, fromUser) -> {
            if (!fromUser) return;
            in.mohammad.ramiz.confess.ui.components.PaperTone.set(this, Math.round(value));
            previewTone();
            in.mohammad.ramiz.confess.core.Haptics.tick(this);
        });
        b.textTone.addOnChangeListener((slider, value, fromUser) -> {
            if (!fromUser) return;
            in.mohammad.ramiz.confess.ui.components.PaperTone.setText(this, Math.round(value));
            previewTone();
            in.mohammad.ramiz.confess.core.Haptics.tick(this);
        });
        b.textAuto.setOnCheckedChangeListener((v, auto) -> {
            if (auto) {
                in.mohammad.ramiz.confess.ui.components.PaperTone.setText(this, in.mohammad.ramiz.confess.ui.components.PaperTone.AUTO);
            } else {
                // Start the manual slider where Auto was, so nothing jumps.
                int now = in.mohammad.ramiz.confess.ui.components.PaperTone.ink(this) == androidx.core.content.ContextCompat.getColor(this, R.color.paper_ink) ? 0 : 100;
                b.textTone.setValue(now);
                in.mohammad.ramiz.confess.ui.components.PaperTone.setText(this, now);
            }
            b.textTone.setEnabled(!auto);
            previewTone();
        });
    }

    // ── Appearance: confession text ───────────────────────────────────────

    /** Size · spacing · font for confession cards (the reader's settings that fit a card). */
    private void setUpCardText() {
        b.cardSpacing.check(cardSpacingId(in.mohammad.ramiz.confess.ui.feed.CardText.spacing(this)));
        b.cardFont.select(in.mohammad.ramiz.confess.ui.feed.CardText.font(this), false);
        previewCardText();
        b.cardSmaller.setOnClickListener(v -> {
            in.mohammad.ramiz.confess.ui.feed.CardText.setSize(this, in.mohammad.ramiz.confess.ui.feed.CardText.size(this) - 1);
            Haptics.tick(this);
            previewCardText();
        });
        b.cardBigger.setOnClickListener(v -> {
            in.mohammad.ramiz.confess.ui.feed.CardText.setSize(this, in.mohammad.ramiz.confess.ui.feed.CardText.size(this) + 1);
            Haptics.tick(this);
            previewCardText();
        });
        b.cardSpacing.addOnButtonCheckedListener((g, id, checked) -> {
            if (!checked) return;
            int sp = id == b.cardSpacingCompact.getId() ? in.mohammad.ramiz.confess.ui.feed.CardText.COMPACT
                    : id == b.cardSpacingAiry.getId() ? in.mohammad.ramiz.confess.ui.feed.CardText.AIRY
                    : in.mohammad.ramiz.confess.ui.feed.CardText.NORMAL;
            if (sp == in.mohammad.ramiz.confess.ui.feed.CardText.spacing(this)) return;
            in.mohammad.ramiz.confess.ui.feed.CardText.setSpacing(this, sp);
            Haptics.tick(this);
            previewCardText();
        });
        b.cardFont.setListener(f -> {
            in.mohammad.ramiz.confess.ui.feed.CardText.setFont(this, f);
            previewCardText();
        });
    }

    private int cardSpacingId(int spacing) {
        return spacing == in.mohammad.ramiz.confess.ui.feed.CardText.COMPACT ? b.cardSpacingCompact.getId()
                : spacing == in.mohammad.ramiz.confess.ui.feed.CardText.AIRY ? b.cardSpacingAiry.getId()
                : b.cardSpacingNormal.getId();
    }

    /** The sample card: size, spacing and font as chosen, in the chosen paper and text tone. */
    private void previewCardText() {
        int size = in.mohammad.ramiz.confess.ui.feed.CardText.size(this);
        b.cardSize.setText(String.valueOf(size));
        b.cardSmaller.setEnabled(size > in.mohammad.ramiz.confess.ui.feed.CardText.MIN_SIZE);
        b.cardBigger.setEnabled(size < in.mohammad.ramiz.confess.ui.feed.CardText.MAX_SIZE);
        android.transition.TransitionManager.beginDelayedTransition((ViewGroup) b.cardPreview.getParent(),
                new android.transition.ChangeBounds().setDuration(160));
        in.mohammad.ramiz.confess.ui.feed.CardText.apply(b.cardPreview, false);
        b.cardPreview.setBackgroundTintList(android.content.res.ColorStateList.valueOf(in.mohammad.ramiz.confess.ui.components.PaperTone.paper(this)));
        b.cardPreview.setTextColor(in.mohammad.ramiz.confess.ui.components.PaperTone.ink(this));
    }

    // ── Appearance: bursts ────────────────────────────────────────────────

    /** Slider · Stack · One by one — and the animated chooser. */
    private void setUpBursts() {
        showBurstMode();
        b.burstMode.addOnButtonCheckedListener((g, id, checked) -> {
            if (!checked) return;
            int m = id == b.burstStack.getId() ? in.mohammad.ramiz.confess.ui.feed.Bursts.STACK
                    : id == b.burstSeparate.getId() ? in.mohammad.ramiz.confess.ui.feed.Bursts.SEPARATE
                    : in.mohammad.ramiz.confess.ui.feed.Bursts.SLIDER;
            if (m == in.mohammad.ramiz.confess.ui.feed.Bursts.mode(this) && in.mohammad.ramiz.confess.ui.feed.Bursts.asked(this)) return;
            in.mohammad.ramiz.confess.ui.feed.Bursts.setMode(this, m);
            in.mohammad.ramiz.confess.core.Haptics.tick(this);
        });
        b.burstHow.setOnClickListener(v -> in.mohammad.ramiz.confess.ui.feed.BurstChooser.show(this, m -> showBurstMode()));
    }

    private void showBurstMode() {
        int m = in.mohammad.ramiz.confess.ui.feed.Bursts.mode(this);
        b.burstMode.check(m == in.mohammad.ramiz.confess.ui.feed.Bursts.STACK ? b.burstStack.getId()
                : m == in.mohammad.ramiz.confess.ui.feed.Bursts.SEPARATE ? b.burstSeparate.getId() : b.burstSlider.getId());
    }

    private void previewTone() {
        if (b.cardPreview != null) {
            b.cardPreview.setBackgroundTintList(android.content.res.ColorStateList.valueOf(in.mohammad.ramiz.confess.ui.components.PaperTone.paper(this)));
            b.cardPreview.setTextColor(in.mohammad.ramiz.confess.ui.components.PaperTone.ink(this));
        }
        b.tonePreview.setBackgroundTintList(android.content.res.ColorStateList.valueOf(in.mohammad.ramiz.confess.ui.components.PaperTone.paper(this)));
        b.tonePreview.setTextColor(in.mohammad.ramiz.confess.ui.components.PaperTone.ink(this));
    }
}
