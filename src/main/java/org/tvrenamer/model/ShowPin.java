package org.tvrenamer.model;

import java.util.Locale;

/**
 * Stored form of a show pin (a disambiguation override): the provider's
 * series id prefixed with the provider it belongs to, e.g. {@code tvmaze:123}
 * or {@code tvdb:123}. TVMaze and TheTVDB ids are separate number spaces, so
 * a pin is only ever applied under the provider it was made with.
 *
 * <p>Pins saved before the prefix existed are bare numbers; they predate
 * TVMaze support, so on load they are read as TheTVDB pins.
 */
public final class ShowPin {

    static final String TVMAZE_PREFIX = "tvmaze:";
    static final String TVDB_PREFIX = "tvdb:";

    private ShowPin() {}

    /** @return the stored prefix for the provider, including the colon */
    static String prefixFor(EpisodeDataProviderType provider) {
        return (provider == EpisodeDataProviderType.TVDB_V4) ? TVDB_PREFIX : TVMAZE_PREFIX;
    }

    /**
     * @param provider the provider the id belongs to
     * @param seriesId the provider's series id
     * @return the stored form, e.g. {@code tvmaze:123}
     */
    public static String format(EpisodeDataProviderType provider, String seriesId) {
        return prefixFor(provider) + seriesId.trim();
    }

    /** @return true if the value names its provider */
    static boolean hasPrefix(String value) {
        String v = value.trim().toLowerCase(Locale.ROOT);
        return v.startsWith(TVMAZE_PREFIX) || v.startsWith(TVDB_PREFIX);
    }

    /**
     * Read a pin from a preferences file: a bare legacy value is a TheTVDB id.
     *
     * @param stored the value as stored; may be null
     * @return the prefixed value, or the input if null, blank or already prefixed
     */
    public static String migrateLegacy(String stored) {
        if (stored == null || stored.isBlank() || hasPrefix(stored)) {
            return stored;
        }
        return format(EpisodeDataProviderType.TVDB_V4, stored);
    }

    /**
     * Normalize a pin entered for the given provider (the Matching tab, the
     * show chooser): a bare id belongs to that provider.
     *
     * @param value the value entered; may be null
     * @param provider the provider active when it was entered
     * @return the prefixed value, or the input if null, blank or already prefixed
     */
    public static String forProvider(String value, EpisodeDataProviderType provider) {
        if (value == null || value.isBlank() || hasPrefix(value)) {
            return value;
        }
        return format(provider, value);
    }

    /**
     * The series id a pin gives under the given provider.
     *
     * @param stored the stored pin; may be null
     * @param provider the active provider
     * @return the bare series id, or null if there is no pin or it belongs to
     *     another provider
     */
    public static String idFor(String stored, EpisodeDataProviderType provider) {
        if (stored == null || stored.isBlank()) {
            return null;
        }
        String v = stored.trim();
        if (!hasPrefix(v)) {
            // Not expected once loaded or normalized; a bare id means "this provider".
            return v;
        }
        String prefix = prefixFor(provider);
        if (!v.toLowerCase(Locale.ROOT).startsWith(prefix)) {
            return null;
        }
        String id = v.substring(prefix.length()).trim();
        return id.isEmpty() ? null : id;
    }
}
