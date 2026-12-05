package org.tvrenamer.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.tvrenamer.model.EpisodeDataProviderType;
import org.tvrenamer.model.TitleLanguage;
import org.tvrenamer.model.UserPreferences;

/**
 * Invalid values in the preferences file are replaced by defaults and the
 * replacement is logged at WARNING with the key, the bad value and the
 * default used. Reads through the persistence reader; never touches the
 * singleton.
 */
public class InvalidPreferenceLoggingTest {

    private static final class Capture extends Handler {
        final List<String> warnings = new ArrayList<>();

        @Override
        public void publish(LogRecord r) {
            if (r.getLevel().intValue() >= Level.WARNING.intValue()) {
                warnings.add(r.getMessage());
            }
        }

        @Override
        public void flush() { }

        @Override
        public void close() { }
    }

    private static UserPreferences read(Path dir, String body, Capture capture)
        throws Exception {
        Logger logger = Logger.getLogger(UserPreferences.class.getName());
        logger.addHandler(capture);
        try {
            Path file = dir.resolve("prefs.xml");
            Files.writeString(file, "<preferences>\n" + body + "</preferences>",
                StandardCharsets.UTF_8);
            return UserPreferencesPersistence.retrieve(file);
        } finally {
            logger.removeHandler(capture);
        }
    }

    private static boolean warned(Capture c, String key, String bad) {
        return c.warnings.stream()
            .anyMatch(m -> m.contains(key) && m.contains("\"" + bad + "\""));
    }

    @Test
    @DisplayName("Unknown provider and title language are logged with key, value and default")
    void enumValues(@TempDir Path tmp) throws Exception {
        Capture c = new Capture();
        UserPreferences p = read(tmp,
            "  <episodeDataProvider>FUTURE_PROVIDER</episodeDataProvider>\n"
            + "  <titleLanguage>klingon</titleLanguage>\n", c);
        assertEquals(EpisodeDataProviderType.TVMAZE, p.getEpisodeDataProvider());
        assertEquals(TitleLanguage.ENGLISH, p.getTitleLanguage());
        assertTrue(warned(c, "episodeDataProvider", "FUTURE_PROVIDER"), c.warnings.toString());
        assertTrue(c.warnings.stream().anyMatch(m -> m.contains("using default \"" + EpisodeDataProviderType.TVMAZE + "\"")));
        assertTrue(warned(c, "titleLanguage", "klingon"), c.warnings.toString());
    }

    @Test
    @DisplayName("Malformed country, subtitle language and file count are logged")
    void scalars(@TempDir Path tmp) throws Exception {
        Capture c = new Capture();
        UserPreferences p = read(tmp,
            "  <movieCertificationCountry>USA</movieCertificationCountry>\n"
            + "  <defaultSubtitleLanguage>e1g</defaultSubtitleLanguage>\n"
            + "  <processedFileCount>many</processedFileCount>\n", c);
        assertEquals("eng", p.getDefaultSubtitleLanguage());
        assertEquals(0L, p.getProcessedFileCount());
        assertTrue(warned(c, "movieCertificationCountry", "USA"), c.warnings.toString());
        assertTrue(warned(c, "defaultSubtitleLanguage", "e1g"), c.warnings.toString());
        assertTrue(warned(c, "processedFileCount", "many"), c.warnings.toString());
    }

    @Test
    @DisplayName("A non-boolean boolean keeps the default and is logged")
    void booleans(@TempDir Path tmp) throws Exception {
        Capture c = new Capture();
        UserPreferences defaults = read(tmp, "", new Capture());
        UserPreferences p = read(tmp,
            "  <checkForUpdates>maybe</checkForUpdates>\n"
            + "  <tagVideoMetadata>TRUE</tagVideoMetadata>\n", c);
        assertEquals(defaults.checkForUpdates(), p.checkForUpdates());
        assertTrue(p.isTagVideoMetadata(), "case-insensitive true is valid");
        assertTrue(warned(c, "checkForUpdates", "maybe"), c.warnings.toString());
        assertFalse(c.warnings.stream().anyMatch(m -> m.contains("tagVideoMetadata")));
    }

    @Test
    @DisplayName("One-character ignore keywords are dropped and logged")
    void keywords(@TempDir Path tmp) throws Exception {
        Capture c = new Capture();
        UserPreferences p = read(tmp,
            "  <ignoreKeywords>\n    <string>x</string>\n"
            + "    <string>extras</string>\n  </ignoreKeywords>\n", c);
        assertEquals(List.of("extras"), p.getIgnoreKeywords());
        assertTrue(c.warnings.stream().anyMatch(m -> m.contains("\"x\"")), c.warnings.toString());
    }
}
