package in.mohammad.ramiz.confess.ui.groups;

import android.os.Bundle;
import android.view.View;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Haptics;
import in.mohammad.ramiz.confess.data.api.ApiCallback;
import in.mohammad.ramiz.confess.data.api.ApiException;
import in.mohammad.ramiz.confess.data.model.Groups;
import in.mohammad.ramiz.confess.data.repo.GroupsRepository;
import in.mohammad.ramiz.confess.databinding.ActivityGroupBringBinding;
import in.mohammad.ramiz.confess.databinding.ViewGroupStoryBinding;
import in.mohammad.ramiz.confess.ui.base.BaseActivity;
import in.mohammad.ramiz.confess.ui.components.Say;
import in.mohammad.ramiz.confess.ui.nav.Nav;
import in.mohammad.ramiz.confess.ui.util.EdgeInsets;
import in.mohammad.ramiz.confess.ui.util.Motion;

/**
 * Bring people: WhatsApp, a picture for an Instagram story, the link, or the feed. Right after a group was started the
 * fire comes up first, with my place beside it. Under it, always: whoever gets the link from me knows that I'm in there.
 */
public class BringPeopleActivity extends BaseActivity {

    static final String EXTRA_GROUP = "group", EXTRA_FIRST = "first";

    private ActivityGroupBringBinding b;
    private ViewGroupStoryBinding picture;
    @Nullable private Groups.Whole g;
    private boolean first;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        b = ActivityGroupBringBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());
        EdgeInsets.padTop(b.topBar);
        EdgeInsets.padSystemBars(b.page, false);
        String id = getIntent().getStringExtra(EXTRA_GROUP);
        first = getIntent().getBooleanExtra(EXTRA_FIRST, false);
        g = GroupsRepository.known(id);
        if (id == null || g == null) {
            finish();
            return;
        }
        // Laid out behind everything, never seen: its faces are ready when somebody wants the picture
        picture = ViewGroupStoryBinding.inflate(getLayoutInflater(), b.root, false);
        picture.getRoot().setVisibility(View.INVISIBLE);
        picture.getRoot().setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        b.root.addView(picture.getRoot(), 0);
        GroupShare.picture(picture, g);

        b.head.setText(first ? R.string.group_lit : R.string.group_bring);
        b.back.setVisibility(first ? View.INVISIBLE : View.VISIBLE);
        b.close.setVisibility(first ? View.VISIBLE : View.INVISIBLE);
        b.later.setVisibility(first ? View.VISIBLE : View.GONE);
        b.back.setOnClickListener(v -> finish());
        b.close.setOnClickListener(v -> later());
        b.later.setOnClickListener(v -> later());
        if (first) getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override public void handleOnBackPressed() { later(); }
        });
        b.whatsapp.setOnClickListener(v -> {
            if (g != null) GroupShare.whatsapp(this, g);
        });
        b.instagram.setOnClickListener(v -> {
            if (g != null) GroupShare.instagram(this, picture.getRoot(), g);
        });
        b.copy.setOnClickListener(v -> {
            if (g == null) return;
            Haptics.tick(this);
            GroupShare.copy(this, g);
            Say.ok(this, R.string.group_copied);
        });
        b.tell.setOnClickListener(v -> {
            if (g == null || !g.canTell) return;
            TellFeed.ask(this, g, now -> {
                g = now;
                show();
            });
        });
        b.ring.setMood(g.mood);
        List<Groups.Person> alone = new ArrayList<>();
        if (g.mine() != null) alone.add(g.mine());
        b.ring.show(alone, g.me);
        show();
        if (first && state == null && Motion.enabled()) comeUp();
        new GroupsRepository().one(id, new ApiCallback<Groups.Whole>() {
            @Override public void onSuccess(Groups.Whole now) {
                if (isDestroyed()) return;
                g = now;
                show();
                GroupShare.picture(picture, now);
            }
            @Override public void onError(ApiException e) {
                if (!isDestroyed() && GroupUi.out(e)) {
                    Nav.groupOut(BringPeopleActivity.this);
                    finish();
                }
            }
        });
    }

    private void show() {
        if (g == null) return;
        b.copySub.setText(g.link.replaceFirst("^https?://", ""));
        b.tell.setVisibility(g.keeper ? View.VISIBLE : View.GONE);
        b.tell.setAlpha(g.canTell ? 1f : .6f);
        b.tellSub.setText(!g.canTell ? R.string.group_tell_row_done : g.open ? R.string.group_tell_row : R.string.group_tell_row_opens);
        b.knowsText.setText(g.keeper ? R.string.group_knows_mine : R.string.group_knows);
    }

    private void comeUp() {
        float up = 20 * getResources().getDisplayMetrics().density;
        FireView fire = b.ring.fire();
        fire.setBurns(0f, false);
        b.ring.glow().setAlpha(0f);
        View[] rows = {b.head, b.whatsapp, b.instagram, b.copy, b.tell, b.knows, b.later};
        for (View v : rows) {
            v.setTranslationY(up);
            v.setAlpha(0f);
        }
        b.ring.postDelayed(() -> {
            if (isDestroyed()) return;
            Haptics.click(this);
            fire.setBurns(1f, true);
            b.ring.glow().animate().alpha(1f).setDuration(800).start();
            for (int i = 0; i < rows.length; i++) {
                float whole = rows[i] == b.tell && g != null && !g.canTell ? .6f : 1f;
                rows[i].animate().translationY(0f).alpha(whole).setStartDelay(420 + 50L * i).setDuration(440).setInterpolator(Motion.ARRIVE).start();
            }
        }, 260);
    }

    /** Right after it started: on to the group itself. */
    private void later() {
        if (g != null) Nav.groupChat(this, g.id, false);
        finish();
    }
}
