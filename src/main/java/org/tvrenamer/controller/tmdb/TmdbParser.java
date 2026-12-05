package org.tvrenamer.controller.tmdb;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonSyntaxException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.tvrenamer.model.Movie;
import org.tvrenamer.model.MovieCandidate;
import org.tvrenamer.model.PosterOption;

/** Pure JSON to model parsing for TMDB movie responses. No I/O. */
public final class TmdbParser {

    private static final Gson GSON = new Gson();

    /** How many top-billed cast members to keep. */
    static final int MAX_CAST = 15;

    private TmdbParser() {}

    /**
     * Parse a /search/movie response.
     *
     * @param json response body
     * @return candidates in provider order; empty on malformed input
     */
    public static List<MovieCandidate> parseSearch(String json) {
        List<MovieCandidate> out = new ArrayList<>();
        JsonObject root = asObject(json);
        if (root == null) {
            return out;
        }
        for (JsonObject r : objects(root, "results")) {
            Integer id = intOrNull(r, "id");
            String title = str(r, "title");
            if (id == null || title.isEmpty()) {
                continue;
            }
            out.add(new MovieCandidate(
                id,
                title,
                str(r, "original_title"),
                yearOf(str(r, "release_date")),
                str(r, "overview"),
                dbl(r, "popularity"),
                str(r, "poster_path")
            ));
        }
        return out;
    }

    /**
     * Parse a /movie/{id} response fetched with
     * append_to_response=credits,release_dates,external_ids.
     *
     * @param json response body
     * @param certificationCountry ISO 3166-1 code for the age rating, e.g. "US"
     * @return the movie, or null if the body has no usable id and title
     */
    public static Movie parseDetails(String json, String certificationCountry) {
        JsonObject root = asObject(json);
        if (root == null) {
            return null;
        }
        Integer id = intOrNull(root, "id");
        String title = str(root, "title");
        if (id == null || title.isEmpty()) {
            return null;
        }
        String releaseDate = str(root, "release_date");

        List<String> genres = new ArrayList<>();
        for (JsonObject g : objects(root, "genres")) {
            addIfPresent(genres, str(g, "name"));
        }

        List<String> cast = new ArrayList<>();
        List<String> directors = new ArrayList<>();
        List<String> producers = new ArrayList<>();
        JsonObject credits = obj(root, "credits");
        if (credits != null) {
            // TMDB returns cast in billing order already.
            for (JsonObject c : objects(credits, "cast")) {
                if (cast.size() >= MAX_CAST) {
                    break;
                }
                addIfPresent(cast, str(c, "name"));
            }
            for (JsonObject c : objects(credits, "crew")) {
                String job = str(c, "job");
                if ("Director".equals(job)) {
                    addIfPresent(directors, str(c, "name"));
                } else if ("Producer".equals(job)) {
                    addIfPresent(producers, str(c, "name"));
                }
            }
        }

        String studio = "";
        List<JsonObject> companies = objects(root, "production_companies");
        if (!companies.isEmpty()) {
            studio = str(companies.get(0), "name");
        }

        String imdbId = str(root, "imdb_id");
        JsonObject external = obj(root, "external_ids");
        if (imdbId.isEmpty() && external != null) {
            imdbId = str(external, "imdb_id");
        }

        return new Movie(
            id,
            imdbId,
            title,
            yearOf(releaseDate),
            releaseDate,
            str(root, "tagline"),
            str(root, "overview"),
            genres,
            cast,
            directors,
            producers,
            studio,
            certification(root, certificationCountry),
            str(root, "poster_path")
        );
    }

