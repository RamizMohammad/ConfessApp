package in.mohammad.ramiz.confess.letty.android;

import android.os.SystemClock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.List;

import in.mohammad.ramiz.confess.letty.Agent;
import in.mohammad.ramiz.confess.letty.Fmt;

/**
 * Letty Brain on llama.cpp. Loaded only while Letty's screen is open; {@link #close()} frees it.
 * Short context (1024 tokens) and short replies keep it fast on 4 GB phones.
 */
public final class NativeBrain implements Agent.Brain, AutoCloseable {

    public static final int N_CTX = 1024;
    public static final int MAX_TOKENS = 220;

    private long handle;

    private NativeBrain(long handle) { this.handle = handle; }

    @Nullable
    public static NativeBrain open(@NonNull File gguf) {
        int cores = Runtime.getRuntime().availableProcessors();
        int threads = Math.max(2, Math.min(4, cores - 2));
        long h = LettyNative.load(gguf.getAbsolutePath(), threads, N_CTX);
        return h == 0 ? null : new NativeBrain(h);
    }

    @Override
    public synchronized Result generate(Fmt.Persona persona, List<Fmt.Turn> turns, float temperature, Sink sink) {
        if (handle == 0) return new Result("", 0, 0);
        byte[] prompt = Fmt.prompt(persona, turns).getBytes(StandardCharsets.UTF_8);
        final long t0 = SystemClock.elapsedRealtime();
        final long[] first = {0};
        final int[] pieces = {0};
        final ByteArrayOutputStream acc = new ByteArrayOutputStream();
        final int[] shownLen = {0};
        byte[] all = LettyNative.generate(handle, prompt, temperature, 0.9f, MAX_TOKENS, utf8 -> {
            if (first[0] == 0) first[0] = SystemClock.elapsedRealtime() - t0;
            pieces[0]++;
            acc.write(utf8, 0, utf8.length);
            // decode everything so far; a half character at the end shows up as U+FFFD — hold it back
            String text = new String(acc.toByteArray(), StandardCharsets.UTF_8);
            while (text.endsWith("�")) text = text.substring(0, text.length() - 1);
            if (text.length() > shownLen[0]) {
                sink.piece(text.substring(shownLen[0]));
                shownLen[0] = text.length();
            }
        });
        long total = SystemClock.elapsedRealtime() - t0;
        float tokS = pieces[0] / Math.max(0.001f, (total - first[0]) / 1000f);
        return new Result(new String(all, StandardCharsets.UTF_8).replace(Fmt.EOT, "").trim(), first[0], tokS);
    }

    public void stop() {
        long h = handle;
        if (h != 0) LettyNative.stop(h);
    }

    @Override
    public synchronized void close() {
        if (handle != 0) {
            LettyNative.free(handle);
            handle = 0;
        }
    }
}
