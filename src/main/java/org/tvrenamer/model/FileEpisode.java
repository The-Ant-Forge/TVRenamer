// FileEpisode - represents a file on disk which is presumed to contain a single
//   episode of a TV show.
//
// This is a very mutable class.  It is initially created with just a path,
// and then information comes streaming in.
//

package org.tvrenamer.model;

import static org.tvrenamer.model.util.Constants.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.LinkedList;
import java.util.List;
import java.util.Locale;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.tvrenamer.controller.FilenameParser;
import org.tvrenamer.controller.subtitle.SubtitleNames;
import org.tvrenamer.controller.util.StringUtils;

public class FileEpisode {

    private static final Logger logger = Logger.getLogger(
        FileEpisode.class.getName()
    );

    /**
     * A status for how much we know about the filename.
     *
     * <ul>
     * <li>PARSED means that we believe we have extracted all the required
     * information from
     * the filename</li>
     * <li>BAD_PARSE means we're not going to try to query for this FileEpisode,
     * because
     * we could not find the show name.</li>
     * <li>UNPARSED means we haven't yet finished examining the filename.</li>
     * </ul>
     *
     */
    private enum ParseStatus {
        PARSED,
        BAD_PARSE,
        UNPARSED,
    }

    /**
     * A status for how much we know about the Series and its listings.
     *
     * These are essentially in order, from most complete to least complete.
     *
     * <ul>
     * <li>GOT_LISTINGS means we have matched this FileEpisode to an actual Episode,
     * based on the season and episode information we extracted from the
     * filename</li>
     * <li>NO_MATCH means we resolved the Show and downloaded the listings, but did
     * not find a match for the season and episode information</li>
     * <li>NO_LISTINGS means something went wrong trying to download the Show's
     * listings,
     * and we don't have any episode information</li>
     * <li>GOT_SHOW is exactly the same state of information as NO_LISTINGS; the
     * difference
     * is, GOT_SHOW means we are in the process of trying to download listings,
     * whereas
     * NO_LISTINGS means we tried and have given up</li>
     * <li>UNFOUND means we were unable to map the supposed show name that we found
     * in the
     * filename, to an actual show from the provider</li>
     * <li>NOT_STARTED means we have not started to query for information about the
     * show.
     * In this case, to know more about what's going on, we need to look at the
     * parse
     * status. Refer to its comments for elaboration.</li>
     * </ul>
     */
    private enum SeriesStatus {
        GOT_LISTINGS,
        NO_MATCH,
        NO_LISTINGS,
        GOT_SHOW,
        UNFOUND,
        NOT_STARTED,
    }

    // This class actually figures out the proposed new name for the file, so we
    // need
    // a link to the user preferences to know how the user wants the file renamed.
    private static final UserPreferences userPrefs =
        UserPreferences.getInstance();

    // This is the one final field in this class; it's the one thing that should
    // never
    // change in a FileEpisode. It could be the empty string (though it would be
    // unusual).
    // If the file does actually have a suffix, this variable *includes* the leading
    // dot.
    private final String filenameSuffix;

    // A subtitle sidecar's language tag and descriptors, as written, with the
    // leading dot (".en" for "Solar.Drift.2019.en.srt"), or "". Kept between the
    // renamed base and the suffix so the sidecar still pairs with its video in
    // the right language.
    private final String subtitleTag;

    // These fields reflect the information derived from the filename. Historically,
    // filenameShow was both:
    //   (1) the extracted show name (user-facing, "what we parsed"), and
    //   (2) the effective lookup name ("what we query the provider with").
    //
    // With show name overrides, we want to preserve both concepts:
    // - extractedFilenameShow: the exact (trimmed) substring parsed from the filename (user-facing)
    // - filenameShow: the effective show name used for provider lookup (after applying overrides)
    private String extractedFilenameShow = "";

    // Multi-episode support (single file containing a span of episodes).
    // When present, we select the lowest episode (A) for lookup and append "(A-B)"
    // to the episode title token used for rename output.
    // Note: this is filename-derived truth; even if provider lookup for B fails, we still
    // append the suffix for user clarity and consistency.
    private Integer multiEpisodeStart = null;
    private Integer multiEpisodeEnd = null;

    private String filenameShow = "";

    // The disambiguation pin (provider series id) in effect when this row was
    // matched, or null if the match was not pinned. Needed to detect that a pin has
    // since been REMOVED, which comparing resolved ids alone cannot see.
    private String pinnedSeriesIdAtMatch = null;

    private String filenameResolution = "";

    // Movie classification. Movie rows carry a filename-derived title and
    // optional year instead of a show name and episode placement.
    private MediaKind mediaKind = MediaKind.EPISODE;
    private String movieTitle = "";
    private Integer movieYear = null;
    // Plex edition from an existing {edition-X} tag in the filename (always kept),
    // and edition keywords found in the filename (used only when the Plex
    // editions option is on). Both "" when absent.
    private String movieTaggedEdition = "";
    private String movieDetectedEdition = "";
    // User override from the row menu; null means "classify automatically".
    private MediaKind forcedKind = null;
    // The matched movie (full details), or null until lookup/choice completes.
    private Movie movie = null;
    // Search results awaiting a user choice; empty when not ambiguous.
    private List<MovieCandidate> movieCandidates = List.of();

    // Short user-facing note about the last tagging attempt when it did not
    // fully succeed ("Not tagged: ...", "Tagged without cover art ..."); null
    // when tagging succeeded or was not relevant. Written by the move worker,
    // read on the UI thread.
    private volatile String tagNote = null;

    // These integers are meant to represent the indices into the Show's catalog
    // that "we"
    // (the combination of the program and the user) think is right. In many cases,
    // there
    // are alternate and ambiguous numbering schemes. There's not necessarily one
    // true
    // answer. But these variables are meant to hold the answer the user wants.
    //
    // Initially the placement is set to the result of the parse (i.e., whatever is
    // found
    // in the filename), and actually as of this writing, there is nothing in the
    // program
    // that would change them, but there could/should be, in future versions.
    private EpisodePlacement placement = null;

    // Information about the file on disk. The only way the UI allows you to enter
    // names
    // to be processed is by selecting a file on disk, so they obviously should
    // exist.
    // It's always possible they could be moved or deleted out from under us,
    // though.
    // It's also true that for testing, we create FileEpisodes that refer to
    // nonexistent
    // files. There's really no reason why the file has to exist, at least, not
    // until
    // we actually try to move it. If we just want to parse information and look it
    // up
    // in the show's catalog, the file does not need to actually be present.
    private Path pathObj;
    private String fileNameString;
    private long fileSize = NO_FILE_SIZE;

