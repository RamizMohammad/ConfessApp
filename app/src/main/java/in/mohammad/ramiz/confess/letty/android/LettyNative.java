package in.mohammad.ramiz.confess.letty.android;

import android.content.Context;
import android.util.Log;

import androidx.annotation.NonNull;

import in.mohammad.ramiz.confess.BuildConfig;

/** JNI to libletty.so (llama.cpp). Only built and loaded in LETTY_BETA builds. */
public final class LettyNative {

    /** Receives UTF-8 bytes of each generated piece (may end mid-character). */
    public interface Sink { void onPiece(byte[] utf8); }

    private static volatile boolean ready;

    private LettyNative() { }

    /** Loads the library and the CPU backend variants once. False if this build has no native Letty. */
    public static synchronized boolean ensure(@NonNull Context c) {
        if (ready) return true;
        if (!BuildConfig.LETTY_BETA) return false;
        try {
            System.loadLibrary("letty");
            init(c.getApplicationInfo().nativeLibraryDir);
            ready = true;
        } catch (Throwable t) {
            Log.e("LettyNative", "native Letty unavailable", t);
            ready = false;
        }
        return ready;
    }

    static native void init(String nativeLibDir);
    static native long load(String path, int threads, int nCtx);
    static native byte[] generate(long handle, byte[] promptUtf8, float temperature, float topP, int maxTokens, Sink sink);
    static native void stop(long handle);
    static native void free(long handle);
}
