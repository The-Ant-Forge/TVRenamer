package org.tvrenamer.controller.util;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.tvrenamer.model.util.Environment;

/**
 * Shared utility for detecting external tool installations.
 *
 * <p>Checks PATH first (via {@code --version}), then platform-specific
 * well-known locations (Windows Program Files, macOS Homebrew).
 */
public final class ExternalToolDetector {

    private ExternalToolDetector() {
        // utility class
    }

    /**
     * Check if an executable is available in PATH by probing it with a version flag.
     *
     * <p>Most tools accept {@code --version} (double-dash) and exit 0.  GPAC tools
     * such as {@code MP4Box} use {@code -version} (single-dash, Unix tradition) and
     * return non-zero on {@code --version}.  We try double-dash first and fall back
     * to single-dash on failure so both conventions are handled without callers
     * having to know which a given tool prefers.
     *
     * @param executable the executable name to probe
     * @return true if either probe succeeds within 5 seconds
     */
    public static boolean isExecutableInPath(String executable) {
        String resolved = resolveOnPath(executable);
        return resolved != null && probe(resolved);
    }

    private static boolean probe(String executable) {
        if (ProcessRunner.run(List.of(executable, "--version"), 5).success()) {
            return true;
        }
        return ProcessRunner.run(List.of(executable, "-version"), 5).success();
    }

    /**
     * Resolve a bare tool name against the real PATH to an absolute path.
     * Never returns a bare name: handing one to the process launcher lets
     * Windows search the current directory first, where a planted file
     * could run instead.
     *
     * @param name the tool name, e.g. "mkvmerge"
     * @return the absolute path of the first match, or null if none
     */
    public static String resolveOnPath(String name) {
        return resolveOnPath(
            name,
            System.getenv("PATH"),
            Environment.IS_WINDOWS ? System.getenv("PATHEXT") : null
        );
    }

    /**
     * Pure form of {@link #resolveOnPath(String)}, for tests.
     *
     * <p>Empty and relative PATH entries are skipped (they mean the current
     * directory). A name that already contains a directory part is not a
     * PATH lookup and is rejected.
     *
     * @param name the tool name
     * @param pathEnv the PATH value, entries separated by the platform separator
     * @param pathExt the PATHEXT value (Windows), or null for none
     * @return the absolute path of the first executable match, or null
     */
    static String resolveOnPath(String name, String pathEnv, String pathExt) {
        if (name == null || name.isBlank() || pathEnv == null
            || name.contains("/") || name.contains("\\")) {
            return null;
        }
        List<String> suffixes = new ArrayList<>();
        suffixes.add("");
        if (pathExt != null && !name.contains(".")) {
            for (String ext : pathExt.split(";")) {
                if (!ext.isBlank()) {
                    suffixes.add(ext.trim().toLowerCase(Locale.ROOT));
                }
            }
        }
        for (String entry : pathEnv.split(File.pathSeparator)) {
            String dirText = entry.trim();
            if (dirText.length() >= 2 && dirText.startsWith("\"") && dirText.endsWith("\"")) {
                dirText = dirText.substring(1, dirText.length() - 1);
            }
            if (dirText.isEmpty()) {
                continue;
            }
            try {
                Path dir = Paths.get(dirText);
                if (!dir.isAbsolute()) {
                    continue;
                }
                for (String suffix : suffixes) {
                    Path candidate = dir.resolve(name + suffix);
                    if (Files.isRegularFile(candidate) && Files.isExecutable(candidate)) {
                        return candidate.toAbsolutePath().normalize().toString();
                    }
                }
            } catch (InvalidPathException ignored) {
                // skip malformed PATH entries
            }
        }
        return null;
    }

    /**
     * Detect an external tool by trying PATH names first, then platform-specific paths.
     *
     * @param pathNames       names to try via PATH (e.g. "AtomicParsley", "atomicparsley")
     * @param windowsPaths    absolute paths to check on Windows (may be empty)
     * @param macPaths        absolute paths to check on macOS (may be empty)
     * @return the detected absolute path, or empty string if not found
     */
    public static String detect(String[] pathNames, String[] windowsPaths, String[] macPaths) {
        // Try PATH first
        for (String name : pathNames) {
            String resolved = resolveOnPath(name);
            if (resolved != null && probe(resolved)) {
                return resolved;
            }
        }

        // Windows well-known locations
        if (Environment.IS_WINDOWS) {
            for (String path : windowsPaths) {
                if (Files.isExecutable(Paths.get(path))) {
                    return path;
                }
            }
        }

        // macOS Homebrew / well-known locations
        if (Environment.IS_MAC_OSX) {
            for (String path : macPaths) {
                if (Files.isExecutable(Paths.get(path))) {
                    return path;
                }
            }
        }

        return "";
    }
}
