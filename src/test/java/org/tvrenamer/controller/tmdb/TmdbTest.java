package org.tvrenamer.controller.tmdb;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.tvrenamer.controller.net.KeyCheck;
import org.tvrenamer.controller.net.HttpTransport;
import org.tvrenamer.controller.net.HttpTransport.TransportResponse;
import org.tvrenamer.model.Movie;
import org.tvrenamer.model.MovieCandidate;
import org.tvrenamer.model.AuthRejectedException;
import org.tvrenamer.model.TVRenamerIOException;
import org.tvrenamer.model.TransientIOException;

/** TMDB client, parser, matcher and service, all offline with fictional data. */
class TmdbTest {

    static final String V3_KEY = "0123456789abcdef0123456789abcdef";
    static final String V4_TOKEN = "eyJhbGciOiJIUzI1NiJ9.eyJhdWQiOiJ4eHgiLCJzdWIiOiJ5eXkifQ.c2lnbmF0dXJl";

    static final String SEARCH_JSON = """
        {"page":1,"results":[
          {"id":501,"title":"Solar Drift","original_title":"Solar Drift",
           "release_date":"2019-06-14","overview":"A crew adrift.","popularity":42.5,
           "poster_path":"/sd.jpg"},
          {"id":502,"title":"Solar Drift","original_title":"Solar Drift",
           "release_date":"1987-03-01","overview":"The original.","popularity":3.1,
           "poster_path":null},
          {"id":503,"title":"Solar Drift: Aftermath","release_date":"2022-01-01",
           "popularity":10.0},
          {"title":"no id, skipped"}
        ],"total_results":3}
        """;

    static final String DETAILS_JSON = """
        {"id":501,"imdb_id":"tt9000001","title":"Solar Drift",
         "release_date":"2019-06-14","tagline":"Nobody drifts alone.",
         "overview":"A crew adrift.","poster_path":"/sd.jpg",
         "genres":[{"id":1,"name":"Science Fiction"},{"id":2,"name":"Drama"}],
         "production_companies":[{"name":"Lantern Pictures"},{"name":"Other Co"}],
         "credits":{
           "cast":[{"name":"Ada Vance","order":0},{"name":"Rui Okafor","order":1}],
           "crew":[{"name":"Mara Lind","job":"Director"},
                   {"name":"Theo Brandt","job":"Producer"},
                   {"name":"Ivy Cole","job":"Editor"}]},
         "release_dates":{"results":[
           {"iso_3166_1":"GB","release_dates":[{"certification":"15","type":3}]},
           {"iso_3166_1":"US","release_dates":[
             {"certification":"","type":1},
             {"certification":"PG-13","type":4},
             {"certification":"R","type":3}]}]},
         "external_ids":{"imdb_id":"tt9000001"}}
        """;

    static final class FakeTransport implements HttpTransport {
        final List<String> urls = new ArrayList<>();
        final List<Map<String, String>> headers = new ArrayList<>();
        final List<TransportResponse> queue = new ArrayList<>();

        @Override
        public TransportResponse post(String u, String b, Map<String, String> h) {
            return new TransportResponse(405, "");
        }

        @Override
        public TransportResponse get(String u, Map<String, String> h) {
            urls.add(u);
            headers.add(h);
            return queue.remove(0);
        }
    }

    // ---- client ----

    @Test
    void v3KeyGoesInQueryString() throws Exception {
        FakeTransport t = new FakeTransport();
        t.queue.add(new TransportResponse(200, "{}"));
        new TmdbClient(t, V3_KEY).searchMovieJson("solar drift", 2019);
        String url = t.urls.get(0);
        assertTrue(url.startsWith("https://api.themoviedb.org/3/search/movie?"), url);
        assertTrue(url.contains("query=solar+drift"), url);
        assertTrue(url.contains("&year=2019"), url);
        assertTrue(url.contains("api_key=" + V3_KEY), url);
        assertFalse(t.headers.get(0).containsKey("Authorization"));
    }

    @Test
    void v4TokenGoesInBearerHeader() throws Exception {
        FakeTransport t = new FakeTransport();
        t.queue.add(new TransportResponse(200, "{}"));
        new TmdbClient(t, V4_TOKEN).movieDetailsJson(501);
        assertFalse(t.urls.get(0).contains("api_key"));
        assertTrue(t.urls.get(0).contains(
            "/movie/501?append_to_response=credits,release_dates,external_ids"));
        assertEquals("Bearer " + V4_TOKEN, t.headers.get(0).get("Authorization"));
    }

