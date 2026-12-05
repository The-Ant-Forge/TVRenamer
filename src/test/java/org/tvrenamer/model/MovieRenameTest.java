package org.tvrenamer.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.tvrenamer.controller.FilenameParser;

/** Movie rename formatting, destination path and reclassification. */
class MovieRenameTest {

    private final UserPreferences prefs = UserPreferences.getInstance();
    private boolean savedMove;
    private boolean savedRename;
    private String savedMask;
    private String savedMovieDir;
    private String savedDestDir;
    private boolean savedPlexEditions;

    static Movie movie(String title, Integer year) {
        return new Movie(501, "tt9000001", title, year, "2019-06-14", "", "",
            List.of(), List.of(), List.of(), List.of(), "", "", "");
    }

    @BeforeEach
    void save() {
        savedMove = prefs.isMoveSelected();
        savedRename = prefs.isRenameSelected();
        savedMask = prefs.getMovieReplacementMask();
        savedMovieDir = prefs.getMovieDestinationDirectoryName();
        savedDestDir = prefs.getDestinationDirectoryName();
        savedPlexEditions = prefs.isMoviePlexEditions();
    }

    @AfterEach
    void restore() {
        prefs.setMoveSelected(savedMove);
        prefs.setRenameSelected(savedRename);
        prefs.setMovieReplacementMask(savedMask);
        prefs.setMovieDestinationDirectory(savedMovieDir);
        prefs.setDestinationDirectory(savedDestDir);
        prefs.setMoviePlexEditions(savedPlexEditions);
    }

    private static FileEpisode parsed(String path) {
        FileEpisode ep = new FileEpisode(path);
        FilenameParser.parseFilename(ep);
        return ep;
    }

    // ---- formatter ----

    @Test
    void defaultMask() {
        assertEquals("Solar Drift (2019)",
            MovieReplacementFormatter.format("%T (%Y)", movie("Solar Drift", 2019), "1080p"));
    }

    @Test
    void resolutionToken() {
        assertEquals("Solar Drift [2019] 1080p",
            MovieReplacementFormatter.format("%T [%Y] %r", movie("Solar Drift", 2019), "1080p"));
    }

    @Test
    void directorTokenUsesFirstDirector() {
        Movie m = new Movie(501, "tt9000001", "Solar Drift", 2019, "2019-06-14", "", "",
            List.of(), List.of(), List.of("Ada Marsh", "Bo Lind"), List.of(), "", "", "");
        assertEquals("Ada Marsh - Solar Drift (2019)",
            MovieReplacementFormatter.format("%D - %T (%Y)", m, ""));
    }

    @Test
    void missingDirectorLeavesNoDanglingSeparator() {
        Movie m = movie("Solar Drift", 2019);
        assertEquals("Solar Drift (2019)",
            MovieReplacementFormatter.format("%D - %T (%Y)", m, ""));
        assertEquals("Solar Drift - 2019",
            MovieReplacementFormatter.format("%T - %D - %Y", m, ""));
        assertEquals("Solar Drift (2019)",
            MovieReplacementFormatter.format("%T (%Y) - %D", m, ""));
    }

    @Test
    void missingYearAndResolutionLeaveNoEmptyBrackets() {
        assertEquals("Solar Drift",
            MovieReplacementFormatter.format("%T (%Y) [%r]", movie("Solar Drift", null), ""));
    }

    @Test
    void illegalCharactersAreReplaced() {
        String out = MovieReplacementFormatter.format(
            "%T (%Y)", movie("Harbor: Part 2/3?", 2021), "");
        assertFalse(out.contains(":"), out);
        assertFalse(out.contains("/"), out);
        assertFalse(out.contains("?"), out);
        assertTrue(out.endsWith("(2021)"), out);
    }

    @Test
    void editionIsAppendedAsPlexTag() {
        assertEquals("Solar Drift (2019) {edition-Director's Cut}",
            MovieReplacementFormatter.format(
                "%T (%Y)", movie("Solar Drift", 2019), "", "Director's Cut"));
        assertEquals("Solar Drift (2019)",
            MovieReplacementFormatter.format("%T (%Y)", movie("Solar Drift", 2019), "", ""));
    }

