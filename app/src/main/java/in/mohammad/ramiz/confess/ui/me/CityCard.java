package in.mohammad.ramiz.confess.ui.me;

import android.animation.Animator;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.view.View;
import android.view.ViewAnimationUtils;
import android.view.ViewGroup;
import android.view.animation.OvershootInterpolator;
import android.view.animation.PathInterpolator;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.data.map.MapRepository;
import in.mohammad.ramiz.confess.data.model.ConfessionGraph;
import in.mohammad.ramiz.confess.data.model.MapModels;
import in.mohammad.ramiz.confess.data.model.Me;
import in.mohammad.ramiz.confess.databinding.ViewCityCardBinding;
import in.mohammad.ramiz.confess.ui.map.ConfessMapActivity;
import in.mohammad.ramiz.confess.ui.map.MapCardPreview;
import in.mohammad.ramiz.confess.ui.map.MapPinArt;
import in.mohammad.ramiz.confess.ui.util.Motion;

/**
 * The Confess Map and my confession graph as one card on Me. The night map of my area is on top with my
 * pin in it, and melts into the graph's squares; the light around the pin has the graph's colour.
 *
 *   map     on (streets lit, who sees me) · ghost (streets dark, my face grey) · off ("Turn on")
 *   graph   total and streak; a tapped day takes the place of the total, tapped again it goes back
 *
 * MePage can hide either half: {@link #arrange}.
 */
