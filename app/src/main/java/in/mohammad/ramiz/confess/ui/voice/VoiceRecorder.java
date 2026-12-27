package in.mohammad.ramiz.confess.ui.voice;

import android.content.Context;
import android.media.MediaRecorder;
import android.os.SystemClock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** Records one voice into the app's own cache (nobody else can read it): AAC, one channel, 2 minutes at most. */
final class VoiceRecorder {

    static final int MOST_MS = 120_000, LEAST_MS = 1_000, BARS = 48;

    private final Context c;
    private final Runnable full;
    private final List<Integer> levels = new ArrayList<>();
    @Nullable private MediaRecorder r;
    @Nullable private File file;
    private long from;
    private int ms;

    /** @param full the two minutes are over */
    VoiceRecorder(@NonNull Context c, @NonNull Runnable full) {
        this.c = c.getApplicationContext();
        this.full = full;
    }

    /** Everything ever recorded and left behind (the app was closed meanwhile). */
    static void sweep(@NonNull Context c, @Nullable File but) {
        File[] old = folder(c).listFiles();
        if (old != null) for (File f : old) if (!f.equals(but)) f.delete();
    }

    @NonNull
    private static File folder(@NonNull Context c) {
        File d = new File(c.getCacheDir(), "voice");
        d.mkdirs();
        return d;
    }

    /** @return false when the microphone can't be had (a call, another app) */
    boolean start() {
        drop();
        levels.clear();
        ms = 0;
        file = new File(folder(c), System.currentTimeMillis() + ".m4a");
        MediaRecorder m = new MediaRecorder(c);
        try {
            m.setAudioSource(MediaRecorder.AudioSource.MIC);
            m.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
            m.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
            m.setAudioChannels(1);
            m.setAudioSamplingRate(44_100);
            m.setAudioEncodingBitRate(64_000);
            m.setMaxDuration(MOST_MS);
            m.setOnInfoListener((x, what, extra) -> {
                if (what == MediaRecorder.MEDIA_RECORDER_INFO_MAX_DURATION_REACHED) full.run();
            });
            m.setOutputFile(file);
            m.prepare();
            m.start();
        } catch (IOException | RuntimeException e) {
            m.release();
            drop();
            return false;
        }
        r = m;
        from = SystemClock.elapsedRealtime();
        return true;
    }

    boolean on() { return r != null; }

    int ms() { return r == null ? ms : (int) Math.min(MOST_MS, SystemClock.elapsedRealtime() - from); }

    /** How loud since the last time it was asked, 0 to 1. */
    float level() {
        if (r == null) return 0f;
        int l;
        try {
            l = r.getMaxAmplitude();
        } catch (IllegalStateException e) {
            l = 0;
        }
        levels.add(l);
        return (float) Math.sqrt(Math.min(1f, l / 20_000f));
    }

    /** @return true when there is something to hear */
    boolean stop() {
        MediaRecorder m = r;
        if (m == null) return file != null;
        ms = ms();
        r = null;
        boolean ok = ms >= LEAST_MS;
        try {
            m.stop();
        } catch (RuntimeException e) {                         // stopped before there was any sound
            ok = false;
        }
        m.release();
        if (!ok) drop();
        return ok;
    }

    void drop() {
        MediaRecorder m = r;
        r = null;
        if (m != null) {
            try {
                m.stop();
            } catch (RuntimeException ignored) { }
            m.release();
        }
        if (file != null) file.delete();
        file = null;
    }

    @Nullable
    File file() { return file; }

    /** Its shape: 48 bars, the loudest one full, as the server wants them. */
    @NonNull
    String wave() {
        int n = levels.size(), top = 1;
        for (int l : levels) top = Math.max(top, l);
        StringBuilder s = new StringBuilder(BARS);
        for (int i = 0; i < BARS; i++) {
            int a = i * n / BARS, b = Math.max(a + 1, (i + 1) * n / BARS), most = 0;
            for (int k = a; k < b && k < n; k++) most = Math.max(most, levels.get(k));
            s.append(Character.forDigit(Math.max(1, Math.round((float) Math.sqrt(most / (float) top) * 31)), 32));
        }
        return s.toString();
    }
}