    // After we've looked up the filenameShow from the provider, we try to get a
    // Show from
    // the provider. If we do not find any options, or if there is any kind of error
    // trying to download show information, we don't get a Show and this value
    // remains null.
    private Show actualShow = null;

    // This class represents a file on disk, with fields that indicate which episode
    // we
    // believe it refers to, based on the filename. The "Episode" class represents
    // information about an actual episode of a show, based on listings from the
    // provider.
    // Once we have the listings, we should be able to map this instance to an
    // Episode.
    private List<Episode> actualEpisodes = null;
    private int chosenEpisode = 0;
    // True once the fuzzy title pre-selection has been offered for the
    // current listings. Reset when new listings arrive, so a later editor
    // rebuild never overrides the user's choice (Review R5 #7).
    private boolean fuzzyPreSelectDone = false;

    // The state of this object, not the state of the actual TV episode.
    private ParseStatus parseStatus = ParseStatus.UNPARSED;
    private SeriesStatus seriesStatus = SeriesStatus.NOT_STARTED;
    private FilenameParser.ParseFailureReason parseFailureReason = null;

    private boolean currentPathMatchesTemplate = false;

    private List<String> replacementOptions = null;
    private String replacementText = ADDED_PLACEHOLDER_FILENAME;
    private String reasonIgnored = null;

    // The originalBasename is what you get when you take original file path, remove
    // the
    // directory, and remove the file suffix. For situations when the user wants to
    // move,
    // but not rename the file, the originalBasename is what the target will be
    // based on.
    private String originalBasename;

    // This is the basic part of what we would rename the file to. That is, we would
    // rename it to destinationFolder + baseForRename + filenameSuffix.
    private String baseForRename = null;

    /**
     * Standard constructor for a FileEpisode; takes a Path.
     * <p>
     *
     * Initially we create the FileEpisode with nothing more than the path.
     * Other information will flow in.
     *
     * @param p
     *          the Path of the file this FileEpisode represents
     */
    public FileEpisode(Path p) {
        if (p == null) {
            logger.severe(FILE_EPISODE_NEEDS_PATH);
            throw new IllegalArgumentException(FILE_EPISODE_NEEDS_PATH);
        }
        pathObj = p;
        final Path justNamePath = pathObj.getFileName();
        if (justNamePath == null) {
            logger.severe(FILE_EPISODE_NEEDS_PATH);
            throw new IllegalArgumentException(FILE_EPISODE_NEEDS_PATH);
        }
        fileNameString = justNamePath.toString();
        filenameSuffix = StringUtils.getExtension(fileNameString);
        subtitleTag = SubtitleNames.languageTag(fileNameString);
        originalBasename = StringUtils.removeLast(
            fileNameString,
            filenameSuffix
        );
        checkFile(true);
        FilenameParser.parseFilename(this);
    }

    /**
     * Test constructor to make a FileEpisode from a String.
     * <p>
     *
     * This constructor is intended for use only by the test framework.
     *
     * @param filename
     *                 a String representing a path to a file (which doesn't need to
     *                 exist).
     */
    public FileEpisode(String filename) {
        if (filename == null) {
            logger.severe(FILE_EPISODE_NEEDS_PATH);
            throw new IllegalArgumentException(FILE_EPISODE_NEEDS_PATH);
        }
        pathObj = Paths.get(filename);
        final Path justNamePath = pathObj.getFileName();
        if (justNamePath == null) {
            logger.severe(FILE_EPISODE_NEEDS_PATH);
            throw new IllegalArgumentException(FILE_EPISODE_NEEDS_PATH);
        }
        fileNameString = justNamePath.toString();
        filenameSuffix = StringUtils.getExtension(fileNameString);
        subtitleTag = SubtitleNames.languageTag(fileNameString);
        originalBasename = StringUtils.removeLast(
            fileNameString,
            filenameSuffix
        );
        checkFile(false);
    }

    /**
     * @return the effective show name used for provider lookup (after applying overrides)
     */
    public String getFilenameShow() {
        return filenameShow;
    }

    /**
     * @return the query string this episode's lookup is keyed by (the normalized
     *     override-applied show name), or null if there is no show name
     */
    public String getLookupQueryString() {
        return StringUtils.isBlank(filenameShow)
            ? null
            : StringUtils.makeQueryString(filenameShow);
    }

    /**
     * @param filenameShow the effective show name used for provider lookup (after applying overrides)
     */
    public void setFilenameShow(String filenameShow) {
        this.filenameShow = filenameShow;
    }

    /**
     * @return the disambiguation pin in effect when this row was matched, or null
     */
    public String getPinnedSeriesIdAtMatch() {
        return pinnedSeriesIdAtMatch;
    }

    /**
     * @param seriesId the disambiguation pin in effect at match time, or null if unpinned
     */
    public void setPinnedSeriesIdAtMatch(String seriesId) {
        this.pinnedSeriesIdAtMatch = seriesId;
    }

    /**
     * @return the extracted show name as parsed from the filename (user-facing)
     */
    public String getExtractedFilenameShow() {
        // Fallback for older flows that may not set the extracted name explicitly.
        return (
                extractedFilenameShow == null || extractedFilenameShow.isEmpty()
            )
            ? filenameShow
            : extractedFilenameShow;
    }

    /**
     * @param extractedFilenameShow the extracted show name as parsed from the filename (user-facing)
     */
    public void setExtractedFilenameShow(String extractedFilenameShow) {
        this.extractedFilenameShow = extractedFilenameShow;
    }

    public EpisodePlacement getEpisodePlacement() {
        return placement;
    }

    /**
     * Set a multi-episode span for this file (single file represents episodes A..B).
     *
     * @param start lowest episode number in the file (A)
     * @param end   highest episode number in the file (B)
     */
    public void setMultiEpisodeSpan(Integer start, Integer end) {
        this.multiEpisodeStart = start;
        this.multiEpisodeEnd = end;
    }

    public Integer getMultiEpisodeStart() {
        return multiEpisodeStart;
    }

    public Integer getMultiEpisodeEnd() {
        return multiEpisodeEnd;
    }

