package in.mohammad.ramiz.confess.ui.stories;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.data.model.Me;
import in.mohammad.ramiz.confess.data.model.StoryGroup;
import in.mohammad.ramiz.confess.data.repo.StoryRepository;
import in.mohammad.ramiz.confess.data.model.Story;
import in.mohammad.ramiz.confess.databinding.ItemStoryBubbleBinding;

/**
 * The tray: "Your story" first (with + to add), then everyone with a live story.
 * On Home each is a lamp on the wire (LampRow, item_story_bubble): something unseen → the lamp is lit,
 * amber, or green when an unseen one is for Close friends; all seen → the lamp is out. My own live
 * stories always shine (green if any is for Close friends).
 */
public final class StoryTrayAdapter extends RecyclerView.Adapter<StoryTrayAdapter.Holder> {

    public interface Listener {
        /** Open the viewer at this group (index into the list given to {@link #submit}). */
        void onOpenStories(int groupIndex, @NonNull View ring);

        void onAddStory();
    }

    private final Listener listener;
    private final List<StoryGroup> groups = new ArrayList<>();
    @Nullable private Me me;
    private boolean meHasStories;
    /** What the lamps' light looks like against the sky behind them. */
    private int light = 0x80FFC470;

    public StoryTrayAdapter(@NonNull Listener listener) {
        this.listener = listener;
    }

    /** The sky changed (another hour, Super dark, my banner's colours): the lamps shine in it. */
    public void setLight(int colour) {
        if (colour == light) return;
        light = colour;
        if (getItemCount() > 0) notifyItemRangeChanged(0, getItemCount());
    }

    /** groups as the server sends them (mine, if any, is first). */
    public void submit(@Nullable Me me, @NonNull List<StoryGroup> groups) {
        List<String> before = people();
        this.me = me;
        this.groups.clear();
        this.groups.addAll(groups);
        meHasStories = !groups.isEmpty() && groups.get(0).isMe;
        List<String> now = people();
        if (before.size() < 2) {                                  // the first fill
            notifyDataSetChanged();
            return;
        }
        // Someone I've just watched slides to their new place instead of jumping there
        DiffUtil.calculateDiff(new DiffUtil.Callback() {
            @Override public int getOldListSize() { return before.size(); }
            @Override public int getNewListSize() { return now.size(); }
            @Override public boolean areItemsTheSame(int o, int n) { return before.get(o).equals(now.get(n)); }
            @Override public boolean areContentsTheSame(int o, int n) { return false; }   // rings and places change: bind all
        }).dispatchUpdatesTo(this);
    }

    /** Who is on each place, in order; "" = me. */
    @NonNull
    private List<String> people() {
        List<String> out = new ArrayList<>(groups.size() + 1);
        if (!meHasStories) out.add("");
        for (StoryGroup g : groups) out.add(g.isMe ? "" : g.author != null && g.author.alias != null ? g.author.alias : "?");
        return out;
    }

    /** Where this person is in the tray, -1 = not in it. */
    public int positionOf(@Nullable String alias) {
        if (alias == null) return -1;
        for (int i = 0; i < groups.size(); i++) {
            StoryGroup g = groups.get(i);
            if (g.author != null && alias.equals(g.author.alias)) return meHasStories ? i : i + 1;
        }
        return -1;
    }

    /** Their ring, while it's on the list. */
    @Nullable
    public View ringOf(@NonNull RecyclerView list, @Nullable String alias) {
        int at = positionOf(alias);
        RecyclerView.ViewHolder h = at < 0 ? null : list.findViewHolderForAdapterPosition(at);
        return h instanceof Holder ? ((Holder) h).b.ring : null;
    }

    @Override
    public int getItemCount() {
        return groups.size() + (meHasStories ? 0 : 1);           // "Your story" placeholder when I have none
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new Holder(ItemStoryBubbleBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull Holder h, int position) {
        boolean placeholder = !meHasStories && position == 0;
        int groupIndex = meHasStories ? position : position - 1;

        if (placeholder) {
            h.b.avatar.setVisibility(View.GONE);
            h.b.empty.setVisibility(View.VISIBLE);
            h.b.ring.setBackgroundResource(R.drawable.bg_lamp_empty);
            h.b.glow.setVisibility(View.GONE);
            h.b.label.setText(R.string.story_yours);
            h.b.label.setAlpha(1f);
            h.b.add.setVisibility(View.GONE);
            h.b.bubble.setOnClickListener(v -> listener.onAddStory());
            h.b.bubble.setContentDescription(h.itemView.getContext().getString(R.string.story_add));
            return;
        }
        StoryGroup g = groups.get(groupIndex);
        int ring = ring(g);
        boolean lit = ring != R.drawable.bg_story_ring_seen;
        h.b.empty.setVisibility(View.GONE);
        h.b.avatar.setVisibility(View.VISIBLE);
        h.b.avatar.setAvatar(g.author != null ? g.author.avatar : null);
        h.b.avatar.setAlpha(lit ? 1f : 0.58f);
        h.b.ring.setBackgroundResource(ring);
        h.b.glow.setVisibility(lit ? View.VISIBLE : View.GONE);
        if (lit) {
            h.b.glow.setBackground(LampGlow.of(light, ring == R.drawable.bg_story_ring_close,
                    h.b.glow.getLayoutParams().width / 2f));
        }
        h.b.label.setAlpha(lit ? 1f : 0.76f);
        h.b.label.setText(g.isMe ? h.itemView.getContext().getString(R.string.story_yours)
                : (g.author != null ? g.author.alias : ""));
        h.b.add.setVisibility(g.isMe ? View.VISIBLE : View.GONE);
        h.b.add.setOnClickListener(g.isMe ? v -> listener.onAddStory() : null);
        h.b.bubble.setOnClickListener(v -> listener.onOpenStories(groupIndex, h.b.ring));
        h.b.bubble.setContentDescription(h.itemView.getContext().getString(
                g.hasUnseen ? R.string.story_cd_unseen : R.string.story_cd_seen,
                g.isMe ? h.itemView.getContext().getString(R.string.story_yours) : "@" + (g.author != null ? g.author.alias : "")));
    }

    /** Which ring: mine while live → coloured; others → coloured only while something is unseen. */
    private static int ring(@NonNull StoryGroup g) {
        boolean live = g.stories != null && !g.stories.isEmpty();
        if (g.isMe) {
            if (!live) return R.drawable.bg_story_ring_seen;
            return anyClose(g, false) ? R.drawable.bg_story_ring_close : R.drawable.bg_story_ring_unseen;
        }
        if (!g.hasUnseen) return R.drawable.bg_story_ring_seen;
        return anyClose(g, true) ? R.drawable.bg_story_ring_close : R.drawable.bg_story_ring_unseen;
    }

    /** A story for Close friends among them (only the unseen ones, when asked). */
    private static boolean anyClose(@NonNull StoryGroup g, boolean unseenOnly) {
        if (g.stories == null) return false;
        for (Story s : g.stories) {
            if (unseenOnly && s.seen) continue;
            if (StoryRepository.CLOSE.equals(s.audience)) return true;
        }
        return false;
    }

    static final class Holder extends RecyclerView.ViewHolder {
        final ItemStoryBubbleBinding b;

        Holder(ItemStoryBubbleBinding b) {
            super(b.getRoot());
            this.b = b;
        }
    }
}
