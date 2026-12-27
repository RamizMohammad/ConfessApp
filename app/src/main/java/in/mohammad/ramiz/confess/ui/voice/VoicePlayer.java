package in.mohammad.ramiz.confess.ui.voice;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaDataSource;
import android.media.MediaPlayer;
import android.os.Bundle;
import android.util.LruCache;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

import in.mohammad.ramiz.confess.data.api.ApiCallback;
import in.mohammad.ramiz.confess.data.api.ApiException;
import in.mohammad.ramiz.confess.data.repo.VoiceRepository;
import in.mohammad.ramiz.confess.ui.components.Say;
import okhttp3.ResponseBody;

/**
 * One voice at a time, anywhere in the app. Recordings are only ever in memory (the last few), never a file on the
 * phone. It stops when the page is left, and when something else needs the sound. Main thread only.
 */
public final class VoicePlayer {

    /** My own recording, before it's out. */
    static final String MINE = "mine";

    private static final LruCache<String, byte[]> HEARD = new LruCache<>(4);
    private static final Set<VoiceStrip> STRIPS = Collections.newSetFromMap(new WeakHashMap<>());

    @Nullable private static MediaPlayer player;
    @Nullable private static String now;
    private static boolean loading;
    @Nullable private static retrofit2.Call<ResponseBody> call;
    @Nullable private static AudioFocusRequest focus;

    private VoicePlayer() { }

    public static void install(@NonNull Application app) {
        app.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override public void onActivityPaused(@NonNull Activity a) { stop(a); }
            @Override public void onActivityCreated(@NonNull Activity a, @Nullable Bundle b) { }
            @Override public void onActivityStarted(@NonNull Activity a) { }
            @Override public void onActivityResumed(@NonNull Activity a) { }
            @Override public void onActivityStopped(@NonNull Activity a) { }
            @Override public void onActivitySaveInstanceState(@NonNull Activity a, @NonNull Bundle b) { }
            @Override public void onActivityDestroyed(@NonNull Activity a) { }
        });
    }

    static void watch(@NonNull VoiceStrip s) { STRIPS.add(s); }

    static boolean is(@Nullable String key) { return key != null && key.equals(now); }

    static boolean loading(@Nullable String key) { return is(key) && loading; }

    static boolean playing(@Nullable String key) {
        return is(key) && player != null && !loading && player.isPlaying();
    }

    /** 0 to 1 of the one that's on. */
    static float at(@Nullable String key) {
        if (!is(key) || player == null || loading) return 0f;
        int all = player.getDuration();
        return all <= 0 ? 0f : Math.min(1f, player.getCurrentPosition() / (float) all);
    }

    static void seek(@NonNull String key, float to) {
        if (is(key) && player != null && !loading) player.seekTo(Math.round(player.getDuration() * Math.max(0f, Math.min(1f, to))));
        tell();
    }

    /** @param mine my recording that isn't out yet; null = fetch the confession's */
    static void toggle(@NonNull Context c, @NonNull String key, @Nullable byte[] mine) {
        if (is(key)) {
            if (loading) {
                stop(c);
            } else if (player != null && player.isPlaying()) {
                player.pause();
                quiet(c);
            } else if (player != null && mayPlay(c)) {
                player.start();
            }
            tell();
            return;
        }
        stop(c);
        now = key;
        byte[] here = mine != null ? mine : HEARD.get(key);
        if (here != null) {
            play(c, key, here);
            return;
        }
        loading = true;
        tell();
        Context app = c.getApplicationContext();
        call = new VoiceRepository().sound(key, new ApiCallback<ResponseBody>() {
            @Override public void onSuccess(ResponseBody body) {
                if (!is(key)) return;
                try {
                    byte[] sound = body.bytes();                 // already in memory (Retrofit reads it whole)
                    HEARD.put(key, sound);
                    play(app, key, sound);
                } catch (IOException e) {
                    onError(ApiException.offline(e));
                }
            }
            @Override public void onError(ApiException e) {
                if (!is(key)) return;
                stop(app);
                Say.bad(app, e.userMessage(app));
            }
        });
    }

    private static void play(@NonNull Context c, @NonNull String key, @NonNull byte[] sound) {
        loading = true;
        MediaPlayer p = new MediaPlayer();
        player = p;
        p.setAudioAttributes(attributes());
        p.setOnPreparedListener(x -> {
            if (player != p) return;
            loading = false;
            if (mayPlay(c)) p.start();
            tell();
        });
        p.setOnCompletionListener(x -> {
            if (player != p) return;
            p.seekTo(0);
            quiet(c);
            tell();
        });
        p.setOnErrorListener((x, what, extra) -> {
            if (player == p) {
                stop(c);
                Say.bad(c, in.mohammad.ramiz.confess.R.string.voice_no_play);
            }
            return true;
        });
        try {
            p.setDataSource(new Memory(sound));
            p.prepareAsync();
        } catch (RuntimeException e) {
            stop(c);
            Say.bad(c, in.mohammad.ramiz.confess.R.string.voice_no_play);
        }
        tell();
    }

    public static void stop(@NonNull Context c) {
        if (now == null) return;
        now = null;
        loading = false;
        if (call != null) call.cancel();
        call = null;
        if (player != null) player.release();
        player = null;
        quiet(c);
        tell();
    }

    /** Signed out: nothing of it stays. */
    public static void forget(@NonNull Context c) {
        HEARD.evictAll();
        new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> stop(c));
    }

    private static void tell() {
        for (VoiceStrip s : new ArrayList<>(STRIPS)) if (s != null) s.look();
    }

    @NonNull
    private static AudioAttributes attributes() {
        return new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build();
    }

    private static boolean mayPlay(@NonNull Context c) {
        AudioManager m = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        if (m == null) return true;
        if (focus == null) {
            Context app = c.getApplicationContext();
            focus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT).setAudioAttributes(attributes())
                    .setOnAudioFocusChangeListener(change -> {
                        if (change < 0) stop(app);               // a call, or music somewhere else
                    }).build();
        }
        return m.requestAudioFocus(focus) != AudioManager.AUDIOFOCUS_REQUEST_FAILED;
    }

    private static void quiet(@NonNull Context c) {
        AudioManager m = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        if (m != null && focus != null) m.abandonAudioFocusRequest(focus);
    }

    private static final class Memory extends MediaDataSource {
        private final byte[] all;

        Memory(@NonNull byte[] all) { this.all = all; }

        @Override public int readAt(long at, byte[] to, int offset, int size) {
            if (at >= all.length) return -1;
            int n = (int) Math.min(size, all.length - at);
            System.arraycopy(all, (int) at, to, offset, n);
            return n;
        }

        @Override public long getSize() { return all.length; }

        @Override public void close() { }
    }
}
