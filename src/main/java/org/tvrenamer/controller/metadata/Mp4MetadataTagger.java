package org.tvrenamer.controller.metadata;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.tvrenamer.controller.subtitle.SubtitleSwap;
import org.tvrenamer.controller.tmdb.PosterDownloader;
import org.tvrenamer.controller.util.ExternalToolDetector;
import org.tvrenamer.controller.util.ProcessRunner;
import org.tvrenamer.controller.util.StringUtils;
import org.tvrenamer.model.Episode;
import org.tvrenamer.model.EpisodePlacement;
import org.tvrenamer.model.FileEpisode;
import org.tvrenamer.model.Movie;
import org.tvrenamer.model.Show;
import org.tvrenamer.model.UserPreferences;

/**
 * Tags MP4 files with TV episode metadata using an external tool.
 *
 * <p>Prefers AtomicParsley (surgical iTunes atom edits) with ffmpeg as a
 * fallback (full container rewrite with {@code -c copy}).  If neither tool
 * is found, MP4 files are silently skipped.
 *
 * <p>Writes iTunes-style TV atoms for broad media manager compatibility:
 * tvsh, ©alb, tvsn, tves, tven, ©nam, ©day, stik.
 */
public final class Mp4MetadataTagger implements VideoMetadataTagger {

    private static final Logger logger = Logger.getLogger(Mp4MetadataTagger.class.getName());

    private static final Set<String> SUPPORTED_EXTENSIONS = Set.of(
        ".mp4", ".m4v", ".mov"
    );

    /** Which external tool was detected. */
    private enum Tool { ATOMIC_PARSLEY, FFMPEG, NONE }

    // Shared detection caches (Round-4 #24 consolidation), one per tool.
    // AtomicParsley is preferred; ffmpeg is the fallback.  The lazy probes
    // preserve the original ordering: ffmpeg is only probed when
    // AtomicParsley is absent.
    private static final org.tvrenamer.controller.util.DetectedTool AP_TOOL =
        new org.tvrenamer.controller.util.DetectedTool(
            "AtomicParsley", Mp4MetadataTagger::detectAtomicParsley);
    private static final org.tvrenamer.controller.util.DetectedTool FFMPEG_TOOL =
        new org.tvrenamer.controller.util.DetectedTool(
            "ffmpeg (MP4-tagging fallback)", Mp4MetadataTagger::detectFfmpeg);

    /** @return which tool tagging will use, probing lazily. */
    private static Tool currentTool() {
        if (AP_TOOL.isAvailable()) {
            return Tool.ATOMIC_PARSLEY;
        }
        if (FFMPEG_TOOL.isAvailable()) {
            return Tool.FFMPEG;
        }
        return Tool.NONE;
    }

    /** @return the active tool's path, or "" when neither is installed. */
    private static String currentToolPath() {
        return switch (currentTool()) {
            case ATOMIC_PARSLEY -> AP_TOOL.path();
            case FFMPEG -> FFMPEG_TOOL.path();
            case NONE -> "";
        };
    }

    /** Reset the cached detection; tests use this to avoid probing the host PATH. */
    static void resetDetectionForTesting() {
        AP_TOOL.resetForTesting();
        FFMPEG_TOOL.resetForTesting();
    }

    /** Force a detection state (null = "no tool found"); tests only. */
    static void setToolPathForTesting(String path) {
        AP_TOOL.setForTesting(path);
        FFMPEG_TOOL.setForTesting(null);
    }

    /** Force the ffmpeg fallback (AtomicParsley absent); tests only. */
    static void setFfmpegPathForTesting(String path) {
        AP_TOOL.setForTesting(null);
        FFMPEG_TOOL.setForTesting(path);
    }

    // Process indirection (constructor-injected), mirroring the mergers:
    // tests can now reach the tagging paths without spawning real binaries.
    private final org.tvrenamer.controller.util.ProcessOps.Run runOp;
    private final PosterDownloader posters;

    // Set by tagMovie when cover art was wanted but could not be embedded.
    // Taggers are created per tagging call, so this is not shared between files.
    private String coverNote;

    // AtomicParsley rewrites the whole file when adding artwork, and ffmpeg
    // always remuxes: allow for multi-GB movies on network storage.
    private static final int MOVIE_TIMEOUT_SECONDS = 600;