    /**
     * Sets the {@link EpisodePlacement}.
     * <p>
     *
     * A given episode occurs within a particular season. To identify the episode,
     * we need to find, from the filename, the season in which it aired, and where
     * it aired within that season. We combine these two pieces of information into
     * an class we call the "EpisodePlacement".
     *
     * This method expects to receive the exact substrings we extracted from the
     * filename, parses them, creates an EpisodePlacement, and stores it within
     * this FileEpisode.
     *
     * @param filenameSeason
     *                        the substring of the filename that indicates the
     *                        episode's season
     * @param filenameEpisode
     *                        the substring of the filename that indicates the
     *                        episode's ordering within
     *                        the season
     */
    public void setEpisodePlacement(
        String filenameSeason,
        String filenameEpisode
    ) {
        int seasonNum = Show.NO_SEASON;
        int episodeNum = Show.NO_EPISODE;
        try {
            seasonNum = Integer.parseInt(filenameSeason);
        } catch (NumberFormatException e) {
            logger.log(Level.FINE, () -> "unable to parse season number: " + filenameSeason);
        }
        try {
            episodeNum = Integer.parseInt(filenameEpisode);
        } catch (NumberFormatException e) {
            logger.log(Level.FINE, () -> "unable to parse episode number: " + filenameEpisode);
        }
        placement = new EpisodePlacement(seasonNum, episodeNum);
    }

    /**
     * Gets the screen resolution found in the filename.
     * <p>
     *
     * The filename may indicate a screen resolution (i.e., number of pixels) of the
     * video file. This method has nothing to do with how the filename was
     * "resolved";
     * that's just an unfortunate ambiguity. This is just about having found
     * substrings
     * like "720p" or "1080i".
     *
     * @return
     *         the substring of the filename that indicated a screen resolution
     */
    public String getFilenameResolution() {
        return filenameResolution;
    }

    /**
     * Sets the screen resolution found in the filename.
     * <p>
     *
     * The filename may indicate a screen resolution (i.e., number of pixels) of the
     * video file. This method has nothing to do with "resolving" the filename;
     * that's just an unfortunate ambiguity. This is just about finding substrings
     * like "720p" or "1080i".
     *
     * @param filenameResolution
     *                           the substring of the filename that indicates a
     *                           screen resolution
     */
    public void setFilenameResolution(String filenameResolution) {
        if (filenameResolution == null) {
            this.filenameResolution = "";
        } else {
            this.filenameResolution = filenameResolution;
        }
    }

    public String getFilenameSuffix() {
        return filenameSuffix;
    }

    public Path getPath() {
        return pathObj;
    }

    public String getFileName() {
        return fileNameString;
    }

    private void checkFile(boolean mustExist) {
        if (Files.exists(pathObj)) {
            try {
                fileSize = Files.size(pathObj);
            } catch (IOException ioe) {
                logger.log(Level.WARNING, "couldn't get size of " + pathObj, ioe);
                fileSize = NO_FILE_SIZE;
            }
        } else {
            if (mustExist) {
                logger.warning("creating FileEpisode for nonexistent path, " + pathObj);
            }
            fileSize = NO_FILE_SIZE;
        }
    }

    /**
     * Sets the Path for the file that this FileEpisode refers to.
     * <p>
     *
     * The path is originally set in the constructor. A given FileEpisode is meant
     * to
     * refer to a given file; they should not be reused. This method should not be
     * called to try to get a FileEpisode to now refer to an unrelated file.
     * <p>
     *
     * However, the point of this program is to move files, and, depending on the
     * user
     * preference settings, the item may remain in the table after it's been moved.
     * We want to keep everything up to date, so when, at the user's request, we do
     * move a file, we want to update the model so that it now knows where it is.
     * <p>
     *
     * It is illegal to try to set the path to a filename that does not have the
     * same
     * file suffix as the original. The idea is that the original file was
     * moved/renamed,
     * and that should never require changing the file suffix. If you're trying to
     * re-use
     * a FileEpisode for a Path with a different file extension, you're likely doing
     * the
     * wrong thing.
     *
     * @param p
     *          the new Path of the file that this FileEpisode was created to refer
     *          to
     */
    public void setPath(Path p) {
        if (p == null) {
            logger.severe(FILE_EPISODE_NEEDS_PATH);
            throw new IllegalArgumentException(FILE_EPISODE_NEEDS_PATH);
        }
        pathObj = p;
        final Path justNamePath = pathObj.getFileName();
        if (justNamePath == null) {
            logger.severe(FILE_EPISODE_NEEDS_PATH);
            throw new IllegalArgumentException(FILE_EPISODE_NEEDS_PATH);
        }
        fileNameString = justNamePath.toString();
        String newSuffix = StringUtils.getExtension(fileNameString);
        if (!filenameSuffix.equals(newSuffix)) {
            throw new IllegalStateException(
                "suffix of a FileEpisode may not change!"
            );
        }
        originalBasename = StringUtils.removeLast(
            fileNameString,
            filenameSuffix
        );
        baseForRename = getRenamedBasename(chosenEpisode);
        checkFile(true);
    }

    public long getFileSize() {
        return fileSize;
    }

    public String getFilepath() {
        return pathObj.toAbsolutePath().toString();
    }

    public boolean wasParsed() {
        return (parseStatus == ParseStatus.PARSED);
    }

    public MediaKind getMediaKind() {
        return mediaKind;
    }

    public boolean isMovie() {
        return mediaKind == MediaKind.MOVIE;
    }

    /** @return the filename-derived movie title, or "" for episodes */
    public String getMovieTitle() {
        return movieTitle;
    }

    /** @return the filename-derived release year, or null if none */
    public Integer getMovieYear() {
        return movieYear;
    }

    /**
     * Mark this file as a parsed movie candidate.
     *
     * @param title the filename-derived title (non-blank)
     * @param year the filename-derived year, or null
     * @param resolution the filename resolution token, or ""
     */
    public void setMovieParsed(String title, Integer year, String resolution) {
        mediaKind = MediaKind.MOVIE;
        movieTitle = (title == null) ? "" : title;
        movieYear = year;
        setFilenameResolution(resolution);
        parseStatus = ParseStatus.PARSED;
        parseFailureReason = null;
        replacementText = "Looking up movie: " + movieTitle +
            (year == null ? "" : " (" + year + ")");
    }

