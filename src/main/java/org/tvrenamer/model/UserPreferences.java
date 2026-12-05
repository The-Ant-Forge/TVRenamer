package org.tvrenamer.model;

import static org.tvrenamer.model.util.Constants.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.tvrenamer.controller.UserPreferencesPersistence;
import org.tvrenamer.controller.util.FileUtilities;
import org.tvrenamer.controller.util.StringUtils;

public class UserPreferences {

    private static final Logger logger = Logger.getLogger(
        UserPreferences.class.getName()
    );

    private static final UserPreferences INSTANCE = load();

    private final java.beans.PropertyChangeSupport pcs =
        new java.beans.PropertyChangeSupport(this);

    public void addPropertyChangeListener(
        java.beans.PropertyChangeListener listener
    ) {
        pcs.addPropertyChangeListener(listener);
    }

    public void removePropertyChangeListener(
        java.beans.PropertyChangeListener listener
    ) {
        pcs.removePropertyChangeListener(listener);
    }

    private transient Path destDirPath;
    private String destDir;
    private String seasonPrefix;
    private boolean seasonPrefixLeadingZero;
    // The saved "Move" setting (Preferences dialog; persisted).
    private boolean moveSelected;
    // Session-only override from the main window's Move checkbox. Never
    // persisted: persist() writes isMoveSelectedSaved(). null = no override.
    // Cleared whenever the saved setting changes (Review R5 #24).
    private transient volatile Boolean sessionMoveOverride = null;
    private boolean renameSelected;
    private boolean removeEmptiedDirectories;
    private boolean deleteRowAfterMove;
    private String renameReplacementMask;
    private boolean checkForUpdates;
    private ThemeMode themeMode;
    private EpisodeDataProviderType episodeDataProvider;
    private String tvdbV4ApiKey;
    private TitleLanguage titleLanguage;
    private boolean recursivelyAddFolders;

    // If true (default), preserve the original file modification time when moving/renaming.
    // If false, the mover may set the destination file's modification time to "now".
    private boolean preserveFileModificationTime = true;

    // Prefer DVD ordering/titles if present; fall back to aired ordering otherwise.
    private boolean preferDvdOrderIfPresent = false;

    // If true, overwrite existing destination files instead of creating versioned suffixes (1), (2).
    // Default is false (safe behavior).
    private boolean alwaysOverwriteDestination = false;

    // If true, after a successful move, scan destination for duplicate video files
    // (same base name, different extension) and move them to a duplicates folder.
    private boolean cleanupDuplicateVideoFiles = false;

    // If true, after a successful move, write TV metadata (show, season, episode, title)
    // to supported video files (MP4/M4V).
    private boolean tagVideoMetadata = false;

    // If true, before moving the source media, merge sibling subtitle files into the
    // renamed media file (MKV/MP4/M4V).
    private boolean mergeSubtitles = false;

    // Default subtitle language code (3-letter ISO 639-2 B-form) used when a subtitle
    // filename has no language tag. Values are restricted to entries in the dropdown;
    // unknown/invalid values fall back to "eng" silently on read.
    private String defaultSubtitleLanguage = "eng";

    // If true, after a successful merge AND a successful move, delete the sibling
    // subtitle files. Default false (safe behaviour).
    private boolean deleteSubtitlesAfterMerge = false;

    // ---- Movies ----
    // If true (default), .mkv/.mp4 files without an episode marker are treated as movies.
    private boolean movieDetection = true;
    // TMDB credential: v3 API key or v4 read access token.
    private String tmdbApiKey = "";
    // Optional OMDb key: fills the age rating when TMDB has none for the country.
    private String omdbApiKey = "";
    // Destination folder for movies; blank means "same as the TV destination".
    private String movieDestDir = "";
    private String movieReplacementMask = DEFAULT_MOVIE_REPLACEMENT_MASK;
    // ISO 3166-1 country whose age rating is written (e.g. "US", "GB").
    private String movieCertificationCountry = "US";
    // Embed the poster as cover art when tagging movies.
    private boolean movieCoverArt = true;
    // Add a Plex {edition-X} tag for edition keywords found in the filename
    // (Director's Cut, Remastered...). Existing edition tags are always kept.
    private boolean moviePlexEditions = false;

    // Fun metric: count of files successfully processed (renamed and/or moved).
    // Persisted in prefs.xml. This should only be incremented once per successfully
    // processed TableItem to avoid double-counting rename+move operations.
    private long processedFileCount = 0L;

    // For the ignore keywords, we do some processing. So we also preserve exactly
    // what the user specified.
    private transient String specifiedIgnoreKeywords;
    // An immutable list, replaced wholesale on change, so EpisodeDb's
    // file-adding worker thread can read it without locking.
    private volatile List<String> ignoreKeywords;

    // Extensions accepted when adding files. The text is kept exactly as the
    // user typed it (and is what gets persisted); the set is its normalised
    // form (lower case, no leading dot), replaced wholesale on change so
    // EpisodeDb's file-adding worker thread can read it without locking.
    // Empty set = allow all.
    private String allowedExtensionsText;
    private volatile Set<String> allowedExtensions;

    // Show name overrides: exact match with case-insensitive comparison at lookup time.
    // Stored in prefs.xml to avoid a separate overrides.xml file.
    // Uses ConcurrentHashMap for safe iteration while other threads may update.
    private final Map<String, String> showNameOverrides =
        new java.util.concurrent.ConcurrentHashMap<>();

    // Show disambiguation overrides: map a provider query string (normalized) to a chosen
    // provider series ID (e.g., TVDB seriesid). This allows us to persist user selections
    // when a provider search returns multiple close matches (e.g., "Star" vs "Star (2024)").
    // Stored in prefs.xml alongside other preferences.
    // Uses ConcurrentHashMap for safe iteration while other threads may update.
    private final Map<String, String> showDisambiguationOverrides =
        new java.util.concurrent.ConcurrentHashMap<>();

    private transient boolean destDirProblem = false;

    /**
     * UserPreferences constructor which uses the defaults from
     * {@link org.tvrenamer.model.util.Constants}
     */
    private UserPreferences() {
        destDirPath = DEFAULT_DESTINATION_DIRECTORY;
        destDir = destDirPath.toString();
        seasonPrefix = DEFAULT_SEASON_PREFIX;
        seasonPrefixLeadingZero = false;
        moveSelected = false;
        renameSelected = true;
        removeEmptiedDirectories = true;
        deleteRowAfterMove = false;
        renameReplacementMask = DEFAULT_REPLACEMENT_MASK;
        checkForUpdates = true;
        themeMode = ThemeMode.LIGHT;
        episodeDataProvider = EpisodeDataProviderType.TVMAZE;
        tvdbV4ApiKey = "";
        titleLanguage = TitleLanguage.ENGLISH;
        recursivelyAddFolders = true;

        // Default: preserving timestamps is less surprising since the file contents
        // are unchanged by a rename/move.
        preserveFileModificationTime = true;

        preferDvdOrderIfPresent = false;
        processedFileCount = 0L;
        ignoreKeywords = List.of(DEFAULT_IGNORED_KEYWORD);
        buildIgnoredKeywordsString();
        allowedExtensionsText = DEFAULT_ALLOWED_EXTENSIONS;
        allowedExtensions = parseExtensionList(DEFAULT_ALLOWED_EXTENSIONS);
        destDirProblem = false;

        // no default show name overrides
    }

    /**
     * @return the singleton UserPreferences instance for this application
     */
    public static UserPreferences getInstance() {
        return INSTANCE;
    }

