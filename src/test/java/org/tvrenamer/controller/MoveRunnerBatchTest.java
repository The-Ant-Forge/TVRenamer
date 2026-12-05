package org.tvrenamer.controller;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.FileInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Level;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.tvrenamer.model.EpisodeTestData;
import org.tvrenamer.model.FileEpisode;
import org.tvrenamer.model.Movie;
import org.tvrenamer.model.UserPreferences;
import org.tvrenamer.model.util.Constants;

/**
 * Multi-file batches through {@link MoveRunner}'s conflict resolution and
 * {@link FileMover} (Code Review Round 5 #31).
 *
 * <p>Each test builds real files in a temp folder, lets the MoveRunner
 * constructor resolve conflicts exactly as production does, then runs the
 * movers synchronously in list order (the production executor is a
 * single-thread FIFO, so the order is the same).  The source-side subtitle
 * merge is deliberately not run: these tests are about where files land.
 */
class MoveRunnerBatchTest {

    private static final String TV_MASK = "%S S%0sE%0e %t";
    private static final String SHOW = "Solar Drift";
    private static final String SEASON_DIR = "Season 1";
    private static final String CLEAN = "Solar Drift S01E01 Pilot";

    private final UserPreferences prefs = UserPreferences.getInstance();

    @TempDir
    Path tmp;

    private Level savedLogLevel;
    private boolean savedMove;
    private boolean savedRename;
    private String savedDestDir;
    private String savedMovieDir;
    private String savedMask;
    private String savedMovieMask;
    private String savedSeasonPrefix;
    private boolean savedLeadingZero;
    private boolean savedOverwrite;
    private boolean savedTag;
    private boolean savedCleanup;
    private boolean savedRemoveEmptied;

    @BeforeEach
    void savePrefs() {
        savedLogLevel = FileMover.logger.getLevel();
        savedMove = prefs.isMoveSelected();
        savedRename = prefs.isRenameSelected();
        savedDestDir = prefs.getDestinationDirectoryName();
        savedMovieDir = prefs.getMovieDestinationDirectoryName();
        savedMask = prefs.getRenameReplacementString();
        savedMovieMask = prefs.getMovieReplacementMask();
        savedSeasonPrefix = prefs.getSeasonPrefix();
        savedLeadingZero = prefs.isSeasonPrefixLeadingZero();
        savedOverwrite = prefs.isAlwaysOverwriteDestination();
        savedTag = prefs.isTagVideoMetadata();
        savedCleanup = prefs.isCleanupDuplicateVideoFiles();
        savedRemoveEmptied = prefs.isRemoveEmptiedDirectories();

        FileMover.logger.setLevel(Level.SEVERE);
        prefs.setCheckForUpdates(false);
        prefs.setRenameSelected(true);
        prefs.setMoveSelected(true);
        prefs.setDestinationDirectory(tmp.resolve("output").toString());
        prefs.setMovieDestinationDirectory(tmp.resolve("Films").toString());
        prefs.setRenameReplacementString(TV_MASK);
        prefs.setMovieReplacementMask("%T (%Y)");
        prefs.setSeasonPrefix("Season ");
        prefs.setSeasonPrefixLeadingZero(false);
        prefs.setAlwaysOverwriteDestination(false);
        prefs.setTagVideoMetadata(false);
        prefs.setCleanupDuplicateVideoFiles(false);
        prefs.setRemoveEmptiedDirectories(false);
    }

    @AfterEach
    void restorePrefs() {
        prefs.setMoveSelected(savedMove);
        prefs.setRenameSelected(savedRename);
        prefs.setDestinationDirectory(savedDestDir);
        prefs.setMovieDestinationDirectory(savedMovieDir);
        prefs.setRenameReplacementString(savedMask);
        prefs.setMovieReplacementMask(savedMovieMask);
        prefs.setSeasonPrefix(savedSeasonPrefix);
        prefs.setSeasonPrefixLeadingZero(savedLeadingZero);
        prefs.setAlwaysOverwriteDestination(savedOverwrite);
        prefs.setTagVideoMetadata(savedTag);
        prefs.setCleanupDuplicateVideoFiles(savedCleanup);
        prefs.setRemoveEmptiedDirectories(savedRemoveEmptied);
        FileMover.logger.setLevel(savedLogLevel);
    }

