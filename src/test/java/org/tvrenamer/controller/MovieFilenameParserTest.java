package org.tvrenamer.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.tvrenamer.model.FileEpisode;
import org.tvrenamer.model.MediaKind;

class MovieFilenameParserTest {

    @ParameterizedTest
    @CsvSource(
        delimiter = '|',
        value = {
            "Solar Drift (2019).mkv|Solar Drift|2019|",
            "Solar.Drift.2019.1080p.BluRay.x264.mkv|Solar Drift|2019|1080p",
            "The_Quiet_Ones_2021_720p.mp4|The Quiet Ones|2021|720p",
            "Westmark Academy - 1998.mkv|Westmark Academy|1998|",
            "Harbor 2049 (2017) 2160p.mkv|Harbor 2049|2017|2160p",
            "1999 Night Signal (2004).mkv|1999 Night Signal|2004|",
            "Mr. Ember (2015).mp4|Mr. Ember|2015|",
            "Solar Drift [2019].mkv|Solar Drift|2019|",
        }
    )
    void parsesTitleAndYear(String file, String title, int year, String res) {
        MovieFilenameParser.MovieNameInfo info = MovieFilenameParser.parse(file);
        assertNotNull(info);
        assertEquals(title, info.title());
        assertEquals(Integer.valueOf(year), info.year());
        assertEquals(res == null ? "" : res, info.resolution());
    }

    @ParameterizedTest
    @CsvSource(
        delimiter = '|',
        value = {
            "Solar Drift.mkv|Solar Drift",
            "Solar.Drift.1080p.WEB-DL.mkv|Solar Drift",
            "The Quiet Ones x265.mp4|The Quiet Ones",
            "2001.mkv|2001",
        }
    )
    void parsesTitleWithoutYear(String file, String title) {
        MovieFilenameParser.MovieNameInfo info = MovieFilenameParser.parse(file);
        assertNotNull(info);
        assertEquals(title, info.title());
        assertNull(info.year());
    }

    @ParameterizedTest
    @CsvSource({
        "Show.S01E02.mkv",
        "show.s01.e02.mkv",
        "Show [2x07].mkv",
        "Show 1x03.mkv",
        "Show Season 1 Episode 2.mkv",
        "Show_Series_1_-_02.mkv",
        "Show.S0102.mkv",
        "Daily Show 2024.03.15.mkv",
    })
    void detectsStrongEpisodeMarkers(String name) {
        assertTrue(MovieFilenameParser.hasStrongEpisodeMarker(name), name);
    }

    @ParameterizedTest
    @CsvSource({
        "Solar.Drift.2019.1080p.x264.mkv",
        "The Quiet Ones (2021).mp4",
        "Second Season (2012).mkv",
        "Westmark 1x.mkv",
    })
    void noStrongMarkerInMovieNames(String name) {
        assertFalse(MovieFilenameParser.hasStrongEpisodeMarker(name), name);
    }

    @Test
    void numberAfterYearSuggestsEpisode() {
        assertTrue(MovieFilenameParser.hasNumberAfterYear("Westmark Academy 2019 103.mkv"));
        assertFalse(MovieFilenameParser.hasNumberAfterYear("Solar.Drift.2019.1080p.DDP5.1.x264.mkv"));
        assertFalse(MovieFilenameParser.hasNumberAfterYear("Solar Drift (2019).mkv"));
    }

    @Test
    void extensionCheck() {
        assertTrue(MovieFilenameParser.hasMovieExtension("a.MKV"));
        assertTrue(MovieFilenameParser.hasMovieExtension("a.mp4"));
        assertFalse(MovieFilenameParser.hasMovieExtension("a.avi"));
        assertFalse(MovieFilenameParser.hasMovieExtension(null));
    }

    // --- Classification through FilenameParser (via FileEpisode) ---

    private static FileEpisode parsed(String path) {
        // The String constructor is a test seam that does not parse.
        FileEpisode ep = new FileEpisode(path);
        FilenameParser.parseFilename(ep);
        return ep;
    }

    @ParameterizedTest
    @CsvSource({
        "Solar.Drift.2019.1080p.BluRay.x264.mkv",
        "The Quiet Ones (2021).mp4",
        "Solar Drift.mkv",
        "/Movies/Harbor 2049 (2017).mkv",
    })
    void classifiesMovies(String path) {
        FileEpisode ep = parsed(path);
        assertTrue(ep.wasParsed(), path);
        assertEquals(MediaKind.MOVIE, ep.getMediaKind(), path);
    }

    @ParameterizedTest
    @CsvSource({
        "Westmark.Academy.S01E02.720p.mkv",
        "westmark.academy.2010.s01.e02.720p.hdtv.x264.mkv",
        "westmark.407.720p.hdtv.x264.mkv",
        "Westmark Academy 2019 103.mkv",
        "Westmark [2x07].mp4",
        "Solar.Drift.2019.1080p.avi",
    })
    void keepsEpisodesAsEpisodes(String path) {
        FileEpisode ep = parsed(path);
        assertEquals(MediaKind.EPISODE, ep.getMediaKind(), path);
    }

    @Test
    void movieRowCarriesTitleYearAndResolution() {
        FileEpisode ep = parsed("Solar.Drift.2019.1080p.BluRay.mkv");
        assertEquals("Solar Drift", ep.getMovieTitle());
        assertEquals(Integer.valueOf(2019), ep.getMovieYear());
        assertEquals("1080p", ep.getFilenameResolution());
    }
}
