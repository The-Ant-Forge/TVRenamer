package org.tvrenamer.controller.metadata;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.tvrenamer.controller.util.ProcessRunner;

/**
 * Tests for the ffmpeg fallback command line built by {@link Mp4MetadataTagger}.
 */
public class Mp4MetadataTaggerTest {

    @AfterEach
    void resetDetection() {
        Mp4MetadataTagger.resetDetectionForTesting();
    }

    /** Create a file of the given length (sparse where supported, so fast). */
    private static Path sizedFile(Path dir, String name, long length) throws IOException {
        Path file = dir.resolve(name);
        try (RandomAccessFile raf = new RandomAccessFile(file.toFile(), "rw")) {
            raf.setLength(length);
        }
        return file;
    }

    // ---------- Round-5 #18: size-scaled episode timeout ----------

    @Test
    @DisplayName("episode tagging timeout scales with file size like the subtitle remux")
    void episodeTimeoutScalesWithSize(@TempDir Path dir) throws IOException {
        assertEquals(30, Mp4MetadataTagger.episodeTimeoutSeconds(
            sizedFile(dir, "empty.mp4", 0)));
        assertEquals(180, Mp4MetadataTagger.episodeTimeoutSeconds(
            sizedFile(dir, "mid.mp4", 150_000_000L)));
        assertEquals(600, Mp4MetadataTagger.episodeTimeoutSeconds(
            sizedFile(dir, "big.mp4", 3_000_000_000L)),
            "large episodes get the movie timeout");
        assertEquals(600, Mp4MetadataTagger.episodeTimeoutSeconds(dir.resolve("missing.mp4")),
            "unknown size falls back to the generous movie timeout");
    }

    @Test
    @DisplayName("AtomicParsley and ffmpeg episode runs both use the scaled timeout")
    void episodeTaggingPassesScaledTimeout(@TempDir Path dir) throws IOException {
        Path video = sizedFile(dir, "Solar Drift 1x01 Pilot.mp4", 150_000_000L);
        List<Integer> timeouts = new ArrayList<>();
        Mp4MetadataTagger tagger = new Mp4MetadataTagger((cmd, timeout) -> {
            timeouts.add(timeout);
            return new ProcessRunner.Result(false, 1, "simulated failure");
        });

        Mp4MetadataTagger.setToolPathForTesting("AtomicParsley");
        assertFalse(tagger.tagWithAtomicParsley(video, "Solar Drift", 1, 1, "Pilot",
            "Solar Drift 1x01 Pilot", "2020-01-01"));
        Mp4MetadataTagger.setFfmpegPathForTesting("ffmpeg");
        assertFalse(tagger.tagWithFfmpeg(video, "Solar Drift", 1, 1, "Pilot",
            "Solar Drift 1x01 Pilot", "2020-01-01"));

        assertEquals(List.of(180, 180), timeouts);
    }

    @Test
    @DisplayName("ffmpeg fallback maps every input stream so merged subtitle tracks survive tagging")
    void ffmpegCommandMapsAllStreams() {
        List<String> cmd = Mp4MetadataTagger.buildFfmpegCommand(
            "ffmpeg",
            Path.of("Solar Drift 1x01 Pilot.mp4"),
            Path.of(".tvr-tag-1.mp4"),
            "Solar Drift", 1, 1, "Pilot", "Solar Drift 1x01 Pilot", "2020-01-01");

        // Without "-map 0", ffmpeg's default stream selection keeps one video
        // and one audio stream and silently drops subtitle tracks that the
        // MP4Box merge just added.
        int input = cmd.indexOf("-i");
        int map = cmd.indexOf("-map");
        assertTrue(map > input, "expected -map after -i: " + cmd);
        assertEquals("0", cmd.get(map + 1));
        assertEquals(".tvr-tag-1.mp4", cmd.get(cmd.size() - 1));
    }

    // ---------- Round-5 #19: ffmpeg remux goes through the integrity gate ----------

    /** A fake ffmpeg that writes the given bytes to its output (the last argument). */
    private static Mp4MetadataTagger fakeFfmpegWriting(byte[] output) {
        return new Mp4MetadataTagger((cmd, timeout) -> {
            try {
                Files.write(Path.of(cmd.get(cmd.size() - 1)), output);
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
            return new ProcessRunner.Result(true, 0, "");
        });
    }

    private static long tempFilesIn(Path dir) throws IOException {
        try (var files = Files.list(dir)) {
            return files.filter(f -> f.getFileName().toString().startsWith(".tvr-tag-")).count();
        }
    }

    @Test
    @DisplayName("truncated ffmpeg episode output never replaces the original")
    void truncatedEpisodeRemuxKeepsOriginal(@TempDir Path dir) throws IOException {
        byte[] original = new byte[1000];
        Path video = Files.write(dir.resolve("Solar Drift 1x01 Pilot.mp4"), original);
        Mp4MetadataTagger.setFfmpegPathForTesting("ffmpeg");

        // Exit 0 but only 10% of the size: the gate must reject it.
        Mp4MetadataTagger tagger = fakeFfmpegWriting(new byte[100]);
        assertFalse(tagger.tagWithFfmpeg(video, "Solar Drift", 1, 1, "Pilot",
            "Solar Drift 1x01 Pilot", "2020-01-01"));

        assertEquals(1000, Files.size(video), "original must be untouched");
        assertEquals(0, tempFilesIn(dir), "rejected temp is cleaned up");
    }

    @Test
    @DisplayName("intact ffmpeg episode output is swapped in")
    void intactEpisodeRemuxReplacesOriginal(@TempDir Path dir) throws IOException {
        Path video = Files.write(dir.resolve("Solar Drift 1x01 Pilot.mp4"), new byte[1000]);
        Mp4MetadataTagger.setFfmpegPathForTesting("ffmpeg");

        byte[] tagged = new byte[1010];
        tagged[0] = 42;
        Mp4MetadataTagger tagger = fakeFfmpegWriting(tagged);
        assertTrue(tagger.tagWithFfmpeg(video, "Solar Drift", 1, 1, "Pilot",
            "Solar Drift 1x01 Pilot", "2020-01-01"));

        assertArrayEquals(tagged, Files.readAllBytes(video));
        assertEquals(0, tempFilesIn(dir));
    }

    @Test
    @DisplayName("truncated ffmpeg movie output never replaces the original")
    void truncatedMovieRemuxKeepsOriginal(@TempDir Path dir) throws IOException {
        Path video = Files.write(dir.resolve("Solar.Drift.2019.mp4"), new byte[1000]);
        Mp4MetadataTagger.setFfmpegPathForTesting("ffmpeg");

        Mp4MetadataTagger tagger = fakeFfmpegWriting(new byte[0]);
        assertFalse(tagger.tagMovie(video, MovieTaggingTest.MOVIE));

        assertEquals(1000, Files.size(video), "original must be untouched");
        assertEquals(0, tempFilesIn(dir));
    }

    @Test
    @DisplayName("the gate rejects a missing remux output")
    void swapInRemuxRejectsMissingOutput(@TempDir Path dir) throws IOException {
        Path video = Files.write(dir.resolve("a.mp4"), new byte[10]);
        assertFalse(Mp4MetadataTagger.swapInRemux(dir.resolve("gone.mp4"), video));
        assertEquals(10, Files.size(video));
    }
}
