package org.tvrenamer.controller;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.tvrenamer.controller.omdb.OmdbClient;
import org.tvrenamer.controller.tmdb.MovieMatcher;
import org.tvrenamer.controller.tmdb.TmdbClient;
import org.tvrenamer.controller.tmdb.TmdbMovieService;
import org.tvrenamer.model.Movie;
import org.tvrenamer.model.MovieCandidate;
import org.tvrenamer.model.PosterOption;
import org.tvrenamer.model.TVRenamerIOException;
import org.tvrenamer.model.UserPreferences;

/**
 * Background movie lookup for the results table.
 *
 * <p>Runs on a small daemon pool (like ShowStore's show lookups) and reports
 * through a {@link Listener} on the worker thread; callers marshal to the UI
 * thread themselves. The TMDB service is rebuilt whenever the key or rating
 * country changes. Choices the user makes are remembered for the session,
 * so identical files in one batch resolve together.
 */
public final class MovieLookup {

    private static final Logger logger = Logger.getLogger(MovieLookup.class.getName());

    static final String NO_KEY_MESSAGE =
        "Movie lookup needs a TMDB API key (Preferences > Data Sources)";
    static final String NOT_FOUND_MESSAGE = "No matching movie found on TMDB";

    /** Lookup outcome callbacks; invoked on a worker thread. */
    public interface Listener {
        void found(Movie movie);

        void needsChoice(List<MovieCandidate> candidates);

        void failed(String message);
    }

    private static final int POOL_SIZE = 4;
    private static final AtomicInteger THREAD_NUM = new AtomicInteger();
    private static final ExecutorService POOL = Executors.newFixedThreadPool(POOL_SIZE, r -> {
        Thread t = new Thread(r, "tvrenamer-movie-lookup-" + THREAD_NUM.incrementAndGet());
        t.setDaemon(true);
        return t;
    });

    // Session memory of user choices: "title|year" -> TMDB id.
    private static final Map<String, Integer> CHOICES = new ConcurrentHashMap<>();

    private static final Object LOCK = new Object();
    private static TmdbMovieService service;
    private static String serviceSignature;

    private MovieLookup() {}

    /** Look up a filename-derived title/year and report the outcome. */
    public static void lookup(String title, Integer year, Listener listener) {
        POOL.execute(() -> {
            try {
                TmdbMovieService svc = service();
                if (svc == null) {
                    listener.failed(NO_KEY_MESSAGE);
                    return;
                }
                Integer chosen = CHOICES.get(choiceKey(title, year));
                if (chosen != null) {
                    listener.found(details(svc, chosen));
                    return;
                }
                MovieMatcher.Result result = svc.find(title, year);
                if (result.autoPick() != null) {
                    listener.found(details(svc, result.autoPick().tmdbId()));
                } else if (result.ranked().isEmpty()) {
                    listener.failed(NOT_FOUND_MESSAGE);
                } else {
                    listener.needsChoice(
                        result.ranked().stream().map(MovieMatcher.Scored::candidate).toList());
                }
            } catch (Exception e) {
                logFailure("movie lookup failed for " + title, e);
                listener.failed("Movie lookup failed: " + e.getMessage());
            }
        });
    }

    /**
     * Search TMDB for a free-text query (used by the chooser dialog).
     * Blocks the calling thread; call it off the UI thread.
     *
     * @return ranked candidates, possibly empty
     * @throws TVRenamerIOException on network or key failure, or no key
     */
    public static List<MovieCandidate> search(String query, Integer year)
        throws TVRenamerIOException {
        TmdbMovieService svc = service();
        if (svc == null) {
            throw new TVRenamerIOException(NO_KEY_MESSAGE);
        }
        return svc.find(query, year).ranked().stream()
            .map(MovieMatcher.Scored::candidate).toList();
    }

