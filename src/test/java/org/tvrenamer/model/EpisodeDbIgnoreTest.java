package org.tvrenamer.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Ignore keywords match the file's own name, or a parent folder named
 * exactly like a keyword; a folder merely containing a keyword never counts.
 */
public class EpisodeDbIgnoreTest {

    private static final List<String> KEYWORDS = List.of("sample", "proof");

    @Test
    @DisplayName("Keyword in the filename ignores the file, case-insensitively")
    void keywordInName() {
        assertEquals("sample",
            EpisodeDb.ignorableReason("D:\\TV\\Solar.Drift.S01E02.SAMPLE.mkv", KEYWORDS));
    }

    @Test
    @DisplayName("Keyword only inside a folder name does not ignore the file")
    void keywordInFolderOnly() {
        assertNull(EpisodeDb.ignorableReason(
            "D:\\TV\\Proof of Courage\\Season 01\\Proof.Of.Courage.S01E02.mkv",
            List.of("sample")));
        assertNull(EpisodeDb.ignorableReason(
            "D:\\TV\\Proof of Courage\\Solar.Drift.S01E02.mkv", KEYWORDS),
            "a parent folder containing 'proof' is not a folder named 'proof'");
        assertNull(EpisodeDb.ignorableReason(
            "D:\\Downloads\\Samples Pack\\Solar.Drift.S01E02.mkv", KEYWORDS));
    }

    @Test
    @DisplayName("Parent folder named exactly like a keyword ignores the file")
    void parentFolderEqualsKeyword() {
        assertEquals("sample", EpisodeDb.ignorableReason(
            "D:\\Downloads\\Sample\\Solar.Drift.S01E02.mkv", KEYWORDS));
        assertEquals("sample", EpisodeDb.ignorableReason(
            "D:\\Downloads\\Solar.Drift.S01E02\\Sample\\solar.drift.s01e02.mkv", KEYWORDS));
        assertEquals("proof", EpisodeDb.ignorableReason(
            "D:\\Downloads\\Release\\PROOF\\solar.drift.s01e02.mkv", KEYWORDS));
    }

    @Test
    @DisplayName("Only the immediate parent folder is checked")
    void grandparentFolderNotChecked() {
        assertNull(EpisodeDb.ignorableReason(
            "D:\\Downloads\\Sample\\Solar Drift\\Solar.Drift.S01E02.mkv", KEYWORDS));
    }

    @Test
    @DisplayName("No keywords means nothing is ignored")
    void noKeywords() {
        assertNull(EpisodeDb.ignorableReason("D:\\TV\\sample.mkv", List.of()));
    }
}
