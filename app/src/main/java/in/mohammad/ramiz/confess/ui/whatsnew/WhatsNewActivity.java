package in.mohammad.ramiz.confess.ui.whatsnew;

import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import java.util.List;

import in.mohammad.ramiz.confess.BuildConfig;
import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Haptics;
import in.mohammad.ramiz.confess.databinding.ActivityWhatsNewBinding;
import in.mohammad.ramiz.confess.ui.base.BaseActivity;
import in.mohammad.ramiz.confess.ui.nav.Nav;
import in.mohammad.ramiz.confess.ui.util.EdgeInsets;

/**
 * What's new in this update: one card per new feature, "Try it" where the feature has a place to
 * go. Opened once after an update (Home), or any time from the side menu / Settings (EXTRA_ALL:
 * the latest releases). Closing it in any way marks this version as seen.
 */
public class WhatsNewActivity extends BaseActivity {

    public static final String EXTRA_ALL = "all";
    /** Something for Home to do once we close ("drawer"); Home takes it on resume. */
    @Nullable public static String pendingAction;

    private ActivityWhatsNewBinding b;

    public static void open(@NonNull Context c, boolean all) {
        c.startActivity(new Intent(c, WhatsNewActivity.class).putExtra(EXTRA_ALL, all));
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        b = ActivityWhatsNewBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());
        EdgeInsets.padTop(b.topBar);
        EdgeInsets.padTop(b.content);
        EdgeInsets.padBottom(b.bottom, false);
        b.back.setOnClickListener(v -> finish());
        b.done.setOnClickListener(v -> {
            Haptics.tick(this);
            finish();
        });
        b.chip.setText(getString(R.string.whatsnew_version, BuildConfig.VERSION_NAME));

        boolean all = getIntent().getBooleanExtra(EXTRA_ALL, false);
        List<WhatsNew.Release> releases = all ? WhatsNew.all(this) : WhatsNew.pending(this);
        if (releases.isEmpty()) releases = WhatsNew.all(this);
        WhatsNew.markSeen(this);                                   // shown once, however it's closed
        if (all && releases.size() > 3) releases = releases.subList(0, 3);   // the menu: the latest few
        if (releases.isEmpty()) {
            finish();
            return;
        }
        build(releases);

