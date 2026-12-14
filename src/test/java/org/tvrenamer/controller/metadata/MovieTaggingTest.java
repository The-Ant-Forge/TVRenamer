package org.tvrenamer.controller.metadata;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.tvrenamer.controller.util.ProcessRunner;
import org.tvrenamer.model.Movie;
import org.tvrenamer.model.UserPreferences;

/** Movie tag payloads and tagger command lines, without running any tool. */
class MovieTaggingTest {

    static final Movie MOVIE = new Movie(
        501, "tt9000001", "Solar Drift: Part <2>", 2019, "2019-06-14",
        "Nobody drifts alone.", "A crew adrift & far from home.",
        List.of("Science Fiction", "Drama"), List.of("Ada Vance", "Rui Okafor"),
        List.of("Mara Lind"), List.of("Theo Brandt"), "Lantern Pictures", "R", "/sd.jpg");

    private final UserPreferences prefs = UserPreferences.getInstance();
    private boolean savedCover;

    @BeforeEach
    void save() {
        savedCover = prefs.isMovieCoverArt();
    }

    @AfterEach
    void restore() {
        prefs.setMovieCoverArt(savedCover);
    }

    @Test
    void mkvXmlHasMovieTagsEscaped() {
        String xml = MovieTagBuilder.mkvTagsXml(MOVIE);
        assertTrue(xml.contains("<TargetTypeValue>50</TargetTypeValue>"));
        assertTrue(xml.contains("<String>Solar Drift: Part &lt;2&gt; (2019)</String>"), xml);
        assertTrue(xml.contains("<Name>ACTOR</Name>\n      <String>Ada Vance, Rui Okafor</String>"));
        assertTrue(xml.contains("<Name>DIRECTOR</Name>\n      <String>Mara Lind</String>"));
        assertTrue(xml.contains("<Name>CONTENT_TYPE</Name>\n      <String>Movie</String>"));
        assertTrue(xml.contains("<Name>SYNOPSIS</Name>\n      <String>A crew adrift &amp; far from home.</String>"));
        assertTrue(xml.contains("<Name>LAW_RATING</Name>\n      <String>R</String>"));
        assertTrue(xml.contains("<Name>IMDB</Name>\n      <String>tt9000001</String>"));
    }

    @Test
    void mkvXmlOmitsBlankFields() {
        Movie bare = new Movie(1, "", "Solar Drift", null, "", "", "",
            List.of(), List.of(), List.of(), List.of(), "", "", "");
        String xml = MovieTagBuilder.mkvTagsXml(bare);
        assertFalse(xml.contains("<Name>IMDB</Name>"));
        assertFalse(xml.contains("<Name>DIRECTOR</Name>"));
        assertTrue(xml.contains("<String>Solar Drift</String>"));
    }

    @Test
    void mkvCommandReplacesCoverWithAttachmentOptionsBeforeAdd() {
        List<String> cmd = MovieTagBuilder.mkvpropeditCommand(
            "mkvpropedit", Path.of("a.mkv"), Path.of("t.xml"), "Solar Drift (2019)", Path.of("c.jpg"));
        int del = cmd.indexOf("--delete-attachment");
        int name = cmd.indexOf("--attachment-name");
        int add = cmd.indexOf("--add-attachment");
        assertTrue(del >= 0 && del < name && name < add, cmd.toString());
        assertEquals("name:cover.jpg", cmd.get(del + 1));
        assertEquals("title=Solar Drift (2019)", cmd.get(cmd.indexOf("--set") + 1));

        List<String> noCover = MovieTagBuilder.mkvpropeditCommand(
            "mkvpropedit", Path.of("a.mkv"), Path.of("t.xml"), "x", null);
        assertFalse(noCover.contains("--add-attachment"));
    }

    @Test
    void atomicParsleySkipsContentRatingOutsideTheUs() {
        List<String> de = MovieTagBuilder.atomicParsleyCommand(
            "AtomicParsley", Path.of("a.mp4"), MOVIE, null, "DE");
        assertFalse(de.contains("--contentRating"));
        List<String> us = MovieTagBuilder.atomicParsleyCommand(
            "AtomicParsley", Path.of("a.mp4"), MOVIE, null, "US");
        assertEquals("R", us.get(us.indexOf("--contentRating") + 1));
    }

