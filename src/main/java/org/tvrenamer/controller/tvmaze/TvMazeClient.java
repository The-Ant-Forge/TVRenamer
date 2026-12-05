package org.tvrenamer.controller.tvmaze;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.tvrenamer.controller.net.HttpErrors;
import org.tvrenamer.controller.net.SharedHttp;
import org.tvrenamer.controller.tvdb.TvdbV4Transport;
import org.tvrenamer.controller.tvdb.TvdbV4Transport.TvdbHttpResponse;
import org.tvrenamer.model.TVRenamerIOException;

/**
 * Keyless HTTP client for the TVMaze API (api.tvmaze.com). Rate limiting and
 * retries come from the shared transport.
 */
public class TvMazeClient {

    static final String BASE_URL = "https://api.tvmaze.com";

    private final TvdbV4Transport transport;

    public TvMazeClient() {
        this(SharedHttp.transport());
    }

    // Test seam: inject a transport.
    public TvMazeClient(TvdbV4Transport transport) {
        this.transport = transport;
    }

    public String searchShowsJson(String query) throws TVRenamerIOException {
        String enc = URLEncoder.encode(query == null ? "" : query, StandardCharsets.UTF_8);
        return get("/search/shows?q=" + enc);
    }

    public String showJson(int showId) throws TVRenamerIOException {
        return get("/shows/" + showId);
    }

    public String episodesJson(int showId) throws TVRenamerIOException {
        return get("/shows/" + showId + "/episodes");
    }

    private String get(String path) throws TVRenamerIOException {
        Map<String, String> headers = Map.of("Accept", "application/json");
        TvdbHttpResponse resp;
        try {
            resp = transport.get(BASE_URL + path, headers);
        } catch (IOException e) {
            throw HttpErrors.forIo("TVMaze request error: " + e.getMessage(), e);
        }
        if (resp.status() != 200) {
            throw HttpErrors.forStatus(resp.status(),
                "TVMaze request failed (HTTP " + resp.status() + "): " + path);
        }
        return resp.body();
    }
}