    @Test
    void unauthorizedAndMissingKeyFail() {
        FakeTransport t = new FakeTransport();
        t.queue.add(new TransportResponse(401, "{}"));
        TVRenamerIOException e = assertThrows(TVRenamerIOException.class,
            () -> new TmdbClient(t, V3_KEY).searchMovieJson("x", null));
        assertFalse(e.getMessage().contains(V3_KEY), "key must not leak into errors");
        assertThrows(TVRenamerIOException.class,
            () -> new TmdbClient(new FakeTransport(), "  ").searchMovieJson("x", null));
    }

    @Test
    void rateLimitIsTransientAndUnauthorizedIsRejected() {
        // Retrying is the shared transport's job (see RetryingTransportTest).
        FakeTransport t = new FakeTransport();
        t.queue.add(new TransportResponse(429, ""));
        TVRenamerIOException e = assertThrows(TVRenamerIOException.class,
            () -> new TmdbClient(t, V3_KEY).searchMovieJson("x", null));
        assertTrue(TransientIOException.isTransient(e));

        FakeTransport t2 = new FakeTransport();
        t2.queue.add(new TransportResponse(401, "{}"));
        assertInstanceOf(AuthRejectedException.class,
            assertThrows(TVRenamerIOException.class,
                () -> new TmdbClient(t2, V3_KEY).searchMovieJson("x", null)));
    }

    @Test
    void validateDistinguishesRejectedFromUnreachable() {
        FakeTransport ok = new FakeTransport();
        ok.queue.add(new TransportResponse(200, "{}"));
        assertEquals(KeyCheck.VALID, new TmdbClient(ok, V3_KEY).checkCredential());

        FakeTransport refused = new FakeTransport();
        refused.queue.add(new TransportResponse(401, "{}"));
        assertEquals(KeyCheck.REJECTED, new TmdbClient(refused, V3_KEY).checkCredential());

        FakeTransport down = new FakeTransport();
        down.queue.add(new TransportResponse(503, ""));
        assertEquals(KeyCheck.UNREACHABLE, new TmdbClient(down, V3_KEY).checkCredential());

        HttpTransport timeout = new HttpTransport() {
            public TransportResponse post(String u, String b, Map<String, String> h) {
                throw new UnsupportedOperationException();
            }
            public TransportResponse get(String u, Map<String, String> h) throws IOException {
                throw new java.net.http.HttpTimeoutException("request timed out");
            }
        };
        assertEquals(KeyCheck.UNREACHABLE, new TmdbClient(timeout, V3_KEY).checkCredential(),
            "a timeout must not be reported as a rejected key");
    }

    // ---- parser ----

    @Test
    void parsesSearchResults() {
        List<MovieCandidate> c = TmdbParser.parseSearch(SEARCH_JSON);
        assertEquals(3, c.size());
        assertEquals(501, c.get(0).tmdbId());
        assertEquals(Integer.valueOf(2019), c.get(0).year());
        assertEquals("", c.get(1).posterPath());
        assertTrue(TmdbParser.parseSearch("not json").isEmpty());
        assertTrue(TmdbParser.parseSearch("[]").isEmpty());
    }

    @Test
    void parsesDetails() {
        Movie m = TmdbParser.parseDetails(DETAILS_JSON, "US");
        assertNotNull(m);
        assertEquals("Solar Drift (2019)", m.displayName());
        assertEquals("tt9000001", m.imdbId());
        assertEquals("Nobody drifts alone.", m.tagline());
        assertEquals(List.of("Science Fiction", "Drama"), m.genres());
        assertEquals(List.of("Ada Vance", "Rui Okafor"), m.cast());
        assertEquals(List.of("Mara Lind"), m.directors());
        assertEquals(List.of("Theo Brandt"), m.producers());
        assertEquals("Lantern Pictures", m.studio());
        assertEquals("R", m.certification(), "theatrical (type 3) preferred");
        assertEquals("15", TmdbParser.parseDetails(DETAILS_JSON, "GB").certification());
        assertEquals("", TmdbParser.parseDetails(DETAILS_JSON, "FR").certification());
        assertNull(TmdbParser.parseDetails("{\"id\":1}", "US"));
    }

