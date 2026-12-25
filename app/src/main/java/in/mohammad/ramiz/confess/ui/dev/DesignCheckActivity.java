package in.mohammad.ramiz.confess.ui.dev;

import android.animation.ObjectAnimator;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.Interpolator;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.ColorRes;
import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.List;

import in.mohammad.ramiz.confess.BuildConfig;
import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Formats;
import in.mohammad.ramiz.confess.core.Haptics;
import in.mohammad.ramiz.confess.data.api.ApiCallback;
import in.mohammad.ramiz.confess.data.api.ApiClient;
import in.mohammad.ramiz.confess.data.api.ApiException;
import in.mohammad.ramiz.confess.data.api.Calls;
import in.mohammad.ramiz.confess.data.model.AliasAvailability;
import in.mohammad.ramiz.confess.data.model.Me;
import in.mohammad.ramiz.confess.data.repo.AuthRepository;
import in.mohammad.ramiz.confess.data.repo.UserRepository;
import in.mohammad.ramiz.confess.data.session.SessionManager;
import in.mohammad.ramiz.confess.data.theme.SuperDark;
import in.mohammad.ramiz.confess.data.theme.ThemeTokens;
import in.mohammad.ramiz.confess.databinding.ActivityDesignCheckBinding;
import in.mohammad.ramiz.confess.databinding.ViewBottomBarBinding;
import in.mohammad.ramiz.confess.databinding.ViewSettingRowBinding;
import in.mohammad.ramiz.confess.ui.base.BaseActivity;
import in.mohammad.ramiz.confess.ui.base.ThemeSwitch;
import in.mohammad.ramiz.confess.ui.components.ChoiceSheet;
import in.mohammad.ramiz.confess.ui.components.ConfessDialog;
import in.mohammad.ramiz.confess.ui.components.ConfessToast;
import in.mohammad.ramiz.confess.ui.components.GlassView;
import in.mohammad.ramiz.confess.ui.components.PopMenu;
import in.mohammad.ramiz.confess.ui.home.NavBar;
import in.mohammad.ramiz.confess.ui.util.EdgeInsets;
import in.mohammad.ramiz.confess.ui.util.Motion;

/**
 * Design check: every shared part of the look on one page, on a real phone. Test builds only:
 * Settings → press and hold the version number. It is a normal screen, so it shows the built-in look,
 * Super dark or the live theme, whichever is on.
 */
public class DesignCheckActivity extends BaseActivity {

