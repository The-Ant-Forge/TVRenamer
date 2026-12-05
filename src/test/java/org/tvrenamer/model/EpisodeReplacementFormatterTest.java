package org.tvrenamer.model;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

public class EpisodeReplacementFormatterTest {

    @Test
    public void nullEpisodeTitleFormatsAsEmpty() {
        // Regression: a provider can return an episode with no title (e.g. no
        // translation in the chosen language). Formatting must not throw, and
        // must not write the word "null" into a filename.
        Show show = new Show("990503", "Solar Drift");
        Episode episode = new Episode(new EpisodeInfo.Builder()
            .episodeId("603")
            .seasonNumber("1")
            .episodeNumber("1")
            .episodeName(null)
            .firstAired("2023-01-01")
            .build());
        String result = EpisodeReplacementFormatter.format(
            "%S %s %e [%t][%T]", show, episode, new EpisodePlacement(1, 1), "", null, null);
        assertEquals("Solar Drift 1 1 [][]", result);
    }

    private static Episode titled(String title) {
        return new Episode(new EpisodeInfo.Builder()
            .episodeId("603")
            .seasonNumber("1")
            .episodeNumber("1")
            .episodeName(title)
            .firstAired("2023-01-01")
            .build());
    }

    @Test
    public void reservedDeviceNameIsDefused() {
        Show show = new Show("990503", "Solar Drift");
        String result = EpisodeReplacementFormatter.format(
            "%t", show, titled("Aux"), new EpisodePlacement(1, 1), "", null, null);
        assertEquals("_Aux", result);
    }

    @Test
    public void trailingDotsAndSpacesAreRemoved() {
        Show show = new Show("990503", "Solar Drift");
        String result = EpisodeReplacementFormatter.format(
            "%S - %t", show, titled("The End..."), new EpisodePlacement(1, 1), "", null, null);
        assertEquals("Solar Drift - The End", result);
    }

    @Test
    public void emptyResultIsReportedAsEmpty() {
        Show show = new Show("990503", "Solar Drift");
        assertEquals("", EpisodeReplacementFormatter.format(
            "%t", show, titled(null), new EpisodePlacement(1, 1), "", null, null));
        assertEquals("", EpisodeReplacementFormatter.format(
            "   ", show, titled("Pilot"), new EpisodePlacement(1, 1), "", null, null));
    }
}