    private static void warnInvalidPref(String key, String badValue, Object used) {
        logger.warning("Invalid preference " + key + " value \"" + badValue
            + "\" in preferences file; using default \"" + used + "\"");
    }

    private static boolean parseBooleanPref(String key, String val, boolean dflt) {
        String t = val.trim();
        if ("true".equalsIgnoreCase(t)) {
            return true;
        }
        if ("false".equalsIgnoreCase(t)) {
            return false;
        }
        warnInvalidPref(key, val, dflt);
        return dflt;
    }

    /**
     * Create a UserPreferences instance from parsed XML data.
     * Fields not present in the map retain their default values.
     * This is used by UserPreferencesPersistence to construct an instance
     * without firing PropertyChangeSupport events.
     *
     * @param scalars map of field names to string values
     * @param keywords list of ignore keywords (null = use defaults)
     * @param nameOverrides show name overrides map (null = empty)
     * @param disambigOverrides show disambiguation overrides map (null = empty)
     * @return a populated UserPreferences instance
     */
    public static UserPreferences fromParsedXml(
        Map<String, String> scalars,
        List<String> keywords,
        Map<String, String> nameOverrides,
        Map<String, String> disambigOverrides
    ) {
        UserPreferences p = new UserPreferences();

        if (scalars == null) {
            return p;
        }

        String val;

        val = scalars.get("destDir");
        if (val != null) {
            // Surrounding quotes ("Copy as path") are stripped, like the movie folder.
            val = cleanFolderText(val);
            p.destDir = val;
            p.destDirPath = Paths.get(val);
        }

        val = scalars.get("seasonPrefix");
        if (val != null) {
            p.seasonPrefix = val;
        }

        val = scalars.get("seasonPrefixLeadingZero");
        if (val != null) {
            p.seasonPrefixLeadingZero = parseBooleanPref("seasonPrefixLeadingZero", val, p.seasonPrefixLeadingZero);
        }

        // Handle legacy alias: moveEnabled -> moveSelected
        val = scalars.get("moveSelected");
        if (val == null) {
            val = scalars.get("moveEnabled");
        }
        if (val != null) {
            p.moveSelected = parseBooleanPref("moveSelected", val, p.moveSelected);
        }

        // Handle legacy alias: renameEnabled -> renameSelected
        val = scalars.get("renameSelected");
        if (val == null) {
            val = scalars.get("renameEnabled");
        }
        if (val != null) {
            p.renameSelected = parseBooleanPref("renameSelected", val, p.renameSelected);
        }

        val = scalars.get("removeEmptiedDirectories");
        if (val != null) {
            p.removeEmptiedDirectories = parseBooleanPref("removeEmptiedDirectories", val, p.removeEmptiedDirectories);
        }

        val = scalars.get("deleteRowAfterMove");
        if (val != null) {
            p.deleteRowAfterMove = parseBooleanPref("deleteRowAfterMove", val, p.deleteRowAfterMove);
        }

        val = scalars.get("renameReplacementMask");
        if (val != null) {
            p.renameReplacementMask = val;
        }

        val = scalars.get("checkForUpdates");
        if (val != null) {
            p.checkForUpdates = parseBooleanPref("checkForUpdates", val, p.checkForUpdates);
        }

        // Handle legacy alias: theme -> themeMode
        val = scalars.get("themeMode");
        if (val == null) {
            val = scalars.get("theme");
        }
        if (val != null) {
            try {
                p.themeMode = ThemeMode.valueOf(val);
            } catch (IllegalArgumentException e) {
                logger.warning("Unknown theme mode: " + val + "; defaulting to LIGHT");
                p.themeMode = ThemeMode.LIGHT;
            }
        }

        val = scalars.get("episodeDataProvider");
        if (val != null) {
            EpisodeDataProviderType t = EpisodeDataProviderType.fromString(val);
            if (t == null) {
                warnInvalidPref("episodeDataProvider", val,
                    EpisodeDataProviderType.TVMAZE);
            }
            p.episodeDataProvider =
                (t == null) ? EpisodeDataProviderType.TVMAZE : t;
        }
        val = scalars.get("tvdbV4ApiKey");
        if (val != null) {
            p.tvdbV4ApiKey = val.trim();
        }

        val = scalars.get("titleLanguage");
        if (val != null) {
            TitleLanguage t = TitleLanguage.fromString(val);
            if (t == null) {
                warnInvalidPref("titleLanguage", val, TitleLanguage.ENGLISH);
            }
            p.titleLanguage = (t == null) ? TitleLanguage.ENGLISH : t;
        }

        val = scalars.get("recursivelyAddFolders");
        if (val != null) {
            p.recursivelyAddFolders = parseBooleanPref("recursivelyAddFolders", val, p.recursivelyAddFolders);
        }

        val = scalars.get("preserveFileModificationTime");
        if (val != null) {
            p.preserveFileModificationTime = parseBooleanPref("preserveFileModificationTime", val, p.preserveFileModificationTime);
        }

        val = scalars.get("preferDvdOrderIfPresent");
        if (val != null) {
            p.preferDvdOrderIfPresent = parseBooleanPref("preferDvdOrderIfPresent", val, p.preferDvdOrderIfPresent);
        }

        val = scalars.get("alwaysOverwriteDestination");
        if (val != null) {
            p.alwaysOverwriteDestination = parseBooleanPref("alwaysOverwriteDestination", val, p.alwaysOverwriteDestination);
        }

        val = scalars.get("cleanupDuplicateVideoFiles");
        if (val != null) {
            p.cleanupDuplicateVideoFiles = parseBooleanPref("cleanupDuplicateVideoFiles", val, p.cleanupDuplicateVideoFiles);
        }

        val = scalars.get("tagVideoMetadata");
        if (val != null) {
            p.tagVideoMetadata = parseBooleanPref("tagVideoMetadata", val, p.tagVideoMetadata);
        }

        val = scalars.get("mergeSubtitles");
        if (val != null) {
            p.mergeSubtitles = parseBooleanPref("mergeSubtitles", val, p.mergeSubtitles);
        }

        val = scalars.get("defaultSubtitleLanguage");
        if (val != null) {
            String trimmed = val.trim().toLowerCase(java.util.Locale.ROOT);
            if (isValidSubtitleLanguageFormat(trimmed)) {
                p.defaultSubtitleLanguage = trimmed;
            } else {
                // Substitute the default for malformed values (logged). We
                // only validate format here; semantic membership in
                // SubtitleLanguages.ALL is enforced by callers.
                warnInvalidPref("defaultSubtitleLanguage", val, "eng");
                p.defaultSubtitleLanguage = "eng";
            }
        }

        val = scalars.get("deleteSubtitlesAfterMerge");
        if (val != null) {
            p.deleteSubtitlesAfterMerge = parseBooleanPref("deleteSubtitlesAfterMerge", val, p.deleteSubtitlesAfterMerge);
        }

        val = scalars.get("movieDetection");
        if (val != null) {
            p.movieDetection = parseBooleanPref("movieDetection", val, p.movieDetection);
        }
        val = scalars.get("tmdbApiKey");
        if (val != null) {
            p.tmdbApiKey = val.trim();
        }
        val = scalars.get("omdbApiKey");
        if (val != null) {
            p.omdbApiKey = val.trim();
        }
        val = scalars.get("movieDestDir");
        if (val != null) {
            p.movieDestDir = cleanFolderText(val);
        }
        val = scalars.get("movieReplacementMask");
        if (val != null && !val.isBlank()) {
            p.movieReplacementMask = val;
        }
        val = scalars.get("movieCertificationCountry");
        if (val != null) {
            if (val.trim().matches("[A-Za-z]{2}")) {
                p.movieCertificationCountry =
                    val.trim().toUpperCase(java.util.Locale.ROOT);
            } else {
                warnInvalidPref("movieCertificationCountry", val,
                    p.movieCertificationCountry);
            }
        }
        val = scalars.get("movieCoverArt");
        if (val != null) {
            p.movieCoverArt = parseBooleanPref("movieCoverArt", val, p.movieCoverArt);
        }
        val = scalars.get("moviePlexEditions");
        if (val != null) {
            p.moviePlexEditions = parseBooleanPref("moviePlexEditions", val, p.moviePlexEditions);
        }

        val = scalars.get("processedFileCount");
        if (val != null) {
            try {
                p.processedFileCount = Long.parseLong(val);
            } catch (NumberFormatException e) {
                warnInvalidPref("processedFileCount", val, p.processedFileCount);
            }
        }

        // Absent (a prefs file from before this setting existed) keeps the
        // default list; present but empty means the user chose "allow all".
        val = scalars.get("allowedExtensions");
        if (val != null) {
            p.allowedExtensionsText = val;
            p.allowedExtensions = parseExtensionList(val);
        }

        // Absent keeps the default keyword; present but empty means the
        // user cleared the list.
        if (keywords != null) {
            List<String> kept = new ArrayList<>();
            for (String k : keywords) {
                if (k != null && k.length() > 1) {
                    kept.add(k);
                } else {
                    logger.warning("Invalid preference ignoreKeywords entry \""
                        + k + "\" in preferences file: keywords must be at"
                        + " least two characters; dropped");
                }
            }
            p.ignoreKeywords = List.copyOf(kept);
        }
        p.buildIgnoredKeywordsString();

        if (nameOverrides != null) {
            p.showNameOverrides.putAll(nameOverrides);
        }

        if (disambigOverrides != null) {
            // Bare ids predate provider-prefixed pins (and TVMaze): TheTVDB.
            disambigOverrides.forEach((query, pin) -> {
                if (query != null && pin != null) {
                    p.showDisambiguationOverrides.put(query, ShowPin.migrateLegacy(pin));
                }
            });
        }

        return p;
    }