    // ---------- helpers ----------

    /**
     * Creates {@code dir/filename} holding {@code content}, and a FileEpisode
     * for it resolved to Solar Drift S01E01 "Pilot".
     */
    private static FileEpisode episode(Path dir, String filename, String content)
            throws IOException {
        Files.createDirectories(dir);
        Files.write(dir.resolve(filename), content.getBytes(StandardCharsets.UTF_8));
        EpisodeTestData data = new EpisodeTestData.Builder()
            .inputFilename(filename)
            .filenameShow("solar drift")
            .properShowName(SHOW)
            .seasonNumString("1")
            .episodeNumString("01")
            .filenameSuffix(filename.substring(filename.lastIndexOf('.')))
            .episodeTitle("Pilot")
            .episodeId("900301")
            .replacementMask(TV_MASK)
            .expectedReplacement(CLEAN)
            .build();
        return data.createFileEpisode(dir);
    }

    private static Movie movie(String title, int year) {
        return new Movie(501, "tt9000001", title, year, year + "-06-14", "", "",
            List.of(), List.of(), List.of(), List.of(), "", "", "");
    }

    private static FileEpisode movieEpisode(Path dir, String filename, Movie m)
            throws IOException {
        Files.createDirectories(dir);
        Path p = dir.resolve(filename);
        Files.write(p, filename.getBytes(StandardCharsets.UTF_8));
        FileEpisode ep = new FileEpisode(p);
        assertTrue(ep.isMovie(), "test setup: " + filename + " should parse as a movie");
        ep.setMovie(m);
        return ep;
    }

    /** Resolves conflicts the way production does, then runs each mover in order. */
    private static List<FileMover> runBatch(FileEpisode... episodes) {
        List<FileMover> movers = new ArrayList<>();
        for (FileEpisode ep : episodes) {
            movers.add(new FileMover(ep));
        }
        new MoveRunner(movers);
        for (FileMover m : movers) {
            m.call();
        }
        return movers;
    }

    private Path seasonDir() {
        return tmp.resolve("output").resolve(SHOW).resolve(SEASON_DIR);
    }

    /** Exact (case-preserving) file names in a directory, sorted. */
    private static List<String> names(Path dir) throws IOException {
        try (Stream<Path> s = Files.list(dir)) {
            return s.map(p -> p.getFileName().toString()).sorted().collect(Collectors.toList());
        }
    }

    private static String read(Path p) throws IOException {
        return Files.readString(p, StandardCharsets.UTF_8);
    }

    // ---------- #1: subtitle shares its video's base name ----------

    @Test
    void videoAndItsSubtitleBothKeepTheCleanName() throws IOException {
        Path in = tmp.resolve("input");
        FileEpisode mkv = episode(in, "solar.drift.s01e01.mkv", "video-bytes-video-bytes");
        FileEpisode srt = episode(in, "solar.drift.s01e01.srt", "subs");

        List<FileMover> movers = runBatch(mkv, srt);

        assertNull(movers.get(0).destIndex, "video must not be indexed");
        assertNull(movers.get(1).destIndex, "subtitle must not be indexed");
        assertEquals(List.of(CLEAN + ".mkv", CLEAN + ".srt"), names(seasonDir()));
    }

    @Test
    void twoVideosWithTheSameBaseNameStillConflict() throws IOException {
        Path in = tmp.resolve("input");
        FileEpisode mkv = episode(in, "solar.drift.s01e01.mkv", "a much larger video file");
        FileEpisode mp4 = episode(in, "solar.drift.s01e01.mp4", "small");

        List<FileMover> movers = runBatch(mkv, mp4);

        assertNull(movers.get(0).destIndex, "the larger video keeps the clean name");
        assertEquals(2, movers.get(1).destIndex);
        assertTrue(Files.exists(seasonDir().resolve(CLEAN + ".mkv")));
        assertTrue(Files.exists(seasonDir().resolve(Constants.DUPLICATES_DIRECTORY)
            .resolve(CLEAN + " (2).mp4")));
    }

