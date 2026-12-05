package org.tvrenamer.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.tvrenamer.controller.UserPreferencesPersistence;
import org.tvrenamer.controller.subtitle.SubtitlePairing;
import org.tvrenamer.controller.util.FileUtilities;
import org.tvrenamer.model.util.Constants;

/**
 * The "Only add file types" preference: parsing, matching, defaults and
 * persistence. Uses fresh instances, never the singleton.
 */
public class AllowedExtensionsTest {

    private static UserPreferences fresh() {
        return UserPreferences.fromParsedXml(null, null, null, null);
    }

    @Test
    @DisplayName("Default list covers every supported video and subtitle extension")
    void defaultCoversSupportedTypes() {
        Set<String> defaults =
            UserPreferences.parseExtensionList(Constants.DEFAULT_ALLOWED_EXTENSIONS);
        for (String ext : FileUtilities.VIDEO_EXTENSIONS) {
            assertTrue(defaults.contains(ext.substring(1)), "missing video " + ext);
        }
        for (String ext : SubtitlePairing.SUPPORTED_EXTENSIONS) {
            assertTrue(defaults.contains(ext.substring(1)), "missing subtitle " + ext);
        }
    }

    @Test
    @DisplayName("Defaults accept media and subtitles, reject download clutter")
    void defaultMatching() {
        UserPreferences p = fresh();
        assertTrue(p.isExtensionAllowed("Solar.Drift.S01E02.mkv"));
        assertTrue(p.isExtensionAllowed("Solar.Drift.S01E02.MP4"));
        assertTrue(p.isExtensionAllowed("Solar.Drift.S01E02.en.srt"));
        assertTrue(p.isExtensionAllowed("Solar.Drift.S01E02.ass"));
        assertFalse(p.isExtensionAllowed("Solar.Drift.S01E02.nfo"));
        assertFalse(p.isExtensionAllowed("readme.txt"));
        assertFalse(p.isExtensionAllowed("poster.jpg"));
        assertFalse(p.isExtensionAllowed("no-extension"));
        assertFalse(p.isExtensionAllowed("trailing-dot."));
    }

    @Test
    @DisplayName("Parsing tolerates dots, wildcards, mixed case and separators")
    void parsingTolerance() {
        assertEquals(Set.of("mkv", "mp4", "srt", "ass"),
            UserPreferences.parseExtensionList(" .MKV, *.mp4;srt ,; ass ,, "));
        assertEquals(Set.of(), UserPreferences.parseExtensionList("  "));
        assertEquals(Set.of(), UserPreferences.parseExtensionList(null));
    }

    @Test
    @DisplayName("Commas and semicolons separate; a space does not (same as ignore keywords)")
    void spaceIsNotASeparator() {
        // "mkv mp4" is ONE entry that matches no file, not two extensions and
        // not an empty list (which would allow every file).
        Set<String> parsed = UserPreferences.parseExtensionList("mkv mp4");
        assertEquals(Set.of("mkv mp4"), parsed);
        UserPreferences p = fresh();
        p.setAllowedExtensions("mkv mp4");
        assertFalse(p.isExtensionAllowed("a.mkv"));
        assertFalse(p.isExtensionAllowed("a.mp4"));
        assertFalse(p.isExtensionAllowed("readme.txt"));
        assertEquals(Set.of("mkv", "mp4"), UserPreferences.parseExtensionList("mkv; mp4"));
    }

    @Test
    @DisplayName("Ignore keywords: commas and semicolons separate, spaces are part of a keyword")
    void ignoreKeywordSeparators() {
        UserPreferences p = fresh();
        p.setIgnoreKeywords(" sample ;proof, behind the scenes ,, x ");
        assertEquals(java.util.List.of("sample", "proof", "behind the scenes"),
            p.getIgnoreKeywords());
    }

    @Test
    @DisplayName("Empty list allows every file, including ones with no extension")
    void emptyAllowsAll() {
        UserPreferences p = fresh();
        p.setAllowedExtensions("");
        assertTrue(p.isExtensionAllowed("readme.txt"));
        assertTrue(p.isExtensionAllowed("no-extension"));
    }

    @Test
    @DisplayName("Setter fires one event per real change")
    void setterFiresOnChange() {
        UserPreferences p = fresh();
        AtomicInteger events = new AtomicInteger();
        p.addPropertyChangeListener(evt -> {
            if (evt.getNewValue() == UserPreference.ALLOWED_EXTENSIONS) {
                events.incrementAndGet();
            }
        });
        p.setAllowedExtensions(Constants.DEFAULT_ALLOWED_EXTENSIONS);
        assertEquals(0, events.get(), "no event when unchanged");
        p.setAllowedExtensions("mkv");
        assertEquals(1, events.get());
        assertFalse(p.isExtensionAllowed("x.mp4"));
    }

    @Test
    @DisplayName("Persistence: absent keeps defaults; empty and custom round-trip")
    void persistence(@TempDir Path tmp) throws Exception {
        Path file = tmp.resolve("prefs.xml");

        // A prefs file written before this setting existed.
        Files.writeString(file, "<preferences>\n</preferences>", StandardCharsets.UTF_8);
        UserPreferences old = UserPreferencesPersistence.retrieve(file);
        assertEquals(Constants.DEFAULT_ALLOWED_EXTENSIONS, old.getAllowedExtensionsText());

        UserPreferences custom = fresh();
        custom.setAllowedExtensions("mkv, srt");
        UserPreferencesPersistence.persist(custom, file);
        UserPreferences loaded = UserPreferencesPersistence.retrieve(file);
        assertEquals("mkv, srt", loaded.getAllowedExtensionsText());
        assertFalse(loaded.isExtensionAllowed("x.mp4"));

        UserPreferences allowAll = fresh();
        allowAll.setAllowedExtensions("");
        UserPreferencesPersistence.persist(allowAll, file);
        loaded = UserPreferencesPersistence.retrieve(file);
        assertEquals("", loaded.getAllowedExtensionsText(),
            "an empty list must stay empty, not revert to the defaults");
        assertTrue(loaded.isExtensionAllowed("readme.txt"));
    }
}