final class CityCard {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.getDefault());
    private static final float PIN_DP = 164f, FACE_DP = 50f;

    private final ViewCityCardBinding b;
    private final Context ctx;
    private final MapCardPreview preview = new MapCardPreview();
    private GraphStyle style = GraphStyle.DEFAULT;
    private boolean mapShown = true, graphShown = true;
    private boolean picture, lit, dropped;
    private long askedAt;                                    // when a picture was last asked for
    /** What the pin was last drawn from (it is only drawn again when that changes). */
    @Nullable private String pinKey;
    /** The line over the graph while no day is picked. */
    private int total = -1, months = 1;
    private boolean dayPicked;

    CityCard(@NonNull ViewCityCardBinding b, @NonNull Runnable onCustomize) {
        this.b = b;
        ctx = b.getRoot().getContext();
        b.mapTap.setOnClickListener(v -> openMap(false));
        b.mapTurnOn.setOnClickListener(v -> openMap(true));
        b.graphCustomize.setOnClickListener(v -> onCustomize.run());
        b.graph.setOnShown((n, weeks) -> {
            total = n;
            months = Math.max(1, Math.round(weeks * 7 / 30.4f));
            if (!dayPicked) head(false);
            describe();
        });
        b.graph.setOnDayTap(new ConfessionGraphView.OnDayTap() {
            @Override public void onDay(@NonNull LocalDate day, int count) {
                dayPicked = true;
                say(count > 0 ? ctx.getResources().getQuantityString(R.plurals.me_graph_count, count, count)
                        : ctx.getString(R.string.me_graph_day_none), day.format(DAY), true);
            }

            @Override public void onCleared() {
                dayPicked = false;
                head(true);
            }
        });
    }

    private void openMap(boolean join) {
        ctx.startActivity(new Intent(ctx, ConfessMapActivity.class).putExtra(ConfessMapActivity.EXTRA_JOIN, join));
    }

    // ── Which halves are on the page ─────────────────────────────────────────

    void arrange(boolean map, boolean graph) {
        mapShown = map;
        graphShown = graph;
        int m = map ? View.VISIBLE : View.GONE;
        b.mapBox.setVisibility(m);
        b.mapTap.setVisibility(m);
        b.mapHead.setVisibility(m);
        b.graphBox.setVisibility(graph ? View.VISIBLE : View.GONE);
        b.mapBox.setMelting(graph);
        height(b.mapBox, px(graph ? R.dimen.me_city_map : R.dimen.me_city_map_alone));
        ((ViewGroup.MarginLayoutParams) b.graphBox.getLayoutParams()).topMargin =
                map ? px(R.dimen.me_city_graph_top) : Math.round(16 * density());
        b.graphBox.requestLayout();
        showMap();
        if (!dayPicked && total >= 0) head(false);
    }

    // ── The map ──────────────────────────────────────────────────────────────

    /** From the phone's copy of my map settings: on, a ghost, or off. */
    void showMap() {
        if (!mapShown) {
            b.pin.setVisibility(View.GONE);
            b.mapCredit.setVisibility(View.GONE);
            return;
        }
        MapModels.Settings s = MapRepository.cached();
        boolean on = s.enabled && !s.ghost;
        b.mapSub.setText(!s.enabled ? R.string.me_map_off : s.ghost ? R.string.me_map_ghost
                : MapModels.FOLLOWERS.equals(s.audience) ? R.string.me_map_on_followers
                : MapModels.MUTUALS.equals(s.audience) ? R.string.me_map_on_mutuals : R.string.me_map_on_everyone);
        b.mapTap.setContentDescription(ctx.getString(R.string.map_title) + ". " + b.mapSub.getText());
        b.mapTurnOn.setVisibility(s.enabled ? View.GONE : View.VISIBLE);
        b.mapOpen.setVisibility(s.enabled ? View.VISIBLE : View.GONE);
        b.mapCredit.setVisibility(picture ? View.VISIBLE : View.GONE);
        light(on && picture);
        pin(s);
        long now = android.os.SystemClock.uptimeMillis();
        if (picture || (askedAt != 0 && now - askedAt < 20_000)) return;   // one is on its way
        if (preview.load(b.mapDark, this::picture)) askedAt = now;
    }

    private void picture(@NonNull Bitmap bm) {
        ColorMatrix dark = new ColorMatrix(), dim = new ColorMatrix();
        dark.setSaturation(0.4f);
        dim.setScale(0.5f, 0.5f, 0.54f, 1f);
        dark.postConcat(dim);
        b.mapDark.setColorFilter(new ColorMatrixColorFilter(dark));
        b.mapDark.setImageBitmap(bm);
        b.mapLit.setImageBitmap(bm);
        picture = true;
        showMap();
    }

    /** The streets light up outwards from the pin (or go dark at once). */
    private void light(boolean on) {
        if (on == lit) return;
        lit = on;
        if (!on) {
            b.mapLit.setVisibility(View.INVISIBLE);
            return;
        }
        b.mapLit.post(() -> {
            if (!lit) return;
            b.mapLit.setVisibility(View.VISIBLE);
            int w = b.mapLit.getWidth(), h = b.mapLit.getHeight();
            if (!Motion.enabled() || w == 0 || !b.mapLit.isAttachedToWindow() || !b.mapLit.isShown()) return;
            Animator a = ViewAnimationUtils.createCircularReveal(b.mapLit, w / 2, px(R.dimen.me_city_pin), 0f,
                    (float) Math.hypot(w / 2f, h));
            a.setDuration(1100);
            a.setInterpolator(new PathInterpolator(0.3f, 0f, 0.2f, 1f));
            a.start();
        });
    }

    private void pin(@NonNull MapModels.Settings s) {
        Me me = in.mohammad.ramiz.confess.data.session.SessionManager.get().cachedMe();
        if (!s.enabled || me == null) {
            b.pin.setVisibility(View.GONE);
            pinKey = null;
            return;
        }
        int glow = style.palette == GraphStyle.Palette.AMBER ? ContextCompat.getColor(ctx, R.color.amber) : style.color(3);
        String key = me.avatar + "|" + me.alias + "|" + s.mood + "|" + s.ghost + "|" + glow;
        if (!key.equals(pinKey)) {
            pinKey = key;
            b.pin.setImageBitmap(MapPinArt.card(ctx, me.avatar, me.alias, s.mood, glow, s.ghost, PIN_DP, FACE_DP));
        }
        b.pin.setVisibility(View.VISIBLE);
        if (dropped) return;
        dropped = true;                                      // it lands the first time only
        if (!Motion.enabled()) return;
        b.pin.setAlpha(0f);
        b.pin.setTranslationY(-26 * density());
        b.pin.setScaleX(0.85f);
        b.pin.setScaleY(0.85f);
        b.pin.animate().alpha(1f).translationY(0f).scaleX(1f).scaleY(1f).setStartDelay(160).setDuration(480)
                .setInterpolator(new OvershootInterpolator(1.4f)).start();
    }

    // ── The graph ────────────────────────────────────────────────────────────

    void setStyle(@NonNull GraphStyle s) {
        style = s;
        b.graph.setGraphStyle(s);
        s.paintLegend(b.graphLegend);
        if (mapShown) pin(MapRepository.cached());            // the pin's light follows
    }

    void setStreak(int days) {
        b.graphStreak.setText(days > 0 ? ctx.getResources().getQuantityString(R.plurals.me_graph_streak, days, days)
                : ctx.getString(R.string.graph_streak_start));
        b.graphStreak.setBackgroundResource(days > 0 ? R.drawable.bg_streak : R.drawable.bg_streak_quiet);
        in.mohammad.ramiz.confess.ui.theme.Recolor.drawable(b.graphStreak.getBackground().mutate());
        b.graphStreak.setTextColor(ContextCompat.getColor(ctx, days > 0 ? R.color.paper_ink : R.color.text_primary));
    }

    void setGraph(@NonNull ConfessionGraph g) {
        if (g.start == null || g.days == null) return;
        setStyle(GraphStyle.parse(g.style));
        try {
            LocalDate start = LocalDate.parse(g.start);
            setStreak(g.streak != null ? g.streak.days : 0);
            dayPicked = false;
            b.graph.setData(start, g.days);                  // then setOnShown writes the line over it
        } catch (Exception e) {
            // a date we can't read: the graph stays as it was
        }
    }

    /** "83 confessions / in 4 months"; without the map above it, the graph also says its name. */
    private void head(boolean smooth) {
        if (!mapShown) {
            say(ctx.getString(R.string.me_card_graph), total > 0
                    ? ctx.getResources().getQuantityString(R.plurals.me_graph_total, total, total, months)
                    : ctx.getString(R.string.me_graph_none_sub), smooth);
        } else if (total > 0) {
            say(ctx.getResources().getQuantityString(R.plurals.me_graph_count, total, total),
                    ctx.getResources().getQuantityString(R.plurals.me_graph_span, months, months), smooth);
        } else {
            say(ctx.getString(R.string.me_graph_none), ctx.getString(R.string.me_graph_none_sub), smooth);
        }
    }

    private void say(@NonNull CharSequence title, @NonNull CharSequence sub, boolean smooth) {
        b.graphHead.animate().cancel();
        if (!smooth || !Motion.enabled()) {
            b.graphHead.setAlpha(1f);
            b.graphHead.setTranslationY(0f);
            b.graphTitle.setText(title);
            b.graphSub.setText(sub);
            return;
        }
        b.graphHead.animate().alpha(0f).translationY(4 * density()).setDuration(110).withEndAction(() -> {
            b.graphTitle.setText(title);
            b.graphSub.setText(sub);
            b.graphHead.animate().alpha(1f).translationY(0f).setDuration(180).start();
        }).start();
    }

    private void describe() {
        b.graph.setContentDescription(ctx.getString(R.string.graph_cd,
                ctx.getResources().getQuantityString(R.plurals.me_graph_total, total, total, months), b.graphStreak.getText()));
    }

    void release() {
        preview.release();
    }

    private float density() {
        return ctx.getResources().getDisplayMetrics().density;
    }

    private int px(int dimen) {
        return ctx.getResources().getDimensionPixelSize(dimen);
    }

    private static void height(@NonNull View v, int px) {
        ViewGroup.LayoutParams lp = v.getLayoutParams();
        if (lp.height == px) return;
        lp.height = px;
        v.setLayoutParams(lp);
    }
}