    /**
     * Record the editions found in the filename.
     *
     * @param tagged the value of an existing edition tag, or ""
     * @param detected editions found as release keywords, or ""
     */
    public void setMovieEditions(String tagged, String detected) {
        movieTaggedEdition = (tagged == null) ? "" : tagged;
        movieDetectedEdition = (detected == null) ? "" : detected;
    }

    /**
     * @return the Plex edition to put in the new name: an existing tag always,
     *     otherwise detected keywords when the option is on; "" for none
     */
    public String getMovieEdition() {
        if (!movieTaggedEdition.isEmpty()) {
            return movieTaggedEdition;
        }
        return userPrefs.isMoviePlexEditions() ? movieDetectedEdition : "";
    }

    /** @return a note about the last tagging attempt, or null if nothing to report */
    public String getTagNote() {
        return tagNote;
    }

    /** @param note a short note about the last tagging attempt, or null to clear */
    public void setTagNote(String note) {
        tagNote = note;
    }

    /** @return the user's kind override, or null for automatic classification */
    public MediaKind getForcedKind() {
        return forcedKind;
    }

    /**
     * Clear everything learned from parsing and lookup, record a kind
     * override, and re-parse the filename. Used by the row menu's
     * "Treat as Movie" / "Treat as TV Episode".
     *
     * @param kind the kind to force, or null for automatic
     */
    public synchronized void reparseAs(MediaKind kind) {
        forcedKind = kind;
        mediaKind = MediaKind.EPISODE;
        movieTitle = "";
        movieYear = null;
        movieTaggedEdition = "";
        movieDetectedEdition = "";
        movie = null;
        movieCandidates = List.of();
        actualShow = null;
        actualEpisodes = null;
        chosenEpisode = 0;
        fuzzyPreSelectDone = false;
        placement = null;
        multiEpisodeStart = null;
        multiEpisodeEnd = null;
        filenameShow = "";
        extractedFilenameShow = null;
        filenameResolution = "";
        pinnedSeriesIdAtMatch = null;
        parseStatus = ParseStatus.UNPARSED;
        seriesStatus = SeriesStatus.NOT_STARTED;
        parseFailureReason = null;
        replacementOptions = null;
        baseForRename = null;
        replacementText = ADDED_PLACEHOLDER_FILENAME;
        FilenameParser.parseFilename(this);
    }

    /** @return the matched movie, or null if not matched yet */
    public synchronized Movie getMovie() {
        return movie;
    }

    /**
     * Record the matched movie and compute the proposed destination.
     *
     * @param m full movie details
     */
    public synchronized void setMovie(Movie m) {
        if (!isMovie()) {
            // Stale movie lookup for a row since reclassified as TV.
            return;
        }
        movie = m;
        movieCandidates = List.of();
        if (m != null) {
            buildReplacementTextOptions();
        }
    }

    /** @return candidates awaiting the user's choice (possibly empty) */
    public synchronized List<MovieCandidate> getMovieCandidates() {
        return movieCandidates;
    }

    /**
     * Record that the search was ambiguous and the user must choose.
     *
     * @param candidates ranked candidates
     */
    public synchronized void setMovieCandidates(List<MovieCandidate> candidates) {
        if (!isMovie()) {
            return;
        }
        movieCandidates = List.copyOf(candidates);
        replacementText = "Select Movie...";
    }

    /**
     * Record a failed movie lookup.
     *
     * @param message user-facing reason
     */
    public synchronized void setMovieLookupFailed(String message) {
        if (!isMovie()) {
            return;
        }
        movie = null;
        seriesStatus = SeriesStatus.UNFOUND;
        replacementText = message;
    }

    /**
     * Returns the number of options found for this FileEpisode.
     * <p>
     *
     * This may be:
     * <ul>
     * <li>0, because
     * <ul>
     * <li>we could not parse the filename</li>
     * <li>we have not (yet) obtained enough information from the provider</li>
     * <li>the "ignore files" setting says to ignore this item</li>
     * <li>the episode was simply not found within the listings we downloaded</li>
     * </ul>
     * <li>1, meaning we found an exact episode that this maps to</li>
     * <li>2, presumably meaning that the given placement (season X, episode Y)
     * maps to different episodes depending on whether you assume the over-the-air
     * ordering, or the DVD ordering</li>
     * <li>(theoretically) more than 2, for some unforeseen reason that the listings
     * we downloaded contains multiple hits for the given placement</li>
     * </ul>
     *
     * @return the number of options found for this FileEpisode
     */
    public synchronized int optionCount() {
        if (seriesStatus != SeriesStatus.GOT_LISTINGS) {
            return 0;
        }
        if (reasonIgnored != null) {
            return 0;
        }
        if (replacementOptions == null) {
            // This should never happen; if we have GOT_LISTINGS,
            // replacementOptions should be initialized
            logger.warning(
                "error: replacementOptions is null despite GOT_LISTINGS"
            );
            return 0;
        }
        return replacementOptions.size();
    }

    /**
     * Update this object to know that its path has been parsed successfully.
     *
     * This causes it to update its replacementText to notify the user as such.
     *
     */
    public void setParsed() {
        parseStatus = ParseStatus.PARSED;
        replacementText = ADDED_PLACEHOLDER_FILENAME;
    }

    /**
     * Update this object to know that its path has failed to parse.
     *
     * This causes it to update its replacementText to notify the user as such.
     *
     * @param reason the specific reason why parsing failed (may be null for legacy calls)
     */
    public void setFailToParse(FilenameParser.ParseFailureReason reason) {
        parseStatus = ParseStatus.BAD_PARSE;
        parseFailureReason = reason;
        replacementText = (reason != null) ? reason.getUserMessage() : BAD_PARSE_MESSAGE;
    }

    /**
     * Update this object to know that its path has failed to parse.
     *
     * This causes it to update its replacementText to notify the user as such.
     * Uses a default failure reason.
     */
    public void setFailToParse() {
        setFailToParse(FilenameParser.ParseFailureReason.NO_SHOW_NAME);
    }

    /**
     * Returns the specific reason why parsing failed, or null if parsing succeeded
     * or no specific reason was recorded.
     *
     * @return the parse failure reason, or null
     */
    public FilenameParser.ParseFailureReason getParseFailureReason() {
        return parseFailureReason;
    }