    @Test
    void subtitleFollowsAVersionedVideoIntoVersions() throws IOException {
        Path in = tmp.resolve("input");
        FileEpisode mkv = episode(in, "solar.drift.s01e01.mkv", "a much larger video file");
        FileEpisode mp4 = episode(in, "solar.drift.s01e01.mp4", "small");
        FileEpisode srtEn = episode(in, "solar.drift.s01e01.en.srt", "subs");
        FileEpisode srtPt = episode(in, "solar.drift.s01e01.pt-BR.forced.srt", "subs2");

        runBatch(mkv, mp4, srtEn, srtPt);

        // the larger video keeps the clean name, so its subtitles do too
        assertEquals(List.of(CLEAN + ".en.srt", CLEAN + ".mkv", CLEAN + ".pt-BR.forced.srt",
            Constants.DUPLICATES_DIRECTORY), names(seasonDir()));
    }

    @Test
    void subtitleOfOnlyAVersionedVideoGetsTheSameIndex() throws IOException {
        Path in = tmp.resolve("input");
        Path library = tmp.resolve("output").resolve(SHOW).resolve(SEASON_DIR);
        Files.createDirectories(library);
        Files.write(library.resolve(CLEAN + ".mkv"), "already here".getBytes(StandardCharsets.UTF_8));
        FileEpisode mp4 = episode(in, "solar.drift.s01e01.mp4", "new copy");
        FileEpisode srt = episode(in, "solar.drift.s01e01.srt", "subs");
        FileEpisode srtEn = episode(in, "solar.drift.s01e01.en.srt", "subs2");

        runBatch(mp4, srt, srtEn);

        Path versions = library.resolve(Constants.DUPLICATES_DIRECTORY);
        assertEquals(List.of(CLEAN + " (2).en.srt", CLEAN + " (2).mp4", CLEAN + " (2).srt"),
            names(versions));
        assertEquals(List.of(CLEAN + ".mkv", Constants.DUPLICATES_DIRECTORY), names(library));
    }

    @Test
    void renameInPlaceSubtitleFollowsVersionedVideo() throws IOException {
        prefs.setMoveSelected(false);
        Path dir = tmp.resolve("library");
        Files.createDirectories(dir);
        Files.write(dir.resolve(CLEAN + ".mkv"), "already here".getBytes(StandardCharsets.UTF_8));
        FileEpisode mp4 = episode(dir, "solar.drift.s01e01.mp4", "new copy");
        FileEpisode srt = episode(dir, "solar.drift.s01e01.en.srt", "subs");

        runBatch(mp4, srt);

        assertEquals(List.of(CLEAN + " (2).en.srt", CLEAN + " (2).mp4", CLEAN + ".mkv"), names(dir));
    }

    // ---------- #2: the batch's own sources are not conflicts ----------

    @Test
    void renameInPlaceDoesNotConflictWithItself() throws IOException {
        prefs.setMoveSelected(false);
        Path dir = tmp.resolve("library");
        FileEpisode mkv = episode(dir, "solar.drift.s01e01.mkv", "video-bytes-video-bytes");

        List<FileMover> movers = runBatch(mkv);

        assertNull(movers.get(0).destIndex);
        assertEquals(List.of(CLEAN + ".mkv"), names(dir));
    }

    @Test
    void renameInPlaceVideoAndSubtitle() throws IOException {
        prefs.setMoveSelected(false);
        Path dir = tmp.resolve("library");
        FileEpisode mkv = episode(dir, "solar.drift.s01e01.mkv", "video-bytes-video-bytes");
        FileEpisode srt = episode(dir, "solar.drift.s01e01.srt", "subs");

        runBatch(mkv, srt);

        assertEquals(List.of(CLEAN + ".mkv", CLEAN + ".srt"), names(dir));
    }

    @Test
    void retidyingFilesAlreadyInTheLibraryLeavesThemAlone() throws IOException {
        Path season = seasonDir();
        FileEpisode mkv = episode(season, CLEAN + ".mkv", "video-bytes-video-bytes");
        FileEpisode srt = episode(season, CLEAN + ".srt", "subs");

        List<FileMover> movers = runBatch(mkv, srt);

        assertNull(movers.get(0).destIndex);
        assertNull(movers.get(1).destIndex);
        assertEquals(List.of(CLEAN + ".mkv", CLEAN + ".srt"), names(season));
        assertTrue(mkv.isSuccess() && srt.isSuccess());
    }

