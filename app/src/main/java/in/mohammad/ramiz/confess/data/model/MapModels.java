package in.mohammad.ramiz.confess.data.model;

import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;

/** Confess Map (server 4.8). */
public final class MapModels {

    private MapModels() { }

    public static final String EVERYONE = "everyone", FOLLOWERS = "followers", MUTUALS = "mutuals";

    /** GET / POST map/settings. */
    public static class Settings {
        public boolean enabled;
        public boolean ghost;
        public String audience = EVERYONE;
        public boolean hasLocation;
        @Nullable public String locatedAt;
        /** POST map/location only: whether the (blurred) place was kept. */
        public boolean saved;
        /** My mood badge key (4.9), or null. */
        @Nullable public String mood;
    }

    public static class SettingsRequest {
        @Nullable public final Boolean enabled, ghost;
        @Nullable public final String audience;
        /** A mood key, "" = clear, null = leave as is. */
        @Nullable public String mood;

        public SettingsRequest(@Nullable Boolean enabled, @Nullable Boolean ghost, @Nullable String audience) {
            this.enabled = enabled;
            this.ghost = ghost;
            this.audience = audience;
        }
    }

    /** GET map/friends: the tray. */
    public static class Friends {
        public List<Pin> people = new ArrayList<>();
    }

    /** GET map/area: confessions around here. */
    public static class AreaPosts {
        public List<Post> posts = new ArrayList<>();
    }

    public static class LocationRequest {
        public final double lat, lng;

        public LocationRequest(double lat, double lng) {
            this.lat = lat;
            this.lng = lng;
        }
    }

    /** A person's pin — already blurred to their area by the server. */
    public static class Pin {
        public String alias;
        @Nullable public String avatar;
        public double lat, lng;
        public boolean following;
        @Nullable public String locatedAt;
        @Nullable public String mood;
    }

    /** An anonymous crowd (≥ 3 people). */
    public static class Cluster {
        public double lat, lng;
        public int count;
    }

    /** GET map/view. */
    public static class View {
        public Settings settings = new Settings();
        @Nullable public Pin me;
        public List<Pin> people = new ArrayList<>();
        public List<Cluster> clusters = new ArrayList<>();
    }
}
