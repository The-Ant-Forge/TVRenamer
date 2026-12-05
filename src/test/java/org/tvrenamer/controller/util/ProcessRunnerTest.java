package org.tvrenamer.controller.util;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

/**
 * Tests for {@link ProcessRunner}.
 *
 * <p>External commands use only the {@code java} launcher (guaranteed present
 * on the build machine) so the tests stay portable.  The timeout tests run a
 * tiny single-file program via the JDK 11+ source launcher.
 */
public class ProcessRunnerTest {

    @Test
    public void testSuccessfulCommand() {
        // "java -version" should succeed on any system with JDK installed.
        ProcessRunner.Result result = ProcessRunner.run(
            List.of("java", "-version"), 10
        );
        assertTrue(result.success(), "java -version should succeed");
        assertEquals(0, result.exitCode());
    }

    @Test
    public void testFailedCommand() {
        // A command that doesn't exist should fail gracefully.
        ProcessRunner.Result result = ProcessRunner.run(
            List.of("nonexistent_command_12345"), 5
        );
        assertFalse(result.success(), "nonexistent command should fail");
    }

    @Test
    public void testOutputCapture() {
        // "java -version" outputs version info to stderr (merged via redirectErrorStream).
        ProcessRunner.Result result = ProcessRunner.run(
            List.of("java", "-version"), 10
        );
        assertTrue(result.success());
        assertNotNull(result.output());
        assertFalse(result.output().isBlank(), "should capture version output");
    }

    @Test
    public void testFailureResult() {
        ProcessRunner.Result failure = ProcessRunner.Result.failure();
        assertFalse(failure.success());
        assertEquals(-1, failure.exitCode());
        assertEquals("", failure.output());
    }

    @Test
    public void testNonZeroExitCode() {
        // "java --invalid-flag" should fail with non-zero exit.
        ProcessRunner.Result result = ProcessRunner.run(
            List.of("java", "--invalid-flag-xyz"), 10
        );
        assertFalse(result.success());
        assertNotEquals(0, result.exitCode());
    }

    // ---------- Round-4 #1: timeout enforcement while output is open ----------

    /** Compile the shared Sleeper fixture (prints "started", sleeps 60 s). */
    private static void compileSleeper(Path dir) throws IOException {
        Path sleeper = dir.resolve("Sleeper.java");
        Files.writeString(sleeper, """
            public class Sleeper {
                public static void main(String[] args) throws Exception {
                    System.out.println("started");
                    System.out.flush();
                    Thread.sleep(60_000);
                }
            }
            """);
        // Precompiled so child-JVM startup is the only latency inside the
        // timed run (the source launcher's compile step alone exceeded short
        // timeouts on loaded CI runners).
        ProcessRunner.Result compiled = ProcessRunner.run(
            List.of("javac", "-d", dir.toString(), sleeper.toString()), 60
        );
        assertTrue(compiled.success(),
            "test setup: javac must compile Sleeper: " + compiled.output());
    }

    /**
     * Pins the drain-thread fix: a process that hangs mid-run while keeping
     * its stdout pipe open must be killed when the timeout expires.  Before
     * the fix, the output drain ran on the calling thread ahead of the timed
     * wait, so this test would block for the full sleep (60 s).
     *
     * <p>Deliberately does NOT assert on captured output: with a tight
     * timeout, whether the child got to print before the kill is a race
     * (it lost that race on loaded CI runners).  Output capture is pinned
     * separately below with a timeout long enough to be deterministic.
     */
    @Test
    public void testTimeoutKillsHungProcessWithOpenPipe(@TempDir Path dir)
            throws IOException {
        compileSleeper(dir);

        long begin = System.nanoTime();
        ProcessRunner.Result result = ProcessRunner.run(
            List.of("java", "-cp", dir.toString(), "Sleeper"), 2
        );
        long elapsedMillis = (System.nanoTime() - begin) / 1_000_000L;

        assertFalse(result.success(), "hung process must be reported as failed");
        assertEquals(-1, result.exitCode(), "timeout is reported as exit -1");
        // Generous bound for slow CI; the essential claim is "nowhere near 60s".
        assertTrue(elapsedMillis < 30_000,
            "timeout must bound the run; took " + elapsedMillis + " ms");
    }