    @Test
    void fileAlreadyInPlaceWinsOverANewArrival() throws IOException {
        // The in-place copy is SMALLER, so size ordering alone would hand the
        // clean name to the newcomer and push the library copy into versions.
        Path season = seasonDir();
        FileEpisode inPlace = episode(season, CLEAN + ".mkv", "small");
        FileEpisode arrival = episode(tmp.resolve("input"), "solar.drift.s01e01.mkv",
            "a much larger video file arriving");

        List<FileMover> movers = runBatch(arrival, inPlace);

        assertNull(movers.get(1).destIndex, "the file already in place keeps its name");
        assertEquals(2, movers.get(0).destIndex);
        assertEquals("small", read(season.resolve(CLEAN + ".mkv")));
        assertTrue(Files.exists(season.resolve(Constants.DUPLICATES_DIRECTORY)
            .resolve(CLEAN + " (2).mkv")));
    }

    @Test
    void existingFileOutsideTheBatchStillConflicts() throws IOException {
        Path season = seasonDir();
        Files.createDirectories(season);
        Files.writeString(season.resolve("Solar Drift 1x01.avi"), "older copy");
        FileEpisode mkv = episode(tmp.resolve("input"), "solar.drift.s01e01.mkv", "video");

        List<FileMover> movers = runBatch(mkv);

        assertEquals(2, movers.get(0).destIndex);
        assertEquals("older copy", read(season.resolve("Solar Drift 1x01.avi")));
    }

    // ---------- #3: movie years are not season/episode numbers ----------

    @Test
    void sameYearMoviesDoNotConflict() throws IOException {
        Path films = tmp.resolve("Films");
        Files.createDirectories(films);
        Files.writeString(films.resolve("Westmark (2019).mkv"), "another film");
        FileEpisode ep = movieEpisode(tmp.resolve("input"), "Solar.Drift.2019.mkv",
            movie("Solar Drift", 2019));

        List<FileMover> movers = runBatch(ep);

        assertNull(movers.get(0).destIndex);
        assertEquals(List.of("Solar Drift (2019).mkv", "Westmark (2019).mkv"), names(films));
    }

    @Test
    void movieWithTheSameNameAsAnExistingFileStillConflicts() throws IOException {
        Path films = tmp.resolve("Films");
        Files.createDirectories(films);
        Files.writeString(films.resolve("Solar Drift (2019).mp4"), "older copy");
        FileEpisode ep = movieEpisode(tmp.resolve("input"), "Solar.Drift.2019.mkv",
            movie("Solar Drift", 2019));

        List<FileMover> movers = runBatch(ep);

        assertEquals(2, movers.get(0).destIndex);
    }

    // ---------- #4: overwrite applies only to files that existed before ----------

    @Test
    void overwriteDoesNotLetOneBatchFileDestroyAnother() throws IOException {
        prefs.setAlwaysOverwriteDestination(true);
        Path in = tmp.resolve("input");
        FileEpisode hd = episode(in, "solar.drift.s01e01.1080p.mkv", "the 1080p copy, larger");
        FileEpisode sd = episode(in, "solar.drift.s01e01.720p.mkv", "720p copy");

        runBatch(hd, sd);

        assertEquals("the 1080p copy, larger", read(seasonDir().resolve(CLEAN + ".mkv")));
        assertEquals("720p copy", read(seasonDir().resolve(Constants.DUPLICATES_DIRECTORY)
            .resolve(CLEAN + " (2).mkv")));
    }

    @Test
    void overwriteStillReplacesAFileThatWasThereBefore() throws IOException {
        prefs.setAlwaysOverwriteDestination(true);
        Path season = seasonDir();
        Files.createDirectories(season);
        Files.writeString(season.resolve(CLEAN + ".mkv"), "old");
        FileEpisode mkv = episode(tmp.resolve("input"), "solar.drift.s01e01.mkv", "new copy");

        List<FileMover> movers = runBatch(mkv);

        assertNull(movers.get(0).destIndex);
        assertEquals("new copy", read(season.resolve(CLEAN + ".mkv")));
        assertTrue(mkv.isSuccess());
    }

