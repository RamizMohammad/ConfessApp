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
import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Haptics;
import in.mohammad.ramiz.confess.databinding.ActivitySettingsNavbarBinding;
import in.mohammad.ramiz.confess.databinding.ItemNavTabBinding;
import in.mohammad.ramiz.confess.ui.base.BaseActivity;
import in.mohammad.ramiz.confess.ui.home.NavBar;
import in.mohammad.ramiz.confess.ui.util.EdgeInsets;
import in.mohammad.ramiz.confess.ui.util.Motion;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Settings → Bottom bar (its own screen; it used to be a section of Appearance): the four tabs'
 * order around the Confess button, floating / docked, glass / solid with a transparency slider,
 * labels and animated icons — all shown live on the real bar over a sample of the feed. Home picks
 * the changes up when it resumes.
 */
public class NavBarSettingsActivity extends BaseActivity {

    private ActivitySettingsNavbarBinding b;

    private final List<String> navOrder = new ArrayList<>();
    private NavAdapter navAdapter;
    private ItemTouchHelper navDrag;
    /** The tab lit up in the preview. */
    private String previewTab = NavBar.FEED;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        b = ActivitySettingsNavbarBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());
        EdgeInsets.padTop(b.topBar);
        EdgeInsets.padBottom(b.scroll, false);
        b.back.setOnClickListener(v -> getOnBackPressedDispatcher().onBackPressed());
        setUpNavBar();
    }

    // ── Tabs: order, labels, animation ────────────────────────────────────────────

    private void setUpNavBar() {
        navOrder.clear();
        navOrder.addAll(NavBar.order(this));
        navAdapter = new NavAdapter();
        b.navOrder.setLayoutManager(new LinearLayoutManager(this));
        b.navOrder.setAdapter(navAdapter);
        navDrag = new ItemTouchHelper(new NavDrag());
        navDrag.attachToRecyclerView(b.navOrder);

        // Preview: the real bar. Tapping a tab there shows how switching looks.
        for (String key : NavBar.ALL_TABS) {
            NavBar.tab(b.navPreview, key).setOnClickListener(v -> {
                Haptics.tick(this);
                previewTab = key;                                  // every tab is a page now
                NavBar.render(this, b.navPreview, previewTab, true);
            });
        }
        b.navPreview.compose.setClickable(false);
        b.navPreview.compose.setFocusable(false);
        b.navPreview.compose.setImportantForAccessibility(android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        refreshNavPreview();

        b.navReset.setOnClickListener(v -> {
            navOrder.clear();
            navOrder.addAll(NavBar.defaultOrder());
            picked.clear();
            pendingDrop = null;
            syncTabChoice(true);
            NavBar.setOrder(this, navOrder);
            navAdapter.notifyDataSetChanged();
            refreshNavPreview();
            Haptics.tick(this);
        });

        int labels = NavBar.labels(this);
        b.navLabels.check(labels == NavBar.LABELS_SELECTED ? b.navLabelsSelected.getId()
                : labels == NavBar.LABELS_NEVER ? b.navLabelsNever.getId() : b.navLabelsAlways.getId());
        b.navLabels.addOnButtonCheckedListener((g, id, checked) -> {
            if (!checked) return;
            int m = id == b.navLabelsSelected.getId() ? NavBar.LABELS_SELECTED
                    : id == b.navLabelsNever.getId() ? NavBar.LABELS_NEVER : NavBar.LABELS_ALWAYS;
            if (m == NavBar.labels(this)) return;
            NavBar.setLabels(this, m);
            Haptics.tick(this);
            android.transition.TransitionManager.beginDelayedTransition((ViewGroup) b.navPreview.getRoot());
            NavBar.render(this, b.navPreview, previewTab, false);
        });

        b.navAnimate.setChecked(NavBar.animationsOn(this));
        b.navAnimate.setOnCheckedChangeListener((v, on) -> {
            NavBar.setAnimationsOn(this, on);
            Haptics.tick(this);
            NavBar.render(this, b.navPreview, previewTab, true);    // shows the change straight away
        });

        setUpNavLook();
        setUpTabChoice();
    }

    // ── Which tabs are in the bar ─────────────────────────────────────────

    /** The extras in the bar, oldest pick first: a third pick replaces the oldest (unless one was unticked). */
    private final List<String> picked = new ArrayList<>();
    /** An extra the reader unticked: the next pick takes its place. */
    private String pendingDrop;

    private static final List<String> EXTRAS =
            java.util.Arrays.asList(NavBar.MESSAGES, NavBar.BOOKS, NavBar.LETTY);

    private void setUpTabChoice() {
        // Without Letty there are exactly two extras, so both are always in: nothing to choose.
        b.navTabsBox.setVisibility(NavBar.lettyAvailable() ? android.view.View.VISIBLE : android.view.View.GONE);
        if (!NavBar.lettyAvailable()) return;
        b.navTabMessages.setOnClickListener(v -> onTabTapped(NavBar.MESSAGES));
        b.navTabBooks.setOnClickListener(v -> onTabTapped(NavBar.BOOKS));
        b.navTabLetty.setOnClickListener(v -> onTabTapped(NavBar.LETTY));
        syncTabChoice(false);
    }

    /**
     * The bar always has four tabs, so two of the three extras are always picked:
     *   tap a picked one   → it's let go (its pill fades) but stays in the bar until another is picked
     *   tap it again       → kept after all
     *   tap the third one  → takes the place of the one let go, or else of the oldest pick
     */
    private void onTabTapped(String key) {
        Haptics.tick(this);
        if (navOrder.contains(key)) {
            pendingDrop = key.equals(pendingDrop) ? null : key;
            syncTabChoice(true);
            return;
        }
        String drop = pendingDrop != null && navOrder.contains(pendingDrop) ? pendingDrop : oldestPick();
        pendingDrop = null;
        if (drop == null) { syncTabChoice(true); return; }
        navOrder.set(navOrder.indexOf(drop), key);               // the new tab takes the dropped one's place
        picked.remove(drop);
        picked.add(key);
        NavBar.setOrder(this, navOrder);
        if (drop.equals(previewTab)) previewTab = NavBar.FEED;
        navAdapter.notifyDataSetChanged();
        refreshNavPreview();
        syncTabChoice(true);
    }

    private String oldestPick() {
        for (String k : new ArrayList<>(picked)) if (navOrder.contains(k)) return k;
        for (String k : navOrder) if (EXTRAS.contains(k)) return k;
        return null;
    }

    /** Pills = what's really in the bar (minus one being let go); the Books note only while Books is out of it. */
    private void syncTabChoice(boolean animate) {
        if (picked.isEmpty()) for (String k : navOrder) if (EXTRAS.contains(k)) picked.add(k);
        List<android.view.View> on = new ArrayList<>();
        if (navOrder.contains(NavBar.MESSAGES) && !NavBar.MESSAGES.equals(pendingDrop)) on.add(b.navTabMessages);
        if (navOrder.contains(NavBar.BOOKS) && !NavBar.BOOKS.equals(pendingDrop)) on.add(b.navTabBooks);
        if (navOrder.contains(NavBar.LETTY) && !NavBar.LETTY.equals(pendingDrop)) on.add(b.navTabLetty);
        b.navTabs.setPicked(on, animate);
        b.navTabsBooksNote.setVisibility(navOrder.contains(NavBar.BOOKS)
                ? android.view.View.GONE : android.view.View.VISIBLE);
    }

    /** Floating / docked · glass / solid · glass transparency — all shown live on the preview. */
    private void setUpNavLook() {
        b.navPreview.glass.setBlurSource(b.navPreviewBackdrop);   // the sample feed, blurred

        b.navStyle.check(NavBar.floating(this) ? b.navStyleFloating.getId() : b.navStyleAttached.getId());
        b.navStyle.addOnButtonCheckedListener((g, id, checked) -> {
            if (!checked) return;
            int style = id == b.navStyleAttached.getId() ? NavBar.STYLE_ATTACHED : NavBar.STYLE_FLOATING;
            if (style == NavBar.style(this)) return;
            NavBar.setStyle(this, style);
            Haptics.tick(this);
            refreshNavLook(true);
        });

        b.navMaterial.check(NavBar.material(this) == NavBar.MATERIAL_SOLID
                ? b.navMaterialSolid.getId() : b.navMaterialGlass.getId());
        b.navMaterial.addOnButtonCheckedListener((g, id, checked) -> {
            if (!checked) return;
            int m = id == b.navMaterialSolid.getId() ? NavBar.MATERIAL_SOLID : NavBar.MATERIAL_GLASS;
            if (m == NavBar.material(this)) return;
            NavBar.setMaterial(this, m);
            Haptics.tick(this);
            refreshNavLook(true);
        });

        b.navGlass.setValueFrom(NavBar.GLASS_MIN);
        b.navGlass.setValueTo(NavBar.GLASS_MAX);
        b.navGlass.setValue(NavBar.glassOpacity(this));
        b.navGlass.addOnChangeListener((slider, value, fromUser) -> {
            if (!fromUser) return;
            Haptics.tick(this);                                    // a tick per 5 % step, like the other controls
            NavBar.setGlassOpacity(this, Math.round(value));
            NavBar.applyLook(this, b.navPreview);                 // live while dragging
        });

        refreshNavLook(false);
    }

    private void refreshNavLook(boolean animate) {
        boolean pill = NavBar.floating(this);
        boolean glass = NavBar.material(this) == NavBar.MATERIAL_GLASS;
        if (animate && NavBar.animate(this)) {
            android.transition.TransitionManager.beginDelayedTransition((ViewGroup) b.navPreviewFrame.getParent(),
                    new android.transition.AutoTransition().setDuration(Motion.SMALL));
        }
        NavBar.applyLook(this, b.navPreview);
        b.navGlassBox.setVisibility(glass ? android.view.View.VISIBLE : android.view.View.GONE);

        float dp = getResources().getDisplayMetrics().density;
        android.widget.FrameLayout.LayoutParams lp =
                (android.widget.FrameLayout.LayoutParams) b.navPreview.getRoot().getLayoutParams();
        int m = pill ? Math.round(12 * dp) : 0;
        lp.leftMargin = m;
        lp.rightMargin = m;
        lp.bottomMargin = m;
        b.navPreview.getRoot().setLayoutParams(lp);
        b.navPreview.getRoot().post(() -> NavBar.placeIndicator(b.navPreview, previewTab, false));   // tabs moved
    }

    private void refreshNavPreview() {
        NavBar.arrange(b.navPreview, navOrder);
        NavBar.render(this, b.navPreview, previewTab, false);
    }

    /** Drag up/down; the list is the order, two left of Confess then two right. */
    private final class NavDrag extends ItemTouchHelper.Callback {

        @Override
        public int getMovementFlags(@NonNull RecyclerView rv, @NonNull RecyclerView.ViewHolder vh) {
            return makeMovementFlags(ItemTouchHelper.UP | ItemTouchHelper.DOWN, 0);
        }

        @Override
        public boolean isLongPressDragEnabled() {
            return true;                                  // hold the row, or touch the grip
        }

        @Override
        public boolean onMove(@NonNull RecyclerView rv, @NonNull RecyclerView.ViewHolder from, @NonNull RecyclerView.ViewHolder to) {
            int a = from.getBindingAdapterPosition(), z = to.getBindingAdapterPosition();
            if (a < 0 || z < 0) return false;
            Collections.swap(navOrder, a, z);
            navAdapter.notifyItemMoved(a, z);
            refreshNavPreview();                          // the preview follows the drag
            Haptics.tick(NavBarSettingsActivity.this);
            return true;
        }

        @Override
        public void onSwiped(@NonNull RecyclerView.ViewHolder vh, int direction) { }

        @Override
        public void onSelectedChanged(@Nullable RecyclerView.ViewHolder vh, int state) {
            super.onSelectedChanged(vh, state);
            if (state == ItemTouchHelper.ACTION_STATE_DRAG && vh != null) {
                vh.itemView.setAlpha(0.92f);
                vh.itemView.setTranslationZ(12f);
            }
        }

        @SuppressLint("NotifyDataSetChanged")
        @Override
        public void clearView(@NonNull RecyclerView rv, @NonNull RecyclerView.ViewHolder vh) {
            super.clearView(rv, vh);
            vh.itemView.setAlpha(1f);
            vh.itemView.setTranslationZ(0f);
            NavBar.setOrder(NavBarSettingsActivity.this, navOrder);
            rv.post(navAdapter::notifyDataSetChanged);    // "Left / Right of Confess" lines
        }
    }

    private final class NavAdapter extends RecyclerView.Adapter<NavAdapter.Holder> {

        final class Holder extends RecyclerView.ViewHolder {
            final ItemNavTabBinding row;

            Holder(ItemNavTabBinding row) {
                super(row.getRoot());
                this.row = row;
            }
        }

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new Holder(ItemNavTabBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false));
        }

        @SuppressLint("ClickableViewAccessibility")
        @Override
        public void onBindViewHolder(@NonNull Holder h, int position) {
            String key = navOrder.get(position);
            String name = getString(NavBar.name(key));
            h.row.icon.setImageResource(NavBar.icon(key));
            h.row.name.setText(name);
            h.row.side.setText(position < 2 ? R.string.navbar_left : R.string.navbar_right);
            h.row.grip.setContentDescription(getString(R.string.cd_drag_tab, name));
            h.row.grip.setOnTouchListener((v, ev) -> {
                if (ev.getActionMasked() == MotionEvent.ACTION_DOWN) navDrag.startDrag(h);
                return false;
            });
        }

        @Override
        public int getItemCount() {
            return navOrder.size();
        }
    }
}
