package org.tvrenamer.controller;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;
import javax.xml.parsers.DocumentBuilder;
import org.tvrenamer.controller.util.StringUtils;
import org.tvrenamer.controller.util.XmlUtilities;
import org.tvrenamer.model.UserPreferences;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

public class UserPreferencesPersistence {

    private static final Logger logger = Logger.getLogger(
        UserPreferencesPersistence.class.getName()
    );

    /** Scalar field names that map directly to simple string values. */
    private static final String[] SCALAR_FIELDS = {
        "destDir",
        "seasonPrefix",
        "seasonPrefixLeadingZero",
        "moveSelected",
        "moveEnabled",        // legacy alias
        "renameSelected",
        "renameEnabled",      // legacy alias
        "removeEmptiedDirectories",
        "deleteRowAfterMove",
        "renameReplacementMask",
        "checkForUpdates",
        "themeMode",
        "theme",              // legacy alias
        "episodeDataProvider",
        "tvdbV4ApiKey",
        "titleLanguage",
        "recursivelyAddFolders",
        "allowedExtensions",
        "preserveFileModificationTime",
        "preferDvdOrderIfPresent",
        "alwaysOverwriteDestination",
        "cleanupDuplicateVideoFiles",
        "tagVideoMetadata",
        "mergeSubtitles",
        "defaultSubtitleLanguage",
        "deleteSubtitlesAfterMerge",
        "movieDetection",
        "tmdbApiKey",
        "omdbApiKey",
        "movieDestDir",
        "movieReplacementMask",
        "movieCertificationCountry",
        "movieCoverArt",
        "moviePlexEditions",
        "processedFileCount",
    };

    /**
     * Save the preferences object to the path.
     *
     * @param prefs the preferences object to save
     * @param path  the path to save it to
     */
    @SuppressWarnings("SameParameterValue")
    public static void persist(UserPreferences prefs, Path path) {
        StringBuilder xml = new StringBuilder();
        xml.append("<preferences>\n");

        appendElement(xml, "destDir", prefs.getDestinationDirectoryName());
        appendElement(xml, "seasonPrefix", prefs.getSeasonPrefix());
        appendElement(xml, "seasonPrefixLeadingZero", prefs.isSeasonPrefixLeadingZero());
        // The saved setting, never the main window's session-only override.
        appendElement(xml, "moveSelected", prefs.isMoveSelectedSaved());
        appendElement(xml, "renameSelected", prefs.isRenameSelected());
        appendElement(xml, "removeEmptiedDirectories", prefs.isRemoveEmptiedDirectories());
        appendElement(xml, "deleteRowAfterMove", prefs.isDeleteRowAfterMove());
        appendElement(xml, "renameReplacementMask", prefs.getRenameReplacementString());
        appendElement(xml, "checkForUpdates", prefs.checkForUpdates());
        appendElement(xml, "themeMode", prefs.getThemeMode().name());
        appendElement(xml, "episodeDataProvider", prefs.getEpisodeDataProvider().name());
        appendElement(xml, "tvdbV4ApiKey", prefs.getTvdbV4ApiKey());
        appendElement(xml, "titleLanguage", prefs.getTitleLanguage().name());
        appendElement(xml, "recursivelyAddFolders", prefs.isRecursivelyAddFolders());
        appendElement(xml, "preserveFileModificationTime", prefs.isPreserveFileModificationTime());
        appendElement(xml, "preferDvdOrderIfPresent", prefs.isPreferDvdOrderIfPresent());
        appendElement(xml, "alwaysOverwriteDestination", prefs.isAlwaysOverwriteDestination());
        appendElement(xml, "cleanupDuplicateVideoFiles", prefs.isCleanupDuplicateVideoFiles());
        appendElement(xml, "tagVideoMetadata", prefs.isTagVideoMetadata());
        appendElement(xml, "mergeSubtitles", prefs.isMergeSubtitles());
        appendElement(xml, "defaultSubtitleLanguage", prefs.getDefaultSubtitleLanguage());
        appendElement(xml, "deleteSubtitlesAfterMerge", prefs.isDeleteSubtitlesAfterMerge());
        appendElement(xml, "movieDetection", prefs.isMovieDetection());
        appendElement(xml, "tmdbApiKey", prefs.getTmdbApiKey());
        appendElement(xml, "omdbApiKey", prefs.getOmdbApiKey());
        appendElement(xml, "movieDestDir", prefs.getMovieDestinationDirectoryName());
        appendElement(xml, "movieReplacementMask", prefs.getMovieReplacementMask());
        appendElement(xml, "movieCertificationCountry", prefs.getMovieCertificationCountry());
        appendElement(xml, "movieCoverArt", prefs.isMovieCoverArt());
        appendElement(xml, "moviePlexEditions", prefs.isMoviePlexEditions());
        appendElement(xml, "processedFileCount", prefs.getProcessedFileCount());

        appendElement(xml, "allowedExtensions", prefs.getAllowedExtensionsText());

        // ignoreKeywords list. Always written, even when empty: an absent
        // element means "file predates this setting, use the default", so
        // skipping an empty list would turn a cleared list back into the
        // default on the next load.
        List<String> keywords = prefs.getIgnoreKeywords();
        if (keywords == null || keywords.isEmpty()) {
            xml.append("  <ignoreKeywords/>\n");
        } else {
            xml.append("  <ignoreKeywords>\n");
            for (String kw : keywords) {
                appendElement(xml, "string", kw, 4);
            }
            xml.append("  </ignoreKeywords>\n");
        }

        // showNameOverrides map
        appendMap(xml, "showNameOverrides", prefs.getShowNameOverrides());

        // showDisambiguationOverrides map
        appendMap(xml, "showDisambiguationOverrides", prefs.getShowDisambiguationOverrides());

        xml.append("</preferences>");

        try {
            // Atomic temp-then-move: a crash mid-write must not leave a
            // truncated file, because an unreadable file loads as defaults
            // (backed up and reported, but the session still starts empty).
            org.tvrenamer.controller.util.FileUtilities
                .writeStringAtomically(path, xml.toString());
        } catch (
            IOException
            | UnsupportedOperationException
            | SecurityException e
        ) {
            logger.log(
                Level.SEVERE,
                "Exception occurred when writing preferences file '" +
                    path.toAbsolutePath() +
                    "'",
                e
            );
        }
    }

