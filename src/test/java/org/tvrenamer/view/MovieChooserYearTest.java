package org.tvrenamer.view;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** The Choose Movie dialog's year field: empty means any year. */
class MovieChooserYearTest {

    @Test
    void emptyFieldMeansAnyYear() {
        assertNull(MovieChooserDialog.parseYearField(""));
        assertNull(MovieChooserDialog.parseYearField("   "));
        assertNull(MovieChooserDialog.parseYearField(null));
    }

    @Test
    void readsAYear() {
        assertEquals(Integer.valueOf(2019), MovieChooserDialog.parseYearField("2019"));
        assertEquals(Integer.valueOf(1987), MovieChooserDialog.parseYearField(" 1987 "));
    }

    @ParameterizedTest
    @ValueSource(strings = { "19", "20x9", "0999", "abcd", "3000" })
    void rejectsSomethingThatIsNotAYear(String text) {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
            () -> MovieChooserDialog.parseYearField(text));
        assertEquals(MovieChooserDialog.BAD_YEAR_MESSAGE, ex.getMessage());
    }
}
