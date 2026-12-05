package org.tvrenamer.controller.tvmaze;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.tvrenamer.model.EpisodeInfo;
import org.tvrenamer.model.TVRenamerIOException;
import org.tvrenamer.model.TransientIOException;

/**
 * Pure JSON -> model parsing for TVMaze responses (top-level arrays). No I/O.
 *
 * <p>A body of the wrong shape (an HTML page from a proxy or captive portal,
 * a truncated download) is a failure, reported as a
 * {@link TransientIOException} (the page is likely a passing network
 * condition), never an empty result: an empty result would be cached as
 * "not found" or "0 episodes".
 */
public final class TvMazeParser {

    private TvMazeParser() {}

    public record TvMazeResult(String id, String name, Integer year, List<String> aliases) {}

    public static List<TvMazeResult> parseSearchShows(String json) throws TVRenamerIOException {
        List<TvMazeResult> out = new ArrayList<>();
        JsonArray arr = asArray(json, "search");
        for (JsonElement el : arr) {
            if (!el.isJsonObject()) {
                continue;
            }
            JsonObject wrapper = el.getAsJsonObject();
            if (!wrapper.has("show") || !wrapper.get("show").isJsonObject()) {
                continue;
            }
            TvMazeResult r = showResult(wrapper.getAsJsonObject("show"));
            if (r != null) {
                out.add(r);
            }
        }
        return out;
    }

    /**
     * Parse a /shows/{id} response (a single show object, not wrapped).
     *
     * @return the show, or null if the body has no usable id and name
     * @throws TVRenamerIOException if the body is not a JSON object
     */
    public static TvMazeResult parseShow(String json) throws TVRenamerIOException {
        JsonElement root = parse(json, "show");
        if (!root.isJsonObject()) {
            throw new TransientIOException("TVMaze show response is not a JSON object");
        }
        return showResult(root.getAsJsonObject());
    }

    private static TvMazeResult showResult(JsonObject show) {
        String id = intAsString(show, "id");
        String name = str(show, "name");
        if (id == null || name == null) {
            return null;
        }
        Integer year = null;
        String premiered = str(show, "premiered");
        if (premiered != null && premiered.length() >= 4) {
            try {
                year = Integer.parseInt(premiered.substring(0, 4));
            } catch (NumberFormatException ignored) {
                year = null;
            }
        }
        return new TvMazeResult(id, name, year, Collections.emptyList());
    }

    public static List<EpisodeInfo> parseEpisodes(String json) throws TVRenamerIOException {
        List<EpisodeInfo> out = new ArrayList<>();
        JsonArray arr = asArray(json, "episodes");
        for (JsonElement el : arr) {
            if (!el.isJsonObject()) {
                continue;
            }
            JsonObject e = el.getAsJsonObject();
            String id = intAsString(e, "id");
            String season = intAsString(e, "season");
            String number = intAsString(e, "number");
            if (id == null || season == null || number == null) {
                continue;
            }
            out.add(new EpisodeInfo.Builder()
                .episodeId(id)
                .seasonNumber(season)
                .episodeNumber(number)
                .episodeName(str(e, "name"))
                .firstAired(str(e, "airdate"))
                .build());
        }
        return out;
    }

    private static JsonArray asArray(String json, String what) throws TVRenamerIOException {
        JsonElement root = parse(json, what);
        if (!root.isJsonArray()) {
            throw new TransientIOException("TVMaze " + what + " response is not a JSON array");
        }
        return root.getAsJsonArray();
    }

    private static JsonElement parse(String json, String what) throws TVRenamerIOException {
        JsonElement root;
        try {
            root = (json == null) ? null : JsonParser.parseString(json);
        } catch (JsonParseException | IllegalStateException e) {
            throw new TransientIOException("TVMaze " + what + " response is not valid JSON", e);
        }
        if (root == null || root.isJsonNull()) {
            throw new TransientIOException("TVMaze " + what + " response is empty");
        }
        return root;
    }

    /** Trimmed string for key, or null if absent/JSON-null/blank/non-primitive. */
    private static String str(JsonObject o, String key) {
        if (o == null || !o.has(key) || o.get(key).isJsonNull()) {
            return null;
        }
        JsonElement el = o.get(key);
        if (!el.isJsonPrimitive()) {
            return null;
        }
        String s = el.getAsString();
        return (s == null || s.isEmpty()) ? null : s;
    }

    /** Numeric field rendered as a String (TVMaze ids/season/number are integers), or null. */
    private static String intAsString(JsonObject o, String key) {
        if (o == null || !o.has(key) || o.get(key).isJsonNull()) {
            return null;
        }
        JsonElement el = o.get(key);
        if (!el.isJsonPrimitive()) {
            return null;
        }
        try {
            return String.valueOf(el.getAsInt());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