        b.letty.setAlpha(0f);
        b.letty.setTranslationY(-12f * getResources().getDisplayMetrics().density);
        b.letty.animate().alpha(1f).translationY(0f).setStartDelay(120).setDuration(420).start();
    }

    private void build(@NonNull List<WhatsNew.Release> releases) {
        float d = getResources().getDisplayMetrics().density;
        int i = 0;
        boolean several = releases.size() > 1;
        for (WhatsNew.Release r : releases) {
            if (several || (r.title != null && !r.title.isEmpty())) {
                TextView head = new TextView(this);
                head.setText(several ? getString(R.string.whatsnew_release_head, r.name, r.title) : r.title);
                head.setTypeface(androidx.core.content.res.ResourcesCompat.getFont(this, R.font.newsreader), Typeface.ITALIC);
                head.setTextSize(TypedValue.COMPLEX_UNIT_SP, 21f);
                head.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
                head.setPadding(0, Math.round((b.releases.getChildCount() == 0 ? 8 : 28) * d), 0, Math.round(10 * d));
                b.releases.addView(head);
                enter(head, i++);
            }
            for (WhatsNew.Feature f : r.features) {
                View card = card(f);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT);
                lp.topMargin = Math.round(10 * d);
                b.releases.addView(card, lp);
                enter(card, i++);
            }
        }
    }

    private void enter(@NonNull View v, int i) {
        v.setAlpha(0f);
        v.setTranslationY(18 * getResources().getDisplayMetrics().density);
        v.animate().alpha(1f).translationY(0f).setStartDelay(160 + 55L * Math.min(i, 10)).setDuration(360)
                .setInterpolator(new DecelerateInterpolator()).start();
    }

    @NonNull
    private View card(@NonNull WhatsNew.Feature f) {
        float d = getResources().getDisplayMetrics().density;
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setBackgroundResource(R.drawable.bg_me_plate);
        int pad = Math.round(16 * d);
        card.setPadding(pad, pad, pad, pad);

        FrameLayout tile = new FrameLayout(this);
        tile.setBackgroundResource(R.drawable.bg_letty_avatar);
        ImageView icon = new ImageView(this);
        icon.setImageResource(icon(f.icon));
        icon.setImageTintList(ColorStateList.valueOf(ContextCompat.getColor(this, R.color.amber)));
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        int is = Math.round(22 * d);
        tile.addView(icon, new FrameLayout.LayoutParams(is, is, Gravity.CENTER));
        int ts = Math.round(44 * d);
        card.addView(tile, new LinearLayout.LayoutParams(ts, ts));

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        cl.setMarginStart(Math.round(14 * d));
        card.addView(col, cl);

        TextView title = new TextView(this);
        title.setText(f.title);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f);
        title.setTypeface(title.getTypeface(), Typeface.BOLD);
        title.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
        col.addView(title);

        TextView body = new TextView(this);
        body.setText(f.body);
        body.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        body.setLineSpacing(0f, 1.15f);
        body.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        bl.topMargin = Math.round(4 * d);
        col.addView(body, bl);

        Runnable go = action(f.action);
        if (go != null) {
            TextView tryIt = new TextView(this);
            tryIt.setText(R.string.whatsnew_try);
            tryIt.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
            tryIt.setTypeface(tryIt.getTypeface(), Typeface.BOLD);
            tryIt.setTextColor(ContextCompat.getColor(this, R.color.amber));
            tryIt.setBackgroundResource(R.drawable.bg_letty_chip);
            tryIt.setGravity(Gravity.CENTER);
            int h = Math.round(12 * d);
            tryIt.setPadding(h, 0, h, 0);
            LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT,
                    Math.round(30 * d));
            tl.topMargin = Math.round(10 * d);
            col.addView(tryIt, tl);
            View.OnClickListener l = v -> {
                Haptics.tick(this);
                go.run();
            };
            tryIt.setOnClickListener(l);
            card.setOnClickListener(l);
            card.setForeground(ContextCompat.getDrawable(this, R.drawable.bg_row_ripple));
        }
        card.setContentDescription(f.title + ". " + f.body);
        return card;
    }

    @DrawableRes
    private static int icon(@Nullable String name) {
        if (name == null) return R.drawable.ic_sparkles;
        switch (name) {
            case "swipe": return R.drawable.ic_layers;
            case "moon": return R.drawable.ic_moon;
            case "story": return R.drawable.ic_story_add;
            case "star": return R.drawable.ic_star;
            case "chats": return R.drawable.ic_chats;
            case "heart": return R.drawable.ic_heart;
            case "bell": return R.drawable.ic_bell_echo;
            case "shield": return R.drawable.ic_shield;
            case "book": return R.drawable.ic_book_open;
            case "palette": return R.drawable.ic_palette;
            case "mic": return R.drawable.ic_mic;
            case "letter": return R.drawable.ic_mail_open;
            case "seal": return R.drawable.ic_clock;
            case "globe": return R.drawable.ic_globe;
            default: return R.drawable.ic_sparkles;
        }
    }

    /** Where "Try it" goes; null = no button. */
    @Nullable
    private Runnable action(@Nullable String a) {
        if (a == null) return null;
        switch (a) {
            case "journey": return () -> { Nav.journey(this); finish(); };
            case "story": return () -> { Nav.composeStory(this); finish(); };
            case "whispers": return () -> { Nav.messages(this); finish(); };
            case "write": return () -> { Nav.compose(this); finish(); };
            case "letters": return () -> { Nav.letterBox(this); finish(); };
            case "picture": return () -> { Nav.editProfile(this); finish(); };
            case "notifications": return () -> { Nav.notifications(this); finish(); };
            case "close_friends": return () -> {
                startActivity(new Intent(this, in.mohammad.ramiz.confess.ui.stories.CloseFriendsActivity.class));
                finish();
            };
            case "super_dark": return () -> {
                startActivity(new Intent(this, in.mohammad.ramiz.confess.ui.settings.AppearanceActivity.class));
                finish();
            };
            case "crash_reports": return () -> {
                startActivity(new Intent(this, in.mohammad.ramiz.confess.ui.settings.SecurityActivity.class));
                finish();
            };
            case "drawer":
            case "books":
                return () -> {
                    pendingAction = a;
                    finish();
                };
            default: return null;
        }
    }
}