    /**
     * Update this object to know that we are unable to look up its show,
     * apparently because the provider we're using has changed its API.
     *
     * (More technically, this means we got a "not found" when we tried to
     * make the REST call.)
     *
     * This causes it to update its replacementText to notify the user as such.
     *
     */
    public synchronized void setApiDiscontinued() {
        parseStatus = ParseStatus.PARSED;
        seriesStatus = SeriesStatus.UNFOUND;
        replacementText = DOWNLOADING_FAILED;
    }

    /**
     * Updates the status to know that the source file is already in the
     * directory that the user wants it in, and has the best name that it
     * can be given.
     */
    public void setAlreadyInPlace() {
        currentPathMatchesTemplate = true;
    }

    /**
     * Updates the status to know that we have successfully "moved" the file to
     * the name/location where the user's template specified. At the filesystem
     * level, this could mean the file was renamed, or that it was copied and
     * the original deleted.
     */
    public void setRenamed() {
        currentPathMatchesTemplate = true;
    }

    /**
     * Updates the status to know that we successfully copied the file to the
     * desired name/location, but we have not (yet?) deleted the original file.
     * If the move is in this state at the completion of the process, it means
     * we were not able to delete the original file.
     */
    public void setCopied() {
        currentPathMatchesTemplate = true;
    }

    /**
     * Updates the status to know that we tried to move the file, but were not
     * able to. This could be for any number of reasons. But whatever the
     * reason, it indicates that the original file is still where it originally
     * was, and that the destination file to which we tried to move the file,
     * does not exist.
     */
    public void setFailToMove() {
        currentPathMatchesTemplate = false;
    }

    /**
     * Updates the status to know that the original file has been moved, but
     * that it was not moved to where we expected. Thankfully, this is is very
     * likely impossible, but want to have infrastructure for it, just in case.
     */
    public void setMisnamed() {
        currentPathMatchesTemplate = false;
    }

    /**
     * Evaluates the status as "successful" or not.
     *
     * @return
     *         whether the status indicates "success" or not
     */
    public boolean isSuccess() {
        return currentPathMatchesTemplate;
    }

    /**
     * Returns whether the show lookup failed (the provider could not find
     * a show matching the extracted/overridden show name, or the lookup
     * timed out).
     *
     * @return true if this episode's show was not found; false otherwise
     */
    public boolean isShowUnfound() {
        return seriesStatus == SeriesStatus.UNFOUND;
    }

    /**
     * @return true once this row has been matched to a show, whether or not its
     *     listings have arrived (or produced an episode match) yet
     */
    public synchronized boolean hasResolvedShow() {
        // Resolved means matched to a show, whatever has happened to its listings
        // since. Exhaustive on purpose: adding a status forces a decision here.
        return switch (seriesStatus) {
            case GOT_SHOW, NO_LISTINGS, NO_MATCH, GOT_LISTINGS -> true;
            case UNFOUND, NOT_STARTED -> false;
        };
    }

    /**
     * Decide whether re-running the show match for this episode could produce a
     * different result under the current preferences.  Used to select which
     * table rows to re-match when show-name overrides or disambiguation
     * overrides change (fired via {@code SHOW_NAME_OVERRIDES}).
     *
     * A row qualifies if any of the following holds:
     * <ul>
     * <li>it is currently unmatched (worth retrying);</li>
     * <li>a name override now resolves its extracted name to a different
     *     effective lookup name than the one currently in use;</li>
     * <li>a disambiguation override now pins a provider series id that differs
     *     from the series this episode is currently matched to.</li>
     * </ul>
     *
     * The check compares resolution <em>inputs</em> (resolved name and pinned
     * id) against current state, so rows whose outcome cannot change are
     * skipped without issuing any provider query.
     *
     * @param prefs the current user preferences
     * @return true if re-matching might change this episode's matched show
     */
    public boolean rematchWouldChangeResult(final UserPreferences prefs) {
        if (!wasParsed()) {
            return false;
        }
        final String extracted = getExtractedFilenameShow();
        if (StringUtils.isBlank(extracted)) {
            return false;
        }
        // Currently unmatched: always worth retrying under the new rules.
        if (isShowUnfound()) {
            return true;
        }
        // A name override now resolves to a different effective lookup name.
        final String resolvedName = prefs.resolveShowName(extracted);
        if (!resolvedName.equals(filenameShow)) {
            return true;
        }
        // A disambiguation override now pins a different provider series.
        // (resolvedName == filenameShow here, so the query string matches the
        // one used when this row was originally resolved.)
        final String pinnedId = prefs.resolveDisambiguatedSeriesId(
            StringUtils.makeQueryString(resolvedName)
        );
        if (pinnedId != null) {
            final String currentId =
                (actualShow == null) ? null : actualShow.getIdString();
            return !pinnedId.equals(currentId);
        }
        // The pin that produced this match has since been removed, so a fresh
        // lookup could now resolve to a different series.
        return pinnedSeriesIdAtMatch != null;
    }

    private String getShowNamePlaceholder() {
        return "<" + actualShow.getName() + ">";
    }

    private String getNoMatchPlaceholder() {
        return (
            EPISODE_NOT_FOUND +
            " <" +
            actualShow.getName() +
            " / " +
            actualShow.getIdString() +
            ">: " +
            " season " +
            placement.season() +
            ", episode " +
            placement.episode() +
            " not found"
        );
    }

    private String getNoListingsPlaceholder() {
        return (
            " <" +
            actualShow.getName() +
            " / " +
            actualShow.getIdString() +
            ">: " +
            DOWNLOADING_FAILED
        );
    }

    private String getNoShowPlaceholder() {
        ShowName showName = ShowName.lookupShowName(filenameShow);
        return "No info for \"" + showName.getQueryString() + "\"";
    }

    private String getTimeoutPlaceholder() {
        ShowName showName = ShowName.lookupShowName(filenameShow);
        return "Timed out looking up \"" + showName.getQueryString() + "\"";
    }

