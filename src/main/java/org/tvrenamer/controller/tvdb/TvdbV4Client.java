package org.tvrenamer.controller.tvdb;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;
import org.tvrenamer.controller.net.HttpErrors;
import org.tvrenamer.controller.net.KeyCheck;
import org.tvrenamer.controller.net.HttpTransport;
import org.tvrenamer.controller.net.HttpTransport.TransportResponse;
import org.tvrenamer.model.AuthRejectedException;
import org.tvrenamer.model.TVRenamerIOException;

/** Handles v4 auth (bearer token, reactive re-login) and raw JSON fetches. */
public class TvdbV4Client {

    static final String BASE_URL = "https://api4.thetvdb.com/v4";

    private static final Gson GSON = new Gson();

    private final HttpTransport transport;
    private final Supplier<String> apiKeySupplier;
    private final Object loginLock = new Object();
    private volatile String token;
    /** The key value the current token was obtained with. */
    private volatile String tokenKey;
    /** A key value TheTVDB answered 401 to; not re-sent until the key changes. */
    private volatile String rejectedKey;

    public TvdbV4Client(HttpTransport transport, Supplier<String> apiKeySupplier) {
        this.transport = transport;
        this.apiKeySupplier = apiKeySupplier;
    }

    public String searchSeriesJson(String query) throws TVRenamerIOException {
        String enc = URLEncoder.encode(query == null ? "" : query, StandardCharsets.UTF_8);
        return authedGet("/search?query=" + enc + "&type=series");
    }

    public String seriesJson(int seriesId) throws TVRenamerIOException {
        return authedGet("/series/" + seriesId);
    }

    public String episodesJson(int seriesId, String seasonType, String lang, int page)
        throws TVRenamerIOException {
        String base = "/series/" + seriesId + "/episodes/" + seasonType;
        if (lang != null && !lang.isBlank()) {
            base = base + "/" + lang;
        }
        return authedGet(base + "?page=" + page);
    }

    public String seriesTranslationJson(int seriesId, String lang)
        throws TVRenamerIOException {
        return authedGet("/series/" + seriesId + "/translations/" + lang);
    }

    /**
     * Live check of the configured key: logs in afresh and runs a search.
     *
     * @return VALID, REJECTED (TheTVDB refused the key) or UNREACHABLE
     *     (timeout, rate limit, server error: the key's status is unknown)
     */
    public KeyCheck checkKey() {
        try {
            synchronized (loginLock) {
                login(true);
            }
            searchSeriesJson("test");
            return KeyCheck.VALID;
        } catch (TVRenamerIOException e) {
            return KeyCheck.fromFailure(e);
        }
    }

    /**
     * Logs in. Callers must hold {@link #loginLock}.
     *
     * @param force when true, ignore a remembered rejection of this key (the
     *     Validate button wants a live answer)
     */
    private void login(boolean force) throws TVRenamerIOException {
        String key = apiKeySupplier.get();
        if (key == null || key.trim().isEmpty()) {
            throw new AuthRejectedException("TheTVDB v4 API key not configured");
        }
        key = key.trim();
        if (!force && key.equals(rejectedKey)) {
            throw new AuthRejectedException("TheTVDB v4 rejected the API key (HTTP 401)");
        }
        Map<String, String> headers = jsonHeaders();
        String body = GSON.toJson(Map.of("apikey", key));
        try {
            TransportResponse resp = transport.post(BASE_URL + "/login", body, headers);
            if (resp.status() == 401) {
                rejectedKey = key;
                token = null;
                tokenKey = null;
                throw new AuthRejectedException("TheTVDB v4 rejected the API key (HTTP 401)");
            }
            if (resp.status() != 200) {
                throw HttpErrors.forStatus(resp.status(),
                    "TheTVDB v4 login failed (HTTP " + resp.status() + ")");
            }
            JsonObject o = V4Parser.parseObject(resp.body(), "login");
            String t = null;
            if (o.has("data") && o.get("data").isJsonObject()) {
                JsonObject data = o.getAsJsonObject("data");
                if (data.has("token") && data.get("token").isJsonPrimitive()) {
                    t = data.get("token").getAsString();
                }
            }
            if (t == null || t.isEmpty()) {
                throw new TVRenamerIOException("TheTVDB v4 login returned no token");
            }
            rejectedKey = null;
            tokenKey = key;
            token = t;
        } catch (TVRenamerIOException tve) {
            // Already a domain exception (e.g. non-200 status, missing token):
            // propagate as-is so its message isn't re-wrapped by the IOException
            // handler below (TVRenamerIOException extends IOException).
            throw tve;
        } catch (IOException e) {
            throw HttpErrors.forIo("TheTVDB v4 login error: " + e.getMessage(), e);
        }
    }

    /**
     * Logs in only if no token has been obtained yet. Double-checks under
     * {@link #loginLock} so a pool of threads racing on the first call don't
     * each fire a redundant login.
     */
    private void ensureLoggedIn() throws TVRenamerIOException {
        if (token == null || keyChanged()) {
            synchronized (loginLock) {
                if (token == null || keyChanged()) {
                    login(false);
                }
            }
        }
    }

    /** True when the configured key differs from the one the token was issued for. */
    private boolean keyChanged() {
        String key = apiKeySupplier.get();
        return key != null && !key.trim().equals(tokenKey);
    }

    /**
     * Re-logs in only if {@code token} is still the stale value that produced
     * a 401. If another thread already refreshed it while this one was
     * waiting on the lock, that refreshed token is reused instead of firing a
     * second redundant login.
     */
    private void reloginIfStillStale(String staleToken) throws TVRenamerIOException {
        synchronized (loginLock) {
            if (Objects.equals(token, staleToken)) {
                login(false);
            }
        }
    }

    private String authedGet(String path) throws TVRenamerIOException {
        ensureLoggedIn();
        try {
            String tokenForRequest = token;
            TransportResponse resp = transport.get(BASE_URL + path, authHeaders(tokenForRequest));
            if (resp.status() == 401) {
                // token expired (or about to be): re-login once, unless
                // another thread already refreshed it, then retry once.
                reloginIfStillStale(tokenForRequest);
                resp = transport.get(BASE_URL + path, authHeaders(token));
            }
            if (resp.status() != 200) {
                throw HttpErrors.forStatus(resp.status(),
                    "TheTVDB v4 request failed (HTTP " + resp.status() + "): " + path);
            }
            return resp.body();
        } catch (TVRenamerIOException tve) {
            // Already a domain exception (non-200 status, or thrown by a nested
            // re-login): propagate as-is so its message isn't re-wrapped by the
            // IOException handler below (TVRenamerIOException extends IOException).
            throw tve;
        } catch (IOException e) {
            throw HttpErrors.forIo("TheTVDB v4 request error: " + e.getMessage(), e);
        }
    }

    private Map<String, String> jsonHeaders() {
        Map<String, String> h = new LinkedHashMap<>();
        h.put("Content-Type", "application/json");
        h.put("Accept", "application/json");
        return h;
    }

    private Map<String, String> authHeaders(String bearerToken) {
        Map<String, String> h = new LinkedHashMap<>();
        h.put("Accept", "application/json");
        h.put("Authorization", "Bearer " + bearerToken);
        return h;
    }
}
