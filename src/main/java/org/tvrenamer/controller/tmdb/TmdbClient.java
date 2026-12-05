package org.tvrenamer.controller.tmdb;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import org.tvrenamer.controller.net.HttpErrors;
import org.tvrenamer.controller.net.KeyCheck;
import org.tvrenamer.controller.net.SharedHttp;
import org.tvrenamer.controller.tvdb.TvdbV4Transport;
import org.tvrenamer.controller.tvdb.TvdbV4Transport.TvdbHttpResponse;
import org.tvrenamer.model.AuthRejectedException;
import org.tvrenamer.model.TVRenamerIOException;

/**
 * HTTP client for the TMDB v3 movie API.
 *
 * <p>Accepts either credential TMDB issues: a v3 API key (32 hex characters,
 * sent as the {@code api_key} query parameter) or a v4 read access token (a
 * long JWT, sent as a bearer token). Returns raw JSON; parsing lives in
 * {@link TmdbParser}. Rate limiting and retries come from the shared transport.
 */
public class TmdbClient {

    static final String BASE_URL = "https://api.themoviedb.org/3";

    private final TvdbV4Transport transport;
    private final String credential;

    public TmdbClient(String credential) {
        this(SharedHttp.transport(), credential);
    }

    // Test seam: inject a transport.
    public TmdbClient(TvdbV4Transport transport, String credential) {
        this.transport = transport;
        this.credential = (credential == null) ? "" : credential.trim();
    }

    /** @return true if the credential is a v4 read access token */
    static boolean isBearerToken(String credential) {
        // v3 keys are 32 hex chars; v4 tokens are JWTs (three dot-separated parts).
        return credential != null && credential.length() > 40 && credential.indexOf('.') > 0;
    }

    public String searchMovieJson(String query, Integer year) throws TVRenamerIOException {
        StringBuilder path = new StringBuilder("/search/movie?include_adult=false&query=")
            .append(enc(query));
        if (year != null) {
            path.append("&year=").append(year);
        }
        return get(path.toString());
    }

    /** All images (posters, backdrops, logos) for a movie, every language. */
    public String movieImagesJson(int tmdbId) throws TVRenamerIOException {
        return get("/movie/" + tmdbId + "/images");
    }

    public String movieDetailsJson(int tmdbId) throws TVRenamerIOException {
        return get("/movie/" + tmdbId + "?append_to_response=credits,release_dates,external_ids");
    }

    /**
     * Cheap authenticated call used to validate a credential.
     *
     * @return VALID, REJECTED (TMDB refused the credential) or UNREACHABLE
     *     (timeout, rate limit, server error: the credential's status is unknown)
     */
    public KeyCheck checkCredential() {
        try {
            get("/configuration");
            return KeyCheck.VALID;
        } catch (TVRenamerIOException e) {
            return KeyCheck.fromFailure(e);
        }
    }

    /** @return true if TMDB accepted the credential */
    public boolean validateCredential() {
        return checkCredential() == KeyCheck.VALID;
    }

    private String get(String pathAndQuery) throws TVRenamerIOException {
        if (credential.isEmpty()) {
            throw new AuthRejectedException("No TMDB API key configured");
        }
        Map<String, String> headers = new HashMap<>();
        headers.put("Accept", "application/json");
        String url = BASE_URL + pathAndQuery;
        if (isBearerToken(credential)) {
            headers.put("Authorization", "Bearer " + credential);
        } else {
            url += (pathAndQuery.contains("?") ? "&" : "?") + "api_key=" + enc(credential);
        }
        // Errors report pathAndQuery, never url: url may carry the API key.
        TvdbHttpResponse resp;
        try {
            resp = transport.get(url, headers);
        } catch (IOException e) {
            throw HttpErrors.forIo("TMDB request error: " + e.getMessage(), e);
        }
        if (resp.status() == 401) {
            throw new AuthRejectedException("TMDB rejected the API key (HTTP 401)");
        }
        if (resp.status() != 200) {
            throw HttpErrors.forStatus(resp.status(),
                "TMDB request failed (HTTP " + resp.status() + "): " + pathAndQuery);
        }
        return resp.body();
    }

    private static String enc(String s) {
        return URLEncoder.encode(s == null ? "" : s, StandardCharsets.UTF_8);
    }
}
