package in.mohammad.ramiz.confess.ui.settings;

import android.content.Intent;
import android.content.res.ColorStateList;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.StringRes;

import com.google.android.material.button.MaterialButton;

import in.mohammad.ramiz.confess.BuildConfig;
import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.data.dm.DmEngine;
import in.mohammad.ramiz.confess.data.dm.DmModels;
import in.mohammad.ramiz.confess.data.locale.AppLanguage;
import in.mohammad.ramiz.confess.data.model.Me;
import in.mohammad.ramiz.confess.databinding.ViewRoomMeBinding;
import in.mohammad.ramiz.confess.databinding.ViewRoomRowBinding;
import in.mohammad.ramiz.confess.ui.books.reader.ReaderPrefs;
import in.mohammad.ramiz.confess.ui.components.PaperTone;
import in.mohammad.ramiz.confess.ui.components.ReadingFonts;
import in.mohammad.ramiz.confess.ui.dev.DesignCheckActivity;
import in.mohammad.ramiz.confess.ui.feed.CardText;
import in.mohammad.ramiz.confess.ui.home.NavBar;
import in.mohammad.ramiz.confess.ui.stories.StoryLook;
import in.mohammad.ramiz.confess.ui.stories.StoryLookSheet;
import in.mohammad.ramiz.confess.ui.whatsnew.WhatsNew;

/**
 * The room as one walks in: me, then every page and screen of Settings with how it's set. The things in the room can
 * be tapped too; they lie over the drawing and scroll away with the rows.
 */
final class MainPage extends RoomPage {

    /** The things: page, name, and where they are in the drawing. */
    private static final int[][] THINGS = {{RoomView.LOOK, R.string.room_look, 96, 152, 108, 96}, {RoomView.LOCK, R.string.room_lock, 306, 96, 76, 152},
            {RoomView.BELL, R.string.room_bell, 262, 92, 44, 52}, {RoomView.BAR, R.string.room_bar, 206, 200, 34, 48},
            {RoomView.WHISPERS, R.string.room_whispers, 240, 196, 40, 52}, {RoomView.HELP, R.string.room_help, 28, 204, 56, 44},
            {RoomView.LANGUAGE, R.string.room_language, 18, 94, 98, 104}, {RoomView.BOOK, R.string.room_book_pages, 122, 98, 84, 40},
            {RoomView.DEVICES, R.string.room_devices, 264, 146, 38, 34}, {RoomView.FRIENDS, R.string.room_friends, 204, 146, 58, 32},
            {RoomView.PICTURE, R.string.room_picture, 214, 96, 46, 56}};

    private final ViewRoomMeBinding me;
    private final ViewRoomRowBinding look, stories, bar, book, language, bell, whispers, lock, devices, friends, blocked, help;
    private final View[] things = new View[THINGS.length];
    private float[] placed;

    MainPage(@NonNull SettingsActivity a) {
        super(a, RoomView.MAIN);
        for (int i = 0; i < THINGS.length; i++) {
            View v = things[i] = new View(a);
            int to = THINGS[i][0];
            v.setContentDescription(a.getString(THINGS[i][1]));
            v.setOnClickListener(x -> a.go(to));
            space.addView(v, new FrameLayout.LayoutParams(0, 0));
        }
        me = ViewRoomMeBinding.inflate(LayoutInflater.from(a), column, false);
        add(me.me);
        me.me.setOnClickListener(v -> a.go(RoomView.PICTURE));
        name(R.string.room_picture, me.me);

        LinearLayout p = group(R.string.room_group_looks);
        look = page(p, R.drawable.ic_type, R.string.room_look, RoomView.LOOK);
        look.value.getLayoutParams().width = px(42);
        look.value.getLayoutParams().height = px(30);
        look.value.setBackgroundResource(R.drawable.bg_room_sample);
        look.value.setTextSize(17);
        stories = door(p, R.drawable.ic_lamp, R.string.room_stories, 0, () -> StoryLookSheet.show(a, this::renderStories));
        bar = page(p, R.drawable.ic_dock, R.string.room_bar, RoomView.BAR);
        book = page(p, R.drawable.ic_book_open, R.string.room_book_pages, RoomView.BOOK);
        language = page(p, R.drawable.ic_globe, R.string.room_language, RoomView.LANGUAGE);

        p = group(R.string.room_group_reaches);
        bell = page(p, R.drawable.ic_bell, R.string.room_bell, RoomView.BELL);
        whispers = page(p, R.drawable.ic_chats, R.string.room_whispers, RoomView.WHISPERS);

        p = group(R.string.room_group_gets_in);
        lock = page(p, R.drawable.ic_lock, R.string.room_lock, RoomView.LOCK);
        devices = page(p, R.drawable.ic_smartphone, R.string.room_devices, RoomView.DEVICES);
        friends = page(p, R.drawable.ic_star, R.string.room_friends, RoomView.FRIENDS);
        blocked = page(p, R.drawable.ic_ban, R.string.room_blocked, RoomView.BLOCKED);
        for (int what = 0; what < 3; what++) came(what);

        p = group(R.string.room_group_confess);
        help = page(p, R.drawable.ic_lightbulb, R.string.room_help, RoomView.HELP);

        red(row(plate(), R.drawable.ic_log_out, R.string.room_sign_out, 0, a::confirmSignOut));

        LinearLayout foot = new LinearLayout(a);
        foot.setOrientation(LinearLayout.VERTICAL);
        foot.setGravity(Gravity.CENTER_HORIZONTAL);
        MaterialButton delete = (MaterialButton) LayoutInflater.from(a).inflate(R.layout.view_room_link, foot, false);
        delete.setText(R.string.room_delete);
        delete.setTextColor(a.getColor(R.color.text_secondary));
        delete.setOnClickListener(v -> a.confirmDelete());
        foot.addView(delete);
        name(R.string.room_delete, delete);
        TextView version = text(0, R.style.TextAppearance_Confess_Support, R.color.text_muted);
        version.setText(a.getString(R.string.settings_version, BuildConfig.VERSION_NAME));
        version.setPadding(px(16), px(4), px(16), px(8));
        if (BuildConfig.DEBUG) version.setOnLongClickListener(v -> {
            a.startActivity(new Intent(a, DesignCheckActivity.class));
            return true;
        });
        foot.addView(version);
        add(foot);
    }

