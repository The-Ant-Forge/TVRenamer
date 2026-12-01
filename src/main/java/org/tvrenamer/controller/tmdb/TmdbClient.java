package org.tvrenamer.controller.tmdb;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import org.tvrenamer.controller.tvdb.JdkHttpTransport;
import org.tvrenamer.controller.tvdb.TvdbV4Transport;
import org.tvrenamer.controller.tvdb.TvdbV4Transport.TvdbHttpResponse;
import org.tvrenamer.model.TVRenamerIOException;

/**
 * HTTP client for the TMDB v3 movie API.
 *
 * <p>Accepts either credential TMDB issues: a v3 API key (32 hex characters,
 * sent as the {@code api_key} query parameter) or a v4 read access token (a
 * long JWT, sent as a bearer token). Returns raw JSON; parsing lives in
 * {@link TmdbParser}.
 */
public class TmdbClient {

    static final String BASE_URL = "https://api.themoviedb.org/3";
    private static final long DEFAULT_RETRY_DELAY_MS = 1500L;

    private final TvdbV4Transport transport;
    private final String credential;
    private final long retryDelayMs;

    public TmdbClient(String credential) {
        this(new JdkHttpTransport(), credential, DEFAULT_RETRY_DELAY_MS);
    }

    // Test seam: inject transport and a (possibly zero) retry delay.
    public TmdbClient(TvdbV4Transport transport, String credential, long retryDelayMs) {
        this.transport = transport;
        this.credential = (credential == null) ? "" : credential.trim();
        this.retryDelayMs = retryDelayMs;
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
     * @return true if TMDB accepted the credential
     */
    public boolean validateCredential() {
        try {
            get("/configuration");
            return true;
        } catch (TVRenamerIOException e) {
            return false;
        }
    }

    private String get(String pathAndQuery) throws TVRenamerIOException {
        if (credential.isEmpty()) {
            throw new TVRenamerIOException("No TMDB API key configured");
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
        try {
            TvdbHttpResponse resp = transport.get(url, headers);
            if (resp.status() == 429) {
                if (retryDelayMs > 0) {
                    try {
                        Thread.sleep(retryDelayMs);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        throw new TVRenamerIOException("TMDB retry interrupted", ie);
                    }
                }
                resp = transport.get(url, headers);
            }
            if (resp.status() == 401) {
                throw new TVRenamerIOException("TMDB rejected the API key (HTTP 401)");
            }
            if (resp.status() != 200) {
                throw new TVRenamerIOException(
                    "TMDB request failed (HTTP " + resp.status() + "): " + pathAndQuery);
            }
            return resp.body();
        } catch (TVRenamerIOException tve) {
            throw tve;
        } catch (IOException e) {
            throw new TVRenamerIOException("TMDB request error: " + e.getMessage(), e);
        }
    }

    private static String enc(String s) {
        return URLEncoder.encode(s == null ? "" : s, StandardCharsets.UTF_8);
    }
}