    @Test
    void atomicParsleyCommandWritesMovieAtoms() {
        List<String> cmd = MovieTagBuilder.atomicParsleyCommand(
            "AtomicParsley", Path.of("a.mp4"), MOVIE, Path.of("c.jpg"));
        assertEquals("Movie", cmd.get(cmd.indexOf("--stik") + 1));
        assertEquals("R", cmd.get(cmd.indexOf("--contentRating") + 1));
        assertEquals("2019-06-14", cmd.get(cmd.indexOf("--year") + 1));
        assertEquals("Solar Drift: Part <2> (2019)", cmd.get(cmd.indexOf("--title") + 1),
            "values are passed as separate arguments, unescaped");
        int rdns = cmd.indexOf("--rDNSatom");
        assertEquals(List.of("tt9000001", "name=IMDB", "domain=com.apple.iTunes"),
            cmd.subList(rdns + 1, rdns + 4));
        int removeAll = cmd.indexOf("REMOVE_ALL");
        assertTrue(removeAll > 0 && cmd.lastIndexOf("--artwork") > removeAll);
        assertEquals("c.jpg", cmd.get(cmd.size() - 1));
    }

    @Test
    void mkvTaggerAcceptsWarningExitAndCleansUpTempFiles(@TempDir Path tmp) throws Exception {
        prefs.setMovieCoverArt(true);
        Path cover = Files.writeString(tmp.resolve("poster.jpg"), "jpeg");
        List<List<String>> calls = new ArrayList<>();
        MkvMetadataTagger tagger = new MkvMetadataTagger(
            (cmd, timeout) -> {
                calls.add(cmd);
                return new ProcessRunner.Result(false, 1, "Warning: No attachment matched");
            },
            posterPath -> cover);
        assertTrue(tagger.tagMovie("mkvpropedit", tmp.resolve("a.mkv"), MOVIE));
        assertEquals(2, calls.size(), "attachment listing, then mkvpropedit");
        assertEquals(List.of("mkvmerge", "-J"), calls.get(0).subList(0, 2));
        List<String> edit = calls.get(1);
        assertTrue(edit.contains(cover.toString()));
        // Listing failed, so fall back to deleting cover.jpg only.
        assertEquals("name:cover.jpg", edit.get(edit.indexOf("--delete-attachment") + 1));
        assertFalse(Files.exists(cover), "downloaded cover is deleted afterwards");
        String tagsArg = edit.get(edit.indexOf("--tags") + 1);
        assertFalse(Files.exists(Path.of(tagsArg.substring("global:".length()))),
            "tags XML is deleted afterwards");
    }

    @Test
    void coverAttachmentNamesPicksAllCoverVariants() {
        String json = "{\"attachments\":["
            + "{\"file_name\":\"cover.png\",\"id\":1},"
            + "{\"file_name\":\"Cover.JPG\",\"id\":2},"
            + "{\"file_name\":\"small_cover_land.jpg\",\"id\":3},"
            + "{\"file_name\":\"cover.png\",\"id\":4},"
            + "{\"file_name\":\"font.ttf\",\"id\":5},"
            + "{\"file_name\":\"discover.png\",\"id\":6},"
            + "{\"file_name\":\"cover.jpg.bak.txt\",\"id\":7}],\"tracks\":[]}";
        assertEquals(List.of("cover.png", "Cover.JPG", "small_cover_land.jpg"),
            MovieTagBuilder.coverAttachmentNames(json));
        assertEquals(List.of(), MovieTagBuilder.coverAttachmentNames("{\"tracks\":[]}"));
        assertEquals(null, MovieTagBuilder.coverAttachmentNames("not json"));
        assertEquals(null, MovieTagBuilder.coverAttachmentNames(""));
    }

