package org.tvrenamer.model;

import java.util.List;
import org.tvrenamer.controller.util.StringUtils;

/**
 * Builds a movie's new file basename from the user's movie mask.
 *
 * <p>Tokens: {@code %T} title, {@code %Y} year, {@code %D} director (the
 * first one listed), {@code %r} resolution. When a value is unknown, its
 * token is removed along with any brackets left empty around it ("Title ()"
 * becomes "Title") and any " - " separator left dangling.
 */
public final class MovieReplacementFormatter {

    public static final String TITLE_TOKEN = "%T";
    public static final String YEAR_TOKEN = "%Y";
    public static final String RESOLUTION_TOKEN = "%r";
    public static final String DIRECTOR_TOKEN = "%D";

    private MovieReplacementFormatter() {}

    /**
     * Single left-to-right pass over the mask, so a token that appears inside
     * a substituted value (a title containing "%D") is never expanded again.
     */
    private static String substitute(
        String mask, String title, String year, String director, String res
    ) {
        StringBuilder out = new StringBuilder(mask.length() + 32);
        int i = 0;
        while (i < mask.length()) {
            if (mask.startsWith(TITLE_TOKEN, i)) {
                out.append(title);
                i += TITLE_TOKEN.length();
            } else if (mask.startsWith(YEAR_TOKEN, i)) {
                out.append(year);
                i += YEAR_TOKEN.length();
            } else if (mask.startsWith(DIRECTOR_TOKEN, i)) {
                out.append(director);
                i += DIRECTOR_TOKEN.length();
            } else if (mask.startsWith(RESOLUTION_TOKEN, i)) {
                out.append(res);
                i += RESOLUTION_TOKEN.length();
            } else {
                out.append(mask.charAt(i));
                i++;
            }
        }
        return out.toString();
    }

    /**
     * @param mask the movie rename mask, e.g. "%T (%Y)"
     * @param movie the matched movie
     * @param resolution filename resolution such as "1080p", or ""
     * @return a filename-safe basename (no extension)
     */
    public static String format(String mask, Movie movie, String resolution) {
        return format(mask, movie, resolution, "");
    }

    /**
     * @param mask the movie rename mask, e.g. "%T (%Y)"
     * @param movie the matched movie
     * @param resolution filename resolution such as "1080p", or ""
     * @param edition a Plex edition such as "Director's Cut", or "" for none.
     *     Appended as {@code " {edition-Director's Cut}"}.
     * @return a filename-safe basename (no extension)
     */
    public static String format(String mask, Movie movie, String resolution, String edition) {
        String year = (movie.year() == null) ? "" : String.valueOf(movie.year());
        String res = (resolution == null) ? "" : resolution;
        List<String> directors = movie.directors();
        String director = (directors == null || directors.isEmpty() || directors.get(0) == null)
            ? "" : directors.get(0);
        String s = substitute(mask, movie.title(), year, director, res);
        // Tidy up after empty tokens: "()" / "[]" / "{}", separators left
        // doubled or dangling ("A - - B", "- A"), and doubled spaces.
        s = s.replaceAll("\\(\\s*\\)|\\[\\s*]|\\{\\s*}", "")
             .replaceAll("\\s+-(\\s+-)+\\s+", " - ")
             .replaceAll("^[\\s-]+|[\\s-]+$", "")
             .replaceAll("\\s{2,}", " ")
             .trim();
        if (s.isEmpty()) {
            s = movie.title();
        }
        if (edition != null && !edition.isBlank()) {
            s = s + " {edition-" + edition.trim() + "}";
        }
        // Titles may contain ':' '?' '/' etc. (replaced), and the whole name is
        // a single path component (hardened against "..", reserved names).
        return StringUtils.sanitisePathComponent(StringUtils.sanitiseTitle(s));
    }
}