    @NonNull
    private ViewRoomRowBinding page(@NonNull LinearLayout p, int icon, @StringRes int name, int to) {
        return door(p, icon, name, 0, () -> a.go(to));
    }

    /** The things to tap lie where the room drew them. {@code top}: where this page's scroller starts. */
    void place(@NonNull RoomView room, int top) {
        float[] now = {room.unit(), room.toX(0), room.toY(0), top};
        if (java.util.Arrays.equals(now, placed)) return;
        placed = now;
        for (int i = 0; i < THINGS.length; i++) {
            int[] t = THINGS[i];
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) things[i].getLayoutParams();
            lp.gravity = Gravity.LEFT | Gravity.TOP;
            lp.width = Math.round(t[4] * room.unit());
            lp.height = Math.round(t[5] * room.unit());
            lp.leftMargin = Math.round(room.toX(t[2])) - column.getPaddingLeft();
            lp.topMargin = Math.round(room.toY(t[3])) - top;
            things[i].setLayoutParams(lp);
        }
    }

    @Override
    protected void onResume() {
        renderPaper();
        renderBook();
        renderStories();
        value(bar, a.getString(NavBar.floating(a) ? R.string.room_bar_floating : R.string.room_bar_docked));
        value(language, AppLanguage.current(a).nativeName);
        DmModels.Settings dm = DmEngine.get(a).cachedSettings();
        value(whispers, dm == null ? null : a.getString("following".equals(dm.who) ? R.string.room_w_following
                : "nobody".equals(dm.who) ? R.string.room_w_nobody : R.string.room_w_everyone));
        boolean fresh = !WhatsNew.pending(a).isEmpty();
        help.value.setBackgroundResource(fresh ? R.drawable.bg_room_new : 0);
        help.value.setPadding(fresh ? px(10) : 0, fresh ? px(3) : 0, fresh ? px(10) : 0, fresh ? px(3) : 0);
        help.value.setTextSize(13);
        help.value.setTextColor(a.getColor(R.color.amber_light));
        value(help, fresh ? a.getString(R.string.room_new_in, BuildConfig.VERSION_NAME) : null);
        // After the lamp is on and the rows are up
        column.removeCallbacks(ask);
        column.postDelayed(ask, 700);
    }

    private final Runnable ask = () -> {
        if (a.isDestroyed()) return;
        for (int what = 0; what < 3; what++) if (!a.things().fresh(what)) a.ask(what, null);
    };

    /** How many phones, close friends and blocked people. */
    @Override
    protected void came(int what) {
        RoomThings t = a.things();
        java.text.NumberFormat n = java.text.NumberFormat.getIntegerInstance();
        if (what == RoomThings.DEVICES && t.devices != null) value(devices, n.format(t.phones().size()));
        if (what == RoomThings.FRIENDS && t.friends != null) value(friends, t.friends.isEmpty() ? null : n.format(t.friends.size()));
        if (what == RoomThings.BLOCKED && t.blocked != null) value(blocked, t.blocked.isEmpty() ? null
                : t.blockedNext != null ? a.getString(R.string.room_x_more, t.blocked.size()) : n.format(t.blocked.size()));
    }

    private void renderPaper() {
        value(look, "Aa");
        look.value.setTypeface(ReadingFonts.typeface(a, CardText.font(a)));
        look.value.setTextColor(PaperTone.ink(a));
        look.value.setBackgroundTintList(ColorStateList.valueOf(PaperTone.paper(a)));
        a.room().setTone(PaperTone.get(a) / 100f);
    }

    private void renderStories() {
        value(stories, a.getString(StoryLook.rope(a) ? R.string.room_stories_rope : R.string.room_stories_simple));
    }

    private void renderBook() {
        ReaderPrefs r = ReaderPrefs.load(a);
        value(book, a.getString(R.string.room_book_value, a.getString(ReadingFonts.name(r.font)), r.sizeSp));
    }

    @Override
    protected void render(@NonNull Me m) {
        me.avatar.setAvatar(m.avatar);
        me.avatar.setStoryAlias(m.alias);
        me.alias.setText(m.alias);
        value(bell, a.getString(m.pushEnabled ? R.string.room_on : R.string.room_off));
        value(lock, a.getString(m.hasPassword ? R.string.room_on : R.string.room_off));
    }
}