    /**
     * Resolve a show name by applying user-defined overrides.
     * Matching compares normalized query strings (case, separators and most
     * punctuation ignored), so a key may be written either as the raw name
     * parsed from the filename ("Solar_Drift") or as the query string the UI
     * shows ("solar drift").
     *
     * @param extractedShowName show name extracted from the filename
     * @return overridden show name if configured, otherwise the original input
     */
    public String resolveShowName(final String extractedShowName) {
        if (extractedShowName == null) {
            return null;
        }

        final String extractedQuery =
            StringUtils.makeQueryString(extractedShowName);
        for (Map.Entry<String, String> entry : showNameOverrides.entrySet()) {
            String from = entry.getKey();
            if (from != null
                    && StringUtils.makeQueryString(from).equals(extractedQuery)) {
                String to = ShowPin.idFor(entry.getValue(), episodeDataProvider);
                if (to != null) {
                    return to;
                }
            }
        }

        return extractedShowName;
    }

    /**
     * Replace the current set of show name overrides.
     *
     * @param overrides mapping of extracted name -> corrected name
     */
    public void setShowNameOverrides(final Map<String, String> overrides) {
        if (applyShowNameOverrides(overrides)) {
            preferenceChanged(UserPreference.SHOW_NAME_OVERRIDES);
        }
    }

    /**
     * Replace the show-name override map without firing a preference change.
     *
     * @param overrides the incoming map, or null to clear
     * @return true if the stored map actually changed
     */
    private boolean applyShowNameOverrides(final Map<String, String> overrides) {
        Map<String, String> incoming =
            (overrides == null) ? Map.of() : overrides;
        if (showNameOverrides.equals(incoming)) {
            return false;
        }
        showNameOverrides.clear();
        showNameOverrides.putAll(incoming);
        return true;
    }

    /**
     * Replace the disambiguation map without firing a preference change.
     * Values may be stored pins ({@code tvdb:123}) or bare ids, which are
     * taken to belong to the current provider (see {@link ShowPin}).
     *
     * @param overrides the incoming map, or null to clear
     * @return true if the stored map actually changed
     */
    private boolean applyShowDisambiguationOverrides(
        final Map<String, String> overrides
    ) {
        Map<String, String> incoming = new java.util.LinkedHashMap<>();
        if (overrides != null) {
            overrides.forEach((query, pin) -> {
                if (query != null && pin != null) {
                    incoming.put(query, ShowPin.forProvider(pin, episodeDataProvider));
                }
            });
        }
        if (showDisambiguationOverrides.equals(incoming)) {
            return false;
        }
        showDisambiguationOverrides.clear();
        showDisambiguationOverrides.putAll(incoming);
        return true;
    }

    /**
     * Return the live map of show name overrides.
     *
     * @return mapping of extracted name -> corrected name
     */
    public Map<String, String> getShowNameOverrides() {
        return showNameOverrides;
    }

    /**
     * Replace the current set of show disambiguation overrides.
     *
     * @param overrides mapping of normalized provider query string -> chosen provider series id
     */
    public void setShowDisambiguationOverrides(
        final Map<String, String> overrides
    ) {
        if (applyShowDisambiguationOverrides(overrides)) {
            // No dedicated preference enum yet; treat as a show override change.
            preferenceChanged(UserPreference.SHOW_NAME_OVERRIDES);
        }
    }

    /**
     * Replace both Matching preference maps in one operation.
     *
     * @param overrides       mapping of extracted name -> corrected name
     * @param disambiguations mapping of query string -> chosen provider series id
     */
    public void setMatchingOverrides(
        final Map<String, String> overrides,
        final Map<String, String> disambiguations
    ) {
        boolean changed = applyShowNameOverrides(overrides);
        // Deliberately evaluated before the OR so both maps are always applied.
        changed = applyShowDisambiguationOverrides(disambiguations) || changed;
        if (changed) {
            preferenceChanged(UserPreference.SHOW_NAME_OVERRIDES);
        }
    }

    /**
     * Return the live map of show disambiguation overrides.
     *
     * @return mapping of normalized provider query string -> stored pin, a
     *     provider-prefixed series id such as {@code tvmaze:123} (see {@link ShowPin})
     */
    public Map<String, String> getShowDisambiguationOverrides() {
        return showDisambiguationOverrides;
    }

    /**
     * Try to resolve a provider query string to a chosen provider series id using
     * the persisted disambiguation map.
     *
     * @param providerQueryString normalized query string (e.g., ShowName.getQueryString())
     * @return the chosen series id for the current provider, or null if not
     *     configured or pinned under another provider
     */
    public String resolveDisambiguatedSeriesId(
        final String providerQueryString
    ) {
        if (providerQueryString == null) {
            return null;
        }
        String key = providerQueryString.trim();
        if (key.isEmpty()) {
            return null;
        }

        // Query strings are already normalized, but we keep this case-insensitive
        // to be robust across future normalization changes.
        for (Map.Entry<
            String,
            String
        > entry : showDisambiguationOverrides.entrySet()) {
            String from = entry.getKey();
            if (from != null && from.equalsIgnoreCase(key)) {
                String to = ShowPin.idFor(entry.getValue(), episodeDataProvider);
                if (to != null) {
                    return to;
                }
            }
        }
        return null;
    }

