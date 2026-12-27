package in.mohammad.ramiz.confess.ui.voice;

import android.app.Activity;
import android.os.Handler;
import android.os.Looper;
import android.text.format.DateUtils;
import android.view.LayoutInflater;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.lifecycle.DefaultLifecycleObserver;
import androidx.lifecycle.LifecycleOwner;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Haptics;
import in.mohammad.ramiz.confess.databinding.PopVoiceBinding;
import in.mohammad.ramiz.confess.ui.components.Pop;
import in.mohammad.ramiz.confess.ui.util.Motion;

/**
 * Saying it: press, talk for up to two minutes, press again. Then it can be heard, said again, or used. Leaving the
 * app while it records only stops it; what was said is still there.
 */
public final class VoiceSheet {

    public interface Used {
        void voice(@NonNull File sound, @NonNull String wave, int ms);
    }

    private static final int EVERY_MS = 70;

    private final Activity a;
    private final PopVoiceBinding v;
    private final VoiceRecorder rec;
    private final Pop pop;
    private final Used used;
    private final Handler tick = new Handler(Looper.getMainLooper());
    private boolean taken;
    private final Runnable listen = new Runnable() {
        @Override public void run() {
            if (!recording()) return;
            v.live.add(VoiceSheet.this.level());
            clock();
            tick.postDelayed(this, EVERY_MS);
        }
    };
    private final DefaultLifecycleObserver life = new DefaultLifecycleObserver() {
        @Override public void onPause(@NonNull LifecycleOwner o) {
            if (recording()) end();
        }
    };

    private VoiceSheet(@NonNull Activity a, @NonNull Used used) {
        this.a = a;
        this.used = used;
        v = PopVoiceBinding.inflate(LayoutInflater.from(a));
        rec = new VoiceRecorder(a, this::end);
        v.record.setOnClickListener(x -> {
            if (recording()) end(); else begin();
        });
        v.again.setOnClickListener(x -> {
            VoicePlayer.stop(a);
            rec.drop();
            fresh();
        });
        v.use.setOnClickListener(x -> use());
        pop = new Pop(a, v.getRoot()).onClosed(this::closed);
        fresh();
    }

    public static void show(@NonNull Activity a, @NonNull Used used) {
        VoiceSheet s = new VoiceSheet(a, used);
        if (a instanceof LifecycleOwner) ((LifecycleOwner) a).getLifecycle().addObserver(s.life);
        s.pop.show(null, false);
    }

    /** Recordings left behind when the app was closed. @param but the one that's still on the page */
    public static void sweep(@NonNull Activity a, @androidx.annotation.Nullable File but) { VoiceRecorder.sweep(a, but); }

    private boolean recording() { return rec.on(); }

    private float level() { return rec.level(); }

    private void fresh() {
        v.live.clear();
        v.live.setVisibility(View.VISIBLE);
        v.heardBox.setVisibility(View.GONE);
        v.after.setVisibility(View.GONE);
        v.record.setVisibility(View.VISIBLE);
        v.record.setImageResource(R.drawable.ic_mic);
        v.record.setContentDescription(a.getString(R.string.voice_record));
        v.says.setText(R.string.voice_press);
        clock();
    }

    private void begin() {
        VoicePlayer.stop(a);
        if (!rec.start()) {
            Haptics.reject(a);
            v.says.setText(R.string.voice_no_mic);
            return;
        }
        Haptics.click(a);
        pop.cancelable(false);                                   // nothing is lost by touching beside it
        v.getRoot().setKeepScreenOn(true);
        v.record.setImageResource(R.drawable.ic_stop);
        v.record.setContentDescription(a.getString(R.string.voice_stop));
        v.says.setText(R.string.voice_stop_says);
        tick.post(listen);
    }

    private void end() {
        if (!recording()) return;
        tick.removeCallbacks(listen);
        Haptics.click(a);
        boolean something = rec.stop();
        pop.cancelable(true);
        v.getRoot().setKeepScreenOn(false);
        File f = rec.file();
        byte[] sound = null;
        if (something && f != null) {
            try {
                sound = Files.readAllBytes(f.toPath());
            } catch (IOException ignored) { }
        }
        if (sound == null) {
            fresh();
            v.says.setText(R.string.voice_short);
            return;
        }
        clock();
        v.heard.show(sound, rec.wave(), rec.ms());
        v.live.setVisibility(View.GONE);
        v.record.setVisibility(View.GONE);
        v.heardBox.setVisibility(View.VISIBLE);
        v.after.setVisibility(View.VISIBLE);
        v.says.setText(R.string.voice_listen_first);
        if (Motion.enabled()) for (View x : new View[]{v.heardBox, v.after}) {
            x.setAlpha(0f);
            x.animate().alpha(1f).setDuration(240).start();
        }
    }

    private void clock() {
        v.clock.setText(a.getString(R.string.voice_clock, time(rec.ms()), time(VoiceRecorder.MOST_MS)));
    }

    @NonNull
    static String time(int ms) {
        return DateUtils.formatElapsedTime(ms / 1000).replaceFirst("^0(?=\\d:)", "");
    }

    private void use() {
        File f = rec.file();
        if (f == null) return;
        taken = true;
        String wave = rec.wave();
        int ms = rec.ms();
        pop.dismiss();
        used.voice(f, wave, ms);
    }

    private void closed() {
        tick.removeCallbacks(listen);
        VoicePlayer.stop(a);
        if (a instanceof LifecycleOwner) ((LifecycleOwner) a).getLifecycle().removeObserver(life);
        if (!taken) rec.drop();
    }
}
