package org.tvrenamer.controller;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Classifies filenames as movie candidates and extracts a title and year.
 *
 * <p>A file is a movie candidate when it has a movie container extension
 * (.mkv or .mp4) and carries no strong season/episode marker. Weak TV
 * patterns (bare digit runs such as "Show.103") are not treated as markers
 * here; the caller decides how to weigh them (see
 * {@link FilenameParser#parseFilename}).
 *
 * <p>Pure string logic with no I/O, so it is fully unit-testable.
 */
public final class MovieFilenameParser {

    /** Result of parsing a movie filename. */
    public record MovieNameInfo(String title, Integer year, String resolution) {
        public boolean hasYear() {
            return year != null;
        }
    }

    // Unambiguous episode markers. Bare digit runs are deliberately absent:
    // "Solar Drift 2019 1080p" must not be read as season 20, episode 19.
    private static final Pattern STRONG_EPISODE_MARKER = Pattern.compile(
        "(?i)(?:" +
            "(?<![a-z0-9])s\\d{1,3}[ ._-]?e\\d{1,4}" + // S01E02, s01.e02
            "|(?<![a-z0-9])\\d{1,2}x\\d{2,3}(?![0-9])" + // 1x03, [2x07]
            "|season[ ._-]?\\d+[ ._-]?episode[ ._-]?\\d+" + // Season 1 Episode 2
            "|_series_\\d+_-_\\d+" + // Show_Series_1_-_02
            "|(?<![a-z0-9])s\\d{4}(?![0-9])" + // S0102
            "|(?<![0-9])(?:19|20)\\d\\d[.-]\\d\\d[.-]\\d\\d(?![0-9])" + // 2024.03.15 (daily)
            ")"
    );

    // A plausible release year, not glued to other digits and not a resolution.
    private static final Pattern YEAR = Pattern.compile(
        "(?<![0-9])((?:19|20)\\d\\d)(?![0-9pPkK])"
    );

    // A standalone 2-4 digit number. After the year this suggests an episode
    // number ("Show 2019 103") rather than release junk; letters attached
    // (x264, 10bit, 1080p) or decimals (5.1) do not count.
    private static final Pattern BARE_NUMBER = Pattern.compile(
        "(?<![A-Za-z0-9.])\\d{2,4}(?![A-Za-z0-9])"
    );

    private static final Pattern RESOLUTION = Pattern.compile(
        "(?i)(?<![a-z0-9])(\\d{3,4}p|[48]k)(?![a-z0-9])"
    );

    // Release tokens that never occur in real titles. Used to trim a title
    // when no year is present. Intentionally excludes ambiguous words
    // such as "web" or "extended".
    private static final Pattern JUNK_START = Pattern.compile(
        "(?i)(?<![a-z0-9])(?:\\d{3,4}p|[48]k|bluray|blu-ray|brrip|bdrip|webrip|" +
            "web-dl|webdl|hdtv|dvdrip|remux|x264|x265|h\\.?264|h\\.?265|hevc|10bit)" +
            "(?![a-z0-9])"
    );

    private MovieFilenameParser() {
        // utility class
    }

    /**
     * @param filename a bare filename (no directory)
     * @return true if the extension is a supported movie container
     */
    public static boolean hasMovieExtension(String filename) {
        if (filename == null) {
            return false;
        }
        String lower = filename.toLowerCase(Locale.ROOT);
        return lower.endsWith(".mkv") || lower.endsWith(".mp4");
    }

    /**
     * @param name a filename or filename fragment
     * @return true if it contains an unambiguous season/episode marker
     */
    public static boolean hasStrongEpisodeMarker(String name) {
        return name != null && STRONG_EPISODE_MARKER.matcher(name).find();
    }

    /**
     * Parse a movie filename into title, optional year and resolution.
     *
     * @param filename a bare filename, with or without extension
     * @return the parsed info, or null if no usable title could be found
     */
    public static MovieNameInfo parse(String filename) {
        if (filename == null || filename.isBlank()) {
            return null;
        }
        String base = stripExtension(filename.trim());
        String resolution = findResolution(base);

        // Use the last plausible year that has some title text before it.
        // "2049 Solar Drift (2017)" -> 2017; "1917.mkv" alone -> no year.
        Matcher m = YEAR.matcher(base);
        int yearStart = -1;
        int yearEnd = -1;
        String yearText = null;
        while (m.find()) {
            if (cleanTitle(base.substring(0, m.start())).isEmpty()) {
                continue;
            }
            yearStart = m.start();
            yearEnd = m.end();
            yearText = m.group(1);
        }

        if (yearText != null) {
            String title = cleanTitle(base.substring(0, yearStart));
            return new MovieNameInfo(title, Integer.valueOf(yearText), resolution);
        }

        String titlePart = base;
        Matcher junk = JUNK_START.matcher(base);
        if (junk.find()) {
            titlePart = base.substring(0, junk.start());
        }
        String title = cleanTitle(titlePart);
        if (title.isEmpty()) {
            return null;
        }
        return new MovieNameInfo(title, null, resolution);
    }

    /**
     * True if text after the year contains a bare number, which suggests a
     * TV episode number rather than a movie ("Show 2019 103").
     *
     * @param filename a bare filename
     * @return true if a bare number follows the detected year
     */
    public static boolean hasNumberAfterYear(String filename) {
        if (filename == null) {
            return false;
        }
        String base = stripExtension(filename.trim());
        Matcher m = YEAR.matcher(base);
        int lastEnd = -1;
        while (m.find()) {
            if (!cleanTitle(base.substring(0, m.start())).isEmpty()) {
                lastEnd = m.end();
            }
        }
        if (lastEnd < 0) {
            return false;
        }
        return BARE_NUMBER.matcher(base.substring(lastEnd)).find();
    }

    private static String findResolution(String base) {
        Matcher m = RESOLUTION.matcher(base);
        String found = "";
        while (m.find()) {
            found = m.group(1);
        }
        return found;
    }

    private static String stripExtension(String name) {
        int dot = name.lastIndexOf('.');
        if (dot > 0 && name.length() - dot <= 5) {
            String ext = name.substring(dot + 1);
            if (ext.chars().allMatch(Character::isLetterOrDigit) &&
                ext.chars().anyMatch(Character::isLetter)) {
                return name.substring(0, dot);
            }
        }
        return name;
    }

    /**
     * Turn a raw filename fragment into a display title. Dot- and
     * underscore-separated names become spaced; names that already use
     * spaces keep their dots ("Mr. Westmark").
     */
    static String cleanTitle(String raw) {
        if (raw == null) {
            return "";
        }
        String s = raw;
        if (s.indexOf(' ') < 0) {
            s = s.replace('.', ' ');
        }
        s = s.replace('_', ' ');
        s = s.replaceAll("\\s+", " ").trim();
        // Drop trailing separators/brackets left from "Title (2019)" or "Title - 2019".
        s = s.replaceAll("[\\s(\\[{\\-.,]+$", "");
        s = s.replaceAll("^[\\s)\\]}\\-.,]+", "");
        return s.trim();
    }
}
