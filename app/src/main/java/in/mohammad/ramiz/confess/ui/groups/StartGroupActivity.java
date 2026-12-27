package in.mohammad.ramiz.confess.ui.groups;

import android.os.Bundle;
import android.text.Html;
import android.view.View;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Haptics;
import in.mohammad.ramiz.confess.data.api.ApiCallback;
import in.mohammad.ramiz.confess.data.api.ApiException;
import in.mohammad.ramiz.confess.data.model.Groups;
import in.mohammad.ramiz.confess.data.repo.GroupsRepository;
import in.mohammad.ramiz.confess.databinding.ActivityGroupStartBinding;
import in.mohammad.ramiz.confess.ui.base.BaseActivity;
import in.mohammad.ramiz.confess.ui.components.Say;
import in.mohammad.ramiz.confess.ui.nav.Nav;
import in.mohammad.ramiz.confess.ui.util.EdgeInsets;
import in.mohammad.ramiz.confess.ui.util.Motion;
import in.mohammad.ramiz.confess.ui.util.SimpleTextWatcher;

/**
 * Starting a group. The fire lights while the name is written and takes the colour of what it's for. Before it starts it
 * is said plainly: friends who come through the link will know whose group it is, so another name is the usual choice.
 */
public class StartGroupActivity extends BaseActivity {

    private static final String[] MOODS = {"vent", "advice", "listen", "happy", "heartbreak"};
    private static final String STATE_WHO = "who", STATE_MOOD = "mood", STATE_OPEN = "open";