    /**
     * Set the actualShow of this object to be an instance of a Show. From there, we
     * can get the actual episode.
     *
     * Also serves as a way to communicate that we were unable to get the Show.
     * That's
     * why it makes sense to call this method with null, even though actualShow is
     * already null. It differentiates between "null, we don't know yet" and "null,
     * we couldn't get the show".
     *
     * @param show
     *             the Show that should be associated with this FileEpisode, or null
     *             if no Show
     *             could be created/found
     */
    public synchronized void setEpisodeShow(Show show) {
        if (isMovie()) {
            // Stale show lookup for a row since reclassified as a movie.
            return;
        }
        actualShow = show;
        if (actualShow == null) {
            seriesStatus = SeriesStatus.UNFOUND;
            replacementText = getNoShowPlaceholder();
        } else {
            seriesStatus = SeriesStatus.GOT_SHOW;
            replacementText = getShowNamePlaceholder();
        }
        // Remember which disambiguation pin (if any) was in effect for this match,
        // so that later REMOVAL of that pin can be recognised as a reason to re-match.
        pinnedSeriesIdAtMatch = userPrefs.resolveDisambiguatedSeriesId(
            StringUtils.makeQueryString(filenameShow)
        );
    }

    /**
     * Confirm the actualShow of this object to be null, and set the replacement
     * text
     * to inform the user of what appears to have gone wrong.
     *
     * @param failedShow
     *                   the FailedShow object that represents the failure
     */
    public synchronized void setFailedShow(FailedShow failedShow) {
        if (isMovie()) {
            return;
        }
        actualShow = null;
        seriesStatus = SeriesStatus.UNFOUND;
        if (failedShow.isTimeout()) {
            replacementText = getTimeoutPlaceholder();
        } else {
            replacementText = getNoShowPlaceholder();
        }
    }

    /**
     *
     * @return the number of episode options to offer the user
     */
    public synchronized int listingsComplete() {
        if (isMovie()) {
            return optionCount();
        }
        chosenEpisode = 0;
        fuzzyPreSelectDone = false;
        if (actualShow == null) {
            logger.warning("error: should not get listings, do not have show!");
            seriesStatus = SeriesStatus.NOT_STARTED;
            replacementText = BAD_PARSE_MESSAGE;
            return 0;
        }

        if (actualShow.noEpisodes()) {
            seriesStatus = SeriesStatus.NO_LISTINGS;
            replacementText = getNoListingsPlaceholder();
            return 0;
        }

        actualEpisodes = actualShow.getEpisodes(placement);
        if (actualEpisodes.isEmpty()) {
            actualEpisodes = null;
            logger.info(
                "Season #" +
                    placement.season() +
                    ", Episode #" +
                    placement.episode() +
                    " not found for show '" +
                    filenameShow +
                    "'"
            );
            seriesStatus = SeriesStatus.NO_MATCH;
            replacementText = getNoMatchPlaceholder();
            return 0;
        }

        // Success!!!
        buildReplacementTextOptions();

        if (reasonIgnored != null) {
            return 0;
        }

        return replacementOptions.size();
    }

    /**
     *
     * @param err
     *            an exception that may have occurred while trying to get the
     *            listings
     *            (could be null)
     */
    public synchronized void listingsFailed(Exception err) {
        if (isMovie()) {
            return;
        }
        seriesStatus = SeriesStatus.NO_LISTINGS;
        if (actualShow == null) {
            logger.warning(
                "error: should not have tried to get listings, do not have show!"
            );
            replacementText = DOWNLOADING_FAILED;
        } else {
            replacementText = getNoListingsPlaceholder();
        }
        if (err != null) {
            logger.log(
                Level.WARNING,
                "failed to get listings for " + this,
                err
            );
        }
    }

    /**
     * Returns the directory to which the file should be moved.
     * <p>
     *
     * @return the new Path into which this file would be moved, based on the
     *         information
     *         we've gathered, and the user's preferences
     */
    public synchronized Path getMoveToPath() {
        if (isMovie()) {
            // Movies go flat into the movie folder: no show or season subfolder.
            Path movieDir = userPrefs.getMovieDestinationDirectory();
            return (movieDir == null) ? pathObj.toAbsolutePath().getParent() : movieDir;
        }
        Path destPath = userPrefs.getDestinationDirectory();
        if (destPath == null) {
            return pathObj.toAbsolutePath().getParent();
        } else {
            if (actualShow == null) {
                logger.warning(
                    "error: should not get move-to directory, do not have show!"
                );
            } else {
                // Defense in depth: the dir name is sanitised at construction,
                // but it originates from the network response, and a component
                // like ".." resolved here would escape the destination root.
                destPath = destPath.resolve(
                    StringUtils.sanitisePathComponent(actualShow.getDirName())
                );

                // Now we might append the "season" directory, if the user requested it in
                // the preferences. But, only if we actually *have* season information.
                if (placement.season() > Show.NO_SEASON) {
                    String seasonPrefix = userPrefs.getSeasonPrefix();
                    // Defect #50: Only add the 'season #' folder if set,
                    // otherwise put files in showname root
                    if (StringUtils.isNotBlank(seasonPrefix)) {
                        String seasonString =
                            userPrefs.isSeasonPrefixLeadingZero()
                                ? StringUtils.zeroPadTwoDigits(placement.season())
                                : String.valueOf(placement.season());
                        // The season prefix is user-supplied and was never
                        // sanitised anywhere else.
                        destPath = destPath.resolve(
                            StringUtils.sanitisePathComponent(
                                seasonPrefix + seasonString
                            )
                        );
                    }
                } else {
                    logger.fine(
                        "maybe should not get move-to directory, do not have season"
                    );
                }
            }
            return destPath;
        }
    }

    /**
     * Returns the pathname to which the file should be moved.
     *
     * <p>
     * Takes the base part of the name as an argument, resolves it in the
     * destination directory, and returns it as a String.
     *
     * @param filename
     *                 the filename to which we should move the file associated with
     *                 this
     *                 FileEpisode
     * @return
     *         the pathname to which we should move the file, as a String
     *
     */
    private String getMoveToFile(final String filename) {
        Path destPath = getMoveToPath();
        Path dest = destPath.resolve(filename);
        return dest.toString();
    }

    /**
     * Calculates the destination basename for this FileEpisode.
     * <p>
     *
     * Ultimately, the destination for where we move a file to has four parts:
     * <ol>
     * <li>the destination directory -- specified by the user in the
     * preferences</li>
     * <li>an optional subdirectory -- templates specified by the user in the
     * preferences, and filled in by getMoveToFile()</li>
     * <li>the basename of the file, which is what this method constructs</li>
     * <li>the file suffix, which is determined by the original filename, and
     * not changeable</li>
     * </ol>
     * <p>
     *
     * To get the basename, we use the template provided by the user in the
     * preferences, and plug in the information we found about the actual show
     * and the actual episode. We may have found more than one matching episode;
     * the argument to this method tells us which option to use.
     *
     * @param n
     *          the episode option to get the basename of
     * @return the basename to use for the replacement file
     */

