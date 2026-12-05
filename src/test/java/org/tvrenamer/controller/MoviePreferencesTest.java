package org.tvrenamer.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.tvrenamer.controller.omdb.OmdbClient;
import org.tvrenamer.controller.net.HttpTransport;
import org.tvrenamer.controller.net.HttpTransport.TransportResponse;
import org.tvrenamer.model.TVRenamerIOException;
import org.tvrenamer.model.UserPreferences;

/** Movie preference persistence and the OMDb fallback client. */
class MoviePreferencesTest {

    @Test
    void movieSettingsRoundTrip(@TempDir Path tmp) {
        UserPreferences prefs = UserPreferences.fromParsedXml(null, null, null, null);
        prefs.setMovieDetection(false);
        prefs.setTmdbApiKey("  tmdb-key  ");
        prefs.setOmdbApiKey("omdb-key");
        prefs.setMovieDestinationDirectory("D:\\Media\\Films");
        prefs.setMovieReplacementMask("%T [%Y] %r");
        prefs.setMovieCertificationCountry("gb");
        prefs.setMovieCoverArt(false);
        prefs.setMoveSelected(true);

        Path file = tmp.resolve("prefs.xml");
        UserPreferencesPersistence.persist(prefs, file);
        UserPreferences loaded = UserPreferencesPersistence.retrieve(file);

        assertFalse(loaded.isMovieDetection());
        assertEquals("tmdb-key", loaded.getTmdbApiKey());
        assertEquals("omdb-key", loaded.getOmdbApiKey());
        assertEquals("D:\\Media\\Films", loaded.getMovieDestinationDirectoryName());
        assertEquals(Paths.get("D:\\Media\\Films"), loaded.getMovieDestinationDirectory());
        assertEquals("%T [%Y] %r", loaded.getMovieReplacementMask());
        assertEquals("GB", loaded.getMovieCertificationCountry());
        assertFalse(loaded.isMovieCoverArt());
    }

    @Test
    void defaultsWhenAbsent(@TempDir Path tmp) throws Exception {
        Path file = tmp.resolve("prefs.xml");
        Files.writeString(file, "<preferences>\n</preferences>", StandardCharsets.UTF_8);
        UserPreferences loaded = UserPreferencesPersistence.retrieve(file);

        assertTrue(loaded.isMovieDetection());
        assertEquals("", loaded.getTmdbApiKey());
        assertEquals("%T (%Y)", loaded.getMovieReplacementMask());
        assertEquals("US", loaded.getMovieCertificationCountry());
        assertTrue(loaded.isMovieCoverArt());
        assertEquals(loaded.getDestinationDirectory(), loaded.getMovieDestinationDirectory(),
            "blank movie folder falls back to the TV destination");
    }

    @Test
    void invalidValuesFallBack() {
        UserPreferences prefs = UserPreferences.fromParsedXml(null, null, null, null);
        prefs.setMovieCertificationCountry("United States");
        assertEquals("US", prefs.getMovieCertificationCountry());
        prefs.setMovieReplacementMask("   ");
        assertEquals("%T (%Y)", prefs.getMovieReplacementMask());
    }

    // ---- OMDb ----

    static final class FakeTransport implements HttpTransport {
        final List<String> urls = new ArrayList<>();
        final List<TransportResponse> queue = new ArrayList<>();

        @Override
        public TransportResponse post(String u, String b, Map<String, String> h) {
            return new TransportResponse(405, "");
        }

        @Override
        public TransportResponse get(String u, Map<String, String> h) {
            urls.add(u);
            return queue.remove(0);
        }
    }

    @Test
    void omdbReadsRatedAndTreatsNaAsEmpty() throws Exception {
        FakeTransport t = new FakeTransport();
        t.queue.add(new TransportResponse(200, "{\"Response\":\"True\",\"Rated\":\"PG-13\"}"));
        t.queue.add(new TransportResponse(200, "{\"Response\":\"True\",\"Rated\":\"N/A\"}"));
        OmdbClient c = new OmdbClient(t, "k123");
        assertEquals("PG-13", c.ratedByImdbId("tt9000001"));
        assertEquals("", c.ratedByImdbId("tt9000002"));
        assertTrue(t.urls.get(0).contains("i=tt9000001"));
        assertTrue(t.urls.get(0).contains("apikey=k123"));
        assertEquals("", c.ratedByImdbId(""), "blank id makes no request");
        assertEquals(2, t.urls.size());
    }

    @Test
    void omdbInvalidKeyFailsWithoutLeakingKey() {
        FakeTransport t = new FakeTransport();
        t.queue.add(new TransportResponse(401,
            "{\"Response\":\"False\",\"Error\":\"Invalid API key!\"}"));
        TVRenamerIOException e = assertThrows(TVRenamerIOException.class,
            () -> new OmdbClient(t, "secret-key").ratedByImdbId("tt1"));
        assertFalse(e.getMessage().contains("secret-key"));

        FakeTransport t2 = new FakeTransport();
        t2.queue.add(new TransportResponse(401, "{}"));
        assertFalse(new OmdbClient(t2, "bad").validateKey());
    }

    @Test
    void movieFolderQuotesStripped() {
        assertEquals("D:/Media", UserPreferences.cleanFolderText("  \"D:/Media\"  "));
        assertEquals("D:/Media", UserPreferences.cleanFolderText("D:/Media"));
        assertEquals("", UserPreferences.cleanFolderText(null));
        assertEquals("\"", UserPreferences.cleanFolderText("\""));

        UserPreferences prefs = UserPreferences.fromParsedXml(null, null, null, null);
        prefs.setMovieDestinationDirectory("\"D:/Media/Films\"");
        assertEquals("D:/Media/Films", prefs.getMovieDestinationDirectoryName());
    }

    @Test
    void invalidMovieFolderNeverThrows(@TempDir Path tmp) {
        // A hand-edited prefs file can hold a folder Windows cannot parse.
        UserPreferences prefs = UserPreferences.fromParsedXml(
            Map.of("moveSelected", "true",
                "destDir", tmp.toString(),
                "movieDestDir", "D:/Films|<bad>?"),
            null, null, null);
        Path dir = prefs.getMovieDestinationDirectory(); // must not throw
        if (dir == null) {
            assertTrue(prefs.isMoveSelected(), "null means: leave movies in place");
        }
    }
}
