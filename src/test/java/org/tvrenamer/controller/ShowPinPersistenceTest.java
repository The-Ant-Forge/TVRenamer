package org.tvrenamer.controller;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.tvrenamer.model.UserPreferences;

/** Show pins survive save/load, and pre-prefix prefs files still load. */
public class ShowPinPersistenceTest {

    private static UserPreferences load(Path dir, String body) throws Exception {
        Path file = dir.resolve("prefs.xml");
        Files.writeString(file, "<preferences>\n" + body + "</preferences>",
            StandardCharsets.UTF_8);
        return UserPreferencesPersistence.retrieve(file);
    }

    private static String pins(String... keyValues) {
        StringBuilder sb = new StringBuilder("  <showDisambiguationOverrides>\n");
        for (int i = 0; i < keyValues.length; i += 2) {
            sb.append("    <entry><string>").append(keyValues[i])
              .append("</string><string>").append(keyValues[i + 1])
              .append("</string></entry>\n");
        }
        return sb.append("  </showDisambiguationOverrides>\n").toString();
    }

    @Test
    void legacyBarePinsLoadAsTvdbPins(@TempDir Path dir) throws Exception {
        UserPreferences loaded = load(dir,
            "  <episodeDataProvider>TVMAZE</episodeDataProvider>\n"
            + pins("the quiet ones", "81189"));
        assertEquals("tvdb:81189",
            loaded.getShowDisambiguationOverrides().get("the quiet ones"));
        assertNull(loaded.resolveDisambiguatedSeriesId("the quiet ones"),
            "a TheTVDB pin is not applied under TVMaze");
    }

    @Test
    void legacyPinStillWorksUnderTvdb(@TempDir Path dir) throws Exception {
        UserPreferences loaded = load(dir,
            "  <episodeDataProvider>TVDB_V4</episodeDataProvider>\n"
            + pins("the quiet ones", "81189"));
        assertEquals("81189", loaded.resolveDisambiguatedSeriesId("the quiet ones"));
    }

    @Test
    void prefixedPinsRoundTrip(@TempDir Path dir) throws Exception {
        UserPreferences loaded = load(dir,
            "  <episodeDataProvider>TVMAZE</episodeDataProvider>\n"
            + pins("solar drift", "tvmaze:38052", "westmark academy", "tvdb:1002"));
        Path file = dir.resolve("again.xml");
        UserPreferencesPersistence.persist(loaded, file);
        UserPreferences again = UserPreferencesPersistence.retrieve(file);
        assertEquals("tvmaze:38052",
            again.getShowDisambiguationOverrides().get("solar drift"));
        assertEquals("tvdb:1002",
            again.getShowDisambiguationOverrides().get("westmark academy"));
        assertEquals("38052", again.resolveDisambiguatedSeriesId("solar drift"));
        assertNull(again.resolveDisambiguatedSeriesId("westmark academy"));
    }
}