    /**
     * Timeout for tagging an episode, scaled to the file size with the same
     * formula the subtitle mergers use for their full remux (30 s plus one
     * second per MB, capped at 600 s, the movie timeout).  The ffmpeg
     * fallback always rewrites the whole file, and AtomicParsley does too
     * when the metadata no longer fits in place, so a flat 30 s killed
     * large episodes on network storage every time.  If the file cannot be
     * sized, the movie timeout is used.
     *
     * @param videoFile the file being tagged
     * @return the timeout in seconds
     */
    static int episodeTimeoutSeconds(Path videoFile) {
        try {
            return SubtitleSwap.computeTimeoutSeconds(Files.size(videoFile));
        } catch (IOException | RuntimeException e) {
            return MOVIE_TIMEOUT_SECONDS;
        }
    }

    /** Production constructor: routes through {@link ProcessRunner}. */
    public Mp4MetadataTagger() {
        this(org.tvrenamer.controller.util.ProcessOps.REAL, PosterDownloader.TMDB);
    }

    /** Test constructor: accepts an injected process operation. */
    Mp4MetadataTagger(org.tvrenamer.controller.util.ProcessOps.Run runOp) {
        this(runOp, posterPath -> null);
    }

    /** Test constructor: injected process operation and poster source. */
    Mp4MetadataTagger(org.tvrenamer.controller.util.ProcessOps.Run runOp,
                      PosterDownloader posters) {
        if (runOp == null) {
            throw new IllegalArgumentException("ProcessOps must not be null");
        }
        this.runOp = runOp;
        this.posters = posters;
    }

    @Override
    public boolean supportsExtension(String extension) {
        if (extension == null) {
            return false;
        }
        return SUPPORTED_EXTENSIONS.contains(extension.toLowerCase(Locale.ROOT));
    }

    @Override
    public boolean tagFile(Path videoFile, FileEpisode episode, String finalFileName) {

        if (currentTool() == Tool.NONE) {
            logger.log(Level.FINE, () -> "No MP4 tagging tool found - skipping " + videoFile);
            return true; // Not an error, just skip
        }

        if (episode.isMovie()) {
            boolean ok = tagMovie(videoFile, episode.getMovie());
            if (ok && coverNote != null) {
                episode.setTagNote(coverNote);
            }
            return ok;
        }

        // Validate inputs
        Show show = episode.getActualShow();
        Episode ep = episode.getActualEpisode();

        if (show == null) {
            logger.warning("Cannot tag: missing show data for " + videoFile);
            return false;
        }

        if (ep == null) {
            logger.warning("Cannot tag: missing episode data for " + videoFile);
            return false;
        }

        EpisodePlacement placement = episode.getEpisodePlacement();
        if (placement == null) {
            logger.warning("Cannot tag: missing episode placement for " + videoFile);
            return false;
        }

        // Extract metadata
        String showName = show.getName();
        int season = placement.season();
        int episodeNum = placement.episode();
        String episodeTitle = ep.getTitle();
        LocalDate airDate = ep.getAirDate();

        // Title/display name: the file's NEW name without extension.
        // Tagging runs before the rename, so videoFile still has the old name.
        String filename = videoFile.getFileName().toString();
        String filenameNoExt = VideoMetadataTagger.titleFor(videoFile, finalFileName);

        String airDateStr = (airDate != null) ? airDate.toString() : null;

        logger.log(Level.FINE, () -> "Tagging MP4 " + filename + " with: " +
            "show=" + showName + ", S" + season + "E" + episodeNum +
            ", title=" + episodeTitle + ", tool=" + currentTool());

        if (currentTool() == Tool.ATOMIC_PARSLEY) {
            return tagWithAtomicParsley(videoFile, showName, season, episodeNum,
                episodeTitle, filenameNoExt, airDateStr);
        } else {
            return tagWithFfmpeg(videoFile, showName, season, episodeNum,
                episodeTitle, filenameNoExt, airDateStr);
        }
    }

    // ---- AtomicParsley ----

    boolean tagWithAtomicParsley(Path videoFile, String showName,
            int season, int episodeNum, String episodeTitle,
            String filenameNoExt, String airDateStr) {
        List<String> cmd = new ArrayList<>();
        cmd.add(currentToolPath());
        cmd.add(videoFile.toString());
        cmd.add("--overWrite");

        cmd.add("--TVShowName");
        cmd.add(showName);
        cmd.add("--TVSeasonNum");
        cmd.add(String.valueOf(season));
        cmd.add("--TVEpisodeNum");
        cmd.add(String.valueOf(episodeNum));

        if (episodeTitle != null && !episodeTitle.isBlank()) {
            cmd.add("--TVEpisode");
            cmd.add(episodeTitle);
        }

        cmd.add("--title");
        cmd.add(filenameNoExt);
        cmd.add("--album");
        cmd.add(showName);

        if (airDateStr != null) {
            cmd.add("--year");
            cmd.add(airDateStr);
        }

        cmd.add("--stik");
        cmd.add("TV Show");

        return runProcess(cmd, videoFile);
    }

