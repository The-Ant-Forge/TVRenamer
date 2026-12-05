package org.tvrenamer.model;

import static org.junit.jupiter.api.Assertions.*;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.tvrenamer.controller.EpisodeDataProvider;
import org.tvrenamer.controller.ShowInformationListener;
import org.tvrenamer.controller.TheTVDBv4Provider;
import org.tvrenamer.controller.TvMazeProvider;
import org.tvrenamer.controller.TvdbProviders;

/**
 * A search that finishes after a provider switch must not hand the old
 * provider's id to the new provider (Code Review Round 5 #16).
 */
public class ProviderSwitchRaceTest {

    private final UserPreferences prefs = UserPreferences.getInstance();

    @AfterEach
    void restore() {
        TvdbProviders.setProviderForTesting(null);
        prefs.setEpisodeDataProvider(EpisodeDataProviderType.TVMAZE);
    }

    @Test
    void seriesKeepsTheProviderItWasCreatedFor() {
        prefs.setEpisodeDataProvider(EpisodeDataProviderType.TVMAZE);
        Series s = Series.createSeries(990851, "Harbor Lights Race");
        prefs.setEpisodeDataProvider(EpisodeDataProviderType.TVDB_V4);
        assertEquals(EpisodeDataProviderType.TVMAZE, s.getProvider(),
            "listings must come from the provider the id belongs to");
        assertEquals(EpisodeDataProviderType.TVDB_V4,
            Series.createSeries(990852, "Harbor Lights Later").getProvider());
    }

    @Test
    void providerForTypeIgnoresTheCurrentPreference() {
        prefs.setEpisodeDataProvider(EpisodeDataProviderType.TVMAZE);
        assertInstanceOf(TheTVDBv4Provider.class,
            TvdbProviders.forType(EpisodeDataProviderType.TVDB_V4));
        assertInstanceOf(TvMazeProvider.class,
            TvdbProviders.forType(EpisodeDataProviderType.TVMAZE));
    }

    @Test
    void searchFinishingAfterASwitchIsRepeatedWithTheNewProvider() throws Exception {
        prefs.setEpisodeDataProvider(EpisodeDataProviderType.TVMAZE);
        String name = "Harbor Lights Switch";
        AtomicInteger searches = new AtomicInteger();
        TvdbProviders.setProviderForTesting(new EpisodeDataProvider() {
            @Override
            public void getShowOptions(ShowName showName) {
                showName.clearShowOptions();
                if (searches.incrementAndGet() == 1) {
                    // The user switches provider while the first search runs.
                    prefs.setEpisodeDataProvider(EpisodeDataProviderType.TVDB_V4);
                    showName.addShowOption("990861", name);
                } else {
                    showName.addShowOption("990862", name);
                }
            }

            @Override
            public void getSeriesListing(Series series) {
                throw new UnsupportedOperationException();
            }

            @Override
            public boolean addShowOptionById(ShowName showName, int seriesId) {
                return false;
            }
        });

        CountDownLatch done = new CountDownLatch(1);
        AtomicReference<Show> resolved = new AtomicReference<>();
        ShowStore.mapStringToShow(name, new ShowInformationListener() {
            @Override
            public void downloadSucceeded(Show show) {
                resolved.set(show);
                done.countDown();
            }

            @Override
            public void downloadFailed(FailedShow failedShow) {
                done.countDown();
            }

            @Override
            public void apiHasBeenDeprecated() {
                done.countDown();
            }
        });
        assertTrue(done.await(10, TimeUnit.SECONDS));
        assertEquals(2, searches.get());
        Series series = assertInstanceOf(Series.class, resolved.get());
        assertEquals(990862, series.getId(), "the new provider's id, not the stale one");
        assertEquals(EpisodeDataProviderType.TVDB_V4, series.getProvider());
        assertNull(Series.getExistingSeries("990861"), "the stale id was never registered");
    }
}