    @Test
    void mkvTaggerDeletesEveryExistingCover(@TempDir Path tmp) throws Exception {
        prefs.setMovieCoverArt(true);
        Path cover = Files.writeString(tmp.resolve("poster.jpg"), "jpeg");
        List<List<String>> calls = new ArrayList<>();
        MkvMetadataTagger tagger = new MkvMetadataTagger(
            (cmd, timeout) -> {
                calls.add(cmd);
                String out = cmd.contains("-J")
                    ? "{\"attachments\":[{\"file_name\":\"cover.png\"},{\"file_name\":\"cover.jpg\"}]}"
                    : "";
                return new ProcessRunner.Result(true, 0, out);
            },
            posterPath -> cover);
        assertTrue(tagger.tagMovie("mkvpropedit", tmp.resolve("a.mkv"), MOVIE));
        List<String> edit = calls.get(1);
        List<String> deleted = new ArrayList<>();
        for (int i = 0; i < edit.size(); i++) {
            if (edit.get(i).equals("--delete-attachment")) {
                deleted.add(edit.get(i + 1));
            }
        }
        assertEquals(List.of("name:cover.png", "name:cover.jpg"), deleted);
        assertTrue(edit.lastIndexOf("--delete-attachment") < edit.indexOf("--add-attachment"));
    }

    @Test
    void mkvTaggerAddsCoverWithoutDeletesWhenNoneExist(@TempDir Path tmp) throws Exception {
        prefs.setMovieCoverArt(true);
        Path cover = Files.writeString(tmp.resolve("poster.jpg"), "jpeg");
        List<List<String>> calls = new ArrayList<>();
        MkvMetadataTagger tagger = new MkvMetadataTagger(
            (cmd, timeout) -> {
                calls.add(cmd);
                return new ProcessRunner.Result(true, 0, "{\"attachments\":[]}");
            },
            posterPath -> cover);
        assertTrue(tagger.tagMovie("mkvpropedit", tmp.resolve("a.mkv"), MOVIE));
        assertFalse(calls.get(1).contains("--delete-attachment"));
        assertTrue(calls.get(1).contains("--add-attachment"));
    }

    @Test
    void mkvTaggerFailsOnErrorExit(@TempDir Path tmp) {
        MkvMetadataTagger tagger = new MkvMetadataTagger(
            (cmd, timeout) -> new ProcessRunner.Result(false, 2, "Error"), posterPath -> null);
        assertFalse(tagger.tagMovie("mkvpropedit", tmp.resolve("a.mkv"), MOVIE));
        assertFalse(tagger.tagMovie("mkvpropedit", tmp.resolve("a.mkv"), null));
    }

    @Test
    void missingPosterLeavesARowNote(@TempDir Path tmp) throws Exception {
        prefs.setMovieCoverArt(true);
        MkvMetadataTagger.setToolPathForTesting("mkvpropedit");
        try {
            Path file = Files.writeString(tmp.resolve("Solar.Drift.2019.mkv"), "x");
            org.tvrenamer.model.FileEpisode ep = new org.tvrenamer.model.FileEpisode(file);
            ep.setMovie(MOVIE);
            MkvMetadataTagger tagger = new MkvMetadataTagger(
                (cmd, timeout) -> new ProcessRunner.Result(true, 0, ""), posterPath -> null);
            assertTrue(tagger.tagFile(file, ep, null));
            assertEquals(MkvMetadataTagger.NO_COVER_NOTE, ep.getTagNote());
        } finally {
            MkvMetadataTagger.resetDetectionForTesting();
        }
    }

    @Test
    void coverSkippedWhenDisabled(@TempDir Path tmp) {
        prefs.setMovieCoverArt(false);
        List<List<String>> calls = new ArrayList<>();
        MkvMetadataTagger tagger = new MkvMetadataTagger(
            (cmd, timeout) -> {
                calls.add(cmd);
                return new ProcessRunner.Result(true, 0, "");
            },
            posterPath -> {
                throw new AssertionError("poster must not be fetched when cover art is off");
            });
        assertTrue(tagger.tagMovie("mkvpropedit", tmp.resolve("a.mkv"), MOVIE));
        assertFalse(calls.get(0).contains("--add-attachment"));
    }
}