    /**
     * Outcome of reading a preferences file.
     *
     * @param prefs  the loaded preferences, or null if the file is absent or
     *               could not be read
     * @param failed true if the file exists but could not be read or parsed
     * @param backup where an unreadable file was copied to before anything
     *               else could overwrite it; null if not failed or if the
     *               copy itself failed
     */
    public record LoadOutcome(UserPreferences prefs, boolean failed, Path backup) { }

    private static final DateTimeFormatter BACKUP_STAMP =
        DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");

    /**
     * Load the preferences from path.
     *
     * @param path the path to read
     * @return the populated preferences object, or null if the file is
     *         absent or unreadable (an unreadable file is backed up first; see
     *         {@link #load(Path)})
     */
    @SuppressWarnings("SameParameterValue")
    public static UserPreferences retrieve(Path path) {
        return load(path).prefs();
    }

    /**
     * Load the preferences from path. If the file exists but cannot be read
     * or parsed (for example an unescaped {@code &} from a hand edit), it is
     * copied to {@code prefs.xml.corrupt-<timestamp>} next to it, so the
     * defaults saved later in the session cannot destroy the user's
     * overrides and pins.
     *
     * @param path the path to read
     * @return the outcome; never null
     */
    public static LoadOutcome load(Path path) {
        if (Files.notExists(path)) {
            // If file doesn't exist, assume defaults
            logger.fine(
                "Preferences file '" +
                    path.toAbsolutePath() +
                    "' does not exist - assuming defaults"
            );
            return new LoadOutcome(null, false, null);
        }
        UserPreferences prefs = parse(path);
        if (prefs != null) {
            return new LoadOutcome(prefs, false, null);
        }
        return new LoadOutcome(null, true, backupUnreadableFile(path));
    }

    /**
     * Copy an unreadable preferences file aside.
     *
     * @param path the file to copy
     * @return the backup path, or null if the copy failed
     */
    static Path backupUnreadableFile(Path path) {
        Path dir = path.toAbsolutePath().getParent();
        String base = path.getFileName() + ".corrupt-"
            + LocalDateTime.now().format(BACKUP_STAMP);
        Path backup = dir.resolve(base);
        for (int i = 2; Files.exists(backup); i++) {
            backup = dir.resolve(base + "-" + i);
        }
        try {
            Files.copy(path, backup);
            logger.warning("Unreadable preferences file copied to " + backup);
            return backup;
        } catch (IOException | UnsupportedOperationException | SecurityException e) {
            logger.log(Level.SEVERE,
                "Could not back up unreadable preferences file " + path, e);
            return null;
        }
    }

