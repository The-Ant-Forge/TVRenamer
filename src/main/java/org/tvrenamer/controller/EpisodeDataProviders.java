package org.tvrenamer.controller;

import org.tvrenamer.model.EpisodeDataProviderType;
import org.tvrenamer.model.UserPreferences;

/** Returns the active EpisodeDataProvider based on the user preference. */
public final class EpisodeDataProviders {

    private static final EpisodeDataProvider TVMAZE = new TvMazeProvider();
    private static final EpisodeDataProvider V4 = new TheTVDBv4Provider();

    /** Test seam: when set, returned in place of the real providers. */
    private static volatile EpisodeDataProvider testOverride = null;

    private EpisodeDataProviders() {}

    public static EpisodeDataProvider current() {
        return forType(UserPreferences.getInstance().getEpisodeDataProvider());
    }

    /**
     * @param type a provider type
     * @return the provider for that type (TVMaze for null)
     */
    public static EpisodeDataProvider forType(EpisodeDataProviderType type) {
        EpisodeDataProvider override = testOverride;
        if (override != null) {
            return override;
        }
        return (type == EpisodeDataProviderType.TVDB_V4) ? V4 : TVMAZE;
    }

    /**
     * Test seam: make {@link #current} return the given provider, so lookups
     * can be exercised without the network. Pass null to restore the real
     * providers.
     *
     * @param provider the provider to use, or null
     */
    public static void setProviderForTesting(EpisodeDataProvider provider) {
        testOverride = provider;
    }
}
