package org.tvrenamer.controller.metadata;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.tvrenamer.controller.util.ProcessRunner;
import org.tvrenamer.model.EpisodeInfo;
import org.tvrenamer.model.FileEpisode;
import org.tvrenamer.model.Series;

/**
 * The title tags (MKV segment title, MP4 title) must carry the file's NEW
 * name.  Tagging runs on the source file before the rename, so a title read
 * from the path being tagged would be the old, pre-rename name.
 */
public class EpisodeTitleTagTest {

    // Unique ids for the shared static Series cache; see the note in
    // FileEpisodeResolvedShowTest for ranges other classes use.  640001+.
    private static final AtomicInteger SERIES_ID = new AtomicInteger(640001);

    private static final String OLD_NAME = "Solar.Drift.S01E01.1080p.sample.mkv";
    private static final String NEW_NAME = "Solar Drift S01E01 Opening Night.mkv";

    @AfterEach
    void resetDetection() {
        MkvMetadataTagger.resetDetectionForTesting();
        Mp4MetadataTagger.resetDetectionForTesting();
    }

    /** A file episode fully matched to S01E01 of a fictional show. */
    private static FileEpisode resolvedEpisode(Path file) {
        FileEpisode ep = new FileEpisode(file);
        ep.setParsed();
        ep.setExtractedFilenameShow("solar drift");
        ep.setFilenameShow("solar drift");
        ep.setEpisodePlacement("1", "1");
        Series series = Series.createSeries(SERIES_ID.getAndIncrement(), "Solar Drift");
        series.addEpisodeInfos(new EpisodeInfo[] {
            new EpisodeInfo.Builder()
                .episodeId(String.valueOf(SERIES_ID.getAndIncrement()))
                .seasonNumber("1")
                .episodeNumber("1")
                .episodeName("Opening Night")
                .firstAired("2026-01-05")
                .build()
        });
        ep.setEpisodeShow(series);
        ep.listingsComplete();
        assertNotNull(ep.getActualEpisode(), "test setup must resolve the episode");
        return ep;
    }

    private static String valueAfter(List<String> cmd, String flag) {
        int i = cmd.indexOf(flag);
        assertTrue(i >= 0 && i + 1 < cmd.size(), flag + " missing from " + cmd);
        return cmd.get(i + 1);
    }

    @Test
    @DisplayName("MKV segment title uses the new file name, not the pre-rename one")
    void mkvSegmentTitleUsesNewName(@TempDir Path dir) throws IOException {
        Path file = Files.writeString(dir.resolve(OLD_NAME), "x");
        List<List<String>> calls = new ArrayList<>();
        MkvMetadataTagger.setToolPathForTesting("mkvpropedit");
        MkvMetadataTagger tagger = new MkvMetadataTagger((cmd, timeout) -> {
            calls.add(cmd);
            return new ProcessRunner.Result(true, 0, "");
        });

        assertTrue(tagger.tagFile(file, resolvedEpisode(file), NEW_NAME));

        assertEquals(1, calls.size());
        assertEquals("title=Solar Drift S01E01 Opening Night", valueAfter(calls.get(0), "--set"));
    }

    @Test
    @DisplayName("MP4 title uses the new file name, not the pre-rename one")
    void mp4TitleUsesNewName(@TempDir Path dir) throws IOException {
        Path file = Files.writeString(dir.resolve("Solar.Drift.S01E01.1080p.sample.mp4"), "x");
        List<List<String>> calls = new ArrayList<>();
        Mp4MetadataTagger.setToolPathForTesting("AtomicParsley");
        Mp4MetadataTagger tagger = new Mp4MetadataTagger((cmd, timeout) -> {
            calls.add(cmd);
            return new ProcessRunner.Result(true, 0, "");
        });

        assertTrue(tagger.tagFile(file, resolvedEpisode(file),
            "Solar Drift S01E01 Opening Night.mp4"));

        assertEquals(1, calls.size());
        assertEquals("Solar Drift S01E01 Opening Night", valueAfter(calls.get(0), "--title"));
    }

    @Test
    @DisplayName("with no final name, the title falls back to the current file name")
    void titleFallsBackToCurrentName() {
        Path file = Path.of(OLD_NAME);
        assertEquals("Solar.Drift.S01E01.1080p.sample", VideoMetadataTagger.titleFor(file, null));
        assertEquals("Solar.Drift.S01E01.1080p.sample", VideoMetadataTagger.titleFor(file, " "));
        assertEquals("Solar Drift S01E01 Opening Night",
            VideoMetadataTagger.titleFor(file, NEW_NAME));
    }
}
