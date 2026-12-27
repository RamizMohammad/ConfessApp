package in.mohammad.ramiz.confess.ui.groups;

import android.os.Bundle;

import in.mohammad.ramiz.confess.databinding.ActivityGroupOutBinding;
import in.mohammad.ramiz.confess.ui.base.BaseActivity;
import in.mohammad.ramiz.confess.ui.nav.Nav;
import in.mohammad.ramiz.confess.ui.util.EdgeInsets;
import in.mohammad.ramiz.confess.ui.util.Motion;

/** The group behind a link, a notification or an open chat has ended: its fire goes out. */
public class FireOutActivity extends BaseActivity {

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        ActivityGroupOutBinding b = ActivityGroupOutBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());
        EdgeInsets.padTop(b.topBar);
        EdgeInsets.padBottom(b.page, false);
        b.back.setOnClickListener(v -> getOnBackPressedDispatcher().onBackPressed());
        b.find.setOnClickListener(v -> {
            Nav.groupFind(this);
            finish();
        });
        b.start.setOnClickListener(v -> {
            Nav.groupStart(this);
            finish();
        });
        if (state != null || !Motion.enabled()) b.fire.setBurns(0f, false);
        else b.fire.postDelayed(b.fire::out, 700);
    }
}
