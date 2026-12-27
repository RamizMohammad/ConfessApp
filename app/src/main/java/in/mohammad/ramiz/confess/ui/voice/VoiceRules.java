package in.mohammad.ramiz.confess.ui.voice;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.view.LayoutInflater;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.gson.JsonObject;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Haptics;
import in.mohammad.ramiz.confess.data.api.ApiCallback;
import in.mohammad.ramiz.confess.data.api.ApiException;
import in.mohammad.ramiz.confess.data.model.Me;
import in.mohammad.ramiz.confess.data.repo.VoiceRepository;
import in.mohammad.ramiz.confess.data.session.SessionManager;
import in.mohammad.ramiz.confess.databinding.PopVoiceRulesBinding;
import in.mohammad.ramiz.confess.ui.components.ConfessDialog;
import in.mohammad.ramiz.confess.ui.components.Pop;

/**
 * What somebody has to know before their voice is out there, and agree to once: it can be recognised, nobody checks it
 * first, how it is kept, what happens when it's deleted. The server keeps the yes with its version and the moment
 * (users.voice_ok): change these words and raise {@link #VERSION} together with VOICE_RULES there, and everybody is
 * asked again. Who listens is told once that nobody checked it.
 */
public final class VoiceRules {

    /** The version of the words in strings_voice. */
    public static final int VERSION = 1;
    private static final String PREFS = "voice", KEY_HEARD = "listening_told";

    private VoiceRules() { }

    /** Switched on at the server, and this app knows the rules that count there. */
    public static boolean available(@Nullable Me me) {
        return me != null && me.voiceRules == VERSION;
    }

    public static void before(@NonNull Activity a, @NonNull Me me, @NonNull Runnable agreed) {
        if (me.voiceOk == VERSION) agreed.run();
        else show(a, agreed);
    }

    private static void show(@NonNull Activity a, @NonNull Runnable agreed) {
        PopVoiceRulesBinding v = PopVoiceRulesBinding.inflate(LayoutInflater.from(a));
        Pop pop = new Pop(a, v.getRoot());
        v.agree.setEnabled(false);
        v.read.setOnCheckedChangeListener((x, on) -> {
            Haptics.tick(a);
            v.agree.setEnabled(on);
        });
        v.no.setOnClickListener(x -> pop.dismiss());
        v.agree.setOnClickListener(x -> {
            v.agree.setEnabled(false);
            v.read.setEnabled(false);
            v.wrong.setVisibility(View.GONE);
            new VoiceRepository().agree(VERSION, new ApiCallback<JsonObject>() {
                @Override public void onSuccess(JsonObject done) {
                    Me me = SessionManager.get().cachedMe();
                    if (me != null) {
                        me.voiceOk = VERSION;
                        SessionManager.get().cacheMe(me);
                    }
                    pop.dismiss();
                    if (!a.isFinishing() && !a.isDestroyed()) agreed.run();
                }
                @Override public void onError(ApiException e) {
                    v.read.setEnabled(true);
                    v.agree.setEnabled(true);
                    v.wrong.setText(e.userMessage(a));
                    v.wrong.setVisibility(View.VISIBLE);
                }
            });
        });
        pop.show(null, false);
    }

    /** The first voice somebody wants to hear: one card, once. */
    static void beforeListening(@NonNull Context c, @NonNull Runnable go) {
        SharedPreferences p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        if (p.getBoolean(KEY_HEARD, false)) {
            go.run();
            return;
        }
        ConfessDialog.with(c).icon(R.drawable.ic_mic).title(R.string.voice_hear_title).body(R.string.voice_hear_body)
                .primary(R.string.voice_hear_go, d -> {
                    p.edit().putBoolean(KEY_HEARD, true).apply();
                    d.dismiss();
                    go.run();
                })
                .secondary(R.string.action_cancel, null)
                .show();
    }
}