    /**
     * Whether to preserve the original file modification time when moving/renaming.
     *
     * Default: true (preserve), since the file contents are not changed by a rename/move.
     */
    public boolean isPreserveFileModificationTime() {
        return preserveFileModificationTime;
    }

    /**
     * Set whether to preserve the original file modification time when moving/renaming.
     *
     * @param preserve true to preserve original mtime; false to set mtime to "now"
     */
    public void setPreserveFileModificationTime(boolean preserve) {
        if (valuesAreDifferent(this.preserveFileModificationTime, preserve)) {
            this.preserveFileModificationTime = preserve;
            preferenceChanged(UserPreference.FILE_MTIME_POLICY);
        }
    }

    /**
     * Whether to prefer DVD ordering/titles when available (falls back to aired ordering otherwise).
     *
     * This applies to future lookups only; existing table entries are not re-queried.
     */
    public boolean isPreferDvdOrderIfPresent() {
        return preferDvdOrderIfPresent;
    }

    /**
     * @return total number of files successfully processed (renamed and/or moved)
     */
    public long getProcessedFileCount() {
        return processedFileCount;
    }

    /**
     * Increment the processed file counter.
     *
     * @param delta number of successfully processed files to add (ignored if <= 0)
     */
    public void incrementProcessedFileCount(long delta) {
        if (delta <= 0) {
            return;
        }
        processedFileCount += delta;
    }

    /**
     * Set whether to prefer DVD ordering/titles when available (falls back to aired ordering otherwise).
     *
     * This applies to future lookups only; existing table entries are not re-queried.
     */
    public void setPreferDvdOrderIfPresent(boolean prefer) {
        if (valuesAreDifferent(this.preferDvdOrderIfPresent, prefer)) {
            this.preferDvdOrderIfPresent = prefer;
            preferenceChanged(UserPreference.PREFER_DVD_ORDER);
        }
    }

    /**
     * @return true if existing destination files should be overwritten instead
     *         of creating versioned suffixes like (1), (2)
     */
    public boolean isAlwaysOverwriteDestination() {
        return alwaysOverwriteDestination;
    }

    /**
     * @param overwrite true to overwrite existing destination files,
     *                  false to create versioned suffixes
     */
    public void setAlwaysOverwriteDestination(boolean overwrite) {
        if (valuesAreDifferent(this.alwaysOverwriteDestination, overwrite)) {
            this.alwaysOverwriteDestination = overwrite;
            preferenceChanged(UserPreference.OVERWRITE_DESTINATION);
        }
    }

    /**
     * @return true if duplicate video files (same base name, different extension)
     *         should be moved to a duplicates folder after move
     */
    public boolean isCleanupDuplicateVideoFiles() {
        return cleanupDuplicateVideoFiles;
    }

    /**
     * @param cleanup true to enable duplicate cleanup, false to disable
     */
    public void setCleanupDuplicateVideoFiles(boolean cleanup) {
        if (valuesAreDifferent(this.cleanupDuplicateVideoFiles, cleanup)) {
            this.cleanupDuplicateVideoFiles = cleanup;
            preferenceChanged(UserPreference.CLEANUP_DUPLICATES);
        }
    }

    /**
     * @return true if video files should be tagged with TV metadata (show, season,
     *         episode, title) after move
     */
    public boolean isTagVideoMetadata() {
        return tagVideoMetadata;
    }

    /**
     * @param tag true to enable metadata tagging, false to disable
     */
    public void setTagVideoMetadata(boolean tag) {
        if (valuesAreDifferent(this.tagVideoMetadata, tag)) {
            this.tagVideoMetadata = tag;
            preferenceChanged(UserPreference.TAG_VIDEO_METADATA);
        }
    }

    /**
     * @return true if sibling subtitle files should be merged into the renamed media
     *         file before the move.
     */
    public boolean isMergeSubtitles() {
        return mergeSubtitles;
    }

    /**
     * @param merge true to enable subtitle merging, false to disable
     */
    public void setMergeSubtitles(boolean merge) {
        if (valuesAreDifferent(this.mergeSubtitles, merge)) {
            this.mergeSubtitles = merge;
            preferenceChanged(UserPreference.MERGE_SUBTITLES);
        }
    }

    /**
     * @return the user's default subtitle language as a 3-letter ISO 639-2 B-form
     *         code (e.g. "eng"). Used when a subtitle filename carries no language tag.
     */
    public String getDefaultSubtitleLanguage() {
        return defaultSubtitleLanguage;
    }

    /**
     * Set the default subtitle language. Null, blank or malformed values are
     * silently coerced to "eng" so callers can rely on a valid 3-letter code.
     *
     * @param code the language code (3-letter ISO 639-2 B-form, e.g. "eng")
     */
    public void setDefaultSubtitleLanguage(String code) {
        String resolved = "eng";
        if (code != null) {
            String trimmed = code.trim().toLowerCase(java.util.Locale.ROOT);
            if (isValidSubtitleLanguageFormat(trimmed)) {
                resolved = trimmed;
            }
        }
        if (valuesAreDifferent(this.defaultSubtitleLanguage, resolved)) {
            this.defaultSubtitleLanguage = resolved;
            preferenceChanged(UserPreference.DEFAULT_SUBTITLE_LANGUAGE);
        }
    }

    /**
     * @return true if sibling subtitle files should be deleted after a successful
     *         merge AND a successful move.
     */
    public boolean isDeleteSubtitlesAfterMerge() {
        return deleteSubtitlesAfterMerge;
    }

    /**
     * @param delete true to delete sibling subtitle files post-merge/post-move
     */
    public void setDeleteSubtitlesAfterMerge(boolean delete) {
        if (valuesAreDifferent(this.deleteSubtitlesAfterMerge, delete)) {
            this.deleteSubtitlesAfterMerge = delete;
            preferenceChanged(UserPreference.DELETE_SUBTITLES_AFTER_MERGE);
        }
    }

    // ---- Movies ----

    /** @return true if movie files should be detected and handled as movies */
    public boolean isMovieDetection() {
        return movieDetection;
    }

    public void setMovieDetection(boolean enabled) {
        if (valuesAreDifferent(this.movieDetection, enabled)) {
            this.movieDetection = enabled;
            preferenceChanged(UserPreference.MOVIE_SETTINGS);
        }
    }

    /** @return the TMDB v3 key or v4 read token, or "" if unset */
    public String getTmdbApiKey() {
        return tmdbApiKey;
    }

    public void setTmdbApiKey(String key) {
        String resolved = (key == null) ? "" : key.trim();
        if (valuesAreDifferent(this.tmdbApiKey, resolved)) {
            this.tmdbApiKey = resolved;
            preferenceChanged(UserPreference.MOVIE_API_KEYS);
        }
    }

    /** @return the OMDb API key, or "" if unset */
    public String getOmdbApiKey() {
        return omdbApiKey;
    }

    public void setOmdbApiKey(String key) {
        String resolved = (key == null) ? "" : key.trim();
        if (valuesAreDifferent(this.omdbApiKey, resolved)) {
            this.omdbApiKey = resolved;
            preferenceChanged(UserPreference.MOVIE_API_KEYS);
        }
    }

    /** @return the configured movie destination folder, or "" for "same as TV" */
    public String getMovieDestinationDirectoryName() {
        return movieDestDir;
    }