    static final String IMAGES_JSON = """
        {"id":501,"backdrops":[{"file_path":"/bd.jpg","iso_639_1":null}],
         "posters":[
           {"file_path":"/de.jpg","iso_639_1":"de","width":1000,"height":1500,"vote_average":9.0},
           {"file_path":"/en_low.jpg","iso_639_1":"en","width":1000,"height":1500,"vote_average":2.0},
           {"file_path":"/clean.jpg","iso_639_1":null,"width":2000,"height":3000,"vote_average":7.0},
           {"file_path":"/sd.jpg","iso_639_1":"en","width":2000,"height":3000,"vote_average":1.0},
           {"file_path":"/en_high.jpg","iso_639_1":"en","width":2000,"height":3000,"vote_average":5.0},
           {"iso_639_1":"en"}
         ]}
        """;

    @Test
    void postersOrderedCurrentThenLanguageThenTextlessThenOthers() {
        List<org.tvrenamer.model.PosterOption> p =
            TmdbParser.parsePosters(IMAGES_JSON, "/sd.jpg", "en");
        assertEquals(
            List.of("/sd.jpg", "/en_high.jpg", "/en_low.jpg", "/clean.jpg", "/de.jpg"),
            p.stream().map(org.tvrenamer.model.PosterOption::filePath).toList());
        assertEquals("No text", p.get(3).languageLabel());
        assertTrue(TmdbParser.parsePosters("nope", "", "en").isEmpty());
    }

    @Test
    void imagesUrl() throws Exception {
        FakeTransport t = new FakeTransport();
        t.queue.add(new TransportResponse(200, IMAGES_JSON));
        new TmdbClient(t, V3_KEY).movieImagesJson(501);
        assertTrue(t.urls.get(0).startsWith("https://api.themoviedb.org/3/movie/501/images?api_key="));
    }

