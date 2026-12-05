package org.tvrenamer.controller;

import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

public class MovieLookupMessageTest {

    @Test
    void missingKeyMessagePointsAtDataSources() {
        // The TMDB key lives on the Data Sources tab, not a "Movies" tab.
        assertTrue(MovieLookup.NO_KEY_MESSAGE.contains("Preferences > Data Sources"),
            MovieLookup.NO_KEY_MESSAGE);
    }
}
