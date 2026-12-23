package in.mohammad.ramiz.confess.data.model;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/** GET / PUT api/v2/posts/{id}/translation: a confession's translation (made on readers' phones). */
public class PostTranslation {

    /** Null when nobody's phone has translated it into this language yet. */
    @Nullable public Item translation;

    public static class Item {
        public String lang;
        public String sourceLang;
        public String text;
        /** Everyone gets it (more than one phone made the same text), not only me. */
        public boolean shared;
    }

    /** What this phone made (ML Kit), shared so the next reader needn't translate it again. */
    public static class Request {
        public final String lang, sourceLang, text;

        public Request(@NonNull String lang, @NonNull String sourceLang, @NonNull String text) {
            this.lang = lang;
            this.sourceLang = sourceLang;
            this.text = text;
        }
    }
}
