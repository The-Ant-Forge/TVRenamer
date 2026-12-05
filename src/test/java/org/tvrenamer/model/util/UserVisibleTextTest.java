package org.tvrenamer.model.util;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** Pins user-visible strings that drifted from the app's behaviour (Review R5 #57). */
public class UserVisibleTextTest {

    @Test
    void providerTooltipNamesBothProviders() {
        String tip = Constants.PROVIDER_TOOLTIP;
        assertFalse(tip.contains("Which TheTVDB API"), tip);
        assertTrue(tip.contains("TVMaze") && tip.contains("TheTVDB"), tip);
    }

    @Test
    void ignoreTooltipMentionsParentFolderAndSeparators() {
        String tip = Constants.IGNORE_LABEL_TOOLTIP;
        assertTrue(tip.contains("parent folder"), tip);
        assertTrue(tip.contains("semicolons"), tip);
    }
}