    // ---- ffmpeg fallback ----

    boolean tagWithFfmpeg(Path videoFile, String showName,
            int season, int episodeNum, String episodeTitle,
            String filenameNoExt, String airDateStr) {

        // ffmpeg cannot edit in place; write to temp then replace.
        Path tempFile = null;
        try {
            String name = videoFile.getFileName().toString();
            String ext = StringUtils.getExtension(name);
            tempFile = Files.createTempFile(videoFile.getParent(), ".tvr-tag-", ext);

            List<String> cmd = buildFfmpegCommand(currentToolPath(), videoFile, tempFile,
                showName, season, episodeNum, episodeTitle, filenameNoExt, airDateStr);

            boolean ok = runProcess(cmd, videoFile);
            if (ok && swapInRemux(tempFile, videoFile)) {
                tempFile = null; // swapped in successfully
                return true;
            }
            return false;

        } catch (IOException e) {
            logger.log(Level.WARNING, "Failed ffmpeg tagging for: " + videoFile, e);
            return false;
        } finally {
            discardTemp(tempFile, videoFile);
        }
    }

    /**
     * Replace the original with a finished ffmpeg remux, through the same
     * integrity gate (temp at least 80% of the original's size) and retrying
     * swap the subtitle mergers use.  ffmpeg can exit 0 with a truncated
     * output (disk full, a network share dropping), and a transient
     * antivirus or indexer lock should be retried rather than failing.
     *
     * @param tempFile  the remuxed, tagged copy
     * @param videoFile the original it replaces
     * @return true when the original now holds the tagged copy
     * @throws IOException if the original cannot be sized
     */
    static boolean swapInRemux(Path tempFile, Path videoFile) throws IOException {
        if (!SubtitleSwap.integrityGate(tempFile, videoFile)) {
            logger.warning("ffmpeg tagging output for " + videoFile
                + " is missing or under 80% of the original's size; original kept");
            return false;
        }
        if (!SubtitleSwap.swap(tempFile, videoFile)) {
            logger.warning("Could not replace " + videoFile
                + " with its tagged copy; original kept");
            return false;
        }
        return true;
    }

    /**
     * Delete a leftover remux temp file.  It is kept only in the unexpected
     * case that the original has gone, since the temp may then be the only
     * copy of the video.
     */
    private static void discardTemp(Path tempFile, Path videoFile) {
        if (tempFile == null || !Files.exists(tempFile)) {
            return;
        }
        if (!Files.exists(videoFile)) {
            logger.warning("Original " + videoFile + " is missing; keeping tagged copy at "
                + tempFile + " for manual recovery");
            return;
        }
        try {
            Files.deleteIfExists(tempFile);
        } catch (IOException ignored) {
            // best effort
        }
    }

    /**
     * Build the ffmpeg remux-and-tag command line.  Visible for testing.
     *
     * <p>{@code -map 0} is essential: without it ffmpeg's default stream
     * selection keeps only one video and one audio stream, silently dropping
     * subtitle tracks (including ones the subtitle merge just added).
     */
    static List<String> buildFfmpegCommand(String toolPath, Path videoFile, Path tempFile,
            String showName, int season, int episodeNum, String episodeTitle,
            String filenameNoExt, String airDateStr) {
        List<String> cmd = new ArrayList<>();
        cmd.add(toolPath);
        cmd.add("-y");            // overwrite temp file
        cmd.add("-i");
        cmd.add(videoFile.toString());
        cmd.add("-map");
        cmd.add("0");             // keep every stream, not just best video/audio
        cmd.add("-c");
        cmd.add("copy");          // no re-encoding

        addFfmpegMeta(cmd, "show", showName);
        addFfmpegMeta(cmd, "season_number", String.valueOf(season));
        addFfmpegMeta(cmd, "episode_sort", String.valueOf(episodeNum));
        addFfmpegMeta(cmd, "title", filenameNoExt);
        addFfmpegMeta(cmd, "album", showName);

        if (episodeTitle != null && !episodeTitle.isBlank()) {
            addFfmpegMeta(cmd, "episode_id", episodeTitle);
        }
        if (airDateStr != null) {
            addFfmpegMeta(cmd, "date", airDateStr);
        }
        addFfmpegMeta(cmd, "media_type", "10");

        cmd.add(tempFile.toString());
        return cmd;
    }

