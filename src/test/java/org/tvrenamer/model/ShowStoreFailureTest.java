package org.tvrenamer.model;

import static org.junit.jupiter.api.Assertions.*;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.tvrenamer.controller.EpisodeDataProvider;
import org.tvrenamer.controller.ShowInformationListener;
import org.tvrenamer.controller.TvdbProviders;

/** A show lookup must always end by notifying its listeners. */
public class ShowStoreFailureTest {

    @AfterEach
    void restoreProvider() {
        TvdbProviders.setProviderForTesting(null);
    }

    /** Listener that records the outcome and releases a latch. */
    private static final class Outcome implements ShowInformationListener {
        final CountDownLatch done = new CountDownLatch(1);
        final AtomicReference<Object> result = new AtomicReference<>();

        @Override
        public void downloadSucceeded(Show show) {
            result.set(show);
            done.countDown();
        }

        @Override
        public void downloadFailed(FailedShow failedShow) {
            result.set(failedShow);
            done.countDown();
        }

        @Override
        public void apiHasBeenDeprecated() {
            result.set("deprecated");
            done.countDown();
        }
    }

    private static EpisodeDataProvider searchThrowing(RuntimeException e) {
        return new EpisodeDataProvider() {
            @Override
            public void getShowOptions(ShowName showName) {
                throw e;
            }

            @Override
            public void getSeriesListing(Series series) {
                throw new UnsupportedOperationException();
            }

            @Override
            public boolean addShowOptionById(ShowName showName, int seriesId) {
                return false;
            }
        };
    }

    @Test
    public void runtimeExceptionInSearchNotifiesListenersWithFailure() throws Exception {
        TvdbProviders.setProviderForTesting(
            searchThrowing(new IllegalStateException("unexpected body")));
        String name = "Lantern Hollow Runtime Failure";

        Outcome first = new Outcome();
        ShowStore.mapStringToShow(name, first);
        assertTrue(first.done.await(10, TimeUnit.SECONDS),
            "listener must be notified, not left waiting forever");
        assertInstanceOf(FailedShow.class, first.result.get());

        // The query string is not stuck: a later file with the same name gets
        // an answer too.
        Outcome second = new Outcome();
        ShowStore.mapStringToShow(name, second);
        assertTrue(second.done.await(10, TimeUnit.SECONDS));
        assertInstanceOf(FailedShow.class, second.result.get());
    }
}
