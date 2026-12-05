package org.tvrenamer.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.tvrenamer.controller.AddEpisodeListener;

/**
 * Adding files walks and parses on a worker thread and publishes the new
 * episodes in batches, so the UI thread never blocks (Review R5 #26).
 */
public class EpisodeDbAddTest {

    private static final class Collector implements AddEpisodeListener {
        final Set<String> paths = ConcurrentHashMap.newKeySet();
        final Set<Thread> threads = ConcurrentHashMap.newKeySet();
        final AtomicInteger batches = new AtomicInteger();
        final CountDownLatch done;

        Collector(int expected) {
            done = new CountDownLatch(expected);
        }

        @Override
        public void addEpisodes(Queue<FileEpisode> episodes) {
            threads.add(Thread.currentThread());
            batches.incrementAndGet();
            for (FileEpisode ep : episodes) {
                paths.add(ep.getFilepath());
                done.countDown();
            }
        }

        @Override
        public void refreshDestinations() {
        }
    }

    @Test
    @DisplayName("Files are added off the calling thread, in batches, without duplicates")
    void addsOnWorkerInBatches(@TempDir Path dir) throws Exception {
        int total = EpisodeDb.PUBLISH_BATCH_SIZE + 20;
        List<String> files = new ArrayList<>();
        for (int i = 1; i <= total; i++) {
            Path f = dir.resolve(String.format("Solar.Drift.S01E%03d.mkv", i));
            Files.writeString(f, "x");
            files.add(f.toString());
        }

        EpisodeDb db = new EpisodeDb();
        Collector collector = new Collector(total);
        db.subscribe(collector);

        db.addArrayOfStringsToQueue(files.toArray(new String[0]));
        assertTrue(collector.done.await(30, TimeUnit.SECONDS), "all files published");

        assertEquals(total, collector.paths.size());
        assertTrue(collector.batches.get() >= 2, "a large add is published in batches");
        assertEquals(1, collector.threads.size());
        assertNotEquals(Thread.currentThread(), collector.threads.iterator().next());

        // Adding the same files again publishes nothing new.
        Collector again = new Collector(1);
        db.subscribe(again);
        db.addArrayOfStringsToQueue(files.subList(0, 3).toArray(new String[0]));
        // A marker file queued after them proves the earlier request finished.
        Path marker = dir.resolve("Solar.Drift.S02E01.mkv");
        Files.writeString(marker, "x");
        db.addArrayOfStringsToQueue(new String[] { marker.toString() });
        assertTrue(again.done.await(30, TimeUnit.SECONDS));
        assertEquals(Set.of(marker.toAbsolutePath().normalize().toString()), again.paths);
    }
}
