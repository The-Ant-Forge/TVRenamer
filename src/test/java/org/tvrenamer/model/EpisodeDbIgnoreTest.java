package org.tvrenamer.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Ignore keywords match the file's own name only, never its folders. */
public class EpisodeDbIgnoreTest {

    private static final List<String> KEYWORDS = List.of("sample", "proof");

    @Test
    @DisplayName("Keyword in the filename ignores the file, case-insensitively")
    void keywordInName() {
        assertEquals("sample",
            EpisodeDb.ignorableReason("D:\\TV\\Solar.Drift.S01E02.SAMPLE.mkv", KEYWORDS));
    }

    @Test
    @DisplayName("Keyword only in a folder name does not ignore the file")
    void keywordInFolderOnly() {
        assertNull(EpisodeDb.ignorableReason(
            "D:\\TV\\Proof of Courage\\Season 01\\Proof.Of.Courage.S01E02.mkv",
            List.of("sample")));
        assertNull(EpisodeDb.ignorableReason(
            "D:\\Downloads\\Sample\\Solar.Drift.S01E02.mkv", KEYWORDS));
    }

    @Test
    @DisplayName("No keywords means nothing is ignored")
    void noKeywords() {
        assertNull(EpisodeDb.ignorableReason("D:\\TV\\sample.mkv", List.of()));
    }
}