    String getRenamedBasename(final int n) {
        if (!userPrefs.isRenameSelected()) {
            return null;
        }

        if (isMovie()) {
            // Called from setPath() after a move: recompute from the movie mask.
            return (movie == null)
                ? originalBasename
                : MovieReplacementFormatter.format(
                    userPrefs.getMovieReplacementMask(), movie, filenameResolution,
                    getMovieEdition()) + subtitleTag;
        }

        if (actualShow == null) {
            logger.severe("cannot rename without an actual Show.");

            return originalBasename;
        }

        if (actualEpisodes == null) {
            logger.severe(
                "should not be renaming when have no actual episodes"
            );

            return originalBasename;
        }

        if (actualEpisodes.size() <= n) {
            logger.severe("cannot get option " + n + " of " + this);

            return originalBasename;
        }

        Episode ep = actualEpisodes.get(n);

        return EpisodeReplacementFormatter.format(
            userPrefs.getRenameReplacementString(),
            actualShow,
            ep,
            placement,
            filenameResolution,
            multiEpisodeStart,
            multiEpisodeEnd
        ) + subtitleTag;
    }

    /**
     *
     * @param n
     *          the option chosen
     */
    public synchronized void setChosenEpisode(final int n) {
        if (actualEpisodes == null || n >= actualEpisodes.size()) {
            logger.warning("no option " + n + " for " + this);
        } else {
            int previous = chosenEpisode;
            chosenEpisode = n;
            if (chosenEpisode != previous) {
                logger.info(
                    "changing episode from " +
                        actualEpisodes.get(previous).getTitle() +
                        " to " +
                        actualEpisodes.get(chosenEpisode).getTitle()
                );
                baseForRename = getRenamedBasename(chosenEpisode);
            }
        }
    }

    /**
     * Get the currently chosen option
     *
     * @return
     *         the option currently chosen
     */
    public synchronized int getChosenEpisode() {
        return chosenEpisode;
    }

    /**
     * Returns the episode title for the given option index.
     *
     * @param index the option index
     * @return the title, or null if unavailable
     */
    public synchronized String getEpisodeTitle(final int index) {
        if (actualEpisodes == null || index < 0 || index >= actualEpisodes.size()) {
            return null;
        }
        return actualEpisodes.get(index).getTitle();
    }

    /**
     * Returns the option index whose episode title matches, or -1 if not found.
     *
     * @param title the title to search for
     * @return the index (0-based), or -1 if no match
     */
    public synchronized int indexOfEpisodeTitle(final String title) {
        if (actualEpisodes == null || title == null) {
            return -1;
        }
        for (int i = 0; i < actualEpisodes.size(); i++) {
            if (title.equals(actualEpisodes.get(i).getTitle())) {
                return i;
            }
        }
        return -1;
    }

    // Common codec, source, and audio tags found in filenames — used to strip
    // non-title text when extracting episode title for fuzzy matching.
    private static final Pattern CODEC_SOURCE_TAGS = Pattern.compile(
        "(?i)\\b(WEBRip|WEB[.-]?DL|WEB|BluRay|BRRip|BDRip|HDTV|DVDRip"
        + "|x264|x265|H\\.?264|H\\.?265|HEVC|AVC|AAC|AC3|DTS"
        + "|PROPER|REPACK|INTERNAL|AMZN|NF|HULU|DSNP|10bit)\\b"
    );

    /**
     * Extract title-like text from the original filename.
     *
     * <p>Strips the show name, season/episode pattern, resolution, and common
     * codec/source tags — leaving just the episode title portion.  For example,
     * {@code Road.Watch.S03E18.Off.Road.1080p.WEBRip} yields {@code "Off Road"}.
     *
     * @return the extracted title text, or null if nothing useful remains
     */
    String extractTitleTextFromFilename() {
        if (originalBasename == null || placement == null) {
            return null;
        }

        // Build a regex for the S##E## pattern (case-insensitive) and find
        // where the title text starts (everything after the season/episode tag).
        String sePattern = "[sS]0*" + placement.season() + "[eE]0*" + placement.episode();
        Matcher seMatcher = Pattern.compile(sePattern).matcher(originalBasename);
        String afterSE;
        if (seMatcher.find()) {
            afterSE = originalBasename.substring(seMatcher.end());
        } else {
            // Try alternate patterns: SSxEE, SSEE (4 digits)
            String altPattern = "\\b0*" + placement.season() + "[x.]0*" + placement.episode() + "\\b";
            Matcher altMatcher = Pattern.compile(altPattern).matcher(originalBasename);
            if (altMatcher.find()) {
                afterSE = originalBasename.substring(altMatcher.end());
            } else {
                return null;
            }
        }

        // Strip resolution and everything after it (resolution is usually followed
        // by codec/source junk).
        if (filenameResolution != null && !filenameResolution.isEmpty()) {
            int resIdx = afterSE.toLowerCase(Locale.ROOT)
                .indexOf(filenameResolution.toLowerCase(Locale.ROOT));
            if (resIdx >= 0) {
                afterSE = afterSE.substring(0, resIdx);
            }
        }

        // Strip any remaining codec/source tags.
        afterSE = CODEC_SOURCE_TAGS.matcher(afterSE).replaceAll("");

        // Normalize separators: dots, underscores, hyphens → spaces.
        String title = afterSE.replaceAll("[._-]+", " ").replaceAll("\\s+", " ").trim();

        return title.isEmpty() ? null : title;
    }

