package in.mohammad.ramiz.confess.ui.settings;

import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;

import com.google.android.material.snackbar.Snackbar;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Haptics;
import in.mohammad.ramiz.confess.data.api.ApiCallback;
import in.mohammad.ramiz.confess.data.api.ApiException;
import in.mohammad.ramiz.confess.data.model.Person;
import in.mohammad.ramiz.confess.data.model.PersonPage;
import in.mohammad.ramiz.confess.data.repo.UserRepository;
import in.mohammad.ramiz.confess.databinding.ViewRoomPersonBinding;
import in.mohammad.ramiz.confess.databinding.ViewRoomRowBinding;
import in.mohammad.ramiz.confess.ui.components.Note;

/**
 * The sign on the door: the people I've blocked, the newest first, page by page. Unblocking somebody turns the sign over
 * ({@link DoorSign}).
 */
final class BlockedPage extends RoomPage {

    private static final float AHEAD = 500;

    private final UserRepository users = new UserRepository();
    private final LinearLayout list, none;
    private final ViewRoomRowBinding retry;
    private final Rows<Person> rows;
    private final Paint grey = new Paint();
    private boolean asking, shown;

    BlockedPage(@NonNull SettingsActivity a) {
        super(a, RoomView.BLOCKED);
        ColorMatrix less = new ColorMatrix(), dim = new ColorMatrix();
        less.setSaturation(0f);
        dim.setScale(.72f, .72f, .72f, 1f);
        less.postConcat(dim);
        grey.setColorFilter(new ColorMatrixColorFilter(less));

        TextView say = text(R.string.room_x_say, R.style.TextAppearance_Confess_Support, R.color.text_soft);
        say.setTextSize(14);
        say.setPadding(px(4), 0, px(4), 0);
        add(say);

        list = plate();
        list.setVisibility(View.GONE);
        rows = new Rows<>(list, BlockedPage::key, new Rows.Look<Person>() {
            @NonNull
            @Override
            public View make(@NonNull ViewGroup in) {
                ViewRoomPersonBinding r = ViewRoomPersonBinding.inflate(LayoutInflater.from(a), in, false);
                r.row.setBackground(null);
                r.avatar.setLayerType(View.LAYER_TYPE_HARDWARE, grey);
                r.button.setVisibility(View.VISIBLE);
                return r.getRoot();
            }

            @Override
            public void bind(@NonNull View row, @NonNull Person p) {
                ViewRoomPersonBinding r = ViewRoomPersonBinding.bind(row);
                r.avatar.setAvatar(p.avatar);
                r.alias.setText(p.alias);
                r.button.setContentDescription(a.getString(R.string.room_x_unblock_cd, p.alias));
                r.button.setOnClickListener(v -> unblock(p));
            }
        });

        none = new LinearLayout(a);
        none.setOrientation(LinearLayout.VERTICAL);
        none.setPadding(px(24), px(22), px(24), px(26));
        TextView t = text(R.string.room_x_none, R.style.TextAppearance_Confess_Section, R.color.text_primary);
        t.setTextSize(19);
        t.setGravity(Gravity.CENTER);
        none.addView(t, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        t = text(R.string.room_x_none_sub, R.style.TextAppearance_Confess_Support, R.color.text_secondary);
        t.setTextSize(15);
        t.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = px(6);
        none.addView(t, lp);
        none.setVisibility(View.GONE);
        add(none);

        LinearLayout again = plate();
        again.setVisibility(View.GONE);
        retry = row(again, R.drawable.ic_refresh, R.string.action_retry, 0, this::opened);
        came(RoomThings.BLOCKED);
    }

    @NonNull
    private static String key(@NonNull Person p) {
        return p.alias.toLowerCase(Locale.ROOT);
    }

    private static int find(@NonNull List<Person> list, @NonNull Person p) {
        for (int i = 0; i < list.size(); i++) if (key(list.get(i)).equals(key(p))) return i;
        return -1;
    }

    @Override
    protected void opened() {
        a.ask(RoomThings.BLOCKED, e -> {
            if (a.at() != id) return;
            say(e);
            if (!shown) ((View) retry.row.getParent()).setVisibility(View.VISIBLE);
        });
    }

    @Override
    protected void came(int what) {
        List<Person> people = a.things().blocked;
        if (what != RoomThings.BLOCKED || people == null) return;
        boolean here = shown && a.at() == id, empty = people.isEmpty();
        rows.set(people, here);
        ((View) retry.row.getParent()).setVisibility(View.GONE);
        if (empty && here && list.getVisibility() == View.VISIBLE) {
            list.postDelayed(() -> {                               // the last one slides away first
                List<Person> now = a.things().blocked;
                if (now == null || !now.isEmpty()) return;
                list.setVisibility(View.GONE);
                none.setVisibility(View.VISIBLE);
                rise(none);
            }, 380);
        } else {
            list.setVisibility(empty ? View.GONE : View.VISIBLE);
            none.setVisibility(empty ? View.VISIBLE : View.GONE);
        }
        if (!shown) {
            shown = true;
            rise(list, none);
        }
        // Unblocked down to the last few: the next page
        if (here && people.size() < 8) more();
    }

    @Override
    protected void scrolled(int y) {
        if (column.getHeight() - y - scroll.getHeight() < AHEAD * dp) more();
    }

    private void more() {
        String from = a.things().blockedNext;
        if (asking || from == null) return;
        asking = true;
        users.blocked(from, new ApiCallback<PersonPage>() {
            @Override public void onSuccess(PersonPage page) {
                asking = false;
                RoomThings t = a.things();
                if (a.isDestroyed() || t.blocked == null || !from.equals(t.blockedNext)) return;
                List<Person> all = new ArrayList<>(t.blocked);
                for (Person p : page.users) if (find(all, p) < 0) all.add(p);
                t.blocked = all;
                t.blockedNext = page.nextCursor;
                a.changed(RoomThings.BLOCKED);
            }

            @Override public void onError(ApiException e) {
                asking = false;
            }
        });
    }

    private void unblock(@NonNull Person p) {
        RoomThings t = a.things();
        int at = t.blocked == null ? -1 : find(t.blocked, p);
        if (at < 0) return;
        Haptics.tick(a);
        put(p, -1);
        users.setBlocked(p.alias, false, new ApiCallback<JsonObject>() {
            @Override public void onSuccess(JsonObject r) { }

            @Override public void onError(ApiException e) {
                if (a.isDestroyed()) return;
                put(p, at);
                say(e);
            }
        });
    }

    /** Back on the list at that place, or off it (-1). */
    private void put(@NonNull Person p, int at) {
        RoomThings t = a.things();
        if (t.blocked == null) return;
        List<Person> now = new ArrayList<>(t.blocked);
        int i = find(now, p);
        if (i >= 0) now.remove(i);
        if (at >= 0) now.add(Math.min(at, now.size()), p);
        t.blocked = now;
        a.changed(RoomThings.BLOCKED);
    }

    private void say(@NonNull ApiException e) {
        Note.bad(a.root(), e.userMessage(a), Snackbar.LENGTH_LONG).show();
    }
}