    private ActivityGroupStartBinding b;
    private View[] moods;
    private MaskRow mask;
    private String mood = "vent";
    private boolean open = true, who, starting;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        b = ActivityGroupStartBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());
        EdgeInsets.padTop(b.topBar);
        EdgeInsets.padBottom(b.page, true);
        if (state != null) {
            mood = state.getString(STATE_MOOD, mood);
            open = state.getBoolean(STATE_OPEN, true);
            who = state.getBoolean(STATE_WHO);
        }
        moods = new View[]{b.moodVent, b.moodAdvice, b.moodListen, b.moodHappy, b.moodHeartbreak};
        FireView[] fires = {b.fireVent, b.fireAdvice, b.fireListen, b.fireHappy, b.fireHeartbreak};
        for (int i = 0; i < MOODS.length; i++) {
            String key = MOODS[i];
            fires[i].setMood(key, false);
            moods[i].setContentDescription(getString(GroupUi.mood(key)));
            moods[i].setOnClickListener(v -> {
                Haptics.tick(this);
                mood = key;
                mood(true);
            });
        }
        b.fire.setBurns(0f, false);
        mood(false);
        b.name.addTextChangedListener(new SimpleTextWatcher(t -> written()));
        b.byLink.setOnClickListener(v -> open(false));
        b.anyone.setOnClickListener(v -> open(true));
        open(open);

        b.friendsText.setText(Html.fromHtml(getString(R.string.group_friends_know), Html.FROM_HTML_MODE_COMPACT));
        b.warnText.setText(getString(R.string.group_own_warn_start, MaskRow.alias()));
        mask = new MaskRow(b.mask, null, this::whoChanged);
        b.byMask.setOnClickListener(v -> own(false));
        b.byName.setOnClickListener(v -> own(true));
        whoChanged();

        b.back.setOnClickListener(v -> getOnBackPressedDispatcher().onBackPressed());
        b.next.setOnClickListener(v -> {
            if (who) start(); else step(true, true);
        });
        getOnBackPressedDispatcher().addCallback(this, back);
        step(who, false);
    }

    @Override
    protected void onPostCreate(Bundle state) {
        super.onPostCreate(state);
        written();                                    // the words come back after a turn or a theme change
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle out) {
        super.onSaveInstanceState(out);
        out.putString(STATE_MOOD, mood);
        out.putBoolean(STATE_OPEN, open);
        out.putBoolean(STATE_WHO, who);
    }

    @NonNull
    private String name() {
        return b.name.getText() == null ? "" : b.name.getText().toString().trim();
    }

    private float burnt = -1f;

    /** A few letters: a small fire. A name: the whole one. */
    private void written() {
        int n = name().length();
        float how = n == 0 ? 0f : n < 5 ? .55f : 1f;
        b.next.setEnabled(who ? !starting && mask != null && mask.ready() : n > 1);
        if (how == burnt) return;
        burnt = how;
        b.fire.setBurns(how, true);
        b.glow.animate().alpha(how).scaleX(.4f + .6f * how).scaleY(.4f + .6f * how).setDuration(Motion.enabled() ? 700 : 0)
                .setInterpolator(Motion.ARRIVE).start();
    }

    private void mood(boolean animate) {
        for (int i = 0; i < MOODS.length; i++) moods[i].setSelected(MOODS[i].equals(mood));
        b.fire.setMood(mood, animate);
        b.glow.setMood(mood, animate);
    }

    private void open(boolean anyone) {
        open = anyone;
        b.byLink.setSelected(!anyone);
        b.anyone.setSelected(anyone);
    }

    private void own(boolean on) {
        if (mask.own() == on) return;
        Haptics.tick(this);
        mask.own(on);
    }

    private void whoChanged() {
        boolean own = mask != null && mask.own();
        b.byMask.setSelected(!own);
        b.byName.setSelected(own);
        b.warn.setVisibility(own ? View.VISIBLE : View.GONE);
        if (who) b.next.setEnabled(!starting && mask != null && mask.ready());
    }

    private final OnBackPressedCallback back = new OnBackPressedCallback(false) {
        @Override public void handleOnBackPressed() {
            if (!starting) step(false, true);
        }
    };

    /** From "what is it" to "who am I in it", and back. */
    private void step(boolean second, boolean animate) {
        who = second;
        back.setEnabled(second);
        b.next.setText(second ? R.string.group_light : R.string.group_next);
        written();
        View comes = second ? b.who : b.what, goes = second ? b.what : b.who;
        if (second) {
            WindowCompat.getInsetsController(getWindow(), b.name).hide(WindowInsetsCompat.Type.ime());
            b.name.clearFocus();
            b.line.clearFocus();
        }
        comes.animate().cancel();
        goes.animate().cancel();
        comes.setVisibility(View.VISIBLE);
        if (!animate || !Motion.enabled()) {
            goes.setVisibility(View.GONE);
            comes.setAlpha(1f);
            comes.setTranslationX(0f);
            b.glow.setTranslationX(0f);
            b.glow.setTranslationY(second ? -260 * getResources().getDisplayMetrics().density : 0f);
            return;
        }
        float side = (second ? 80 : -80) * getResources().getDisplayMetrics().density;
        goes.animate().alpha(0f).translationX(-side).setDuration(180).setInterpolator(Motion.LEAVE).withEndAction(() -> goes.setVisibility(View.GONE)).start();
        comes.setAlpha(0f);
        comes.setTranslationX(side);
        comes.animate().alpha(1f).translationX(0f).setDuration(420).setInterpolator(Motion.ARRIVE).start();
        b.glow.animate().translationY(second ? -260 * getResources().getDisplayMetrics().density : 0f).setDuration(520).setInterpolator(Motion.BACK).start();
    }

    private void start() {
        if (starting) return;
        starting = true;
        b.next.setEnabled(false);
        Groups.Start g = new Groups.Start();
        g.name = name();
        g.line = b.line.getText() == null ? "" : b.line.getText().toString().trim();
        g.mood = mood;
        g.open = open;
        mask.into(g);
        Haptics.click(this);
        new GroupsRepository().start(g, new ApiCallback<Groups.Whole>() {
            @Override public void onSuccess(Groups.Whole now) {
                if (isDestroyed()) return;
                Nav.groupBring(StartGroupActivity.this, now.id, true);
                finish();
            }
            @Override public void onError(ApiException e) {
                starting = false;
                if (isDestroyed()) return;
                b.next.setEnabled(true);
                if (e.is("GROUP_CONTACT") || e.is("CONTENT_FLAGGED")) step(false, true);       // it's in the name or the line
                Say.bad(StartGroupActivity.this, e.is("RATE_LIMITED") ? getString(R.string.group_err_daily) : GroupUi.wrong(StartGroupActivity.this, e));
            }
        });
    }
}
