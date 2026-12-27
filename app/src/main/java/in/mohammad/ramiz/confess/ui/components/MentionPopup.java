package in.mohammad.ramiz.confess.ui.components;

import android.content.Context;
import android.graphics.drawable.ColorDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.Layout;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.PopupWindow;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.data.api.ApiCallback;
import in.mohammad.ramiz.confess.data.api.ApiClient;
import in.mohammad.ramiz.confess.data.api.ApiException;
import in.mohammad.ramiz.confess.data.api.Calls;
import in.mohammad.ramiz.confess.databinding.ItemMentionSuggestionBinding;
import in.mohammad.ramiz.confess.databinding.ViewMentionPopupBinding;

/**
 * Type "@" in a text field → a small list of people you follow, under the line you're typing on,
 * narrowing as you type ("@ra" → @rania, @ravi_k). Tap one → "@ravi_k " goes in. Server:
 * GET users/me/mention-suggestions (people I follow, alias starting with what's typed).
 *
 *   MentionPopup.attach(editText);
 *
 * Doesn't take focus, so the keyboard stays up and typing carries on; it closes when the word under
 * the cursor stops being an @mention (space, punctuation, cursor moved away) or the field is gone.
 */
public final class MentionPopup {

    private static final int LIMIT = 8;
    private static final long DEBOUNCE_MS = 150;

    private final EditText edit;
    private final PopupWindow popup;
    private final ViewMentionPopupBinding v;
    private final Adapter adapter = new Adapter();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Map<String, List<Person>> cache = new HashMap<>();

    /** Where the "@" of the word being typed is, or -1. */
    private int atIndex = -1;
    @Nullable private String query;
    @Nullable private Runnable pending;
    private boolean inserting;

    static final class Person {
        final String alias, about, avatar;

        Person(String alias, String about, String avatar) {
            this.alias = alias;
            this.about = about;
            this.avatar = avatar;
        }
    }

    public static MentionPopup attach(@NonNull EditText edit) {
        return new MentionPopup(edit);
    }

