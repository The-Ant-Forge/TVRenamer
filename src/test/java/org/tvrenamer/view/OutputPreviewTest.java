package org.tvrenamer.view;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.File;
import org.junit.jupiter.api.Test;

class OutputPreviewTest {

    private static final String S = File.separator;
    private static final String CUR = OutputPreview.CURRENT_FOLDER;

    @Test
    void tvGoesIntoShowAndSeasonFolders() {
        assertEquals("D:" + S + "TV" + S + "Rover" + S + "Season 2" + S + "a.mkv",
            OutputPreview.tvPath("a.mkv", true, "D:" + S + "TV", "Rover", "Season ", false, 2));
    }

    @Test
    void tvSeasonNumberCanBePadded() {
        assertEquals("T" + S + "Rover" + S + "S02" + S + "a.mkv",
            OutputPreview.tvPath("a.mkv", true, "T", "Rover", "S", true, 2));
    }

    @Test
    void tvBlankSeasonPrefixMeansNoSeasonFolder() {
        assertEquals("T" + S + "Rover" + S + "a.mkv",
            OutputPreview.tvPath("a.mkv", true, "T", "Rover", "", false, 2));
    }

    @Test
    void tvTrailingSeparatorIsNotDoubled() {
        assertEquals("T" + S + "Rover" + S + "a.mkv",
            OutputPreview.tvPath("a.mkv", true, "T\\", "Rover", " ", false, 2));
    }

    @Test
    void tvStaysPutWhenMovingIsOffOrNoFolder() {
        assertEquals(CUR + S + "a.mkv",
            OutputPreview.tvPath("a.mkv", false, "T", "Rover", "Season ", false, 2));
        assertEquals(CUR + S + "a.mkv",
            OutputPreview.tvPath("a.mkv", true, "  ", "Rover", "Season ", false, 2));
    }

    @Test
    void movieGoesFlatIntoMovieFolder() {
        assertEquals("M" + S + "b.mkv", OutputPreview.moviePath("b.mkv", true, "M", "T"));
    }

    @Test
    void movieFallsBackToTvFolderWhenBlank() {
        assertEquals("T" + S + "b.mkv", OutputPreview.moviePath("b.mkv", true, "", "T"));
    }

    @Test
    void movieStaysPutWhenMovingIsOffOrNoFolder() {
        assertEquals(CUR + S + "b.mkv", OutputPreview.moviePath("b.mkv", false, "M", "T"));
        assertEquals(CUR + S + "b.mkv", OutputPreview.moviePath("b.mkv", true, "", ""));
    }
}
