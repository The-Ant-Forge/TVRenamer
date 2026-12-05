package org.tvrenamer.model;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;

class MovieReplacementFormatterTest {

    private static Movie movie(String title, int year, String director) {
        return new Movie(501, "tt9000001", title, year, year + "-06-14", "", "",
            List.of(), List.of(), List.of(director), List.of(), "", "", "");
    }

    @Test
    void tokensInsideATitleAreNotExpandedAgain() {
        Movie m = movie("Save %D For %Y", 2019, "Ada Quill");
        assertEquals("Save %D For %Y (2019)",
            MovieReplacementFormatter.format("%T (%Y)", m, ""));
    }

    @Test
    void tokensInsideADirectorAreNotExpandedAgain() {
        Movie m = movie("Quiet Orbit", 2020, "%T %Y");
        assertEquals("Quiet Orbit by %T %Y",
            MovieReplacementFormatter.format("%T by %D", m, ""));
    }
}
