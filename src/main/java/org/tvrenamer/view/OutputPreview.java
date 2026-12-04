package org.tvrenamer.view;

import java.io.File;
import org.tvrenamer.controller.util.StringUtils;

/**
 * Builds the "Result" lines on the Preferences dialog's Rename &amp; Move tab:
 * the full path a sample file would end up at, given the settings currently
 * typed into the dialog (not yet saved).
 *
 * <p>The folder rules mirror {@code FileEpisode.getMoveToDirectory()}: TV goes
 * into a show folder, then a season folder when a season prefix is set; movies
 * go flat into the movie folder, or the TV folder when that is blank. With
 * moving off, files stay where they are.
 */
final class OutputPreview {

    /** Stands in for the folder a file is already in. */
    static final String CURRENT_FOLDER = "(current folder)";

    private OutputPreview() { }

    /**
     * @param fileName     the (already formatted) file name, with extension
     * @param move         whether moving is enabled
     * @param tvDir        the TV directory field as typed
     * @param showDir      the show's folder name
     * @param seasonPrefix the season prefix, unquoted; blank for no season folder
     * @param leadingZero  whether the season number is padded to two digits
     * @param season       the season number
     */
    static String tvPath(String fileName, boolean move, String tvDir, String showDir,
                         String seasonPrefix, boolean leadingZero, int season) {
        if (!move || isBlank(tvDir)) {
            return join(CURRENT_FOLDER, fileName);
        }
        String path = join(trimSeparators(tvDir), StringUtils.sanitisePathComponent(showDir));
        if (!isBlank(seasonPrefix)) {
            String number = leadingZero
                ? StringUtils.zeroPadTwoDigits(season)
                : String.valueOf(season);
            path = join(path, StringUtils.sanitisePathComponent(seasonPrefix + number));
        }
        return join(path, fileName);
    }

    /**
     * @param fileName the (already formatted) file name, with extension
     * @param move     whether moving is enabled
     * @param movieDir the movie directory field as typed; blank means the TV one
     * @param tvDir    the TV directory field as typed
     */
    static String moviePath(String fileName, boolean move, String movieDir, String tvDir) {
        if (!move) {
            return join(CURRENT_FOLDER, fileName);
        }
        String dir = isBlank(movieDir) ? tvDir : movieDir;
        if (isBlank(dir)) {
            return join(CURRENT_FOLDER, fileName);
        }
        return join(trimSeparators(dir), fileName);
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }

    private static String join(String dir, String name) {
        return dir + File.separator + name;
    }

    private static String trimSeparators(String dir) {
        String d = dir.trim();
        while (d.length() > 1 && (d.endsWith("\\") || d.endsWith("/"))) {
            d = d.substring(0, d.length() - 1);
        }
        return d;
    }
}
