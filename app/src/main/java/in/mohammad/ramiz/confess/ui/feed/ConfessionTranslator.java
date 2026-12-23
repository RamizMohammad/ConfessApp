package in.mohammad.ramiz.confess.ui.feed;

import android.content.Context;
import android.util.LruCache;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.mlkit.common.model.DownloadConditions;
import com.google.mlkit.nl.languageid.LanguageIdentification;
import com.google.mlkit.nl.languageid.LanguageIdentifier;
import com.google.mlkit.nl.translate.TranslateLanguage;
import com.google.mlkit.nl.translate.Translation;
import com.google.mlkit.nl.translate.Translator;
import com.google.mlkit.nl.translate.TranslatorOptions;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Haptics;
import in.mohammad.ramiz.confess.data.api.ApiCallback;
import in.mohammad.ramiz.confess.data.api.ApiClient;
import in.mohammad.ramiz.confess.data.api.ApiException;
import in.mohammad.ramiz.confess.data.api.Calls;
import in.mohammad.ramiz.confess.data.locale.AppLanguage;
import in.mohammad.ramiz.confess.data.model.Post;
import in.mohammad.ramiz.confess.data.model.PostTranslation;
import in.mohammad.ramiz.confess.databinding.ItemConfessionCardBinding;
import in.mohammad.ramiz.confess.ui.components.Mentions;

/**
 * "Translate" under a confession written in another language than the app's.
 *
 * On the phone, with Google ML Kit: the confession never leaves it to be translated. The first
 * time a language is needed its pack (about 30 MB) downloads once. Before translating, the server
 * is asked whether the confession already has a translation into this language (made by other
 * readers' phones); after, the phone's result is shared so the next reader gets it at once. The
 * server hands one out to everyone only when more than one phone made the very same text.
 *
 * Shows "Translated from Hindi · See original" while translated. A sensitive confession keeps its
 * blur: the link only shows once it's revealed.
 */
public final class ConfessionTranslator {

    private static final String NONE = "-";                       // detected: nothing to offer

    /** postId → the language it was written in (ML Kit code), or NONE. */
    private static final LruCache<String, String> source = new LruCache<>(400);
    /** postId|lang → the translated text. */
    private static final LruCache<String, String> done = new LruCache<>(200);
    /** Confessions showing their translation right now. */
    private static final Set<String> showing = new HashSet<>();
    private static final Set<String> working = new HashSet<>();

    @Nullable private static LanguageIdentifier identifier;
    private static final LruCache<String, Translator> translators = new LruCache<String, Translator>(3) {
        @Override protected void entryRemoved(boolean evicted, String key, Translator old, Translator now) {
            if (old != null && old != now) old.close();
        }
    };

    private ConfessionTranslator() { }

    /** From PostCardBinder.bind, after the text is set. */
    public static void bind(@NonNull ItemConfessionCardBinding b, @NonNull Post post) {
        View link = b.translate;
        String id = post.postId;
        String text = post.text == null ? "" : post.text.trim();
        link.setTag(id);
        link.setVisibility(View.GONE);
        if (id == null || text.length() < 4 || post.burst != null || Sensitive.hidden(post)) return;
        String target = mlKit(AppLanguage.current(b.getRoot().getContext()).tag);
        if (target == null) return;

        String key = id + "|" + target;
        if (showing.contains(id) && done.get(key) != null) show(b, post, target, done.get(key), source.get(id));

        String src = source.get(id);
        if (src != null) {
            offer(b, post, target, src);
            return;
        }
        if (identifier == null) identifier = LanguageIdentification.getClient();
        identifier.identifyLanguage(text).addOnSuccessListener(tag -> {
            String code = "und".equals(tag) ? null : mlKit(tag);
            source.put(id, code == null ? NONE : code);
            if (id.equals(link.getTag())) offer(b, post, target, source.get(id));
        }).addOnFailureListener(e -> source.put(id, NONE));
    }

    /** Show the link when it was written in a language we can translate from, other than the app's. */
    private static void offer(@NonNull ItemConfessionCardBinding b, @NonNull Post post, @NonNull String target,
                              @NonNull String src) {
        if (NONE.equals(src) || src.equals(target)) return;
        String id = post.postId;
        Context ctx = b.getRoot().getContext();
        b.translate.setVisibility(View.VISIBLE);
        if (working.contains(id)) {
            b.translate.setText(R.string.translate_working);
        } else if (showing.contains(id)) {
            b.translate.setText(ctx.getString(R.string.translate_from, name(src), ctx.getString(R.string.translate_original)));
        } else {
            b.translate.setText(R.string.translate_action);
        }
        b.translate.setOnClickListener(v -> tap(b, post, target, src));
    }

