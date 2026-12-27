package in.mohammad.ramiz.confess.ui.groups;

import android.os.Bundle;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Haptics;
import in.mohammad.ramiz.confess.data.model.Groups;
import in.mohammad.ramiz.confess.data.repo.GroupsRepository;
import in.mohammad.ramiz.confess.databinding.ActivityGroupSitBinding;
import in.mohammad.ramiz.confess.ui.base.BaseActivity;
import in.mohammad.ramiz.confess.ui.nav.Nav;
import in.mohammad.ramiz.confess.ui.util.EdgeInsets;
import in.mohammad.ramiz.confess.ui.util.Motion;

/** I'm in: the faces come up around the fire, mine takes its place in front and the fire looks up. */
public class SitDownActivity extends BaseActivity {

    static final String EXTRA_GROUP = "group";

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        ActivityGroupSitBinding b = ActivityGroupSitBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());
        EdgeInsets.padSystemBars(b.page, false);
        Groups.Whole g = GroupsRepository.known(getIntent().getStringExtra(EXTRA_GROUP));
        if (g == null) {
            finish();
            return;
        }
        Groups.Person me = g.mine();
        b.ring.setMood(g.mood);
        b.ring.show(g.members, g.me);
        b.name.setText(g.name);
        b.people.setText(GroupUi.people(this, g.people, g.awake, false));
        b.youreIn.setText(getString(R.string.group_youre_in, me == null ? "" : me.name));
        b.say.setOnClickListener(v -> {
            Nav.groupChat(this, g.id, true);
            finish();
        });
        if (state != null || !Motion.enabled()) return;
        float up = 16 * getResources().getDisplayMetrics().density;
        b.hello.setAlpha(0f);
        b.hello.setTranslationY(up);
        b.people.setAlpha(0f);
        b.ring.post(() -> b.ring.comeIn(() -> {
            if (isDestroyed()) return;
            Haptics.click(this);
            b.people.animate().alpha(1f).setDuration(300).start();
            b.hello.animate().alpha(1f).translationY(0f).setDuration(420).setInterpolator(Motion.ARRIVE).start();
        }));
    }
}
