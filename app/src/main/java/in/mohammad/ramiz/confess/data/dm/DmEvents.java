package in.mohammad.ramiz.confess.data.dm;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

/** What message screens listen to. Posted from the DM thread; observed on the main thread. */
public final class DmEvents {

    private DmEvents() { }

    /** NONE: no keys here yet (set up automatically) · SETTING_UP: making them · FAILED: that didn't work. */
    public enum Setup { UNKNOWN, OFF, NONE, SETTING_UP, FAILED, PENDING, ACTIVE }

    /** Someone is typing in a chat (on = false: stopped). */
    public static final class Typing {
        public final String conv;
        public final boolean on;
        public final long at = System.currentTimeMillis();

        Typing(String conv, boolean on) {
            this.conv = conv;
            this.on = on;
        }
    }

    private static final MutableLiveData<Long> changes = new MutableLiveData<>(0L);
    private static final MutableLiveData<Typing> typing = new MutableLiveData<>();
    private static final MutableLiveData<Setup> setup = new MutableLiveData<>(Setup.UNKNOWN);
    private static final MutableLiveData<Integer> unread = new MutableLiveData<>(0);
    private static final MutableLiveData<Long> devices = new MutableLiveData<>(0L);

    /** Messages / chats changed somewhere: screens re-read the store. */
    @NonNull public static LiveData<Long> changes() { return changes; }

    @NonNull public static LiveData<Typing> typing() { return typing; }

    @NonNull public static LiveData<Setup> setup() { return setup; }

    /** Unread messages + waiting requests (the feed's paper-plane dot). */
    @NonNull public static LiveData<Integer> unread() { return unread; }

    /** My device list changed (a new one waits for approval…). */
    @NonNull public static LiveData<Long> devices() { return devices; }

    static void changed() {
        changes.postValue(System.nanoTime());
    }

    static void typing(@NonNull String conv, boolean on) {
        typing.postValue(new Typing(conv, on));
    }

    static void setup(@NonNull Setup s) {
        setup.postValue(s);
    }

    @Nullable
    public static Setup currentSetup() {
        return setup.getValue();
    }

    static void unread(int n) {
        unread.postValue(n);
    }

    static void devicesChanged() {
        devices.postValue(System.nanoTime());
    }
}