    private static void tap(@NonNull ItemConfessionCardBinding b, @NonNull Post post, @NonNull String target,
                            @NonNull String src) {
        String id = post.postId;
        Context ctx = b.getRoot().getContext();
        if (working.contains(id)) return;
        Haptics.tick(ctx);
        if (showing.remove(id)) {                                 // back to the original
            b.text.setText(Mentions.linkify(ctx, post.text == null ? "" : post.text.trim()));
            offer(b, post, target, src);
            return;
        }
        String key = id + "|" + target;
        String have = done.get(key);
        if (have != null) {
            showing.add(id);
            show(b, post, target, have, src);
            return;
        }
        working.add(id);
        offer(b, post, target, src);
        // Someone's phone may have translated it already
        Calls.enqueue(ApiClient.api().postTranslation(id, AppLanguage.current(ctx).tag), new ApiCallback<PostTranslation>() {
            @Override public void onSuccess(PostTranslation r) {
                if (r != null && r.translation != null && r.translation.text != null) {
                    finish(b, post, target, src, r.translation.text, false);
                } else {
                    onDevice(b, post, target, src);
                }
            }
            @Override public void onError(ApiException e) {
                onDevice(b, post, target, src);                    // offline: the phone can still do it
            }
        });
    }

    private static void onDevice(@NonNull ItemConfessionCardBinding b, @NonNull Post post, @NonNull String target,
                                 @NonNull String src) {
        Context ctx = b.getRoot().getContext();
        String pair = src + ">" + target;
        Translator t = translators.get(pair);
        if (t == null) {
            t = Translation.getClient(new TranslatorOptions.Builder()
                    .setSourceLanguage(src).setTargetLanguage(target).build());
            translators.put(pair, t);
        }
        Translator tr = t;
        if (post.postId.equals(b.translate.getTag())) {
            b.translate.setText(ctx.getString(R.string.translate_downloading, name(src.equals("en") ? target : src)));
        }
        tr.downloadModelIfNeeded(new DownloadConditions.Builder().build())
                .addOnSuccessListener(ok -> tr.translate(post.text.trim())
                        .addOnSuccessListener(out -> finish(b, post, target, src, out, true))
                        .addOnFailureListener(e -> fail(b, post, target, src)))
                .addOnFailureListener(e -> fail(b, post, target, src));
    }

    private static void finish(@NonNull ItemConfessionCardBinding b, @NonNull Post post, @NonNull String target,
                               @NonNull String src, @NonNull String text, boolean share) {
        String id = post.postId;
        Context ctx = b.getRoot().getContext();
        working.remove(id);
        done.put(id + "|" + target, text);
        showing.add(id);
        if (id.equals(b.translate.getTag())) show(b, post, target, text, src);
        if (share) {                                              // the next reader gets it at once
            PostTranslation.Request body = new PostTranslation.Request(AppLanguage.current(ctx).tag, src, text);
            Calls.enqueue(ApiClient.api().sharePostTranslation(id, body), new ApiCallback<PostTranslation>() {
                @Override public void onSuccess(PostTranslation r) { }
                @Override public void onError(ApiException e) { }
            });
        }
    }

    private static void show(@NonNull ItemConfessionCardBinding b, @NonNull Post post, @NonNull String target,
                             @NonNull String text, @Nullable String src) {
        Context ctx = b.getRoot().getContext();
        b.text.setText(Mentions.linkify(ctx, text));
        if (src != null && !NONE.equals(src)) offer(b, post, target, src);
    }

    private static void fail(@NonNull ItemConfessionCardBinding b, @NonNull Post post, @NonNull String target,
                             @NonNull String src) {
        working.remove(post.postId);
        if (!post.postId.equals(b.translate.getTag())) return;
        android.widget.Toast.makeText(b.getRoot().getContext(), R.string.translate_failed,
                android.widget.Toast.LENGTH_SHORT).show();
        offer(b, post, target, src);
    }

    /** ML Kit's code for a language tag ("pt-BR" → "pt", "zh-Hans" → "zh"); null if it can't translate it. */
    @Nullable
    private static String mlKit(@NonNull String tag) {
        if (tag.toLowerCase(Locale.ROOT).endsWith("-latn") && !tag.startsWith("en")) return null;   // Hinglish etc.
        String base = tag.split("[-_]")[0].toLowerCase(Locale.ROOT);
        if ("in".equals(base)) base = "id";
        if ("fil".equals(base)) base = "tl";
        return TranslateLanguage.fromLanguageTag(base);
    }

    /** "Hindi", in the app's language. */
    @NonNull
    private static String name(@NonNull String code) {
        Locale shown = Locale.getDefault();
        String n = Locale.forLanguageTag("tl".equals(code) ? "fil" : code).getDisplayLanguage(shown);
        return n.isEmpty() ? code : n.substring(0, 1).toUpperCase(shown) + n.substring(1);
    }
}