    private static void addFfmpegMeta(List<String> cmd, String key, String value) {
        cmd.add("-metadata");
        cmd.add(key + "=" + value);
    }

    // ---- movies ----

    /**
     * Tag an MP4 as a movie. AtomicParsley writes text atoms and, if enabled,
     * replaces the artwork; the ffmpeg fallback writes text tags only.
     */
    boolean tagMovie(Path videoFile, Movie movie) {
        if (movie == null) {
            logger.warning("Cannot tag: no movie matched for " + videoFile);
            return false;
        }
        coverNote = null;
        if (currentTool() == Tool.ATOMIC_PARSLEY) {
            Path cover = null;
            try {
                if (UserPreferences.getInstance().isMovieCoverArt()) {
                    cover = posters.download(movie.posterPath());
                    if (cover == null) {
                        coverNote = MkvMetadataTagger.NO_COVER_NOTE;
                    }
                }
                return runProcess(MovieTagBuilder.atomicParsleyCommand(
                    currentToolPath(), videoFile, movie, cover), videoFile, MOVIE_TIMEOUT_SECONDS);
            } finally {
                if (cover != null) {
                    try {
                        Files.deleteIfExists(cover);
                    } catch (IOException ignored) {
                        // best effort
                    }
                }
            }
        }
        if (UserPreferences.getInstance().isMovieCoverArt()) {
            logger.info("Cover art needs AtomicParsley; tagging " + videoFile.getFileName()
                + " with ffmpeg (text tags only)");
            coverNote = "Tagged without cover art (needs AtomicParsley)";
        }
        Path name = videoFile.getFileName();
        Path dir = videoFile.getParent();
        if (name == null || dir == null) {
            logger.warning("Cannot tag: no file name or folder for " + videoFile);
            return false;
        }
        Path tempFile = null;
        try {
            String ext = StringUtils.getExtension(name.toString());
            tempFile = Files.createTempFile(dir, ".tvr-tag-", ext);
            boolean ok = runProcess(MovieTagBuilder.ffmpegCommand(
                currentToolPath(), videoFile, tempFile, movie), videoFile, MOVIE_TIMEOUT_SECONDS);
            if (ok) {
                ok = swapInRemux(tempFile, videoFile);
                if (ok) {
                    tempFile = null;
                }
            }
            return ok;
        } catch (IOException e) {
            logger.log(Level.WARNING, "Failed ffmpeg movie tagging for: " + videoFile, e);
            return false;
        } finally {
            discardTemp(tempFile, videoFile);
        }
    }

    private boolean runProcess(List<String> command, Path videoFile) {
        return runProcess(command, videoFile, episodeTimeoutSeconds(videoFile));
    }

    private boolean runProcess(List<String> command, Path videoFile, int timeoutSeconds) {
        ProcessRunner.Result result = runOp.run(command, timeoutSeconds);
        if (!result.success()) {
            if (result.exitCode() == -1) {
                logger.warning(currentTool() + " timed out or failed to run for: " + videoFile);
            } else {
                logger.warning(currentTool() + " failed (exit " + result.exitCode() + ") for: "
                    + videoFile + "\nOutput: " + result.output());
            }
        }
        return result.success();
    }

    // ---- Tool detection ----

    // Detection now lives in the shared DetectedTool caches above
    // (currentTool() / currentToolPath()); probes run lazily on first use.

    private static String detectAtomicParsley() {
        return ExternalToolDetector.detect(
            new String[] { "AtomicParsley", "atomicparsley" },
            new String[] {
                "C:\\Program Files\\AtomicParsley\\AtomicParsley.exe",
                "C:\\Program Files (x86)\\AtomicParsley\\AtomicParsley.exe"
            },
            new String[] {
                "/usr/local/bin/AtomicParsley",
                "/opt/homebrew/bin/AtomicParsley"
            }
        );
    }

    private static String detectFfmpeg() {
        return ExternalToolDetector.detect(
            new String[] { "ffmpeg" },
            new String[] {
                "C:\\Program Files\\ffmpeg\\bin\\ffmpeg.exe",
                "C:\\Program Files (x86)\\ffmpeg\\bin\\ffmpeg.exe"
            },
            new String[] {
                "/usr/local/bin/ffmpeg",
                "/opt/homebrew/bin/ffmpeg"
            }
        );
    }

    @Override
    public boolean isToolAvailable() {
        return currentTool() != Tool.NONE;
    }

    @Override
    public String getToolName() {
        return switch (currentTool()) {
            case ATOMIC_PARSLEY -> "AtomicParsley";
            case FFMPEG -> "ffmpeg";
            case NONE -> "none";
        };
    }
}