    /**
     * Attempt to fuzzy-match the filename's embedded title text against the
     * two episode title options, returning the index of the best match.
     *
     * <p>Only operates on episodes with exactly 2 options (the ambiguous case).
     * Uses Levenshtein-based similarity scoring from
     * {@link ShowSelectionEvaluator#similarity}.
     *
     * @return 0 or 1 if a clear winner is found, or -1 if no confident pick
     */
    public synchronized int fuzzyPreSelectEpisode() {
        if (actualEpisodes == null || actualEpisodes.size() != 2) {
            return -1;
        }

        String text = extractTitleTextFromFilename();
        if (text == null || text.isBlank()) {
            return -1;
        }

        double score0 = ShowSelectionEvaluator.similarity(
            text, actualEpisodes.get(0).getTitle());
        double score1 = ShowSelectionEvaluator.similarity(
            text, actualEpisodes.get(1).getTitle());

        logger.log(Level.FINE, () -> "Fuzzy episode pre-select for '" + text + "': "
            + "'" + actualEpisodes.get(0).getTitle() + "'=" + score0 + ", "
            + "'" + actualEpisodes.get(1).getTitle() + "'=" + score1);

        double best = Math.max(score0, score1);
        double gap = Math.abs(score0 - score1);

        // Require a minimum score and a clear gap between the two options.
        if (best >= 0.6 && gap >= 0.15) {
            return (score0 > score1) ? 0 : 1;
        }
        return -1;
    }

    /**
     * Apply the fuzzy pre-selection at most once per set of listings.
     *
     * <p>The first call after listings arrive chooses the fuzzy pick (if any)
     * and returns it; every later call returns -1 and leaves the current
     * choice alone, so rebuilding the table editors (sorting, preference
     * refreshes) never reverts an option the user picked.
     *
     * @return the newly chosen option index, or -1 if nothing changed
     */
    public synchronized int applyFuzzyPreSelectOnce() {
        if (fuzzyPreSelectDone || actualEpisodes == null) {
            return -1;
        }
        fuzzyPreSelectDone = true;
        int pick = fuzzyPreSelectEpisode();
        if (pick < 0 || pick == chosenEpisode) {
            return -1;
        }
        setChosenEpisode(pick);
        return pick;
    }

    /**
     * Get the TV show that this file episode has been matched to.
     *
     * @return the matched Show, or null if not yet matched
     */
    public synchronized Show getActualShow() {
        return actualShow;
    }

    /**
     * Get the chosen episode object for this file episode.
     *
     * @return the chosen Episode, or null if not yet determined
     */
    public synchronized Episode getActualEpisode() {
        if (actualEpisodes == null || actualEpisodes.isEmpty()) {
            return null;
        }
        if (chosenEpisode >= actualEpisodes.size()) {
            return null;
        }
        return actualEpisodes.get(chosenEpisode);
    }

    /**
     * Retrieves the "basename" for the proposed destination for this file.
     * <p>
     *
     * The "basename" is what you get when you take a file path, remove the
     * directory,
     * and remove the file suffix.
     * <p>
     *
     * The user has the option of "moving" the file to a different directory, but
     * not
     * renaming it. When that option is selected, the destination basename is simply
     * the original basename.
     * <p>
     *
     * When rename is enabled, to get the destination basename, we use the template
     * provided by the user in the preferences, and plug in the information we found
     * about the actual show and the actual episode.
     *
     * @return the "basename" of the proposed destination for this file
     */
    public synchronized String getDestinationBasename() {
        if (userPrefs.isRenameSelected()) {
            if (baseForRename == null) {
                logger.warning(
                    "unable to get destination basename; " +
                        "reverting to original basename " +
                        originalBasename
                );
                return originalBasename;
            }
            return baseForRename;
        } else {
            return originalBasename;
        }
    }

    /**
     * Build the new full file path options (for table display) using
     * {@link #getRenamedBasename(int)}
     * and the destination directory
     *
     */
    private synchronized void buildReplacementTextOptions() {
        seriesStatus = SeriesStatus.GOT_LISTINGS;
        replacementOptions = new LinkedList<>();
        if (isMovie()) {
            buildMovieReplacementText();
            return;
        }
        if (userPrefs.isRenameSelected()) {
            for (int i = 0; i < actualEpisodes.size(); i++) {
                String newBasename = getRenamedBasename(i);
                if (i == chosenEpisode) {
                    baseForRename = newBasename;
                }

                if (userPrefs.isMoveSelected()) {
                    replacementOptions.add(
                        getMoveToFile(newBasename + filenameSuffix)
                    );
                } else {
                    replacementOptions.add(newBasename + filenameSuffix);
                }
            }
        } else if (userPrefs.isMoveSelected()) {
            replacementOptions.add(getMoveToFile(fileNameString));
        } else {
            // This setting doesn't make any sense, but we haven't bothered to
            // disallow it yet.
            logger.severe(
                "apparently both rename and move are disabled! This is not allowed!"
            );
            replacementOptions.add(fileNameString);
        }
        replacementText = replacementOptions.get(chosenEpisode);
    }

    /**
     * Movie version of {@link #buildReplacementTextOptions()}: a single
     * option built from the movie mask, in the flat movie folder.
     */
    private void buildMovieReplacementText() {
        chosenEpisode = 0;
        String name = fileNameString;
        if (userPrefs.isRenameSelected() && movie != null) {
            baseForRename = MovieReplacementFormatter.format(
                userPrefs.getMovieReplacementMask(), movie, filenameResolution,
                getMovieEdition()) + subtitleTag;
            name = baseForRename + filenameSuffix;
        }
        replacementOptions.add(
            userPrefs.isMoveSelected() ? getMoveToFile(name) : name);
        replacementText = replacementOptions.get(0);
    }

    /**
     *
     * @param ignoreReason the substring that is contained in the filename that
     *                     the user has told us to ignore
     */
    public void setIgnoreReason(final String ignoreReason) {
        reasonIgnored = ignoreReason;
    }

    /**
     *
     * @return the new full file path, or user message, for table display
     */
    public synchronized String getReplacementText() {
        if (reasonIgnored != null) {
            return "Ignoring file due to \"" + reasonIgnored + "\"";
        }
        return replacementText;
    }

    /**
     *
     * @return the new full file path options
     */
    public synchronized List<String> getReplacementOptions() {
        return replacementOptions;
    }

    /**
     * Refresh the proposed destination for this file episode, presumably after
     * the user has made a change to something like the replacement template,
     * the output destination folder, etc.
     *
     */
    public synchronized void refreshReplacement() {
        if (seriesStatus == SeriesStatus.GOT_LISTINGS) {
            buildReplacementTextOptions();
        }
    }

    @Override
    public String toString() {
        String val = "FileEpisode {file: " + fileNameString + ", show: ";
        String name = (actualShow == null)
            ? filenameShow
            : actualShow.getName();
        String plc = (placement == null)
            ? ", no placement"
            : ", season: " +
              placement.season() +
              ", episode: " +
              placement.episode();
        return val + name + plc + " }";
    }
}
