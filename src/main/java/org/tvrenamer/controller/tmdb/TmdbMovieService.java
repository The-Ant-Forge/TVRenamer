package org.tvrenamer.controller.tmdb;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.tvrenamer.model.Movie;
import org.tvrenamer.model.MovieCandidate;
import org.tvrenamer.model.PosterOption;
import org.tvrenamer.model.TVRenamerIOException;
import org.tvrenamer.model.TransientIOException;

/**
 * Movie lookup on top of {@link TmdbClient}: search with year, retry
 * without, rank, and fetch details. Results are cached in memory for the
 * session, keyed by query and by id. A failure, transient or not, is never
 * cached: only successful responses are remembered.
 */
public class TmdbMovieService {

    static final String DEFAULT_CERT_COUNTRY = "US";

    private final TmdbClient client;
    private final String certificationCountry;
    private final Map<String, List<MovieCandidate>> searchCache = new ConcurrentHashMap<>();
    private final Map<Integer, Movie> detailsCache = new ConcurrentHashMap<>();

    public TmdbMovieService(TmdbClient client) {
        this(client, DEFAULT_CERT_COUNTRY);
    }

    public TmdbMovieService(TmdbClient client, String certificationCountry) {
        this.client = client;
        this.certificationCountry = certificationCountry;
    }

    /**
     * Search for a movie and rank the results.
     *
     * @param title filename-derived title
     * @param year filename-derived year, or null
     * @return ranked candidates and the automatic pick, if clear
     * @throws TVRenamerIOException on network or auth failure
     */
    public MovieMatcher.Result find(String title, Integer year) throws TVRenamerIOException {
        List<MovieCandidate> results = search(title, year);
        if (results.isEmpty() && year != null) {
            // Filename years are sometimes off (re-release, wrong tag).
            results = search(title, null);
        }
        return MovieMatcher.rank(title, year, results);
    }

    /**
     * @param tmdbId provider id
     * @return full details
     * @throws TVRenamerIOException on network/auth failure or unusable response
     */
    public Movie details(int tmdbId) throws TVRenamerIOException {
        Movie cached = detailsCache.get(tmdbId);
        if (cached != null) {
            return cached;
        }
        Movie movie = TmdbParser.parseDetails(
            client.movieDetailsJson(tmdbId), certificationCountry);
        if (movie == null) {
            throw new TVRenamerIOException("TMDB returned no usable details for movie " + tmdbId);
        }
        detailsCache.put(tmdbId, movie);
        return movie;
    }

    /**
     * @param tmdbId provider id
     * @param currentPoster the poster in use now, listed first
     * @return the movie's posters, ordered for choosing
     * @throws TVRenamerIOException on network or auth failure
     */
    public List<PosterOption> posters(int tmdbId, String currentPoster) throws TVRenamerIOException {
        return TmdbParser.parsePosters(client.movieImagesJson(tmdbId), currentPoster, "en");
    }

    private List<MovieCandidate> search(String title, Integer year) throws TVRenamerIOException {
        String key = title.toLowerCase(Locale.ROOT) + "|" + (year == null ? "" : year);
        List<MovieCandidate> cached = searchCache.get(key);
        if (cached != null) {
            return cached;
        }
        String json = client.searchMovieJson(title, year);
        if (!TmdbParser.isJsonObject(json)) {
            // Not a TMDB response (proxy or captive-portal page): a passing
            // condition, so fail instead of caching "no results" for the session.
            throw new TransientIOException("TMDB search response is not a JSON object");
        }
        List<MovieCandidate> results = List.copyOf(TmdbParser.parseSearch(json));
        searchCache.put(key, results);
        return results;
    }

    /** Drop all cached results (e.g. after the API key changes). */
    public void clearCache() {
        searchCache.clear();
        detailsCache.clear();
    }
}