    /**
     * Like {@link #getDestinationDirectory()}: null when move is off.
     *
     * @return the folder movies are moved into: the movie folder if set,
     *         otherwise the TV destination; null if move is not selected
     */
    public Path getMovieDestinationDirectory() {
        if (!isMoveSelected()) {
            return null;
        }
        if (movieDestDir.isBlank()) {
            return destDirPath;
        }
        try {
            return Paths.get(movieDestDir);
        } catch (java.nio.file.InvalidPathException e) {
            // The dialog validates at Save; this guards hand-edited files.
            // Never throw here: it runs on the UI thread for every movie row.
            logger.warning("Invalid movie folder '" + movieDestDir
                + "'; movies stay where they are: " + e.getMessage());
            return null;
        }
    }

    /**
     * Clean a folder path as typed or pasted: trims it and removes one pair
     * of surrounding double quotes (Explorer's "Copy as path" adds them).
     *
     * @param text the text; may be null
     * @return the cleaned text, never null
     */
    public static String cleanFolderText(String text) {
        if (text == null) {
            return "";
        }
        String t = text.trim();
        if (t.length() >= 2 && t.startsWith("\"") && t.endsWith("\"")) {
            t = t.substring(1, t.length() - 1).trim();
        }
        return t;
    }

    public void setMovieDestinationDirectory(String dir) {
        String resolved = cleanFolderText(dir);
        if (valuesAreDifferent(this.movieDestDir, resolved)) {
            this.movieDestDir = resolved;
            preferenceChanged(UserPreference.MOVIE_SETTINGS);
        }
    }

    /** @return the movie rename mask, e.g. "%T (%Y)" */
    public String getMovieReplacementMask() {
        return movieReplacementMask;
    }

    public void setMovieReplacementMask(String mask) {
        String resolved = (mask == null || mask.isBlank())
            ? DEFAULT_MOVIE_REPLACEMENT_MASK
            : mask;
        if (valuesAreDifferent(this.movieReplacementMask, resolved)) {
            this.movieReplacementMask = resolved;
            preferenceChanged(UserPreference.MOVIE_SETTINGS);
        }
    }

    /** @return the ISO 3166-1 country code whose age rating is written */
    public String getMovieCertificationCountry() {
        return movieCertificationCountry;
    }

    public void setMovieCertificationCountry(String country) {
        String resolved = (country == null || !country.trim().matches("[A-Za-z]{2}"))
            ? "US"
            : country.trim().toUpperCase(java.util.Locale.ROOT);
        if (valuesAreDifferent(this.movieCertificationCountry, resolved)) {
            this.movieCertificationCountry = resolved;
            preferenceChanged(UserPreference.MOVIE_API_KEYS);
        }
    }

    /** @return true if the poster should be embedded as cover art */
    public boolean isMovieCoverArt() {
        return movieCoverArt;
    }

    public void setMovieCoverArt(boolean enabled) {
        if (valuesAreDifferent(this.movieCoverArt, enabled)) {
            this.movieCoverArt = enabled;
            preferenceChanged(UserPreference.MOVIE_SETTINGS);
        }
    }

    /** @return true if edition keywords in movie filenames become Plex edition tags */
    public boolean isMoviePlexEditions() {
        return moviePlexEditions;
    }

    public void setMoviePlexEditions(boolean enabled) {
        if (valuesAreDifferent(this.moviePlexEditions, enabled)) {
            this.moviePlexEditions = enabled;
            preferenceChanged(UserPreference.MOVIE_SETTINGS);
        }
    }

    /**
     * Validate the *format* of a subtitle language code: exactly three ASCII letters.
     * This is a forward-compatibility gate at the persistence layer; semantic
     * validation against the curated dropdown list (SubtitleLanguages.ALL) is the
     * responsibility of callers that know about that list.
     *
     * @param code candidate code (already trimmed/lowercased)
     * @return true if the code is a 3-letter alphabetic string
     */
    private static boolean isValidSubtitleLanguageFormat(String code) {
        if (code == null || code.length() != 3) {
            return false;
        }
        for (int i = 0; i < 3; i++) {
            char c = code.charAt(i);
            if (c < 'a' || c > 'z') {
                return false;
            }
        }
        return true;
    }

    /**
     * Return the current theme preference.
     *
     * @return selected ThemeMode
     */
    public ThemeMode getThemeMode() {
        return themeMode;
    }

    /**
     * Set the theme preference. Null inputs default to LIGHT.
     *
     * @param mode the desired ThemeMode
     */
    public void setThemeMode(ThemeMode mode) {
        ThemeMode resolved = (mode == null) ? ThemeMode.LIGHT : mode;
        if (valuesAreDifferent(this.themeMode, resolved)) {
            this.themeMode = resolved;
            preferenceChanged(UserPreference.THEME_MODE);
        }
    }

    /**
     * Return the currently selected episode data provider.
     *
     * @return selected EpisodeDataProviderType
     */
    public EpisodeDataProviderType getEpisodeDataProvider() {
        return episodeDataProvider;
    }

    /**
     * Set the episode data provider. Null inputs default to TVMAZE.
     *
     * @param type the desired EpisodeDataProviderType
     */
    public void setEpisodeDataProvider(EpisodeDataProviderType type) {
        EpisodeDataProviderType resolved =
            (type == null) ? EpisodeDataProviderType.TVMAZE : type;
        if (valuesAreDifferent(this.episodeDataProvider, resolved)) {
            this.episodeDataProvider = resolved;
            preferenceChanged(UserPreference.EPISODE_DATA_PROVIDER);
        }
    }

    /**
     * Return the API key used for TheTVDB v4 provider.
     *
     * @return the stored API key, or an empty string if unset
     */
    public String getTvdbV4ApiKey() {
        return tvdbV4ApiKey;
    }

    /**
     * Set the API key used for TheTVDB v4 provider. Null inputs default to
     * an empty string.
     *
     * @param key the API key
     */
    public void setTvdbV4ApiKey(String key) {
        String resolved = (key == null) ? "" : key.trim();
        if (valuesAreDifferent(this.tvdbV4ApiKey, resolved)) {
            this.tvdbV4ApiKey = resolved;
            preferenceChanged(UserPreference.TVDB_V4_API_KEY);
        }
    }

    /**
     * Return the language used for the show name and episode titles written
     * into renamed files (v4 provider only).
     *
     * @return selected TitleLanguage
     */
    public TitleLanguage getTitleLanguage() {
        return titleLanguage;
    }

    /**
     * Set the title language. Null inputs default to ENGLISH.
     *
     * @param language the desired TitleLanguage
     */
    public void setTitleLanguage(TitleLanguage language) {
        TitleLanguage resolved = (language == null) ? TitleLanguage.ENGLISH : language;
        if (valuesAreDifferent(this.titleLanguage, resolved)) {
            this.titleLanguage = resolved;
            preferenceChanged(UserPreference.TITLE_LANGUAGE);
        }
    }

    // Overrides used to be stored in a separate overrides.xml file.
    // This fork stores overrides directly in prefs.xml (UserPreferences) instead.
    // The legacy setup/migration logic is intentionally removed to avoid creating
    // or maintaining overrides.xml going forward.

    /**
     * Save preferences to xml file
     *
     * @param prefs the instance to export to XML
     */
    @SuppressWarnings("SameParameterValue")
    public static void store(UserPreferences prefs) {
        if (storeBlocked) {
            // prefs.xml was unreadable and could not be backed up: never
            // overwrite the only copy of the user's settings.
            logger.warning("Not saving preferences: " + PREFERENCES_FILE
                + " was unreadable and could not be backed up");
            return;
        }
        UserPreferencesPersistence.persist(prefs, PREFERENCES_FILE);
        logger.fine("Successfully saved/updated preferences");
    }

