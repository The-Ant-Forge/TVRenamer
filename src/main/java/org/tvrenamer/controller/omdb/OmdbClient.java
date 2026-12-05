package org.tvrenamer.controller.omdb;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonSyntaxException;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.tvrenamer.controller.net.HttpErrors;
import org.tvrenamer.controller.net.KeyCheck;
import org.tvrenamer.controller.net.SharedHttp;
import org.tvrenamer.controller.tvdb.TvdbV4Transport;
import org.tvrenamer.controller.tvdb.TvdbV4Transport.TvdbHttpResponse;
import org.tvrenamer.model.AuthRejectedException;
import org.tvrenamer.model.TVRenamerIOException;
import org.tvrenamer.model.TransientIOException;

/**
 * Minimal OMDb client. Used only as a fallback source for a movie's US age
 * rating ("Rated") when TMDB has none, looked up by IMDb id.
 */
public class OmdbClient {

    static final String BASE_URL = "https://www.omdbapi.com/";
    private static final Gson GSON = new Gson();

    private final TvdbV4Transport transport;
    private final String apiKey;

    public OmdbClient(String apiKey) {
        this(SharedHttp.transport(), apiKey);
    }

    // Test seam
    public OmdbClient(TvdbV4Transport transport, String apiKey) {
        this.transport = transport;
        this.apiKey = (apiKey == null) ? "" : apiKey.trim();
    }

    /**
     * @param imdbId an IMDb id such as "tt9000001"
     * @return the "Rated" value (e.g. "R"), or "" if unknown or "N/A"
     * @throws TVRenamerIOException on network or key failure
     */
    public String ratedByImdbId(String imdbId) throws TVRenamerIOException {
        if (imdbId == null || imdbId.isBlank()) {
            return "";
        }
        JsonObject o = get("i=" + enc(imdbId.trim()));
        String rated = str(o, "Rated").trim();
        return "N/A".equalsIgnoreCase(rated) ? "" : rated;
    }

    /**
     * @return VALID, REJECTED (OMDb refused the key) or UNREACHABLE (timeout,
     *     rate limit, server error: the key's status is unknown)
     */
    public KeyCheck checkKey() {
        try {
            // A known-format id; an invalid key fails before the lookup matters.
            get("i=tt0000001");
            return KeyCheck.VALID;
        } catch (TVRenamerIOException e) {
            return KeyCheck.fromFailure(e);
        }
    }

    /** @return true if OMDb accepts the key */
    public boolean validateKey() {
        return checkKey() == KeyCheck.VALID;
    }

    private JsonObject get(String query) throws TVRenamerIOException {
        if (apiKey.isEmpty()) {
            throw new AuthRejectedException("No OMDb API key configured");
        }
        String url = BASE_URL + "?" + query + "&apikey=" + enc(apiKey);
        TvdbHttpResponse resp;
        try {
            resp = transport.get(url, Map.of("Accept", "application/json"));
        } catch (IOException e) {
            // Do not include the URL: it carries the key.
            throw HttpErrors.forIo("OMDb request error: " + e.getMessage(), e);
        }
        if (resp.status() == 401) {
            throw new AuthRejectedException("OMDb rejected the API key (HTTP 401)");
        }
        if (resp.status() != 200) {
            throw HttpErrors.forStatus(resp.status(),
                "OMDb request failed (HTTP " + resp.status() + ")");
        }
        JsonObject o = parse(resp.body());
        if (o == null) {
            throw new TransientIOException("OMDb returned an unreadable response");
        }
        String error = str(o, "Error");
        if (error.toLowerCase(java.util.Locale.ROOT).contains("api key")) {
            throw new AuthRejectedException("OMDb: " + error);
        }
        return o;
    }

    private static JsonObject parse(String body) {
        try {
            JsonElement el = GSON.fromJson(body, JsonElement.class);
            return (el != null && el.isJsonObject()) ? el.getAsJsonObject() : null;
        } catch (JsonSyntaxException e) {
            return null;
        }
    }

    private static String str(JsonObject o, String key) {
        JsonElement el = o.get(key);
        return (el == null || el.isJsonNull() || !el.isJsonPrimitive()) ? "" : el.getAsString();
    }

    private static String enc(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8);
    }
}
