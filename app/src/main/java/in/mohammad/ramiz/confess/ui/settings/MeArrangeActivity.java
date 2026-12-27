package in.mohammad.ramiz.confess.ui.settings;

import android.annotation.SuppressLint;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.view.OneShotPreDrawListener;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Haptics;
import in.mohammad.ramiz.confess.databinding.ActivityMeArrangeBinding;
import in.mohammad.ramiz.confess.databinding.ItemMeSectionBinding;
import in.mohammad.ramiz.confess.databinding.ItemMeSectionPairBinding;
import in.mohammad.ramiz.confess.ui.base.BaseActivity;
import in.mohammad.ramiz.confess.ui.me.MePage;
import in.mohammad.ramiz.confess.ui.util.EdgeInsets;
import in.mohammad.ramiz.confess.ui.util.Motion;

/**
 * Me, "Arrange this page" (or hold a part of it): the page folded into one short list. Hold a part to move
 * it; the eye takes it off the page. Everything is saved right away, Done only goes back.
 */
public class MeArrangeActivity extends BaseActivity {

    private ActivityMeArrangeBinding b;
    private final List<String> meOrder = new ArrayList<>();
    private MeAdapter meAdapter;
    private ItemTouchHelper meDrag;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        b = ActivityMeArrangeBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());
        EdgeInsets.padTop(b.topBar);
        EdgeInsets.padBottom(b.scroll, false);
        b.done.setOnClickListener(v -> getOnBackPressedDispatcher().onBackPressed());
        setUpMePage();
        if (savedInstanceState == null) fold();
    }

    /** The parts come together from where they stood further apart. */
    private void fold() {
        if (!Motion.enabled()) return;
        float dp = getResources().getDisplayMetrics().density;
        OneShotPreDrawListener.add(b.meOrder, () -> {
            for (int i = 0; i < b.meOrder.getChildCount(); i++) {
                View v = b.meOrder.getChildAt(i);
                v.setTranslationY((18 + 30 * i) * dp);
                v.animate().translationY(0f).setDuration(320).setInterpolator(Motion.ARRIVE).start();
            }
        });
    }

    private void setUpMePage() {
        meOrder.clear();
        meOrder.addAll(MePage.sections(this));
        meAdapter = new MeAdapter();
        b.meOrder.setLayoutManager(new LinearLayoutManager(this));
        b.meOrder.setAdapter(meAdapter);
        meDrag = new ItemTouchHelper(new MeDrag());
        meDrag.attachToRecyclerView(b.meOrder);
        b.meReset.setOnClickListener(v -> {
            MePage.reset(this);
            meOrder.clear();
            meOrder.addAll(MePage.sections(this));
            meAdapter.notifyDataSetChanged();
            Haptics.tick(this);
        });
    }

    private static void paint(@NonNull View row, int drawable) {
        row.setBackgroundResource(drawable);
        in.mohammad.ramiz.confess.ui.theme.Recolor.drawable(row.getBackground().mutate());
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
            meOrder.add(z, meOrder.remove(a));
            meAdapter.notifyItemMoved(a, z);
            Haptics.tick(MeArrangeActivity.this);
            return true;
        }

        @Override
        public void onSwiped(@NonNull RecyclerView.ViewHolder vh, int direction) { }

        @Override
        public void onSelectedChanged(@Nullable RecyclerView.ViewHolder vh, int state) {
            super.onSelectedChanged(vh, state);
            if (state == ItemTouchHelper.ACTION_STATE_DRAG && vh != null) {
                vh.itemView.setTranslationZ(12f);
                paint(vh.itemView, R.drawable.bg_me_row_lift);
                vh.itemView.animate().scaleX(1.03f).scaleY(1.03f).setDuration(160).start();
                Haptics.click(MeArrangeActivity.this);
            }
        }

        @Override
        public void clearView(@NonNull RecyclerView rv, @NonNull RecyclerView.ViewHolder vh) {
            super.clearView(rv, vh);
            vh.itemView.setTranslationZ(0f);
            paint(vh.itemView, R.drawable.bg_me_row);
            vh.itemView.animate().scaleX(1f).scaleY(1f).setDuration(160).start();
            MePage.setSections(MeArrangeActivity.this, meOrder);
        }
    }

    private final class MeAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

        private static final int ONE = 0, PAIR = 1;

        final class Holder extends RecyclerView.ViewHolder {
            final ItemMeSectionBinding row;

            Holder(ItemMeSectionBinding row) {
                super(row.getRoot());
                this.row = row;
            }
        }

        /** The map and the graph: one card on Me, so one row to move, with an eye each. */
        final class PairHolder extends RecyclerView.ViewHolder {
            final ItemMeSectionPairBinding pair;

            PairHolder(ItemMeSectionPairBinding pair) {
                super(pair.getRoot());
                this.pair = pair;
                for (ItemMeSectionBinding row : new ItemMeSectionBinding[]{pair.first, pair.second}) {
                    row.getRoot().setBackground(null);
                    ((ViewGroup.MarginLayoutParams) row.getRoot().getLayoutParams()).bottomMargin = 0;
                    row.grip.setVisibility(View.GONE);
                    row.getRoot().setPaddingRelative(row.getRoot().getPaddingStart(), 0, 0, 0);
                }
            }
        }

        @Override
        public int getItemViewType(int position) {
            return MePage.CITY.equals(meOrder.get(position)) ? PAIR : ONE;
        }

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            LayoutInflater inf = LayoutInflater.from(parent.getContext());
            return viewType == PAIR ? new PairHolder(ItemMeSectionPairBinding.inflate(inf, parent, false))
                    : new Holder(ItemMeSectionBinding.inflate(inf, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder h, int position) {
            if (h instanceof PairHolder) {
                ItemMeSectionPairBinding p = ((PairHolder) h).pair;
                bind(p.first, MePage.MAP);
                bind(p.second, MePage.GRAPH);
                grip(h, p.dragBoth, getString(R.string.mepage_city));
            } else {
                ItemMeSectionBinding row = ((Holder) h).row;
                String key = meOrder.get(position);
                bind(row, key);
                grip(h, row.grip, getString(MePage.name(key)));
            }
        }

        private void bind(@NonNull ItemMeSectionBinding row, @NonNull String key) {
            String name = getString(MePage.name(key));
            row.icon.setImageResource(MePage.icon(key));
            row.name.setText(name);
            look(row, name, MePage.partShown(MeArrangeActivity.this, key), false);
            row.shown.setOnClickListener(v -> {
                boolean on = !MePage.partShown(MeArrangeActivity.this, key);
                MePage.setPartShown(MeArrangeActivity.this, key, on);
                Haptics.tick(MeArrangeActivity.this);
                look(row, name, on, true);
            });
        }

        @SuppressLint("ClickableViewAccessibility")
        private void grip(@NonNull RecyclerView.ViewHolder h, @NonNull View grip, @NonNull String name) {
            grip.setContentDescription(getString(R.string.cd_drag_tab, name));
            grip.setOnTouchListener((v, ev) -> {
                if (ev.getActionMasked() == MotionEvent.ACTION_DOWN) meDrag.startDrag(h);
                return false;
            });
        }

        /** A part that is off the page fades back, so what's on it stands out. */
        private void look(@NonNull ItemMeSectionBinding row, @NonNull String name, boolean shown, boolean smooth) {
            row.shown.setImageResource(shown ? R.drawable.ic_eye : R.drawable.ic_eye_off);
            row.shown.setContentDescription(getString(shown ? R.string.cd_me_hide : R.string.cd_me_show, name));
            for (View v : new View[]{row.icon, row.name}) {
                v.animate().cancel();
                if (smooth) v.animate().alpha(shown ? 1f : .42f).setDuration(180).start();
                else v.setAlpha(shown ? 1f : .42f);
            }
        }

        @Override
        public int getItemCount() {
            return meOrder.size();
        }
    }
}
