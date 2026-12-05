package org.tvrenamer.controller.subtitle;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class SubtitleNamesTest {

    @Test
    void recognisesSubtitleExtensions() {
        assertTrue(SubtitleNames.isSubtitle("Solar Drift (2019).srt"));
        assertTrue(SubtitleNames.isSubtitle("Solar Drift (2019).en.ASS"));
        assertTrue(SubtitleNames.isSubtitle("a.ssa"));
        assertTrue(SubtitleNames.isSubtitle("a.vtt"));
        assertFalse(SubtitleNames.isSubtitle("Solar Drift (2019).mkv"));
        assertFalse(SubtitleNames.isSubtitle("Solar Drift (2019).sub"));
        assertFalse(SubtitleNames.isSubtitle(null));
    }

    @ParameterizedTest
    @CsvSource(
        delimiter = '|',
        value = {
            "Solar.Drift.2019.en.srt|.en",
            "Solar Drift (2019).eng.srt|.eng",
            "Solar Drift (2019).pt-BR.forced.srt|.pt-BR.forced",
            "Solar Drift (2019).en.sdh.forced.vtt|.en.sdh.forced",
            "Westmark Academy.S01E02.french.ass|.french",
            "Solar.Drift.2019.1080p.srt|",
            "Solar Drift (2019).srt|",
            "Solar Drift (2019).en.mkv|",
            // A name that is nothing but a tag keeps it as the name.
            "en.srt|",
        }
    )
    void readsLanguageTag(String file, String tag) {
        assertEquals(tag == null ? "" : tag, SubtitleNames.languageTag(file));
    }

    @Test
    void removesLanguageTag() {
        assertEquals("Solar.Drift.2019.1080p.srt",
            SubtitleNames.withoutLanguageTag("Solar.Drift.2019.1080p.en.srt"));
        assertEquals("Solar Drift (2019).SRT",
            SubtitleNames.withoutLanguageTag("Solar Drift (2019).pt-BR.forced.SRT"));
        assertEquals("Solar Drift (2019).mkv",
            SubtitleNames.withoutLanguageTag("Solar Drift (2019).mkv"));
    }
}