    private MentionPopup(@NonNull EditText edit) {
        this.edit = edit;
        Context ctx = edit.getContext();
        v = ViewMentionPopupBinding.inflate(LayoutInflater.from(ctx));
        v.list.setLayoutManager(new LinearLayoutManager(ctx));
        v.list.setAdapter(adapter);
        popup = new PopupWindow(v.getRoot(), dp(280), ViewGroup.LayoutParams.WRAP_CONTENT, false);
        popup.setBackgroundDrawable(new ColorDrawable(0));          // the layout draws its own
        popup.setOutsideTouchable(true);
        popup.setElevation(dp(8));
        popup.setAnimationStyle(R.style.Animation_Confess_Menu_TopStart);
        popup.setInputMethodMode(PopupWindow.INPUT_METHOD_NEEDED);   // sits above the keyboard

        edit.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }

            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }

            @Override public void afterTextChanged(Editable s) {
                if (!inserting) check();
            }
        });
        // Cursor moved without typing (tap elsewhere in the text).
        edit.setOnClickListener(x -> check());
        edit.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(@NonNull View view) { }

            @Override public void onViewDetachedFromWindow(@NonNull View view) {
                dismiss();
            }
        });
        edit.setOnFocusChangeListener((x, has) -> {
            if (!has) dismiss();
        });
    }

    // ── Is the cursor on an @word? ────────────────────────────────────────

    private void check() {
        Editable t = edit.getText();
        int cur = edit.getSelectionStart();
        if (t == null || cur < 0 || cur != edit.getSelectionEnd()) {
            dismiss();
            return;
        }
        int i = cur;
        while (i > 0 && word(t.charAt(i - 1)) && cur - i < 15) i--;
        if (i == 0 || t.charAt(i - 1) != '@') {
            dismiss();
            return;
        }
        int at = i - 1;
        if (at > 0) {
            char before = t.charAt(at - 1);
            if (word(before) || before == '@' || before == '.') {         // an e-mail, not a mention
                dismiss();
                return;
            }
        }
        atIndex = at;
        String q = t.subSequence(i, cur).toString();
        if (q.equals(query) && popup.isShowing()) {
            place();
            return;
        }
        query = q;
        if (pending != null) main.removeCallbacks(pending);
        List<Person> known = cache.get(q.toLowerCase());
        if (known != null) {
            show(known);
            return;
        }
        pending = () -> fetch(q);
        main.postDelayed(pending, q.isEmpty() ? 0 : DEBOUNCE_MS);
    }

    private static boolean word(char c) {
        return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || c == '_';
    }

    private void fetch(@NonNull String q) {
        Calls.enqueue(ApiClient.api().mentionSuggestions(q, LIMIT), new ApiCallback<JsonObject>() {
            @Override public void onSuccess(JsonObject d) {
                List<Person> people = new ArrayList<>();
                JsonElement users = d.get("users");
                if (users != null && users.isJsonArray()) {
                    JsonArray arr = users.getAsJsonArray();
                    for (JsonElement e : arr) {
                        JsonObject o = e.getAsJsonObject();
                        people.add(new Person(str(o, "alias"), str(o, "about"), str(o, "avatar")));
                    }
                }
                cache.put(q.toLowerCase(), people);
                if (q.equals(query) && atIndex >= 0) show(people);
            }

            @Override public void onError(ApiException e) {
                dismiss();
            }
        });
    }

    private static String str(JsonObject o, String k) {
        JsonElement e = o.get(k);
        return e == null || e.isJsonNull() ? "" : e.getAsString();
    }

    // ── Showing it ────────────────────────────────────────────────────────

    private void show(@NonNull List<Person> people) {
        if (!edit.isAttachedToWindow() || !edit.hasFocus()) return;
        if (people.isEmpty() && (query == null || query.isEmpty())) {      // follows no one yet
            dismiss();
            return;
        }
        adapter.set(people);
        v.empty.setVisibility(people.isEmpty() ? View.VISIBLE : View.GONE);
        v.list.setVisibility(people.isEmpty() ? View.GONE : View.VISIBLE);
        place();
    }

    /** Under the line being typed, starting at its "@" (kept on screen). */
    private void place() {
        Layout layout = edit.getLayout();
        if (layout == null || atIndex < 0) return;
        int line = layout.getLineForOffset(Math.min(atIndex, edit.length()));
        int lineBottom = layout.getLineBottom(line) + edit.getTotalPaddingTop() - edit.getScrollY();
        int x = (int) layout.getPrimaryHorizontal(atIndex) + edit.getTotalPaddingLeft() - edit.getScrollX();
        int width = Math.min(dp(280), Math.max(dp(200), edit.getWidth()));
        x = Math.max(0, Math.min(x - dp(12), edit.getWidth() - width));
        int yoff = lineBottom - edit.getHeight() + dp(4);                // showAsDropDown measures from the bottom
        if (popup.isShowing()) {
            popup.update(edit, x, yoff, width, ViewGroup.LayoutParams.WRAP_CONTENT);
        } else {
            popup.setWidth(width);
            popup.showAsDropDown(edit, x, yoff);
        }
    }

    public void dismiss() {
        atIndex = -1;
        query = null;
        if (pending != null) main.removeCallbacks(pending);
        pending = null;
        if (popup.isShowing()) popup.dismiss();
    }

    /** Swap the typed "@ra" (and the rest of that word) for "@rania ". */
    private void pick(@NonNull Person p) {
        Editable t = edit.getText();
        if (t == null || atIndex < 0 || atIndex >= t.length()) {
            dismiss();
            return;
        }
        int end = atIndex + 1;
        while (end < t.length() && word(t.charAt(end))) end++;
        boolean spaceAfter = end < t.length() && Character.isWhitespace(t.charAt(end));
        String insert = "@" + p.alias + (spaceAfter ? "" : " ");
        int at = atIndex;
        inserting = true;
        t.replace(at, end, insert);
        inserting = false;
        edit.setSelection(Math.min(t.length(), at + insert.length() + (spaceAfter ? 1 : 0)));
        dismiss();
    }

    private int dp(int v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                edit.getResources().getDisplayMetrics()));
    }

    // ── List ──────────────────────────────────────────────────────────────

    private final class Adapter extends RecyclerView.Adapter<Adapter.Row> {
        private final List<Person> items = new ArrayList<>();

        @SuppressWarnings("NotifyDataSetChanged")
        void set(@NonNull List<Person> people) {
            items.clear();
            items.addAll(people);
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public Row onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new Row(ItemMentionSuggestionBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull Row h, int position) {
            Person p = items.get(position);
            h.b.alias.setText("@" + p.alias);
            h.b.about.setText(p.about);
            h.b.about.setVisibility(p.about.trim().isEmpty() ? View.GONE : View.VISIBLE);
            h.b.avatar.setAvatar(p.avatar.isEmpty() ? null : p.avatar);
            h.b.getRoot().setOnClickListener(x -> pick(p));
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        final class Row extends RecyclerView.ViewHolder {
            final ItemMentionSuggestionBinding b;

            Row(ItemMentionSuggestionBinding b) {
                super(b.getRoot());
                this.b = b;
            }
        }
    }
}