    private static UserPreferences parse(Path path) {

        try (InputStream in = Files.newInputStream(path)) {
            DocumentBuilder builder = XmlUtilities.createDocumentBuilder();
            Document doc = builder.parse(in);

            Element root = doc.getDocumentElement();

            // Parse scalar fields
            Map<String, String> scalars = new LinkedHashMap<>();
            for (String field : SCALAR_FIELDS) {
                String value = getElementText(root, field);
                if (value != null) {
                    scalars.put(field, value);
                }
            }

            // Parse ignoreKeywords list
            List<String> keywords = parseStringList(root, "ignoreKeywords");

            // Parse map fields
            Map<String, String> nameOverrides = XmlUtilities.parseStringMap(root, "showNameOverrides");
            Map<String, String> disambigOverrides = XmlUtilities.parseStringMap(root, "showDisambiguationOverrides");

            return UserPreferences.fromParsedXml(
                scalars, keywords, nameOverrides, disambigOverrides
            );
        } catch (IOException | IllegalArgumentException | SecurityException e) {
            logger.log(
                Level.SEVERE,
                "Exception reading preferences file '" +
                    path.toAbsolutePath() +
                    "'",
                e
            );
            logger.info("assuming default preferences");
            return null;
        } catch (Exception e) {
            // Catches ParserConfigurationException, SAXException
            logger.log(
                Level.SEVERE,
                "Exception parsing preferences XML from '" +
                    path.toAbsolutePath() +
                    "'",
                e
            );
            logger.info("assuming default preferences");
            return null;
        }
    }

    /**
     * Get the text content of the first direct child element with the given tag name.
     * Returns null if no such element exists.
     *
     * <p>The text is returned verbatim, not trimmed: edge spaces are
     * meaningful in values such as the season prefix ("Season ") and the
     * rename formats. Fields where whitespace is never meaningful (paths,
     * API keys) are trimmed where they are parsed, in UserPreferences.
     */
    private static String getElementText(Element parent, String tagName) {
        NodeList nodes = parent.getElementsByTagName(tagName);
        if (nodes.getLength() == 0) {
            return null;
        }
        // Use the first match that is a direct child of parent
        for (int i = 0; i < nodes.getLength(); i++) {
            Node node = nodes.item(i);
            if (node.getParentNode() == parent) {
                return node.getTextContent();
            }
        }
        return null;
    }

    /**
     * Parse a list of strings from a container element.
     * Expects: {@code <containerTag><string>val1</string><string>val2</string></containerTag>}
     *
     * @return null if the container is absent; an empty list if it is
     *         present but has no items
     */
    private static List<String> parseStringList(Element root, String containerTag) {
        NodeList containers = root.getElementsByTagName(containerTag);
        if (containers.getLength() == 0) {
            return null;
        }
        Element container = (Element) containers.item(0);
        NodeList items = container.getElementsByTagName("string");
        List<String> result = new ArrayList<>();
        for (int i = 0; i < items.getLength(); i++) {
            String text = items.item(i).getTextContent();
            if (text != null) {
                result.add(text.trim());
            }
        }
        return result;
    }

    private static void appendElement(StringBuilder sb, String name, String value) {
        appendElement(sb, name, value, 2);
    }

    private static void appendElement(StringBuilder sb, String name, String value, int indent) {
        String spaces = " ".repeat(indent);
        sb.append(spaces).append('<').append(name).append('>');
        sb.append(StringUtils.escapeXml(value));
        sb.append("</").append(name).append(">\n");
    }

    private static void appendElement(StringBuilder sb, String name, boolean value) {
        appendElement(sb, name, String.valueOf(value));
    }

    private static void appendElement(StringBuilder sb, String name, long value) {
        appendElement(sb, name, String.valueOf(value));
    }

    private static void appendMap(StringBuilder sb, String name, Map<String, String> map) {
        if (map == null || map.isEmpty()) {
            return;
        }
        sb.append("  <").append(name).append(">\n");
        for (Map.Entry<String, String> entry : map.entrySet()) {
            sb.append("    <entry>\n");
            appendElement(sb, "string", entry.getKey(), 6);
            appendElement(sb, "string", entry.getValue(), 6);
            sb.append("    </entry>\n");
        }
        sb.append("  </").append(name).append(">\n");
    }

}