    private ActivityDesignCheckBinding b;
    private final List<ViewBottomBarBinding> bars = new ArrayList<>();
    private final List<View> balls = new ArrayList<>();
    private int barTab, whispers = 2;
    private float lamp;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        b = ActivityDesignCheckBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());
        EdgeInsets.padSystemBars(b.scroll, true);
        b.back.setOnClickListener(v -> finish());

        String theme = ThemeTokens.current() == null ? "Built-in colours" : "Live theme is on";
        b.look.setText(theme + (Motion.enabled() ? "" : ". The phone's animations are off"));
        b.superDark.setChecked(SuperDark.on(this));
        b.superDark.setOnCheckedChangeListener((x, on) -> {
            Haptics.tick(this);
            SuperDark.set(this, on);
            ThemeSwitch.recreate(this, b.superDark);
        });

        light();
        swatches();
        rows();
        bottomBars();
        movement();
        messages();
        buildIconGrid();
        b.passwordLayout.setError("That's not it. Try again.");
        b.btnPrimary.setOnClickListener(v -> Haptics.click(this));
        b.btnServerCheck.setOnClickListener(v -> runServerCheck());
    }

    @Override
    protected boolean requiresSession() {
        return false;
    }

    // ── Light ─────────────────────────────────────────────────────────────────

    private void light() {
        String[] places = {"Home", "Whispers", "Books", "Writing", "Me", "Quiet", "Warning", "Journey", "Listening", "Dusk"};
        for (int i = 0; i < places.length; i++) {
            final int which = i;
            chip(b.places, places[i], i == 0, () -> b.light.setPlace(which, true));
        }
        String[][] moods = {{"Just listen", "listen"}, {"Advice wanted", "advice"}, {"Vent", "vent"},
                {"Heartbreak", "heartbreak"}, {"Happy news", "happy"}};
        for (String[] m : moods) {
            chip(b.moods, m[0], false, () -> {
                b.light.setMood(m[1], true);
                b.scroll.smoothScrollTo(0, 0);
            });
        }
        b.warm.setOnClickListener(v -> b.light.setWarmth(lamp = Math.min(1f, lamp + .25f), true));
        b.cool.setOnClickListener(v -> b.light.setWarmth(lamp = 0f, true));
    }

    private void chip(@NonNull ChipGroup group, @NonNull String label, boolean on, @NonNull Runnable pick) {
        Chip c = new Chip(this, null, com.google.android.material.R.attr.chipStyle);
        c.setId(View.generateViewId());
        c.setText(label);
        c.setCheckable(true);
        group.addView(c);
        if (on) group.check(c.getId());
        c.setOnClickListener(v -> {
            Haptics.tick(this);
            pick.run();
        });
    }

    // ── Colours ───────────────────────────────────────────────────────────────

    private void swatches() {
        int[] colors = {R.color.ink, R.color.surface_raised, R.color.surface_high, R.color.line,
                R.color.text_primary, R.color.text_secondary, R.color.text_muted,
                R.color.amber_light, R.color.amber, R.color.amber_deep, R.color.ember,
                R.color.paper_light, R.color.paper, R.color.paper_deep, R.color.paper_ink, R.color.amber_ink,
                R.color.mine_top, R.color.brick_text, R.color.brick_fill, R.color.sage,
                R.color.mood_listen, R.color.mood_advice, R.color.mood_vent, R.color.mood_heartbreak, R.color.mood_happy};
        String[] names = {"Ink", "Raised", "High", "Line", "Text", "Support", "Hint",
                "Amber top", "Amber", "Amber low", "Ember", "Paper top", "Paper", "Paper low", "Paper ink", "On paper",
                "My words", "Warning", "Delete", "Good", "Listen", "Advice", "Vent", "Heartbreak", "Happy"};
        for (int i = 0; i < colors.length; i++) b.swatches.addView(swatch(colors[i], names[i]));
    }

    private View swatch(@ColorRes int color, String name) {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(76), LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMarginEnd(dp(6));
        col.setLayoutParams(lp);

        View chip = new View(this);
        chip.setLayoutParams(new LinearLayout.LayoutParams(dp(56), dp(56)));
        chip.setBackgroundResource(R.drawable.bg_plate);
        chip.setBackgroundTintList(ContextCompat.getColorStateList(this, color));
        col.addView(chip);

        TextView label = new TextView(this);
        label.setTextAppearance(R.style.TextAppearance_Confess_Meta);
        label.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
        label.setText(name);
        label.setPadding(0, dp(6), 0, 0);
        col.addView(label);
        return col;
    }

    // ── Rows ──────────────────────────────────────────────────────────────────

    private void rows() {
        row(b.row1, R.drawable.ic_bell, "Notifications", "Answers, whispers and new chapters");
        b.row1.chevron.setVisibility(View.VISIBLE);
        row(b.row2, R.drawable.ic_lock, "Password lock", "Asks for it when Confess opens");
        b.row2.toggle.setVisibility(View.VISIBLE);
        b.row2.row.setOnClickListener(v -> {
            Haptics.tick(this);
            b.row2.toggle.toggle();
        });
        row(b.row3, R.drawable.ic_moon, "Lock again after", null);
        b.row3.value.setVisibility(View.VISIBLE);
        b.row3.value.setText("5 minutes");
        b.row3.chevron.setVisibility(View.VISIBLE);
    }

    private void row(@NonNull ViewSettingRowBinding r, @DrawableRes int icon, @NonNull String title, @Nullable String sub) {
        r.icon.setImageResource(icon);
        r.title.setText(title);
        r.subtitle.setVisibility(sub == null ? View.GONE : View.VISIBLE);
        r.subtitle.setText(sub);
        r.row.setPadding(dp(20), r.row.getPaddingTop(), dp(20), r.row.getPaddingBottom());
        r.row.setOnClickListener(v -> Haptics.tick(this));
    }

    // ── Bottom bar ────────────────────────────────────────────────────────────

    /** The three looks, each over the same few words so the glass has something to blur. */
    private void bottomBars() {
        String[] names = {"Docked", "Floating", "Solid"};
        for (int i = 0; i < names.length; i++) {
            TextView name = new TextView(this);
            name.setTextAppearance(R.style.TextAppearance_Confess_Meta);
            name.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
            name.setText(names[i]);
            name.setPadding(dp(20), dp(i == 0 ? 0 : 16), dp(20), dp(6));
            b.bars.addView(name);

            FrameLayout stage = new FrameLayout(this);
            FrameLayout page = new FrameLayout(this);
            TextView words = new TextView(this);
            words.setTextAppearance(R.style.TextAppearance_Confess_Confession);
            words.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
            words.setText("My mother keeps two cups of tea out every evening. One of them has been cold since March.");
            words.setPadding(dp(20), dp(8), dp(20), 0);
            page.addView(words);
            stage.addView(page, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

            ViewBottomBarBinding bar = ViewBottomBarBinding.inflate(getLayoutInflater(), stage, false);
            boolean floating = i == 1;
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(64), Gravity.BOTTOM);
            if (floating) lp.setMargins(dp(16), 0, dp(16), dp(12));
            stage.addView(bar.getRoot(), lp);
            bar.glass.setBlurSource(page);
            bar.glass.setCornerRadius(floating ? dp(32) : 0f);
            bar.glass.setEdge(floating ? GlassView.EDGE_OUTLINE : GlassView.EDGE_TOP);
            bar.glass.setFrosted(i != 2);
            bar.glass.setTintAlpha(i == 2 ? 1f : NavBar.GLASS_DEFAULT / 100f);
            NavBar.arrange(bar, NavBar.defaultOrder());
            NavBar.render(this, bar, NavBar.FEED, false);
            NavBar.badge(bar, whispers);
            b.bars.addView(stage, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(136)));
            bars.add(bar);
        }
        b.barNext.setOnClickListener(v -> {
            Haptics.tick(this);
            barTab = (barTab + 1) % NavBar.SLOTS;
            for (ViewBottomBarBinding bar : bars) NavBar.render(this, bar, NavBar.defaultOrder().get(barTab), true);
        });
        b.barCount.setOnClickListener(v -> {
            whispers = whispers >= 100 ? 0 : whispers == 9 ? 100 : whispers + 1;       // 1 … 9, 99+, none
            for (ViewBottomBarBinding bar : bars) NavBar.badge(bar, whispers);
        });
    }

    // ── Movement ──────────────────────────────────────────────────────────────

    private void movement() {
        speed("Touch 120", Motion.TOUCH, Motion.arrive());
        speed("Small 200, leaving", Motion.SMALL, Motion.leave());
        speed("Page 320", Motion.PAGE, Motion.arrive());
        speed("Page 320, under the finger", Motion.PAGE, Motion.spring());
        speed("Moment 600", Motion.MOMENT, Motion.arrive());
        b.play.setOnClickListener(v -> {
            Haptics.tick(this);
            for (View ball : balls) ball.performClick();
        });
        b.pop.setOnClickListener(v -> {
            Haptics.tick(this);
            for (View ball : balls) Motion.pop(ball);
        });
        b.vTick.setOnClickListener(v -> Haptics.tick(this));
        b.vClick.setOnClickListener(v -> Haptics.click(this));
        b.vDouble.setOnClickListener(v -> Haptics.reject(this));
    }

    /** A name and a ball that crosses the page at that speed, there and back. */
    private void speed(@NonNull String name, long ms, @NonNull Interpolator curve) {
        TextView label = new TextView(this);
        label.setTextAppearance(R.style.TextAppearance_Confess_Meta);
        label.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
        label.setText(name);
        label.setPadding(0, dp(8), 0, dp(4));
        b.speeds.addView(label);
        FrameLayout lane = new FrameLayout(this);
        View ball = new View(this);
        ball.setBackgroundResource(R.drawable.bg_badge);
        lane.addView(ball, new FrameLayout.LayoutParams(dp(24), dp(24)));
        b.speeds.addView(lane, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(24)));
        ball.setOnClickListener(v -> {
            float end = lane.getWidth() - ball.getWidth();
            ObjectAnimator a = ObjectAnimator.ofFloat(ball, View.TRANSLATION_X,
                    ball.getTranslationX(), ball.getTranslationX() > end / 2 ? 0f : end);
            a.setDuration(ms);
            a.setInterpolator(curve);
            a.start();
        });
        balls.add(ball);
    }

    // ── Messages ──────────────────────────────────────────────────────────────

    private void messages() {
        b.toast.setOnClickListener(v -> ConfessToast.on(b.root).text("Your words are out there now.").show());
        b.toastUndo.setOnClickListener(v -> ConfessToast.on(b.root).text("Draft deleted")
                .action(R.string.drafts_undo, () -> ConfessToast.on(b.root).text("Draft is back").show()).show());
        b.menu.setOnClickListener(v -> PopMenu.at(b.menu)
                .choice(R.drawable.ic_check, R.string.action_cancel, true, () -> { })
                .danger(R.drawable.ic_trash, R.string.action_delete, () -> { })
                .show());
        b.sheet.setOnClickListener(v -> ChoiceSheet.with(this).title("Lock again after")
                .subtitle("How long Confess stays open in the background")
                .option(R.drawable.ic_lock, "Right away", "Every time you leave", false, null)
                .option(R.drawable.ic_moon, "5 minutes", "Good for most people", true, null)
                .option(R.drawable.ic_bell, "1 hour", null, false, null)
                .danger(R.drawable.ic_trash, "Never", "Anyone with your phone can read it", null)
                .show());
        b.dialog.setOnClickListener(v -> ConfessDialog.with(this).icon(R.drawable.ic_bell)
                .title(R.string.notify_ask_title).body(R.string.notify_ask_body)
                .primary(R.string.notify_ask_allow, ConfessDialog::dismiss)
                .secondary(R.string.notify_ask_later, null).show());
        b.dialogDelete.setOnClickListener(v -> ConfessDialog.with(this).icon(R.drawable.ic_trash)
                .title(R.string.action_delete).body("It goes for everyone, with its answers.")
                .danger().primary(R.string.action_delete, ConfessDialog::dismiss).show());
    }

    // ── Icons ─────────────────────────────────────────────────────────────────

    private void buildIconGrid() {
        @DrawableRes int[] icons = {
                R.drawable.ic_arrow_left, R.drawable.ic_arrow_right, R.drawable.ic_arrow_up, R.drawable.ic_close,
                R.drawable.ic_heart, R.drawable.ic_heart_filled, R.drawable.ic_message, R.drawable.ic_bell,
                R.drawable.ic_search, R.drawable.ic_more, R.drawable.ic_lock, R.drawable.ic_fingerprint,
                R.drawable.ic_eye, R.drawable.ic_eye_off, R.drawable.ic_pencil, R.drawable.ic_compose,
                R.drawable.ic_trash, R.drawable.ic_settings, R.drawable.ic_flag, R.drawable.ic_letters,
                R.drawable.ic_user, R.drawable.ic_check, R.drawable.ic_shuffle, R.drawable.ic_help,
                R.drawable.ic_chevron_right, R.drawable.ic_chevron_down, R.drawable.ic_alert, R.drawable.ic_shield,
                R.drawable.ic_moon, R.drawable.ic_refresh, R.drawable.ic_log_out, R.drawable.ic_mail_open,
                R.drawable.ic_wifi_off,
        };
        int cell = (getResources().getDisplayMetrics().widthPixels - dp(40)) / 8;
        for (int icon : icons) {
            ImageView iv = new ImageView(this);
            iv.setImageResource(icon);
            if (icon != R.drawable.ic_heart_filled) {
                iv.setImageTintList(ContextCompat.getColorStateList(this, R.color.text_primary));
            }
            iv.setScaleType(ImageView.ScaleType.CENTER);
            GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
            lp.width = cell;
            lp.height = cell;
            iv.setLayoutParams(lp);
            b.iconGrid.addView(iv);
        }
    }

    // ── Server check ───────────────────────────────────────────────

    private final StringBuilder log = new StringBuilder();

    private void line(boolean ok, String text) {
        log.append(ok ? "✓ " : "✗ ").append(text).append('\n');
        b.serverResult.setText(log.toString().trim());
        b.serverResult.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
    }

    private void runServerCheck() {
        log.setLength(0);
        String host = android.net.Uri.parse(BuildConfig.SERVER_URL).getHost();
        line(true, "server: " + host + (BuildConfig.BACKUP_URL.isEmpty() ? " (no backup)" : " (+ backup)"));
        line(Formats.count(1402).equals("1.4k") && Formats.count(950).equals("950"),
                "formats: 1402 → " + Formats.count(1402) + ", 950 → " + Formats.count(950));

        // 1) /ready — Postgres + Redis
        Calls.enqueue(ApiClient.api().ready(), new ApiCallback<JsonObject>() {
            @Override
            public void onSuccess(JsonObject data) {
                boolean pg = data.has("postgres") && data.get("postgres").getAsBoolean();
                boolean rd = data.has("redis") && data.get("redis").getAsBoolean();
                line(pg && rd, "ready: postgres=" + pg + ", redis=" + rd);
                checkApiKey();
            }

            @Override
            public void onError(ApiException e) {
                line(false, "ready: " + e.code + " (" + e.httpStatus + ") " + e.serverMessage);
                checkApiKey();
            }
        });
    }

    private void checkApiKey() {
        // 2) alias check — needs a valid x-api-key, no session
        new AuthRepository().aliasAvailable("design_check", new ApiCallback<AliasAvailability>() {
            @Override
            public void onSuccess(AliasAvailability a) {
                line(a.valid, "api key ok · alias 'design_check' valid=" + a.valid + ", available=" + a.available);
                checkSession();
            }

            @Override
            public void onError(ApiException e) {
                line(false, "api key: " + e.code + " (" + e.httpStatus + ") — check CLIENT_API vs API_KEY_HASH");
                checkSession();
            }
        });
    }

    private void checkSession() {
        // 3) a signed-in call
        if (!SessionManager.get().isSignedIn()) {
            line(true, "session: not signed in");
            return;
        }
        new UserRepository().me(new ApiCallback<Me>() {
            @Override
            public void onSuccess(Me me) {
                line(true, "me: @" + me.alias + " · " + me.postCount + " posts");
            }

            @Override
            public void onError(ApiException e) {
                line(false, "me: " + e.userMessage(DesignCheckActivity.this));
            }
        });
    }

    private int dp(int v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()));
    }
}