    /**
     * Output produced before a timeout kill must still be captured.  The
     * 8 s budget gives the child JVM ample time to start and print even on
     * a loaded runner, while remaining far below the 60 s sleep — so the
     * kill still demonstrably happens mid-hang.
     */
    @Test
    public void testOutputBeforeTimeoutKillIsCaptured(@TempDir Path dir)
            throws IOException {
        compileSleeper(dir);

        long begin = System.nanoTime();
        ProcessRunner.Result result = ProcessRunner.run(
            List.of("java", "-cp", dir.toString(), "Sleeper"), 8
        );
        long elapsedMillis = (System.nanoTime() - begin) / 1_000_000L;

        assertFalse(result.success(), "hung process must be reported as failed");
        assertTrue(elapsedMillis < 40_000,
            "timeout must bound the run; took " + elapsedMillis + " ms");
        assertTrue(result.output().contains("started"),
            "output produced before the hang must still be captured");
    }

    /**
     * The streaming consumer receives lines as they are produced (now on the
     * drain thread), and the captured output matches what the consumer saw.
     */
    @Test
    public void testRunStreamingDeliversLinesToConsumer() {
        List<String> seen = new CopyOnWriteArrayList<>();
        ProcessRunner.Result result = ProcessRunner.runStreaming(
            List.of("java", "-version"), 10, seen::add
        );

        assertTrue(result.success());
        assertFalse(seen.isEmpty(), "consumer must receive at least one line");
        for (String line : seen) {
            assertTrue(result.output().contains(line),
                "every consumed line must appear in the captured output");
        }
    }

    /** A throwing consumer must not kill the run or corrupt the result. */
    @Test
    public void testRunStreamingSurvivesThrowingConsumer() {
        ProcessRunner.Result result = ProcessRunner.runStreaming(
            List.of("java", "-version"), 10,
            line -> {
                throw new IllegalStateException("consumer failure");
            }
        );

        assertTrue(result.success(),
            "a throwing line consumer must not fail the process run");
        assertFalse(result.output().isBlank());
    }

    // ---------- Round-5 #17: Windows argv quoting ----------

    @Test
    public void testQuoteLeavesPlainArgumentsAlone() {
        assertEquals("--title", ProcessRunner.quoteWindowsArgument("--title"));
        assertEquals("title=Solar", ProcessRunner.quoteWindowsArgument("title=Solar"));
        // Backslashes not followed by a quote are literal: no doubling.
        assertEquals("C:\\Media\\Solar\\", ProcessRunner.quoteWindowsArgument("C:\\Media\\Solar\\"));
    }

    @Test
    public void testQuoteWrapsSpacesAndTabs() {
        assertEquals("\"Solar Drift\"", ProcessRunner.quoteWindowsArgument("Solar Drift"));
        assertEquals("\"a\tb\"", ProcessRunner.quoteWindowsArgument("a\tb"));
    }

    @Test
    public void testQuoteEmptyAndNull() {
        assertEquals("\"\"", ProcessRunner.quoteWindowsArgument(""));
        assertEquals("\"\"", ProcessRunner.quoteWindowsArgument(null));
    }

    @Test
    public void testQuoteEscapesEmbeddedQuotes() {
        assertEquals("\"She said \\\"go home now\\\" and left\"",
            ProcessRunner.quoteWindowsArgument("She said \"go home now\" and left"));
        // A quote with no whitespace still needs escaping, or the child drops it.
        assertEquals("\"say\\\"hi\"", ProcessRunner.quoteWindowsArgument("say\"hi"));
        // An argument that already looks quoted is data, not pre-quoting.
        assertEquals("\"\\\"x\\\"\"", ProcessRunner.quoteWindowsArgument("\"x\""));
        assertEquals("\"\\\"\"", ProcessRunner.quoteWindowsArgument("\""));
    }