    // Set at load when prefs.xml existed but could not be read (Review R5 #25).
    // The message is shown once, after the main window is up.
    private static volatile String loadProblemMessage = null;
    // True when the unreadable file could not be backed up either.
    private static volatile boolean storeBlocked = false;

    /**
     * Return, and forget, the message describing a preferences file that
     * could not be read at startup. Returns null if the file loaded normally
     * or the message has already been taken, so the UI shows it once.
     *
     * @return the message, or null
     */
    public static String takeLoadProblemMessage() {
        String msg = loadProblemMessage;
        loadProblemMessage = null;
        return msg;
    }

    /**
     * Build the user-facing message for an unreadable preferences file.
     *
     * @param file   the preferences file
     * @param backup where it was copied, or null if the copy failed
     * @return the message
     */
    static String loadProblemMessage(Path file, Path backup) {
        if (backup != null) {
            return "Your preferences file could not be read, so TVRenamer "
                + "started with default settings.\n\n"
                + "A copy of the unreadable file was saved as:\n"
                + backup.toAbsolutePath()
                + "\n\nYou can fix it by hand (for example an unescaped '&') "
                + "and copy it back over:\n" + file.toAbsolutePath()
                + "\nwhile TVRenamer is closed.";
        }
        return "Your preferences file could not be read, so TVRenamer "
            + "started with default settings.\n\n"
            + "It also could not be backed up, so settings will NOT be saved "
            + "this session, to avoid overwriting it:\n"
            + file.toAbsolutePath();
    }

    /**
     * Deal with legacy files and set up
     */
    private static void initialize() {
        logger.log(Level.FINE,
            () -> "configuration directory = " +
                CONFIGURATION_DIRECTORY.toAbsolutePath()
        );

        // Ensure configuration directory exists and is writable.
        if (!FileUtilities.ensureWritableDirectory(CONFIGURATION_DIRECTORY)) {
            throw new RuntimeException(
                "Could not create configuration directory: " +
                    CONFIGURATION_DIRECTORY
            );
        }

        // If CONFIGURATION_DIRECTORY exists but is not a directory, relocate it (legacy behavior).
        if (
            Files.exists(CONFIGURATION_DIRECTORY) &&
            !Files.isDirectory(CONFIGURATION_DIRECTORY)
        ) {
            try {
                Path tempDir = Files.createTempDirectory(APPLICATION_NAME);
                // Replace temp directory with the legacy file contents
                Files.deleteIfExists(tempDir);
                Files.move(CONFIGURATION_DIRECTORY, tempDir);

                // Legacy behavior appears to treat this as an old prefs file; move it into place.
                if (Files.notExists(PREFERENCES_FILE)) {
                    Files.move(tempDir, PREFERENCES_FILE);
                } else {
                    logger.warning(
                        "Legacy configuration file found but preferences file already exists; leaving legacy file at: " +
                            tempDir
                    );
                }
            } catch (IOException | SecurityException e) {
                throw new RuntimeException(
                    "Could not relocate legacy configuration file at " +
                        CONFIGURATION_DIRECTORY,
                    e
                );
            }
        }

        // Legacy preferences file -> new preferences file
        if (Files.exists(PREFERENCES_FILE_LEGACY)) {
            if (Files.exists(PREFERENCES_FILE)) {
                throw new RuntimeException(
                    "Found two legacy preferences files!!"
                );
            }
            try {
                Path parent = PREFERENCES_FILE.getParent();
                if (parent != null) {
                    Files.createDirectories(parent);
                }
                Files.move(PREFERENCES_FILE_LEGACY, PREFERENCES_FILE);
            } catch (IOException | SecurityException e) {
                logger.log(
                    Level.WARNING,
                    "Could not migrate legacy preferences file from " +
                        PREFERENCES_FILE_LEGACY +
                        " to " +
                        PREFERENCES_FILE,
                    e
                );
            }
        }

        // No legacy overrides.xml setup; overrides are stored in prefs.xml.
    }

    /**
     * Load preferences from xml file
     *
     * @return an instance of UserPreferences, expected to be used as the singleton
     *         instance
     *         for the class
     */
    private static UserPreferences load() {
        initialize();

        // retrieve from file and update in-memory copy
        UserPreferencesPersistence.LoadOutcome outcome =
            UserPreferencesPersistence.load(PREFERENCES_FILE);
        UserPreferences prefs = outcome.prefs();
        if (outcome.failed()) {
            storeBlocked = (outcome.backup() == null);
            loadProblemMessage =
                loadProblemMessage(PREFERENCES_FILE, outcome.backup());
        }

        if (prefs != null) {
            logger.finer(
                "Successfully read preferences from: " +
                    PREFERENCES_FILE.toAbsolutePath()
            );
            final UserPreferences logPrefs = prefs;
            logger.log(Level.FINE, () -> "Successfully read preferences: " + logPrefs.toString());
        } else {
            prefs = new UserPreferences();
        }

        return prefs;
    }

    /**
     * A private helper method we call for each preference that gets change.
     * When any attribute of this object changes, the object itself has changed.
     * Set the flag, notify the observers, and then clear the flag.
     *
     * @param preference the user preference that has changed
     */
    private void preferenceChanged(UserPreference preference) {
        pcs.firePropertyChange("preference", null, preference);
    }

    /**
     * Simply the complement of equals(), but with the specific purpose of detecting
     * if the value of a preference has been changed.
     *
     * @param originalValue the value of the UserPreference before the dialog was
     *                      opened
     * @param newValue      the value of the UserPreference as set in the dialog
     * @return true if the values are different
     */
    private boolean valuesAreDifferent(Object originalValue, Object newValue) {
        return !originalValue.equals(newValue);
    }

    /**
     * Create the directory if it doesn't exist and we need it.
     *
     * @return true if the destination directory exists -- at the time this method
     *         returns. That is, it's true whether the directory was already
     *         there, or if we successfully created it. Returns false if the
     *         directory does not exist and could not be created.
     */
    public boolean ensureDestDir() {
        if (!isMoveSelected()) {
            // It doesn't matter if the directory exists or not if move is not selected.
            return true;
        }

        boolean canCreate = FileUtilities.checkForCreatableDirectory(
            destDirPath
        );
        destDirProblem = !canCreate;

        if (destDirProblem) {
            logger.warning(CANT_CREATE_DEST + " " + destDir);
        }

        return canCreate;
    }

    /**
     * Sets the directory to move renamed files to. Must be an absolute path, and
     * the entire path
     * will be created if it doesn't exist.
     *
     * @param rawDir the path to the directory; surrounding quotes are stripped
     */
    public void setDestinationDirectory(String rawDir) {
        final String dir = (rawDir == null) ? null : cleanFolderText(rawDir);
        // Note: The javadoc says this must be an absolute path, but enforcement/normalization
        // (including UNC/SMB edge cases) is tracked for future cleanup in docs/todo.md.
        if (valuesAreDifferent(destDir, dir)) {
            destDir = dir;
            destDirPath = Paths.get(destDir);

            preferenceChanged(UserPreference.DEST_DIR);
        }
    }

