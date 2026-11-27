package org.tvrenamer.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.tvrenamer.controller.metadata.MetadataTaggingController;
import org.tvrenamer.model.FileEpisode;
import org.tvrenamer.model.Movie;
import org.tvrenamer.model.UserPreferences;

/** The per-row note explaining why a moved file was not (fully) tagged. */
class TagNoteTest {

    private final UserPreferences prefs = UserPreferences.getInstance();
    private boolean savedTag;
    private boolean savedMove;
    private boolean savedRename;

    @BeforeEach
    void save() {
        savedTag = prefs.isTagVideoMetadata();
        savedMove = prefs.isMoveSelected();
        savedRename = prefs.isRenameSelected();
    }

    @AfterEach
    void restore() {
        prefs.setTagVideoMetadata(savedTag);
        prefs.setMoveSelected(savedMove);
        prefs.setRenameSelected(savedRename);
    }

    private static FileEpisode movieRow(Path file) {
        FileEpisode ep = new FileEpisode(file);
        ep.setMovie(new Movie(1, "", "Solar Drift", 2019, "", "", "",
            List.of(), List.of(), List.of(), List.of(), "", "", ""));
        return ep;
    }

    @Test
    void movieRowNotesTaggingOff(@TempDir Path tmp) throws Exception {
        prefs.setTagVideoMetadata(false);
        prefs.setMoveSelected(false);
        prefs.setRenameSelected(true);
        Path file = Files.writeString(tmp.resolve("Solar.Drift.2019.mkv"), "x");
        FileEpisode ep = movieRow(file);
        assertTrue(ep.isMovie());
        assertTrue(new FileMover(ep).call());
        assertEquals(FileMover.TAG_NOTE_DISABLED, ep.getTagNote());
        assertTrue(Files.exists(tmp.resolve("Solar Drift (2019).mkv")));
    }

    @Test
    void noteIsClearedOnTheNextAttempt(@TempDir Path tmp) throws Exception {
        prefs.setTagVideoMetadata(false);
        prefs.setMoveSelected(false);
        prefs.setRenameSelected(true);
        // An .avi forced to movie is not taggable: no note, and any stale one is cleared.
        Path file = Files.writeString(tmp.resolve("Solar.Drift.2019.avi"), "x");
        FileEpisode ep = new FileEpisode(file);
        ep.reparseAs(org.tvrenamer.model.MediaKind.MOVIE);
        ep.setMovie(new Movie(1, "", "Solar Drift", 2019, "", "", "",
            List.of(), List.of(), List.of(), List.of(), "", "", ""));
        ep.setTagNote("stale");
        assertTrue(new FileMover(ep).call());
        assertNull(ep.getTagNote());
    }

    @Test
    void missingToolDescriptions() {
        assertEquals("mkvpropedit (MKVToolNix) not found",
            MetadataTaggingController.missingToolDescription(".MKV"));
        assertEquals("AtomicParsley or ffmpeg not found",
            MetadataTaggingController.missingToolDescription(".mp4"));
        assertTrue(new MetadataTaggingController().supportsExtension(".mkv"));
        assertTrue(!new MetadataTaggingController().supportsExtension(".srt"));
    }
}
