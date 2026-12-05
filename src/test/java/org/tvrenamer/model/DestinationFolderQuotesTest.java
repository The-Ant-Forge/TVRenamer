package org.tvrenamer.model;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Map;
import org.junit.jupiter.api.Test;

class DestinationFolderQuotesTest {

    @Test
    void loaderStripsSurroundingQuotes() {
        UserPreferences p = UserPreferences.fromParsedXml(
            Map.of("destDir", "  \"D:\\TV Shows\"  "), null, null, null);
        assertEquals("D:\\TV Shows", p.getDestinationDirectoryName());
    }

    @Test
    void setterStripsSurroundingQuotes() {
        UserPreferences p = UserPreferences.fromParsedXml(Map.of(), null, null, null);
        p.setDestinationDirectory("\"D:\\TV\"");
        assertEquals("D:\\TV", p.getDestinationDirectoryName());
    }
}