    /**
     * Gets the directory the user last chose to move renamed files to.
     *
     * Note that this returns a directory name even if "move" is disabled.
     * Therefore, this is NOT necessarily "where files should be moved to".
     * Callers need to check isMoveSelected() separately.
     *
     * @return name of the directory.
     */
    public String getDestinationDirectoryName() {
        // This method is called by the preferences dialog, to fill in the
        // field of the dialog. If "move" is disabled, the dialog should
        // show this text greyed out, but it still needs to know what it
        // is, in order to disable it.
        return destDir;
    }

    /**
     * Gets the directory that files should be moved into; if "move" is
     * disabled, returns null.
     *
     * @return the directory if move is enabled, null if not.
     */
    public Path getDestinationDirectory() {
        if (isMoveSelected()) {
            return destDirPath;
        } else {
            return null;
        }
    }

    /**
     * Sets whether or not we want the FileMover to move files to a destination
     * directory
     *
     * @param moveSelected whether or not we want the FileMover to move files to a
     *                     destination directory
     */
    public void setMoveSelected(boolean moveSelected) {
        if (valuesAreDifferent(this.moveSelected, moveSelected)) {
            this.moveSelected = moveSelected;
            // A deliberate change of the saved setting wins over the
            // session toggle.
            sessionMoveOverride = null;
            ensureDestDir();
            preferenceChanged(UserPreference.MOVE_SELECTED);
        }
    }

    /**
     * Get whether or not files should be moved to a destination directory in
     * this session: the session override if the user toggled the main
     * window's Move checkbox, otherwise the saved setting. This can be true
     * even if the destination directory is invalid.
     *
     * @return true if files should be moved to a destination directory
     */
    public boolean isMoveSelected() {
        Boolean override = sessionMoveOverride;
        return (override != null) ? override : moveSelected;
    }

    /**
     * @return the saved "Move" setting, ignoring any session override; this
     *         is what gets persisted and what the Preferences dialog shows
     */
    public boolean isMoveSelectedSaved() {
        return moveSelected;
    }

    /**
     * Set or clear the session-only Move override (the main window's Move
     * checkbox). The override is never persisted and fires no preference
     * event; the caller refreshes its own UI.
     *
     * @param override true/false to override the saved setting for this
     *                 session, or null to follow the saved setting again
     */
    public void setSessionMoveOverride(Boolean override) {
        sessionMoveOverride = override;
        ensureDestDir();
    }

    /**
     * Get whether or the FileMover should try to move files to a destination
     * directory.
     * For this to be true, the following BOTH must be true:
     * - the user has requested we move files
     * - the user has supplied a valid place to move them to.
     *
     * @return true if the FileMover should try to move files to a destination
     *         directory.
     */
    public boolean isMoveEnabled() {
        return isMoveSelected() && !destDirProblem;
    }

    /**
     * Sets whether or not we want the FileMover to rename files based on the show,
     * season, and episode we find.
     *
     * @param renameSelected whether or not we want the FileMover to rename files
     */
    public void setRenameSelected(boolean renameSelected) {
        if (valuesAreDifferent(this.renameSelected, renameSelected)) {
            this.renameSelected = renameSelected;

            preferenceChanged(UserPreference.RENAME_SELECTED);
        }
    }

    /**
     * Get whether or not we want the FileMover to rename files based on the show,
     * season, and episode we find.
     *
     * @return true if we want the FileMover to rename files
     */
    public boolean isRenameSelected() {
        return renameSelected;
    }

    /**
     * Sets whether or not we want the FileMover to delete directories when their
     * last
     * remaining contents have been moved away.
     *
     * @param removeEmptiedDirectories whether or not we want the FileMover to
     *                                 delete
     *                                 directories when their last remaining
     *                                 contents have been moved away.
     */
    public void setRemoveEmptiedDirectories(boolean removeEmptiedDirectories) {
        if (
            valuesAreDifferent(
                this.removeEmptiedDirectories,
                removeEmptiedDirectories
            )
        ) {
            this.removeEmptiedDirectories = removeEmptiedDirectories;

            preferenceChanged(UserPreference.REMOVE_EMPTY);
        }
    }

    /**
     * Get whether or not we want the FileMover to delete directories when their
     * last
     * remaining contents have been moved away.
     *
     * @return true if we want the FileMover to delete directories when their last
     *         remaining contents have been moved away.
     */
    public boolean isRemoveEmptiedDirectories() {
        return removeEmptiedDirectories;
    }

    /**
     * Sets whether or not we want the UI to automatically delete rows after the
     * files have been successfully moved/renamed.
     *
     * @param deleteRowAfterMove whether or not we want the UI to automatically
     *                           delete rows after the files have been successfully
     *                           moved/renamed.
     */
    public void setDeleteRowAfterMove(boolean deleteRowAfterMove) {
        if (valuesAreDifferent(this.deleteRowAfterMove, deleteRowAfterMove)) {
            this.deleteRowAfterMove = deleteRowAfterMove;

            preferenceChanged(UserPreference.DELETE_ROWS);
        }
    }

    /**
     * Get whether or not we want the UI to automatically delete rows after the
     * files have been successfully moved/renamed.
     *
     * @return true if we want the UI to automatically delete rows after the
     *         files have been successfully moved/renamed.
     */
    public boolean isDeleteRowAfterMove() {
        return deleteRowAfterMove;
    }

    /**
     * Sets whether or not we want "Add Folder" to descend into subdirectories.
     *
     * @param recursivelyAddFolders whether or not we want "Add Folder" to descend
     *                              into subdirectories.
     */
    public void setRecursivelyAddFolders(boolean recursivelyAddFolders) {
        if (
            valuesAreDifferent(
                this.recursivelyAddFolders,
                recursivelyAddFolders
            )
        ) {
            this.recursivelyAddFolders = recursivelyAddFolders;

            preferenceChanged(UserPreference.ADD_SUBDIRS);
        }
    }

    /**
     * Get the status of recursively adding files within a directory
     *
     * @return true if we want "Add Folder" to descend into subdirectories,
     *         false if we want it to just consider the files at the top level of
     *         the folder
     */
    public boolean isRecursivelyAddFolders() {
        return recursivelyAddFolders;
    }

    /**
     * @return an immutable list of strings that indicate that the presence of
     *         that string in a filename means that we should ignore that file
     */
    public List<String> getIgnoreKeywords() {
        return ignoreKeywords;
    }

    /**
     * @return a string containing the list of ignored keywords, separated by commas
     */
    public String getIgnoredKeywordsString() {
        return specifiedIgnoreKeywords;
    }

    /**
     * Turn the "ignore keywords" list into a String. This is only necessary when we
     * are restoring
     * the user preferences from XML. When the keywords are modified by the user via
     * the preferences
     * dialog, we maintain the actual string the user entered.
     *
     */
    private void buildIgnoredKeywordsString() {
        StringBuilder ignoreWords = new StringBuilder();
        String sep = "";
        for (String s : ignoreKeywords) {
            ignoreWords.append(sep);
            ignoreWords.append(s);
            sep = ",";
        }
        specifiedIgnoreKeywords = ignoreWords.toString();
    }

