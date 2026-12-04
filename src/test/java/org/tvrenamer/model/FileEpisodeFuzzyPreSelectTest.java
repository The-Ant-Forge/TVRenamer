package org.tvrenamer.model;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The fuzzy title pre-selection for two-option episodes is applied once,
 * when listings arrive. Rebuilding the table editors (sorting before every
 * Rename, preference refreshes) must not revert the user's choice
 * (Review R5 #7).
 */
public class FileEpisodeFuzzyPreSelectTest {

    // Unique ids for the shared static Series cache; see
    // FileEpisodeResolvedShowTest for the ranges other classes use.
    private static final AtomicInteger SERIES_ID = new AtomicInteger(650001);

    /** A season where aired 1x2 and DVD 1x2 are different episodes. */
    private static Series seriesWithSwappedOrders() {
        Series series = Series.createSeries(SERIES_ID.getAndIncrement(), "Solar Drift");
        series.addEpisodeInfos(new EpisodeInfo[] {
            new EpisodeInfo.Builder()
                .episodeId(String.valueOf(SERIES_ID.getAndIncrement()))
                .seasonNumber("1").episodeNumber("2")
                .dvdSeason("1").dvdEpisodeNumber("3")
                .episodeName("Harbor Lights")
                .firstAired("2026-01-12")
                .build(),
            new EpisodeInfo.Builder()
                .episodeId(String.valueOf(SERIES_ID.getAndIncrement()))
                .seasonNumber("1").episodeNumber("3")
                .dvdSeason("1").dvdEpisodeNumber("2")
                .episodeName("Night Ferry")
                .firstAired("2026-01-19")
                .build(),
        });
        return series;
    }

    private static FileEpisode episode(String filename) {
        FileEpisode ep = new FileEpisode(filename);
        ep.setParsed();
        ep.setExtractedFilenameShow("solar drift");
        ep.setFilenameShow("solar drift");
        ep.setEpisodePlacement("1", "2");
        ep.setEpisodeShow(seriesWithSwappedOrders());
        assertEquals(2, ep.listingsComplete(), "test setup needs two options");
        return ep;
    }

    @Test
    @DisplayName("First call picks the option matching the filename title")
    void firstCallPicks() {
        FileEpisode ep = episode("Solar.Drift.S01E02.Night.Ferry.mkv");
        int ferry = ep.indexOfEpisodeTitle("Night Ferry");
        int expected = (ferry == ep.getChosenEpisode()) ? -1 : ferry;

        assertEquals(expected, ep.applyFuzzyPreSelectOnce());
        assertEquals(ferry, ep.getChosenEpisode());
    }

    @Test
    @DisplayName("A later rebuild keeps the option the user picked")
    void userChoiceSurvivesRebuild() {
        FileEpisode ep = episode("Solar.Drift.S01E02.Night.Ferry.mkv");
        int ferry = ep.indexOfEpisodeTitle("Night Ferry");
        int harbor = ep.indexOfEpisodeTitle("Harbor Lights");

        ep.applyFuzzyPreSelectOnce();
        ep.setChosenEpisode(harbor); // the user rejects the fuzzy pick

        assertEquals(-1, ep.applyFuzzyPreSelectOnce());
        assertEquals(harbor, ep.getChosenEpisode());
        assertEquals(-1, ep.applyFuzzyPreSelectOnce());
        assertEquals(harbor, ep.getChosenEpisode(),
            "rebuilding the editor must not revert to " + ferry);
    }

    @Test
    @DisplayName("New listings allow the pre-selection to run again")
    void newListingsReset() {
        FileEpisode ep = episode("Solar.Drift.S01E02.Night.Ferry.mkv");
        int ferry = ep.indexOfEpisodeTitle("Night Ferry");

        ep.applyFuzzyPreSelectOnce();
        ep.listingsComplete(); // fresh listings reset the choice to option 0

        ep.applyFuzzyPreSelectOnce();
        assertEquals(ferry, ep.getChosenEpisode());
    }
}