    /**
     * Parse the posters from a /movie/{id}/images response and order them for
     * choosing: the movie's current poster first, then posters in
     * {@code preferredLanguage}, then textless ones, then the rest; each
     * group by vote average, highest first.
     *
     * @param json response body
     * @param currentPoster the poster path in use now (may be blank)
     * @param preferredLanguage ISO 639-1 code to list first, e.g. "en"
     * @return ordered posters; empty on malformed input
     */
    public static List<PosterOption> parsePosters(
        String json, String currentPoster, String preferredLanguage
    ) {
        List<PosterOption> out = new ArrayList<>();
        JsonObject root = asObject(json);
        if (root == null) {
            return out;
        }
        for (JsonObject p : objects(root, "posters")) {
            String path = str(p, "file_path");
            if (path.isEmpty()) {
                continue;
            }
            Integer w = intOrNull(p, "width");
            Integer h = intOrNull(p, "height");
            out.add(new PosterOption(path, str(p, "iso_639_1"),
                w == null ? 0 : w, h == null ? 0 : h, dbl(p, "vote_average")));
        }
        out.sort(Comparator
            .comparingInt((PosterOption p) -> posterGroup(p, currentPoster, preferredLanguage))
            .thenComparing(Comparator.comparingDouble(PosterOption::voteAverage).reversed()));
        return out;
    }

    private static int posterGroup(PosterOption p, String current, String lang) {
        if (p.filePath().equals(current)) {
            return 0;
        }
        if (p.language().equalsIgnoreCase(lang)) {
            return 1;
        }
        if (p.language().isEmpty()) {
            return 2;
        }
        return 3;
    }

    /**
     * First non-empty certification for the given country, preferring
     * theatrical releases (type 3) over others.
     */
    static String certification(JsonObject root, String country) {
        JsonObject rd = obj(root, "release_dates");
        if (rd == null || country == null) {
            return "";
        }
        String fallback = "";
        for (JsonObject entry : objects(rd, "results")) {
            if (!country.equalsIgnoreCase(str(entry, "iso_3166_1"))) {
                continue;
            }
            for (JsonObject date : objects(entry, "release_dates")) {
                String cert = str(date, "certification").trim();
                if (cert.isEmpty()) {
                    continue;
                }
                Integer type = intOrNull(date, "type");
                if (type != null && type == 3) {
                    return cert;
                }
                if (fallback.isEmpty()) {
                    fallback = cert;
                }
            }
        }
        return fallback;
    }

    static Integer yearOf(String date) {
        if (date == null || date.length() < 4) {
            return null;
        }
        try {
            return Integer.valueOf(date.substring(0, 4));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    // ---- small Gson helpers ----

    private static void addIfPresent(List<String> list, String value) {
        if (!value.isEmpty()) {
            list.add(value);
        }
    }

    /**
     * @param json a response body
     * @return true if the body is a JSON object (anything else, such as a proxy or
     *     captive-portal page, is not a provider response)
     */
    public static boolean isJsonObject(String json) {
        return asObject(json) != null;
    }

    private static JsonObject asObject(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            JsonElement el = GSON.fromJson(json, JsonElement.class);
            return (el != null && el.isJsonObject()) ? el.getAsJsonObject() : null;
        } catch (JsonSyntaxException e) {
            return null;
        }
    }

    private static JsonObject obj(JsonObject o, String key) {
        JsonElement el = o.get(key);
        return (el != null && el.isJsonObject()) ? el.getAsJsonObject() : null;
    }

    private static List<JsonObject> objects(JsonObject o, String key) {
        List<JsonObject> out = new ArrayList<>();
        JsonElement el = o.get(key);
        if (el == null || !el.isJsonArray()) {
            return out;
        }
        JsonArray arr = el.getAsJsonArray();
        for (JsonElement item : arr) {
            if (item.isJsonObject()) {
                out.add(item.getAsJsonObject());
            }
        }
        return out;
    }

    private static String str(JsonObject o, String key) {
        JsonElement el = o.get(key);
        if (el == null || el.isJsonNull() || !el.isJsonPrimitive()) {
            return "";
        }
        return el.getAsString();
    }

    private static Integer intOrNull(JsonObject o, String key) {
        JsonElement el = o.get(key);
        if (el == null || el.isJsonNull() || !el.isJsonPrimitive()) {
            return null;
        }
        try {
            return el.getAsInt();
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static double dbl(JsonObject o, String key) {
        JsonElement el = o.get(key);
        if (el == null || el.isJsonNull() || !el.isJsonPrimitive()) {
            return 0.0;
        }
        try {
            return el.getAsDouble();
        } catch (NumberFormatException e) {
            return 0.0;
        }
    }
}
