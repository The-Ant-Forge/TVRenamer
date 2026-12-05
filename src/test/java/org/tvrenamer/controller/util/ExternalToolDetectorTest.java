package org.tvrenamer.controller.util;

import static org.junit.jupiter.api.Assertions.*;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Tests for {@link ExternalToolDetector}.
 */
public class ExternalToolDetectorTest {

    @Test
    public void testDetectJavaInPath() {
        // "java" should be on PATH in any JDK test environment.
        assertTrue(
            ExternalToolDetector.isExecutableInPath("java"),
            "java should be found in PATH"
        );
    }

    @Test
    public void testDetectNonexistentExecutable() {
        assertFalse(
            ExternalToolDetector.isExecutableInPath("nonexistent_tool_xyz_12345"),
            "nonexistent tool should not be found"
        );
    }

    @Test
    public void testDetectReturnsPathName() {
        // When found in PATH, detect should return an absolute path.
        String result = ExternalToolDetector.detect(
            new String[] { "java" },
            new String[] {},
            new String[] {}
        );
        assertTrue(Paths.get(result).isAbsolute(), "PATH hit must be absolute: " + result);
    }

    @Test
    public void testDetectReturnsEmptyWhenNotFound() {
        String result = ExternalToolDetector.detect(
            new String[] { "nonexistent_tool_xyz_12345" },
            new String[] {},
            new String[] {}
        );
        assertEquals("", result);
    }

    @Test
    public void testDetectTriesMultipleNames() {
        // First name doesn't exist, second is "java" which should work.
        String result = ExternalToolDetector.detect(
            new String[] { "nonexistent_tool_xyz_12345", "java" },
            new String[] {},
            new String[] {}
        );
        assertTrue(Paths.get(result).isAbsolute(), "PATH hit must be absolute: " + result);
    }

    @Test
    public void resolveOnPathReturnsAbsolutePathOfFirstMatch(@TempDir Path tmp) throws IOException {
        Path first = Files.createDirectories(tmp.resolve("first"));
        Path second = Files.createDirectories(tmp.resolve("second"));
        Path tool = second.resolve("sampletool");
        Files.writeString(tool, "x");
        assertTrue(tool.toFile().setExecutable(true));
        String pathEnv = first + File.pathSeparator + second;

        String resolved = ExternalToolDetector.resolveOnPath("sampletool", pathEnv, null);

        assertEquals(tool.toAbsolutePath().normalize().toString(), resolved);
    }

    @Test
    public void resolveOnPathIgnoresRelativeAndEmptyEntries() throws IOException {
        // A relative entry or an empty one means the current directory.
        Path relDir = Files.createTempDirectory(Paths.get("build"), "detector");
        try {
            Path tool = relDir.resolve("sampletool");
            Files.writeString(tool, "x");
            tool.toFile().setExecutable(true);
            assertFalse(relDir.isAbsolute());
            String pathEnv = File.pathSeparator + "." + File.pathSeparator + relDir;
            assertNull(ExternalToolDetector.resolveOnPath("sampletool", pathEnv, null));
            // the same folder given as an absolute entry does resolve
            assertEquals(tool.toAbsolutePath().normalize().toString(),
                ExternalToolDetector.resolveOnPath(
                    "sampletool", relDir.toAbsolutePath().toString(), null));
        } finally {
            Files.deleteIfExists(relDir.resolve("sampletool"));
            Files.deleteIfExists(relDir);
        }
    }

    @Test
    public void resolveOnPathTriesPathExtAndRejectsDirectoryParts(@TempDir Path tmp) throws IOException {
        Path tool = tmp.resolve("sampletool.exe");
        Files.writeString(tool, "x");
        tool.toFile().setExecutable(true);
        assertEquals(tool.toAbsolutePath().normalize().toString(),
            ExternalToolDetector.resolveOnPath("sampletool", tmp.toString(), ".COM;.EXE"));
        assertNull(ExternalToolDetector.resolveOnPath("sub/sampletool", tmp.toString(), ".EXE"));
        assertNull(ExternalToolDetector.resolveOnPath("sampletool", null, null));
    }
}