    // ---- editions through FileEpisode ----

    @Test
    void existingEditionTagIsKeptWithOptionOff() {
        prefs.setRenameSelected(true);
        prefs.setMoveSelected(false);
        prefs.setMovieReplacementMask("%T (%Y)");
        prefs.setMoviePlexEditions(false);
        FileEpisode ep = parsed("Solar Drift (2019) {edition-Black & Chrome}.mkv");
        ep.setMovie(movie("Solar Drift", 2019));
        assertEquals("Solar Drift (2019) {edition-Black & Chrome}.mkv", ep.getReplacementText());
    }

    @Test
    void malformedEditionTagIsRepaired() {
        prefs.setRenameSelected(true);
        prefs.setMoveSelected(false);
        prefs.setMovieReplacementMask("%T (%Y)");
        prefs.setMoviePlexEditions(false);
        FileEpisode ep = parsed("Solar Drift (2019) {editon-Unrated}.mkv");
        ep.setMovie(movie("Solar Drift", 2019));
        assertEquals("Solar Drift (2019) {edition-Unrated}.mkv", ep.getReplacementText());
    }

    @Test
    void detectedEditionNeedsTheOption() {
        prefs.setRenameSelected(true);
        prefs.setMoveSelected(false);
        prefs.setMovieReplacementMask("%T (%Y)");
        FileEpisode ep = parsed("Solar.Drift.2019.Directors.Cut.1080p.mkv");
        ep.setMovie(movie("Solar Drift", 2019));

        prefs.setMoviePlexEditions(false);
        ep.refreshReplacement();
        assertEquals("Solar Drift (2019).mkv", ep.getReplacementText());

        prefs.setMoviePlexEditions(true);
        ep.refreshReplacement();
        assertEquals("Solar Drift (2019) {edition-Director's Cut}.mkv", ep.getReplacementText());
    }

    @Test
    void reparseClearsEdition() {
        prefs.setMoviePlexEditions(true);
        FileEpisode ep = parsed("Solar Drift (2019) {edition-Criterion}.mkv");
        assertEquals("Criterion", ep.getMovieEdition());
        ep.reparseAs(MediaKind.EPISODE);
        assertEquals("", ep.getMovieEdition());
    }

    @Test
    void reservedNameIsHardened() {
        String out = MovieReplacementFormatter.format("%T", movie("CON", null), "");
        assertEquals("_CON", out);
    }

    // ---- FileEpisode movie path ----

    @Test
    void renameOnlyProducesNewFilename() {
        prefs.setRenameSelected(true);
        prefs.setMoveSelected(false);
        prefs.setMovieReplacementMask("%T (%Y)");
        FileEpisode ep = parsed("Solar.Drift.2019.1080p.BluRay.mkv");
        ep.setMovie(movie("Solar Drift", 2019));
        assertEquals(1, ep.optionCount());
        assertEquals("Solar Drift (2019).mkv", ep.getReplacementText());
        assertEquals("Solar Drift (2019)", ep.getDestinationBasename());
    }

    @Test
    void moveGoesFlatIntoMovieFolder(@TempDir Path tmp) {
        prefs.setRenameSelected(true);
        prefs.setMoveSelected(true);
        prefs.setMovieReplacementMask("%T (%Y)");
        prefs.setMovieDestinationDirectory(tmp.resolve("Films").toString());
        FileEpisode ep = parsed("Solar.Drift.2019.1080p.BluRay.mkv");
        ep.setMovie(movie("Solar Drift", 2019));
        assertEquals(tmp.resolve("Films"), ep.getMoveToPath());
        assertEquals(tmp.resolve("Films").resolve("Solar Drift (2019).mkv").toString(),
            ep.getReplacementText());
    }

