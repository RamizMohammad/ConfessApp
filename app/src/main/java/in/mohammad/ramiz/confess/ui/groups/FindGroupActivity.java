package in.mohammad.ramiz.confess.ui.groups;

import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.google.android.material.snackbar.Snackbar;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Haptics;
import in.mohammad.ramiz.confess.data.api.ApiCallback;
import in.mohammad.ramiz.confess.data.api.ApiException;
import in.mohammad.ramiz.confess.data.model.Groups;
import in.mohammad.ramiz.confess.data.repo.GroupsRepository;
import in.mohammad.ramiz.confess.databinding.ActivityGroupFindBinding;
import in.mohammad.ramiz.confess.ui.base.BaseActivity;
import in.mohammad.ramiz.confess.ui.components.Note;
import in.mohammad.ramiz.confess.ui.nav.Nav;
import in.mohammad.ramiz.confess.ui.util.EdgeInsets;
import in.mohammad.ramiz.confess.ui.util.Motion;

/**
 * The groups anyone may come in to: fires in the valley. The one with the light around it is on the plate below; "any of
 * them" sends the light from fire to fire until it stays.
 */
public class FindGroupActivity extends BaseActivity {

    private static final String[] MOODS = {null, "vent", "advice", "listen", "happy", "heartbreak"};

    private ActivityGroupFindBinding b;
    private final GroupsRepository repo = new GroupsRepository();
    private List<Groups.Card> all = new ArrayList<>();
    @Nullable private Groups.Card now;
    @Nullable private String mood;
    private boolean moving;
    private int asked;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        b = ActivityGroupFindBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());
        EdgeInsets.padTop(b.topBar);
        EdgeInsets.padBottom(b.bottom, false);
        b.back.setOnClickListener(v -> getOnBackPressedDispatcher().onBackPressed());
        chips();
        b.valley.onPicked((g, last) -> {
            moving = !last;
            show(g, last);
        });
        b.in.setOnClickListener(v -> {
            if (all.isEmpty()) Nav.groupStart(this);
            else if (now != null && !moving) ComeIn.ask(this, now, null);
        });
        b.any.setOnClickListener(v -> any());
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (all.isEmpty() || now != null && now.inside) load();
    }

    private void chips() {
        float dp = getResources().getDisplayMetrics().density;
        for (String key : MOODS) {
            TextView t = new TextView(this);
            t.setTextAppearance(R.style.TextAppearance_Confess_Label);
            t.setTextSize(15);
            t.setText(key == null ? R.string.group_every_fire : GroupUi.mood(key));
            t.setGravity(Gravity.CENTER);
            t.setBackgroundResource(R.drawable.bg_group_chip);
            t.setPadding(Math.round(16 * dp), 0, Math.round(16 * dp), 0);
            t.setOnClickListener(v -> {
                if (key == null ? mood == null : key.equals(mood)) return;
                Haptics.tick(this);
                mood = key;
                mark();
                load();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, Math.round(44 * dp));
            if (key != null) lp.setMarginStart(Math.round(8 * dp));
            b.moods.addView(t, lp);
        }
        mark();
    }

    private void mark() {
        for (int i = 0; i < MOODS.length; i++) {
            TextView t = (TextView) b.moods.getChildAt(i);
            boolean on = MOODS[i] == null ? mood == null : MOODS[i].equals(mood);
            t.setSelected(on);
            t.setTextColor(ContextCompat.getColor(this, on ? R.color.paper_ink : R.color.text_primary));
        }
    }

    private void load() {
        int mine = ++asked;
        if (all.isEmpty()) b.loading.setVisibility(View.VISIBLE);
        repo.find(mood, new ApiCallback<Groups.Cards>() {
            @Override public void onSuccess(Groups.Cards c) {
                if (mine != asked || isDestroyed()) return;
                b.loading.setVisibility(View.GONE);
                all = c.groups;
                now = null;
                moving = false;
                b.valley.show(all);
                boolean none = all.isEmpty();
                b.none.setVisibility(none ? View.VISIBLE : View.GONE);
                b.noneTitle.setText(R.string.group_find_none);
                b.noneBody.setVisibility(View.VISIBLE);
                b.plate.setVisibility(none ? View.INVISIBLE : View.VISIBLE);
                b.any.setVisibility(all.size() > 1 ? View.VISIBLE : View.GONE);
                b.in.setText(none ? R.string.group_start_one : R.string.group_come_in);
                b.in.setEnabled(true);
                if (!none) b.valley.pick(all.get(0), false);
            }
            @Override public void onError(ApiException e) {
                if (mine != asked || isDestroyed()) return;
                b.loading.setVisibility(View.GONE);
                if (all.isEmpty()) {
                    b.none.setVisibility(View.VISIBLE);
                    b.noneTitle.setText(R.string.group_find_failed);
                    b.noneBody.setVisibility(View.GONE);
                }
                Note.bad(b.root, GroupUi.wrong(FindGroupActivity.this, e), Snackbar.LENGTH_LONG)
                        .setAction(R.string.action_retry, v -> load()).show();
            }
        });
    }

    private void any() {
        if (moving || all.size() < 2) return;
        Haptics.click(this);
        Groups.Card g;
        Random r = new Random();
        do g = all.get(r.nextInt(all.size())); while (g == now);
        moving = Motion.enabled();
        b.valley.hop(g);
    }

    private void show(@NonNull Groups.Card g, boolean last) {
        now = g;
        b.name.setText(g.name);
        b.line.setText(g.line);
        b.people.setText(GroupUi.people(this, g.people, g.awake, false));
        if (!last) {                                  // only passing by
            Haptics.tick(this);
            b.faces.setAlpha(.25f);
            return;
        }
        GroupUi.faces(b.faces, g.faces, 28, 0xFF1C1A22);
        b.faces.setAlpha(1f);
        if (Motion.enabled()) {
            b.plate.setScaleX(.985f);
            b.plate.setScaleY(.985f);
            b.plate.animate().scaleX(1f).scaleY(1f).setDuration(300).setInterpolator(Motion.SPRING).start();
        }
        b.plate.announceForAccessibility(g.name);
    }
}
