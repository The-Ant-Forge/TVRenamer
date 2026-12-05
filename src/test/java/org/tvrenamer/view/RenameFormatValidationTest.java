package org.tvrenamer.view;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class RenameFormatValidationTest {

    @Test
    void blankOrMissingFormatIsRejected() {
        assertFalse(PreferencesDialog.renameFormatIdentifiesEpisodes(null));
        assertFalse(PreferencesDialog.renameFormatIdentifiesEpisodes(""));
        assertFalse(PreferencesDialog.renameFormatIdentifiesEpisodes("   "));
    }

    @Test
    void formatWithoutEpisodeTokensIsRejected() {
        assertFalse(PreferencesDialog.renameFormatIdentifiesEpisodes("%S"));
        assertFalse(PreferencesDialog.renameFormatIdentifiesEpisodes("%S (%yyyy) plain"));
    }

    @Test
    void formatsWithSeasonEpisodeOrTitleTokensAreAccepted() {
        assertTrue(PreferencesDialog.renameFormatIdentifiesEpisodes("%S S%0sE%0e %t"));
        assertTrue(PreferencesDialog.renameFormatIdentifiesEpisodes("%S %sx%e"));
        assertTrue(PreferencesDialog.renameFormatIdentifiesEpisodes("%S %0s"));
        assertTrue(PreferencesDialog.renameFormatIdentifiesEpisodes("%S %t"));
        assertTrue(PreferencesDialog.renameFormatIdentifiesEpisodes("%S %T"));
    }
}