    @Test
    void subtitleSidecarFollowsItsMovieAndKeepsLanguageTag(@TempDir Path tmp) {
        prefs.setRenameSelected(true);
        prefs.setMoveSelected(true);
        prefs.setMovieReplacementMask("%T (%Y)");
        prefs.setMovieDestinationDirectory(tmp.resolve("Films").toString());
        FileEpisode video = parsed("Solar.Drift.2019.1080p.BluRay.mkv");
        FileEpisode tagged = parsed("Solar.Drift.2019.1080p.BluRay.pt-BR.forced.srt");
        FileEpisode bare = parsed("Solar.Drift.2019.1080p.BluRay.srt");
        video.setMovie(movie("Solar Drift", 2019));
        tagged.setMovie(movie("Solar Drift", 2019));
        bare.setMovie(movie("Solar Drift", 2019));
        Path films = tmp.resolve("Films");
        assertEquals(films, tagged.getMoveToPath());
        assertEquals(films.resolve("Solar Drift (2019).mkv").toString(), video.getReplacementText());
        assertEquals(films.resolve("Solar Drift (2019).pt-BR.forced.srt").toString(),
            tagged.getReplacementText());
        assertEquals("Solar Drift (2019).pt-BR.forced", tagged.getDestinationBasename());
        assertEquals(".srt", tagged.getFilenameSuffix());
        assertEquals(films.resolve("Solar Drift (2019).srt").toString(), bare.getReplacementText());
    }

    @Test
    void blankMovieFolderUsesTvDestination(@TempDir Path tmp) {
        prefs.setMoveSelected(true);
        prefs.setDestinationDirectory(tmp.toString());
        prefs.setMovieDestinationDirectory("");
        FileEpisode ep = parsed("The Quiet Ones (2021).mp4");
        assertEquals(tmp, ep.getMoveToPath());
    }

    @Test
    void ambiguousLookupShowsSelectMovie() {
        FileEpisode ep = parsed("Solar Drift.mkv");
        ep.setMovieCandidates(List.of(
            new MovieCandidate(1, "Solar Drift", "", 2019, "", 1.0, ""),
            new MovieCandidate(2, "Solar Drift", "", 1987, "", 1.0, "")));
        assertEquals("Select Movie...", ep.getReplacementText());
        assertEquals(2, ep.getMovieCandidates().size());
        assertEquals(0, ep.optionCount());
    }

    @Test
    void reparseAsSwitchesKind() {
        FileEpisode ep = parsed("Westmark.Academy.S01E02.mkv");
        assertEquals(MediaKind.EPISODE, ep.getMediaKind());

        ep.reparseAs(MediaKind.MOVIE);
        assertTrue(ep.wasParsed());
        assertTrue(ep.isMovie());
        assertEquals("Westmark Academy S01E02", ep.getMovieTitle());

        ep.reparseAs(MediaKind.EPISODE);
        assertFalse(ep.isMovie());
        assertTrue(ep.wasParsed());
        assertEquals("", ep.getMovieTitle());
    }

    @Test
    void staleCallbacksAfterReclassifyAreIgnored() {
        FileEpisode ep = parsed("Solar Drift (2019).mkv");
        ep.reparseAs(MediaKind.EPISODE);
        // A movie lookup started before the reclassify completes afterwards.
        ep.setMovie(movie("Solar Drift", 2019));
        ep.setMovieLookupFailed("late failure");
        assertFalse(ep.isMovie());
        assertEquals(null, ep.getMovie());

        FileEpisode tv = parsed("Westmark.Academy.S01E02.mkv");
        tv.reparseAs(MediaKind.MOVIE);
        // A show lookup started before the reclassify completes afterwards.
        tv.setEpisodeShow(null);
        tv.listingsFailed(new RuntimeException("late"));
        assertTrue(tv.isMovie());
        assertTrue(tv.getReplacementText().startsWith("Looking up movie"));
    }

    @Test
    void forcedEpisodeNeverBecomesMovie() {
        FileEpisode ep = parsed("Solar Drift (2019).mkv");
        assertTrue(ep.isMovie());
        ep.reparseAs(MediaKind.EPISODE);
        assertFalse(ep.isMovie());
    }
}
