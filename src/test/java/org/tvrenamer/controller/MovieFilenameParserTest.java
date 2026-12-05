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

    @ParameterizedTest
    @CsvSource({
        "Solar Drift (2019) 2160p 23.976fps.mkv",
        "Solar Drift (2019) 2160p 23.976 fps.mkv",
        "Solar Drift (2019) 10 bit.mkv",
        "Solar Drift (2019) 10-bit.mkv",
        "Solar Drift (2019) 10 Bits.mkv",
        "Solar Drift (2019) 60 FPS.mkv",
        "Solar Drift (2019) 60fps.mkv",
        "Solar Drift (2019) 12 bit HDR.mkv",
        "Solar Drift (2019) 16 CH.mkv",
        "'Solar Drift (2019) 23,976.mkv'",
    })
    void frameRateBitDepthAndChannelsAreNotEpisodeNumbers(String name) {
        assertFalse(MovieFilenameParser.hasNumberAfterYear(name), name);
    }

    @Test
    void extensionCheck() {
        assertTrue(MovieFilenameParser.hasMovieExtension("a.MKV"));
        assertTrue(MovieFilenameParser.hasMovieExtension("a.mp4"));
        assertFalse(MovieFilenameParser.hasMovieExtension("a.avi"));
        assertFalse(MovieFilenameParser.hasMovieExtension(null));
    }

    // --- Editions ---

    @ParameterizedTest
    @CsvSource(
        delimiter = '|',
        value = {
            // Well-formed tags are kept verbatim, including free-text values.
            "Solar Drift (2019) {edition-Director's Cut}.mkv|Solar Drift|Director's Cut",
            "Solar Drift (2019) {edition-Black & Chrome}.mkv|Solar Drift|Black & Chrome",
            "Solar Drift (2019) {edition-Criterion, Remastered}.mp4|Solar Drift|Criterion, Remastered",
            "Solar Drift {edition-Unrated}.mkv|Solar Drift|Unrated",
            // Malformed tags are read leniently so they can be rewritten correctly.
            "Solar Drift (2019) {editon-Unrated}.mkv|Solar Drift|Unrated",
            "Solar Drift (2019) {edtion-Criterion}.mkv|Solar Drift|Criterion",
            "Solar Drift (2019) {edtition-Criterion}.mkv|Solar Drift|Criterion",
            "Solar Drift (2019) [edition-Unrated}.mkv|Solar Drift|Unrated",
            "Solar Drift (2019) {edition-Ultimate, Uncut).mkv|Solar Drift|Ultimate, Uncut",
            "Solar Drift Part III (1990) {edition-Remastered}).mp4|Solar Drift Part III|Remastered",
            "Solar Drift (1970) Remastered}.mp4|Solar Drift|Remastered",
            "Solar Drift (1970) Directors Cut, Remastered}.mp4|Solar Drift|Director's Cut, Remastered",
        }
    )
    void readsExistingEditionTags(String file, String title, String edition) {
        MovieFilenameParser.MovieNameInfo info = MovieFilenameParser.parse(file);
        assertNotNull(info);
        assertEquals(title, info.title());
        assertEquals(edition, info.taggedEdition());
        assertEquals("", info.detectedEdition());
    }

    @ParameterizedTest
    @CsvSource(
        delimiter = '|',
        value = {
            "Solar.Drift.2019.Directors.Cut.1080p.BluRay.mkv|Solar Drift|Director's Cut",
            "Solar.Drift.2019.Director's.Cut.1080p.mkv|Solar Drift|Director's Cut",
            "Solar Drift (2019) DirectorsCut.mkv|Solar Drift|Director's Cut",
            "Solar.Drift.2019.REMASTERED.1080p.mkv|Solar Drift|Remastered",
            "Solar.Drift.2019.4K.Remaster.mkv|Solar Drift|Remastered",
            "Solar.Drift.2019.Criterion.1080p.mkv|Solar Drift|Criterion",
            "Solar.Drift.2019.Colourised.mkv|Solar Drift|Colorized",
            "Solar.Drift.2019.Special.Edition.mkv|Solar Drift|Special Edition",
            "Solar.Drift.2019.IMAX.mkv|Solar Drift|IMAX",
            "Solar.Drift.2019.Ultimate.Edition.mkv|Solar Drift|Ultimate",
            // Several keywords come out in a fixed order, Remastered last.
            "Solar.Drift.2019.Remastered.Extended.Unrated.mkv|Solar Drift|Unrated, Extended, Remastered",
            "Solar.Drift.2019.Uncut.Ultimate.mkv|Solar Drift|Ultimate, Uncut",
            "Solar.Drift.2019.Remastered.Criterion.mkv|Solar Drift|Criterion, Remastered",
            "Solar.Drift.2019.Extended.IMAX.mkv|Solar Drift|Extended, IMAX",
            // Without a year, a trailing keyword run is moved out of the title.
            "Solar.Drift.Directors.Cut.1080p.mkv|Solar Drift|Director's Cut",
            "Solar Drift Extended.mkv|Solar Drift|Extended",
        }
    )
    void detectsEditionKeywords(String file, String title, String edition) {
        MovieFilenameParser.MovieNameInfo info = MovieFilenameParser.parse(file);
        assertNotNull(info);
        assertEquals(title, info.title());
        assertEquals("", info.taggedEdition());
        assertEquals(edition, info.detectedEdition());
    }

    @ParameterizedTest
    @CsvSource(
        delimiter = '|',
        value = {
            // Keywords that are part of a title (before the year) are left alone.
            "Uncut Harbor (2019).mkv|Uncut Harbor",
            "Westmark Bigger Longer Uncut (2011).mkv|Westmark Bigger Longer Uncut",
            "Remastered The Quiet Ones (2019).mkv|Remastered The Quiet Ones",
            "Uncut Harbor.mkv|Uncut Harbor",
            // A title that is nothing but a keyword is kept as the title.
            "Extended.mkv|Extended",
            "Solar Drift (2019).mkv|Solar Drift",
            // Words that only contain a keyword do not count.
            "Solar.Drift.2019.Uncutting.Remasters.mkv|Solar Drift",
        }
    )
    void noEditionWhenKeywordIsPartOfTitle(String file, String title) {
        MovieFilenameParser.MovieNameInfo info = MovieFilenameParser.parse(file);
        assertNotNull(info);
        assertEquals(title, info.title());
        assertEquals("", info.taggedEdition());
        assertEquals("", info.detectedEdition());
    }

    @Test
    void editionTagNumbersAreNotEpisodeNumbers() {
        assertFalse(MovieFilenameParser.hasNumberAfterYear(
            "Solar Drift (2019) {edition-25 Years}.mkv"));
        MovieFilenameParser.MovieNameInfo info =
            MovieFilenameParser.parse("Solar Drift {edition-2004 Cut}.mkv");
        assertNotNull(info);
        assertNull(info.year());
        assertEquals("Solar Drift", info.title());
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
        "Solar Drift (2019) 2160p 23.976fps.mkv",
        "Solar Drift (2019) 10 bit.mkv",
        "Solar Drift (2019) 60 FPS.mkv",
        // Subtitle sidecars follow their movie, including language-tagged ones.
        "Solar.Drift.2019.1080p.srt",
        "Solar Drift (2019).en.srt",
        "Solar Drift (2019).pt-BR.forced.ass",
        "Solar.Drift.2019.1080p.eng.vtt",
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
        "Westmark.Academy.S01E02.en.srt",
        "Westmark Academy 2019 103.srt",
    })
    void keepsEpisodesAsEpisodes(String path) {
        FileEpisode ep = parsed(path);
        assertEquals(MediaKind.EPISODE, ep.getMediaKind(), path);
    }

    @Test
    void subtitleSidecarIsNotReadAsSeasonAndEpisode() {
        FileEpisode ep = parsed("Solar.Drift.2019.1080p.en.srt");
        assertEquals(MediaKind.MOVIE, ep.getMediaKind());
        assertEquals("Solar Drift", ep.getMovieTitle());
        assertEquals(Integer.valueOf(2019), ep.getMovieYear());
        assertEquals("1080p", ep.getFilenameResolution());
    }

    @Test
    void movieRowCarriesTitleYearAndResolution() {
        FileEpisode ep = parsed("Solar.Drift.2019.1080p.BluRay.mkv");
        assertEquals("Solar Drift", ep.getMovieTitle());
        assertEquals(Integer.valueOf(2019), ep.getMovieYear());
        assertEquals("1080p", ep.getFilenameResolution());
    }
}
