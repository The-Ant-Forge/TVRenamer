package org.tvrenamer.model;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** Show pins record their provider (Code Review Round 5 #9). */
public class ShowPinTest {

    private static final EpisodeDataProviderType MAZE = EpisodeDataProviderType.TVMAZE;
    private static final EpisodeDataProviderType TVDB = EpisodeDataProviderType.TVDB_V4;

    @AfterEach
    void restore() {
        UserPreferences prefs = UserPreferences.getInstance();
        prefs.setEpisodeDataProvider(MAZE);
        prefs.setShowDisambiguationOverrides(Map.of());
    }

    @Test
    void formatsWithProviderPrefix() {
        assertEquals("tvmaze:123", ShowPin.format(MAZE, "123"));
        assertEquals("tvdb:123", ShowPin.format(TVDB, " 123 "));
    }

    @Test
    void legacyBareValuesMigrateAsTvdb() {
        assertEquals("tvdb:81189", ShowPin.migrateLegacy("81189"));
        assertEquals("tvmaze:5", ShowPin.migrateLegacy("tvmaze:5"), "already prefixed");
        assertEquals("tvdb:5", ShowPin.migrateLegacy("tvdb:5"));
        assertNull(ShowPin.migrateLegacy(null));
    }

    @Test
    void bareEntriesBelongToTheCurrentProvider() {
        assertEquals("tvmaze:7", ShowPin.forProvider("7", MAZE));
        assertEquals("tvdb:7", ShowPin.forProvider("7", TVDB));
        assertEquals("tvdb:7", ShowPin.forProvider("tvdb:7", MAZE), "prefix wins");
    }

    @Test
    void pinsFromAnotherProviderAreIgnored() {
        assertEquals("123", ShowPin.idFor("tvmaze:123", MAZE));
        assertNull(ShowPin.idFor("tvdb:123", MAZE));
        assertEquals("123", ShowPin.idFor("TVDB:123", TVDB));
        assertNull(ShowPin.idFor("tvmaze:123", TVDB));
        assertNull(ShowPin.idFor("tvdb:", TVDB));
        assertNull(ShowPin.idFor(null, TVDB));
    }

    @Test
    void preferencesResolveOnlyTheActiveProvidersPin() {
        UserPreferences prefs = UserPreferences.getInstance();
        prefs.setEpisodeDataProvider(MAZE);
        prefs.setShowDisambiguationOverrides(Map.of(
            "the quiet ones", "tvdb:4001",
            "solar drift", "tvmaze:4002"));
        // Same number in another namespace must not auto-resolve an unrelated show.
        assertNull(prefs.resolveDisambiguatedSeriesId("the quiet ones"));
        assertEquals("4002", prefs.resolveDisambiguatedSeriesId("solar drift"));

        prefs.setEpisodeDataProvider(TVDB);
        assertEquals("4001", prefs.resolveDisambiguatedSeriesId("the quiet ones"));
        assertNull(prefs.resolveDisambiguatedSeriesId("solar drift"));
    }

    @Test
    void setterStoresBareIdsUnderTheCurrentProvider() {
        UserPreferences prefs = UserPreferences.getInstance();
        prefs.setEpisodeDataProvider(TVDB);
        prefs.setShowDisambiguationOverrides(Map.of("westmark academy", "77"));
        assertEquals("tvdb:77", prefs.getShowDisambiguationOverrides().get("westmark academy"));
    }
}
