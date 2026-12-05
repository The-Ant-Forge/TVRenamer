package org.tvrenamer.controller.tvdb;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.List;
import org.tvrenamer.model.EpisodeInfo;
import org.tvrenamer.model.TVRenamerIOException;
import org.tvrenamer.model.TransientIOException;

/**
 * Pure JSON -&gt; model parsing for v4 responses. No I/O.
 *
 * <p>A body that is not a JSON object (an HTML error page from a proxy or
 * captive portal, a truncated download) is a failure, reported as a
 * {@link TransientIOException} (the page is likely a passing network
 * condition), never an empty result: an empty result would be cached as
 * "not found" or "0 episodes".
 */
public final class V4Parser {

    private V4Parser() {}

    public record V4SeriesResult(String tvdbId, String name, Integer year, List<String> aliases) {}

    public record V4EpisodesPage(List<EpisodeInfo> episodes, boolean hasNext) {}

    public static List<V4SeriesResult> parseSearchSeries(String json)
        throws TVRenamerIOException
    {
        List<V4SeriesResult> out = new ArrayList<>();
        JsonObject root = parseObject(json, "search");
        if (!root.has("data") || !root.get("data").isJsonArray()) {
            return out;
        }
        for (JsonElement el : root.getAsJsonArray("data")) {
            if (!el.isJsonObject()) {
                continue;
            }
            JsonObject o = el.getAsJsonObject();
            String id = str(o, "tvdb_id");
            String name = str(o, "name");
            if (id == null || name == null) {
                continue;
            }
            Integer year = parseYear(str(o, "year"));
            List<String> aliases = new ArrayList<>();
            if (o.has("aliases") && o.get("aliases").isJsonArray()) {
                for (JsonElement a : o.getAsJsonArray("aliases")) {
                    if (a.isJsonPrimitive()) {
                        aliases.add(a.getAsString());
                    }
                }
            }
            out.add(new V4SeriesResult(id, name, year, aliases));
        }
        return out;
    }

    /**
     * Parse a v4 /series/{id} response. Unlike search results, the id is a
     * number and each alias is an object with a {@code name}.
     *
     * @return the series, or null if the body has no usable id and name
     * @throws TVRenamerIOException if the body is not a JSON object
     */
    public static V4SeriesResult parseSeries(String json) throws TVRenamerIOException {
        JsonObject root = parseObject(json, "series");
        if (!root.has("data") || !root.get("data").isJsonObject()) {
            return null;
        }
        JsonObject o = root.getAsJsonObject("data");
        String id = str(o, "id");
        String name = str(o, "name");
        if (id == null || name == null) {
            return null;
        }
        List<String> aliases = new ArrayList<>();
        if (o.has("aliases") && o.get("aliases").isJsonArray()) {
            for (JsonElement a : o.getAsJsonArray("aliases")) {
                String alias = a.isJsonObject() ? str(a.getAsJsonObject(), "name") : null;
                if (alias != null) {
                    aliases.add(alias);
                }
            }
        }
        return new V4SeriesResult(id, name, parseYear(str(o, "year")), aliases);
    }

    /**
     * Parse one page of a v4 episodes listing.
     *
     * @throws TVRenamerIOException if the body is not a JSON object with a
     *     {@code data} object. The provider's dvd-to-default and language
     *     fallbacks catch this, so they still fire; when nothing is left to
     *     fall back to, the listing fails instead of reporting 0 episodes.
     */
    public static V4EpisodesPage parseEpisodes(String json) throws TVRenamerIOException {
        List<EpisodeInfo> episodes = new ArrayList<>();
        boolean hasNext = false;
        JsonObject root = parseObject(json, "episodes");
        if (!root.has("data") || !root.get("data").isJsonObject()) {
            throw new TransientIOException("TheTVDB v4 episodes response has no data");
        }
        JsonObject data = root.getAsJsonObject("data");
        if (data.has("episodes") && data.get("episodes").isJsonArray()) {
            for (JsonElement el : data.getAsJsonArray("episodes")) {
                if (!el.isJsonObject()) {
                    continue;
                }
                JsonObject e = el.getAsJsonObject();
                String season = str(e, "seasonNumber");
                String number = str(e, "number");
                String episodeId = str(e, "id");
                if (season == null || number == null || episodeId == null) {
                    continue;
                }
                episodes.add(new EpisodeInfo.Builder()
                    .episodeId(episodeId)
                    .seasonNumber(season)
                    .episodeNumber(number)
                    .episodeName(str(e, "name"))
                    .firstAired(str(e, "aired"))
                    .build());
            }
        }
        if (root.has("links") && root.get("links").isJsonObject()) {
            JsonElement next = root.getAsJsonObject("links").get("next");
            hasNext = next != null && !next.isJsonNull();
        }
        return new V4EpisodesPage(episodes, hasNext);
    }

    /** Parse the translated series name from a v4 /series/{id}/translations/{lang} response. */
    public static String parseTranslationName(String json) throws TVRenamerIOException {
        JsonObject root = parseObject(json, "translation");
        if (!root.has("data") || !root.get("data").isJsonObject()) {
            return null;
        }
        return str(root.getAsJsonObject("data"), "name");
    }

    /**
     * Parse a response body that must be a JSON object.
     *
     * @param what the kind of response, for the error message
     * @throws TVRenamerIOException if the body is malformed or not an object
     */
    static JsonObject parseObject(String json, String what) throws TVRenamerIOException {
        JsonElement root;
        try {
            root = (json == null) ? null : JsonParser.parseString(json);
        } catch (JsonParseException | IllegalStateException e) {
            throw new TransientIOException(
                "TheTVDB v4 " + what + " response is not valid JSON", e);
        }
        if (root == null || !root.isJsonObject()) {
            throw new TransientIOException(
                "TheTVDB v4 " + what + " response is not a JSON object");
        }
        return root.getAsJsonObject();
    }

    /** Leading four-digit year of {@code yr}, or null if absent or not numeric. */
    private static Integer parseYear(String yr) {
        if (yr == null || yr.length() < 4) {
            return null;
        }
        try {
            return Integer.parseInt(yr.substring(0, 4));
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    /** Return a trimmed string for key, or null if absent/JSON-null/blank. */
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
}