    /**
     * Sets the ignore keywords, given a string
     *
     * @param ignoreWordsString a string which, when parsed, indicate the files
     *                          that should be ignored. To be acceptable as an
     *                          "ignore keyword",
     *                          a string must be at least two characters long.
     */
    public void setIgnoreKeywords(String ignoreWordsString) {
        if (valuesAreDifferent(specifiedIgnoreKeywords, ignoreWordsString)) {
            specifiedIgnoreKeywords = ignoreWordsString;
            List<String> parsed = new ArrayList<>();
            String[] ignoreWords = ignoreWordsString.trim().split(
                IGNORE_WORDS_SPLIT_REGEX
            );
            for (String ignorable : ignoreWords) {
                if (ignorable.isEmpty()) {
                    // "a,,b" or a trailing separator: nothing to add or warn about.
                    continue;
                }
                // Be careful not to allow a one-character "keyword."
                if (ignorable.length() > 1) {
                    // Note: further normalization (e.g., commas-to-pipes for regex, punctuation handling)
                    // is tracked for future work in docs/todo.md.
                    parsed.add(ignorable);
                } else {
                    logger.warning(
                        "keywords to ignore must be at least two characters."
                    );
                    logger.warning("not adding \"" + ignorable + "\"");
                }
            }

            ignoreKeywords = List.copyOf(parsed);
            // Technically, we could end up with an identical array of strings despite the
            // fact that the input was not precisely identical to the previous input. But
            // not worth it to check.
            preferenceChanged(UserPreference.IGNORE_REGEX);
        }
    }

    /**
     * @return the allowed-extensions list exactly as the user entered it
     */
    public String getAllowedExtensionsText() {
        return allowedExtensionsText;
    }

    /**
     * Sets the file extensions accepted when adding files.
     *
     * @param text comma- or space-separated extensions, with or without a
     *             leading dot or "*." (e.g. "mkv, .mp4, *.srt"); empty
     *             means every file is accepted
     */
    public void setAllowedExtensions(String text) {
        String value = (text == null) ? "" : text.trim();
        if (valuesAreDifferent(allowedExtensionsText, value)) {
            allowedExtensionsText = value;
            allowedExtensions = parseExtensionList(value);
            preferenceChanged(UserPreference.ALLOWED_EXTENSIONS);
        }
    }

    /**
     * Whether a file with this name may be added to the table, according to
     * the allowed-extensions list. Matching is case-insensitive. A file with
     * no extension is only accepted when the list is empty.
     *
     * @param filename a file name (or path; only the part after the last dot
     *                 is examined)
     * @return true if the file should be added
     */
    public boolean isExtensionAllowed(String filename) {
        Set<String> allowed = allowedExtensions;
        if (allowed.isEmpty()) {
            return true;
        }
        if (filename == null) {
            return false;
        }
        String ext = StringUtils.getExtension(filename);
        if (ext.length() < 2) {
            return false;
        }
        return allowed.contains(ext.substring(1).toLowerCase(Locale.ROOT));
    }

    /**
     * Normalise a user-entered extension list: split on commas and
     * semicolons (the same separators as the ignore keywords); trim each
     * entry; drop a leading "*" and dots; lower-case. Whitespace is not a
     * separator, so "mkv mp4" is ONE entry (which matches no file); it is
     * kept rather than dropped so a typo narrows the filter instead of
     * silently emptying the list, which would allow every file.
     *
     * @param text the raw list
     * @return an immutable set of bare extensions, e.g. {"mkv", "srt"}
     */
    static Set<String> parseExtensionList(String text) {
        Set<String> result = new LinkedHashSet<>();
        if (text != null) {
            for (String token : text.split("[,;]")) {
                String ext = token.trim().replaceFirst("^\\*?\\.*", "")
                    .toLowerCase(Locale.ROOT);
                if (!ext.isEmpty()) {
                    if (ext.matches(".*\\s.*")) {
                        logger.warning("File type \"" + ext + "\" contains a space;"
                            + " separate file types with commas or semicolons");
                    }
                    result.add(ext);
                }
            }
        }
        return Set.copyOf(result);
    }

    /**
     * Sets the season prefix
     *
     * @param prefix the prefix for subfolders we would create to hold individual
     *               seasons of a show
     */
    public void setSeasonPrefix(String prefix) {
        if (valuesAreDifferent(seasonPrefix, prefix)) {
            seasonPrefix = prefix;

            preferenceChanged(UserPreference.SEASON_PREFIX);
        }
    }

    /**
     * @return the prefix for subfolders we would create to hold individual
     *         seasons of a show
     */
    public String getSeasonPrefix() {
        return seasonPrefix;
    }

    /**
     * Get whether or not we want the season subfolder to be numbered with a
     * leading zero.
     *
     * @return true if we want want the season subfolder to be numbered with
     *         a leading zero
     */
    public boolean isSeasonPrefixLeadingZero() {
        return seasonPrefixLeadingZero;
    }

    /**
     * Sets whether or not we want the season subfolder to be numbered with a
     * leading zero.
     *
     * @param seasonPrefixLeadingZero whether or not we want the season subfolder
     *                                to be numbered with a leading zero
     */
    public void setSeasonPrefixLeadingZero(boolean seasonPrefixLeadingZero) {
        if (
            valuesAreDifferent(
                this.seasonPrefixLeadingZero,
                seasonPrefixLeadingZero
            )
        ) {
            this.seasonPrefixLeadingZero = seasonPrefixLeadingZero;

            preferenceChanged(UserPreference.LEADING_ZERO);
        }
    }

    /**
     * Sets the rename replacement mask
     *
     * @param renameReplacementMask the rename replacement mask
     */
    public void setRenameReplacementString(String renameReplacementMask) {
        if (
            valuesAreDifferent(
                this.renameReplacementMask,
                renameReplacementMask
            )
        ) {
            this.renameReplacementMask = renameReplacementMask;

            preferenceChanged(UserPreference.REPLACEMENT_MASK);
        }
    }

    /**
     * @return the rename replacement mask
     */
    public String getRenameReplacementString() {
        return renameReplacementMask;
    }

    /**
     * @return the checkForUpdates
     */
    public boolean checkForUpdates() {
        return checkForUpdates;
    }

    /**
     * @param checkForUpdates the checkForUpdates to set
     */
    public void setCheckForUpdates(boolean checkForUpdates) {
        if (valuesAreDifferent(this.checkForUpdates, checkForUpdates)) {
            this.checkForUpdates = checkForUpdates;

            preferenceChanged(UserPreference.UPDATE_CHECK);
        }
    }

    /**
     * @return a string displaying attributes of this object
     */
    @Override
    public String toString() {
        // Never add the API keys (tvdbV4ApiKey, tmdbApiKey, omdbApiKey) here.
        return (
            "UserPreferences\n [destDir=" +
            destDir +
            ",\n  seasonPrefix=" +
            seasonPrefix +
            ",\n  moveSelected=" +
            moveSelected +
            ",\n  renameSelected=" +
            renameSelected +
            ",\n  renameReplacementMask=" +
            renameReplacementMask +
            ",\n  episodeDataProvider=" +
            episodeDataProvider +
            ",\n  titleLanguage=" +
            titleLanguage +
            ",\n  checkForUpdates=" +
            checkForUpdates +
            ",\n  preferDvdOrderIfPresent=" +
            preferDvdOrderIfPresent +
            ",\n  alwaysOverwriteDestination=" +
            alwaysOverwriteDestination +
            ",\n  cleanupDuplicateVideoFiles=" +
            cleanupDuplicateVideoFiles +
            ",\n  tagVideoMetadata=" +
            tagVideoMetadata +
            ",\n  mergeSubtitles=" +
            mergeSubtitles +
            ",\n  defaultSubtitleLanguage=" +
            defaultSubtitleLanguage +
            ",\n  deleteSubtitlesAfterMerge=" +
            deleteSubtitlesAfterMerge +
            ",\n  deleteRowAfterMove=" +
            deleteRowAfterMove +
            ",\n  setRecursivelyAddFolders=" +
            recursivelyAddFolders +
            "]"
        );
    }
}