    // ---------- #11: a failed overwrite must not delete the existing file ----------

    @Test
    void failedOverwriteRenameKeepsTheExistingDestination() throws IOException {
        prefs.setAlwaysOverwriteDestination(true);
        Path season = seasonDir();
        Files.createDirectories(season);
        Path existing = season.resolve(CLEAN + ".mkv");
        Files.writeString(existing, "the user's good copy");
        FileEpisode mkv = episode(tmp.resolve("input"), "solar.drift.s01e01.mkv", "new download");
        Path src = mkv.getPath();

        // java.io streams open without FILE_SHARE_DELETE on Windows, so the
        // rename fails while the stream is open, like an AV scanner's lock.
        try (FileInputStream lock = new FileInputStream(src.toFile())) {
            runBatch(mkv);
        }
        assumeTrue(Files.exists(src) && !mkv.isSuccess(),
            "this platform let a locked file be renamed; nothing to test");

        assertTrue(Files.exists(existing), "existing destination was deleted");
        assertEquals("the user's good copy", read(existing));
    }

    // ---------- #12: case-only renames ----------

    @Test
    void caseOnlyRenameHappens() throws IOException {
        prefs.setMoveSelected(false);
        Path dir = tmp.resolve("library");
        FileEpisode mkv = episode(dir, CLEAN.toLowerCase() + ".mkv", "video");

        runBatch(mkv);

        assertEquals(List.of(CLEAN + ".mkv"), names(dir));
        assertTrue(mkv.isSuccess());
    }

    @Test
    void caseOnlyRenameHappensWithOverwriteOn() throws IOException {
        prefs.setMoveSelected(false);
        prefs.setAlwaysOverwriteDestination(true);
        Path dir = tmp.resolve("library");
        FileEpisode mkv = episode(dir, CLEAN.toLowerCase() + ".mkv", "video");

        runBatch(mkv);

        assertEquals(List.of(CLEAN + ".mkv"), names(dir));
        assertEquals("video", read(dir.resolve(CLEAN + ".mkv")));
    }

    // ---------- #5: never overwrite a file with itself ----------

    @Test
    void overwriteOntoAnotherNameForTheSameFileIsRefused() throws IOException {
        // Mapped drive vs UNC cannot be staged in a unit test; a hard link is
        // the reachable stand-in: two different paths, one file.
        prefs.setAlwaysOverwriteDestination(true);
        Path season = seasonDir();
        Files.createDirectories(season);
        FileEpisode mkv = episode(tmp.resolve("input"), "solar.drift.s01e01.mkv", "only copy");
        Path dest = season.resolve(CLEAN + ".mkv");
        try {
            Files.createLink(dest, mkv.getPath());
        } catch (IOException | UnsupportedOperationException e) {
            assumeTrue(false, "hard links not supported here: " + e);
        }

        runBatch(mkv);

        assertTrue(Files.exists(mkv.getPath()), "source name was removed");
        assertTrue(Files.exists(dest), "destination name was removed");
        assertEquals("only copy", read(dest));
        assertFalse(mkv.isSuccess());
    }

    // ---------- #43: size ordering past 2 GB ----------

    /** A mover whose reported size is fixed, for ordering tests. */
    private static final class SizedMover extends FileMover {
        private final long size;

        SizedMover(Path dir, String name, long size) {
            super(new FileEpisode(dir.resolve(name).toString()));
            this.size = size;
        }

        @Override
        public long getFileSize() {
            return size;
        }
    }

    @Test
    void largestFileKeepsTheCleanNameEvenPastTwoGigabytes() {
        prefs.setMoveSelected(false);
        FileMover small = new SizedMover(tmp, "a.mkv", 500L);
        FileMover huge = new SizedMover(tmp, "b.mkv", 3_000_000_000L);
        List<FileMover> group = new ArrayList<>(List.of(small, huge));

        MoveRunner.addIndices(group, new java.util.HashSet<>());

        assertNull(huge.destIndex, "the larger file must keep the clean name");
        assertEquals(2, small.destIndex);
        assertArrayEquals(new Object[] { huge, small }, group.toArray());
    }
}