    /**
     * List the posters available for a movie (used by the poster chooser).
     * Blocks the calling thread; call it off the UI thread.
     *
     * @param tmdbId provider id
     * @param currentPoster the poster in use now, listed first
     * @return ordered posters, possibly empty
     * @throws TVRenamerIOException on network or key failure, or no key
     */
    public static List<PosterOption> posters(int tmdbId, String currentPoster)
        throws TVRenamerIOException {
        TmdbMovieService svc = service();
        if (svc == null) {
            throw new TVRenamerIOException(NO_KEY_MESSAGE);
        }
        return svc.posters(tmdbId, currentPoster);
    }

    /**
     * Apply the user's choice for a title/year and fetch its details.
     * The choice is remembered for the rest of the session.
     */
    public static void choose(String title, Integer year, int tmdbId, Listener listener) {
        CHOICES.put(choiceKey(title, year), tmdbId);
        POOL.execute(() -> {
            try {
                TmdbMovieService svc = service();
                if (svc == null) {
                    listener.failed(NO_KEY_MESSAGE);
                    return;
                }
                listener.found(details(svc, tmdbId));
            } catch (Exception e) {
                logFailure("movie details failed for " + tmdbId, e);
                listener.failed("Movie lookup failed: " + e.getMessage());
            }
        });
    }

    /**
     * Re-fetch a matched movie's details under the current rating country and
     * hand back the same movie with only its certification replaced (the
     * user's poster choice and everything else stay). Does nothing when there
     * is no key or the lookup fails.
     */
    public static void refreshCertification(
        Movie current, java.util.function.Consumer<Movie> whenDone
    ) {
        POOL.execute(() -> {
            try {
                TmdbMovieService svc = service();
                if (svc == null) {
                    return;
                }
                Movie fresh = details(svc, current.tmdbId());
                whenDone.accept(current.withCertification(fresh.certification()));
            } catch (Exception e) {
                logger.log(Level.FINE, "certification refresh failed for " + current.tmdbId(), e);
            }
        });
    }

    /** One INFO line per failure; the stack trace is for FINE. */
    private static void logFailure(String what, Exception e) {
        logger.info(what + ": " + e.getMessage());
        logger.log(Level.FINE, what, e);
    }

    /** Drop the cached service and results (e.g. after the API keys change). */
    public static void reset() {
        synchronized (LOCK) {
            service = null;
            serviceSignature = null;
        }
    }

    private static Movie details(TmdbMovieService svc, int tmdbId)
        throws TVRenamerIOException {
        Movie movie = svc.details(tmdbId);
        return withOmdbCertificationIfMissing(movie);
    }

    /**
     * OMDb's "Rated" is the US rating, so it is only a valid fallback when the
     * configured rating country is US.
     */
    private static Movie withOmdbCertificationIfMissing(Movie movie) {
        UserPreferences prefs = UserPreferences.getInstance();
        if (!movie.certification().isEmpty()
            || prefs.getOmdbApiKey().isEmpty()
            || !"US".equals(prefs.getMovieCertificationCountry())
            || movie.imdbId().isEmpty()) {
            return movie;
        }
        try {
            String rated = new OmdbClient(prefs.getOmdbApiKey()).ratedByImdbId(movie.imdbId());
            return rated.isEmpty() ? movie : movie.withCertification(rated);
        } catch (Exception e) {
            logger.log(Level.FINE, "OMDb rating fallback failed", e);
            return movie;
        }
    }

    private static TmdbMovieService service() {
        UserPreferences prefs = UserPreferences.getInstance();
        String key = prefs.getTmdbApiKey();
        if (key == null || key.isBlank()) {
            return null;
        }
        String country = prefs.getMovieCertificationCountry();
        String signature = key + "|" + country;
        synchronized (LOCK) {
            if (service == null || !signature.equals(serviceSignature)) {
                service = new TmdbMovieService(new TmdbClient(key), country);
                serviceSignature = signature;
            }
            return service;
        }
    }

    private static String choiceKey(String title, Integer year) {
        return title.toLowerCase(Locale.ROOT) + "|" + (year == null ? "" : year);
    }
}