    @Test
    public void testQuoteDoublesBackslashesBeforeQuotes() {
        // a\"b  ->  "a\\\"b": one literal backslash (doubled) plus escaped quote.
        assertEquals("\"a\\\\\\\"b\"", ProcessRunner.quoteWindowsArgument("a\\\"b"));
        // Trailing backslash inside a wrapped argument is doubled so it does
        // not escape the closing quote.
        assertEquals("\"C:\\Media Files\\\\\"",
            ProcessRunner.quoteWindowsArgument("C:\\Media Files\\"));
        // Backslashes in the middle stay single.
        assertEquals("\"C:\\Media Files\\x.mp4\"",
            ProcessRunner.quoteWindowsArgument("C:\\Media Files\\x.mp4"));
    }

    @Test
    public void testPrepareCommandQuotesArgumentsButNotExecutable() {
        List<String> cmd = List.of("C:\\Program Files\\Tool\\tool.exe",
            "--longdesc", "He said \"no\"");
        List<String> prepared = ProcessRunner.prepareCommand(cmd, true);
        assertEquals(List.of("C:\\Program Files\\Tool\\tool.exe",
            "--longdesc", "\"He said \\\"no\\\"\""), prepared);
    }

    @Test
    public void testPrepareCommandUnchangedOffWindowsAndForBatchFiles() {
        List<String> cmd = List.of("tool", "a \"b\"");
        assertSame(cmd, ProcessRunner.prepareCommand(cmd, false));
        List<String> bat = List.of("C:\\Tools\\wrap.cmd", "a \"b\"");
        assertSame(bat, ProcessRunner.prepareCommand(bat, true));
        List<String> empty = List.of();
        assertSame(empty, ProcessRunner.prepareCommand(empty, true));
    }

    /**
     * End-to-end on Windows: a child JVM (whose launcher parses its command
     * line with the Microsoft rules) must receive every argument intact.
     * Before the fix the first argument arrived as three.
     */
    @Test
    @EnabledOnOs(OS.WINDOWS)
    public void testChildReceivesArgumentsIntactOnWindows(@TempDir Path dir)
            throws IOException {
        Path src = dir.resolve("ArgEcho.java");
        Files.writeString(src, """
            public class ArgEcho {
                public static void main(String[] args) {
                    System.out.println("count=" + args.length);
                    for (String a : args) {
                        System.out.println("<" + a + ">");
                    }
                }
            }
            """);
        ProcessRunner.Result compiled = ProcessRunner.run(
            List.of("javac", "-d", dir.toString(), src.toString()), 60);
        assertTrue(compiled.success(), "test setup: javac must compile ArgEcho: "
            + compiled.output());

        List<String> args = List.of(
            "She said \"go home now\" and left",
            "say\"hi",
            "\"already quoted\"",
            "C:\\Media Files\\",
            "a\\\"b",
            "",
            "plain",
            "tab\there");
        List<String> cmd = new ArrayList<>(List.of("java", "-cp", dir.toString(), "ArgEcho"));
        cmd.addAll(args);
        ProcessRunner.Result result = ProcessRunner.run(cmd, 60);
        assertTrue(result.success(), "child must run: " + result.output());

        List<String> lines = result.output().lines().toList();
        assertEquals("count=" + args.size(), lines.get(0), result.output());
        for (int i = 0; i < args.size(); i++) {
            assertEquals("<" + args.get(i) + ">", lines.get(i + 1));
        }
    }

    /** Round-5 #45: the killed process is dead by the time the kill returns. */
    @Test
    public void testKillAndAwaitLeavesTheProcessDead(@TempDir Path dir) throws IOException {
        compileSleeper(dir);
        Process p = new ProcessBuilder("java", "-cp", dir.toString(), "Sleeper")
            .redirectErrorStream(true).start();
        try {
            assertTrue(p.isAlive());
            ProcessRunner.killAndAwait(p);
            assertFalse(p.isAlive(), "process must be gone once killAndAwait returns");
        } finally {
            p.destroyForcibly();
        }
    }
}
