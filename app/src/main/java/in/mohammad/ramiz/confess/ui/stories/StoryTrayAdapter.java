package in.mohammad.ramiz.confess.ui.stories;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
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
 * Unseen → amber ring, or green when an unseen one is for Close friends; all seen → hairline ring.
 * My own live stories always show the coloured ring (green if any is for Close friends).
 */
public final class StoryTrayAdapter extends RecyclerView.Adapter<StoryTrayAdapter.Holder> {

    public interface Listener {
        /** Open the viewer at this group (index into the list given to {@link #submit}). */
        void onOpenStories(int groupIndex);

        void onAddStory();
    }

    private final Listener listener;
    private final List<StoryGroup> groups = new ArrayList<>();
    @Nullable private Me me;
    private boolean meHasStories;

    public StoryTrayAdapter(@NonNull Listener listener) {
        this.listener = listener;
    }

    /** groups as the server sends them (mine, if any, is first). */
    public void submit(@Nullable Me me, @NonNull List<StoryGroup> groups) {
        this.me = me;
        this.groups.clear();
        this.groups.addAll(groups);
        meHasStories = !groups.isEmpty() && groups.get(0).isMe;
        notifyDataSetChanged();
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
        int seen = androidx.core.content.ContextCompat.getColor(h.itemView.getContext(), R.color.text_secondary);
        h.b.label.setTextColor(seen);
        int groupIndex = meHasStories ? position : position - 1;

        if (placeholder) {
            h.b.avatar.setAvatar(me != null ? me.avatar : null);
            h.b.ring.setBackgroundResource(R.drawable.bg_story_ring_seen);
            h.b.label.setText(R.string.story_yours);
            h.b.add.setVisibility(View.VISIBLE);
            h.b.bubble.setOnClickListener(v -> listener.onAddStory());
            h.b.bubble.setContentDescription(h.itemView.getContext().getString(R.string.story_add));
            return;
        }
        StoryGroup g = groups.get(groupIndex);
        h.b.avatar.setAvatar(g.author != null ? g.author.avatar : null);
        h.b.ring.setBackgroundResource(ring(g));
        if (g.hasUnseen && !g.isMe) h.b.label.setTextColor(
                androidx.core.content.ContextCompat.getColor(h.itemView.getContext(), R.color.text_primary));
        h.b.label.setText(g.isMe ? h.itemView.getContext().getString(R.string.story_yours)
                : (g.author != null ? g.author.alias : ""));
        h.b.add.setVisibility(g.isMe ? View.VISIBLE : View.GONE);
        h.b.add.setOnClickListener(g.isMe ? v -> listener.onAddStory() : null);
        h.b.bubble.setOnClickListener(v -> listener.onOpenStories(groupIndex));
        h.b.bubble.setContentDescription(h.itemView.getContext().getString(
                g.hasUnseen ? R.string.story_cd_unseen : R.string.story_cd_seen,
                g.isMe ? h.itemView.getContext().getString(R.string.story_yours) : g.author != null ? g.author.alias : ""));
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
