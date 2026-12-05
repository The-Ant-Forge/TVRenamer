package org.tvrenamer.model.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

/**
 * Keeps the help pages and README in step with the Preferences dialog.
 *
 * Help and README drift (tab names, labels, documented defaults) recurred over
 * several review rounds, so these checks fail the build instead of relying on
 * someone remembering to update the docs.
 */
public class HelpDocsConsistencyTest {

    private static final Path HELP_DIR = Paths.get("src", "main", "resources", "help");
    private static final Path README = Paths.get("README.md");

    // Preferences dialog tabs, in dialog order. SWT labels escape "&" as "&&".
    private static final List<String> TAB_LABELS = Stream.of(
            Constants.GENERAL_LABEL,
            Constants.RENAME_MOVE_LABEL,
            Constants.DATA_SOURCES_LABEL,
            Constants.TAGGING_LABEL,
            Constants.MATCHING_LABEL)
        .map(label -> label.replace("&&", "&"))
        .collect(Collectors.toList());

    // "Preferences -> X", "Preferences &rarr; X" or "Preferences > X", once
    // tags and markdown emphasis are stripped and entities decoded.
    private static final Pattern PREFS_PATH =
        Pattern.compile("Preferences\\s*(?:\u2192|->|>)\\s*");

    private static final Pattern H2_TAB =
        Pattern.compile("<h2[^>]*>(.*?)\\s+tab\\s*</h2>", Pattern.DOTALL);

    private static String read(Path path) throws IOException {
        return new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
    }

    private static String decodeEntities(String s) {
        return s.replace("&rarr;", "\u2192")
            .replace("&gt;", ">")
            .replace("&lt;", "<")
            .replace("&nbsp;", " ")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&hellip;", "\u2026")
            .replace("&amp;", "&");
    }

    private static String collapseWhitespace(String s) {
        return s.replaceAll("\\s+", " ").trim();
    }

    /** Plain text of an HTML or markdown document: no tags, no emphasis, entities decoded. */
    private static String plainText(String doc) {
        String noTags = doc.replaceAll("<[^>]*>", "");
        String noEmphasis = noTags.replace("**", "").replace("`", "");
        return collapseWhitespace(decodeEntities(noEmphasis));
    }

    private static List<Path> docsToScan() throws IOException {
        List<Path> docs = new ArrayList<>();
        try (Stream<Path> files = Files.list(HELP_DIR)) {
            files.filter(p -> p.getFileName().toString().endsWith(".html"))
                .sorted()
                .forEach(docs::add);
        }
        docs.add(README);
        return docs;
    }

    private static boolean startsWithTabLabel(String rest) {
        for (String label : TAB_LABELS) {
            if (rest.startsWith(label)) {
                int end = label.length();
                if (end == rest.length() || !Character.isLetterOrDigit(rest.charAt(end))) {
                    return true;
                }
            }
        }
        return false;
    }

    @Test
    void everyPreferencesPathNamesARealTab() throws IOException {
        List<String> problems = new ArrayList<>();
        int found = 0;
        for (Path doc : docsToScan()) {
            String text = plainText(read(doc));
            Matcher m = PREFS_PATH.matcher(text);
            while (m.find()) {
                found++;
                String rest = text.substring(m.end());
                if (!startsWithTabLabel(rest)) {
                    String snippet = rest.substring(0, Math.min(40, rest.length()));
                    problems.add(doc.getFileName() + ": \"Preferences \u2192 " + snippet + "\"");
                }
            }
        }
        // Guard against the pattern silently matching nothing.
        assertTrue(found >= 5, "expected several Preferences paths in the docs, found " + found);
        assertTrue(problems.isEmpty(),
            "Docs name Preferences tabs that do not exist (tabs are " + TAB_LABELS + "):\n"
                + String.join("\n", problems));
    }

    @Test
    void preferencesPageHasOneSectionPerTabInDialogOrder() throws IOException {
        String html = read(HELP_DIR.resolve("preferences.html"));
        List<String> headings = new ArrayList<>();
        Matcher m = H2_TAB.matcher(html);
        while (m.find()) {
            headings.add(plainText(m.group(1)));
        }
        assertEquals(TAB_LABELS, headings);
    }

    /** The HTML of an h3 section of preferences.html, up to the next heading. */
    private static String h3Section(String html, String title) {
        Matcher m = Pattern.compile("<h3[^>]*>\\s*" + Pattern.quote(title) + "\\s*</h3>(.*?)(?=<h[23]|$)",
            Pattern.DOTALL).matcher(html);
        assertTrue(m.find(), "preferences.html has no \"" + title + "\" section");
        return m.group(1);
    }

    /** The first code span after "default" in a section, as plain text. */
    private static String documentedDefault(String section, String title) {
        Matcher m = Pattern.compile("default.*?<code>(.*?)</code>",
            Pattern.DOTALL | Pattern.CASE_INSENSITIVE).matcher(section);
        assertTrue(m.find(), "\"" + title + "\" section documents no default");
        return collapseWhitespace(decodeEntities(m.group(1)));
    }

    @Test
    void preferencesPageDocumentsTheRealDefaults() throws IOException {
        String html = read(HELP_DIR.resolve("preferences.html"));

        assertEquals(Constants.DEFAULT_REPLACEMENT_MASK,
            documentedDefault(h3Section(html, "TV Rename Format"), "TV Rename Format"));
        assertEquals(Constants.DEFAULT_MOVIE_REPLACEMENT_MASK,
            documentedDefault(h3Section(html, "Movie Rename Format"), "Movie Rename Format"));
        assertEquals(collapseWhitespace(Constants.DEFAULT_ALLOWED_EXTENSIONS),
            documentedDefault(h3Section(html, "Only Add File Types"), "Only Add File Types"));
    }

    private static final List<String> ACTION_BUTTON_LABELS = List.of(
        Constants.ACTION_DRY_RUN_LABEL,
        Constants.ACTION_RENAME_LABEL,
        Constants.ACTION_MOVE_LABEL,
        Constants.ACTION_FULL_LABEL);

    @Test
    void helpDocumentsTheRealActionButtonLabels() throws IOException {
        // The app's button reads Dry Run / Rename / Move / Full; older help
        // described "Rename Checked", "Move Checked" and "Rename & Move Checked".
        Pattern stale = Pattern.compile("\\b(?:Rename|Move)(?: & Move)? Checked\\b");
        List<String> problems = new ArrayList<>();
        for (Path doc : docsToScan()) {
            Matcher m = stale.matcher(plainText(read(doc)));
            while (m.find()) {
                problems.add(doc.getFileName() + ": \"" + m.group() + "\"");
            }
        }
        assertTrue(problems.isEmpty(),
            "Docs describe action button labels the app does not use (labels are "
                + ACTION_BUTTON_LABELS + "):\n" + String.join("\n", problems));

        // The getting-started walkthrough must name every label the button can show.
        String step = plainText(h3Section(read(HELP_DIR.resolve("getting-started.html")),
            "Step 4: Rename"));
        for (String label : ACTION_BUTTON_LABELS) {
            assertTrue(step.contains(label),
                "getting-started.html Step 4 does not mention the \"" + label + "\" button label");
        }
    }

    @Test
    void entityDecodingHandlesTheRenameMoveLabel() {
        // The label is stored SWT-escaped; the docs write it as "&amp;".
        assertTrue(TAB_LABELS.contains("Rename & Move"));
        assertFalse(TAB_LABELS.stream().anyMatch(l -> l.contains("&&")));
        assertTrue(startsWithTabLabel(plainText("Rename &amp; Move &rarr; TV directory")));
    }
}