    @Test
    void imagePathValidation() {
        assertTrue(TmdbImageFetcher.isValidPath("/k9NeWFZCC7XKDdh9HK8cZBqZmHD.jpg"));
        assertFalse(TmdbImageFetcher.isValidPath("/../x.jpg"));
        assertFalse(TmdbImageFetcher.isValidPath("//evil.example/x.jpg"));
        assertFalse(TmdbImageFetcher.isValidPath("/x.png"));
        assertFalse(TmdbImageFetcher.isValidPath(null));
        assertTrue(TmdbImageFetcher.isJpeg(new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 0}));
        assertFalse(TmdbImageFetcher.isJpeg("<html>".getBytes()));
    }

    @Test
    void withPosterPathKeepsEverythingElse() {
        Movie m = TmdbParser.parseDetails(DETAILS_JSON, "US");
        Movie p = m.withPosterPath("/clean.jpg");
        assertEquals("/clean.jpg", p.posterPath());
        assertEquals(m.withPosterPath(m.posterPath()), m);
    }

    // ---- matcher ----

    @Test
    void exactTitleAndYearIsAutoPicked() {
        MovieMatcher.Result r = MovieMatcher.rank(
            "Solar Drift", 2019, TmdbParser.parseSearch(SEARCH_JSON));
        assertNotNull(r.autoPick());
        assertEquals(501, r.autoPick().tmdbId());
        assertEquals(501, r.ranked().get(0).candidate().tmdbId());
    }

    @Test
    void yearOffByOneStillAutoPicks() {
        MovieMatcher.Result r = MovieMatcher.rank(
            "solar.drift", 2020, TmdbParser.parseSearch(SEARCH_JSON));
        assertEquals(501, r.autoPick().tmdbId());
    }

    @Test
    void remakeWithoutYearNeedsChoice() {
        MovieMatcher.Result r = MovieMatcher.rank(
            "Solar Drift", null, TmdbParser.parseSearch(SEARCH_JSON));
        assertNull(r.autoPick());
        assertTrue(r.needsChoice());
    }

    @Test
    void noExactTitleNeedsChoice() {
        MovieMatcher.Result r = MovieMatcher.rank(
            "Solar Drift Aftermath Extended", 2022, TmdbParser.parseSearch(SEARCH_JSON));
        assertNull(r.autoPick());
    }

    @Test
    void nonLatinTitlesNormaliseAndAutoPick() {
        // accents are stripped, so the short i (u0439) folds to u0438
        assertEquals("\u0442\u0438\u0445\u0438\u0438 \u043e\u0440\u0431\u0438\u0442\u0430 2",
            MovieMatcher.normalize("\u0422\u0438\u0445\u0438\u0439 \u043e\u0440\u0431\u0438\u0442\u0430, 2"));
        assertEquals("\u9759\u304b\u306a\u308b\u8ecc\u9053",
            MovieMatcher.normalize("\u9759\u304b\u306a\u308b\u8ecc\u9053!"));
        MovieCandidate c = new MovieCandidate(900, "\u0422\u0438\u0445\u0438\u0439 \u043e\u0440\u0431\u0438\u0442\u0430",
            "", 2021, "", 5.0, "");
        MovieMatcher.Result r = MovieMatcher.rank(
            "\u0442\u0438\u0445\u0438\u0439.\u043e\u0440\u0431\u0438\u0442\u0430", 2021, List.of(c));
        assertNotNull(r.autoPick());
        assertEquals(900, r.autoPick().tmdbId());
    }

    @Test
    void normalizeHandlesArticlesAccentsAndAmpersand() {
        assertEquals("quiet ones", MovieMatcher.normalize("The Quiet Ones"));
        assertEquals("cafe and harbor", MovieMatcher.normalize("Café & Harbor"));
        assertEquals("solar drift", MovieMatcher.normalize("Solar.Drift"));
    }

    // ---- service ----

    @Test
    void serviceSearchesAnyYearWhenYearIsNull() throws Exception {
        // The chooser's empty year field searches every year, so a film whose
        // filename year is wrong can still be found even when that wrong year
        // has results of its own.
        FakeTransport t = new FakeTransport();
        t.queue.add(new TransportResponse(200, SEARCH_JSON));
        t.queue.add(new TransportResponse(200, SEARCH_JSON));
        TmdbMovieService svc = new TmdbMovieService(new TmdbClient(t, V3_KEY));
        svc.find("Solar Drift", 1987);
        MovieMatcher.Result any = svc.find("Solar Drift", null);
        assertEquals(2, t.urls.size(), "any-year search is not served from the year's cache");
        assertTrue(t.urls.get(0).contains("year=1987"));
        assertFalse(t.urls.get(1).contains("year="));
        assertEquals(3, any.ranked().size());
    }

    @Test
    void serviceRetriesWithoutYearAndCaches() throws Exception {
        FakeTransport t = new FakeTransport();
        t.queue.add(new TransportResponse(200, "{\"results\":[]}"));
        t.queue.add(new TransportResponse(200, SEARCH_JSON));
        TmdbMovieService svc = new TmdbMovieService(new TmdbClient(t, V3_KEY));
        MovieMatcher.Result r = svc.find("Solar Drift", 2031);
        assertEquals(2, t.urls.size());
        assertTrue(t.urls.get(0).contains("year=2031"));
        assertFalse(t.urls.get(1).contains("year="));
        assertFalse(r.ranked().isEmpty());

        svc.find("Solar Drift", 2031);
        assertEquals(2, t.urls.size(), "second lookup served from cache");

        t.queue.add(new TransportResponse(200, DETAILS_JSON));
        assertEquals("R", svc.details(501).certification());
        svc.details(501);
        assertEquals(3, t.urls.size(), "details cached");
    }

    @Test
    void transientFailuresAreNotCachedForTheSession() throws Exception {
        FakeTransport t = new FakeTransport();
        t.queue.add(new TransportResponse(429, ""));
        t.queue.add(new TransportResponse(200, "<html>captive portal</html>"));
        t.queue.add(new TransportResponse(200, SEARCH_JSON));
        TmdbMovieService svc = new TmdbMovieService(new TmdbClient(t, V3_KEY));

        TVRenamerIOException rate = assertThrows(TVRenamerIOException.class,
            () -> svc.find("Solar Drift", 2019));
        assertTrue(TransientIOException.isTransient(rate));
        TVRenamerIOException portal = assertThrows(TVRenamerIOException.class,
            () -> svc.find("Solar Drift", 2019));
        assertTrue(TransientIOException.isTransient(portal));

        assertFalse(svc.find("Solar Drift", 2019).ranked().isEmpty(),
            "the retry must reach the network, not a cached failure");
        assertEquals(3, t.urls.size());
    }
}
