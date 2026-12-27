package in.mohammad.ramiz.confess.data.api;

import com.google.gson.Gson;
import com.google.gson.TypeAdapter;
import com.google.gson.TypeAdapterFactory;
import com.google.gson.reflect.TypeToken;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonWriter;

import java.io.IOException;

import in.mohammad.ramiz.confess.data.model.Post;

/** A voice confession without words of its own comes with a line for apps that can't play it. This one can: no text. */
final class VoiceWords implements TypeAdapterFactory {

    @Override
    public <T> TypeAdapter<T> create(Gson gson, TypeToken<T> type) {
        if (type.getRawType() != Post.class) return null;
        TypeAdapter<T> usual = gson.getDelegateAdapter(this, type);
        return new TypeAdapter<T>() {
            @Override public void write(JsonWriter out, T value) throws IOException {
                usual.write(out, value);
            }
            @Override public T read(JsonReader in) throws IOException {
                T value = usual.read(in);
                Post p = (Post) value;
                if (p != null && p.voice != null && !p.voice.words) p.text = "";
                return value;
            }
        };
    }
}
