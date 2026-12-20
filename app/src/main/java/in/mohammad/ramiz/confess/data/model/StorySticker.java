package in.mohammad.ramiz.confess.data.model;

import androidx.annotation.Nullable;

import com.google.gson.JsonElement;

import java.util.List;

/**
 * A story's interactive sticker as I see it (server serializers.sticker_out). Results come only once
 * I've answered (poll / slider) or when it's mine — never who answered.
 */
public class StorySticker {
    public String kind;
    /** poll: my option (number) · slider: my value 0-1 · react: true/false. Null = not answered. */
    @Nullable public JsonElement mine;
    @Nullable public List<Integer> counts;
    @Nullable public Integer total;
    @Nullable public Double average;
    /** question: how many answers I sent. */
    @Nullable public Integer answered;
    /** countdown: I asked to be reminded. */
    @Nullable public Boolean reminded;
    /** addyours: how many stories joined. */
    @Nullable public Integer entries;
    @Nullable public String chainId;

    @Nullable
    public Integer mineOption() {
        try {
            return mine != null && !mine.isJsonNull() && mine.isJsonPrimitive() && mine.getAsJsonPrimitive().isNumber()
                    ? mine.getAsInt() : null;
        } catch (Exception e) {
            return null;
        }
    }

    @Nullable
    public Float mineValue() {
        try {
            return mine != null && !mine.isJsonNull() && mine.isJsonPrimitive() && mine.getAsJsonPrimitive().isNumber()
                    ? mine.getAsFloat() : null;
        } catch (Exception e) {
            return null;
        }
    }

    public boolean mineFlag() {
        try {
            return mine != null && !mine.isJsonNull() && mine.isJsonPrimitive() && mine.getAsJsonPrimitive().isBoolean()
                    && mine.getAsBoolean();
        } catch (Exception e) {
            return false;
        }
    }

    public int totalOr0() {
        return total == null ? 0 : total;
    }
}
