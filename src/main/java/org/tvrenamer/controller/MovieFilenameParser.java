package org.tvrenamer.controller;

import java.util.ArrayList;
import java.util.List;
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

    /**
     * Result of parsing a movie filename.
     *
     * @param title the cleaned title
     * @param year the release year, or null
     * @param resolution a resolution token such as "1080p", or ""
     * @param taggedEdition the value of an existing Plex edition tag
     *     ({@code {edition-X}}, also read from common misspellings), or "".
     *     Always kept on rename.
     * @param detectedEdition editions found as release keywords (e.g.
     *     "Directors.Cut"), normalised and in a fixed order, or "". Only used
     *     when the Plex editions option is on; empty when a tag was found.
     */
    public record MovieNameInfo(String title, Integer year, String resolution,
                                String taggedEdition, String detectedEdition) {
        public boolean hasYear() {
            return year != null;
        }
    }

    /** A known edition: its Plex display name and how it is spelled in filenames. */
    private record EditionKeyword(String name, Pattern pattern) {}

    // Edition keywords in output order. The order follows the existing
    // hand-tagged library: "Criterion, Remastered", "Unrated, Extended",
    // "Ultimate, Uncut", "Extended, IMAX", with Remastered always last.
    private static final String[][] EDITION_SPELLINGS = {
        { "Criterion", "criterion" },
        { "Director's Cut", "director(?:'?s|\\.s)?[ ._-]?cut" },
        { "Unrated", "unrated" },
        { "Ultimate", "ultimate" },
        { "Uncut", "uncut" },
        { "Extended", "extended" },
        { "IMAX", "imax" },
        { "Special Edition", "special[ ._-]?edition" },
        { "Colorized", "colou?ri[sz]ed" },
        { "Remastered", "remaster(?:ed)?" },
    };

    private static final List<EditionKeyword> EDITION_KEYWORDS;

    // Any single edition keyword as a whole word.
    private static final String ANY_EDITION_KEYWORD;

    static {
        List<EditionKeyword> list = new ArrayList<>();
        StringBuilder any = new StringBuilder();
        for (String[] e : EDITION_SPELLINGS) {
            list.add(new EditionKeyword(e[0], Pattern.compile(
                "(?<![a-z0-9])(?:" + e[1] + ")(?![a-z0-9])", Pattern.CASE_INSENSITIVE)));
            any.append(any.length() == 0 ? "" : "|").append(e[1]);
        }
        EDITION_KEYWORDS = List.copyOf(list);
        ANY_EDITION_KEYWORD = "(?<![a-z0-9])(?:" + any + ")(?![a-z0-9])";
    }

    // An existing Plex edition tag, read leniently so that common mistakes are
    // repaired on rename: {edition-X}, {editon-X}, {edtion-X}, {edtition-X},
    // [edition-X}, {edition-X).
    private static final Pattern EDITION_TAG = Pattern.compile(
        "[{\\[(]\\s*ed[a-z]{2,6}n\\s*-\\s*([^{}\\[\\]()]*?)\\s*[}\\])]",
        Pattern.CASE_INSENSITIVE
    );

    // A tag that lost its opening: "Title (1970) Remastered}". Only accepted
    // when everything before the brace is known edition keywords.
    private static final Pattern STRAY_EDITION_CLOSE = Pattern.compile(
        "(" + ANY_EDITION_KEYWORD + "(?:\\s*,\\s*" + ANY_EDITION_KEYWORD + ")*)\\s*}",
        Pattern.CASE_INSENSITIVE
    );

    // A run of edition keywords at the very end of a title with no year:
    // "Solar.Drift.Directors.Cut" -> the run starts at ".Directors".
    private static final Pattern TRAILING_EDITION_KEYWORDS = Pattern.compile(
        "(?:[\\s._,\\-]*" + ANY_EDITION_KEYWORD + ")+[\\s._,\\-]*$",
        Pattern.CASE_INSENSITIVE
    );

    /** A filename with any edition tag removed, and that tag's value. */
    private record WithoutTag(String base, String taggedEdition) {}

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
    // number ("Show 2019 103") rather than release junk. Letters attached
    // (x264, 10bit, 1080p), decimals (5.1, 23.976) and numbers followed by a
    // unit, with or without a separator ("60 FPS", "10 bit", "10-bit", "6 ch"),
    // do not count.
    private static final Pattern BARE_NUMBER = Pattern.compile(
        "(?<![A-Za-z0-9.,])\\d{2,4}" +
            "(?![A-Za-z0-9]|[.,]\\d|[\\s._-]*(?i:fps|bits?|ch)(?![A-Za-z0-9]))"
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
        WithoutTag stripped = removeEditionTag(stripExtension(filename.trim()));
        String base = stripped.base();
        String tagged = stripped.taggedEdition();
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
            // Edition keywords only count after the year, so a title such as
            // "Westmark Bigger Longer Uncut (2011)" keeps its last word.
            String title = cleanTitle(base.substring(0, yearStart));
            String detected = tagged.isEmpty() ? detectEditions(base.substring(yearEnd)) : "";
            return new MovieNameInfo(title, Integer.valueOf(yearText), resolution,
                tagged, detected);
        }

        String titlePart = base;
        Matcher junk = JUNK_START.matcher(base);
        if (junk.find()) {
            titlePart = base.substring(0, junk.start());
        }
        // No year: move a trailing run of edition keywords out of the title
        // ("Solar.Drift.Directors.Cut" searches for "Solar Drift"), unless that
        // would leave no title at all.
        Matcher trailing = TRAILING_EDITION_KEYWORDS.matcher(titlePart);
        if (trailing.find() && !cleanTitle(titlePart.substring(0, trailing.start())).isEmpty()) {
            titlePart = titlePart.substring(0, trailing.start());
        }
        String title = cleanTitle(titlePart);
        if (title.isEmpty()) {
            return null;
        }
        String detected = tagged.isEmpty() ? detectEditions(base.substring(titlePart.length())) : "";
        return new MovieNameInfo(title, null, resolution, tagged, detected);
    }

    /**
     * Find an existing edition tag, including common misspellings, and return
     * the name without it.
     */
    private static WithoutTag removeEditionTag(String base) {
        Matcher tag = EDITION_TAG.matcher(base);
        if (tag.find()) {
            String value = tag.group(1).replaceAll("\\s+", " ").trim();
            return new WithoutTag(cut(base, tag.start(), tag.end()), value);
        }
        Matcher stray = STRAY_EDITION_CLOSE.matcher(base);
        if (stray.find()) {
            return new WithoutTag(cut(base, stray.start(), stray.end()),
                detectEditions(stray.group(1)));
        }
        return new WithoutTag(base, "");
    }

    private static String cut(String s, int start, int end) {
        return s.substring(0, start) + " " + s.substring(end);
    }

    /**
     * @param text release text such as ".Directors.Cut.Remastered.1080p"
     * @return the edition names found, normalised, in a fixed order and joined
     *     with ", " (e.g. "Director's Cut, Remastered"), or ""
     */
    static String detectEditions(String text) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        StringBuilder out = new StringBuilder();
        for (EditionKeyword k : EDITION_KEYWORDS) {
            if (k.pattern().matcher(text).find()) {
                out.append(out.length() == 0 ? "" : ", ").append(k.name());
            }
        }
        return out.toString();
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
        // An edition tag's text ("{edition-25 Years}") is not an episode number.
        String base = removeEditionTag(stripExtension(filename.trim())).base();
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
