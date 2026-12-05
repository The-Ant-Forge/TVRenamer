package org.tvrenamer.controller.util;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Shared utility for running external processes with timeout and output capture.
 *
 * <p>Handles the common pattern of: start process, drain stdout/stderr,
 * wait with timeout, check exit code, clean up on failure.
 */
public final class ProcessRunner {

    private static final Logger logger = Logger.getLogger(ProcessRunner.class.getName());

    private ProcessRunner() {
        // utility class
    }

    /**
     * Result of running an external process.
     *
     * @param success    true if the process exited with code 0 within the timeout
     * @param exitCode   the process exit code, or -1 if it timed out or failed to start
     * @param output     captured stdout+stderr, or empty string on failure
     */
    public record Result(boolean success, int exitCode, String output) {

        /** Convenience: a failed result for when the process could not start. */
        static Result failure() {
            return new Result(false, -1, "");
        }
    }

    /**
     * Run an external command, capturing combined stdout/stderr.
     *
     * @param command        the command and arguments
     * @param timeoutSeconds maximum time to wait for the process
     * @return a {@link Result} with success status, exit code, and output
     */
    public static Result run(List<String> command, int timeoutSeconds) {
        return runStreaming(command, timeoutSeconds, null);
    }

    /**
     * After the process exits, how long to wait for the drain thread to
     * consume remaining buffered output and reach EOF.  Normally EOF arrives
     * immediately; the bound protects against a child process the tool
     * spawned that inherited (and holds open) the output pipe.
     */
    private static final long DRAIN_JOIN_AFTER_EXIT_MILLIS = 5_000L;

    /**
     * After forcibly destroying a timed-out process, how long to wait for the
     * drain thread to observe the pipe closing and finish.
     */
    private static final long DRAIN_JOIN_AFTER_KILL_MILLIS = 2_000L;
    private static final long KILL_WAIT_SECONDS = 2L;

    /**
     * Kill a process and wait up to {@link #KILL_WAIT_SECONDS} for it to die,
     * so callers' temp-file cleanup does not race the dying process's open
     * handles (Windows refuses to delete a file a live process holds).
     */
    static void killAndAwait(Process process) {
        process.destroyForcibly();
        try {
            if (!process.waitFor(KILL_WAIT_SECONDS, TimeUnit.SECONDS)) {
                logger.warning("Process still alive " + KILL_WAIT_SECONDS
                    + "s after destroyForcibly");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /**
     * Run an external command, streaming combined stdout/stderr to the given
     * line consumer as the process produces output.  Use this variant when
     * the caller wants to react to progress or status lines in real time —
     * e.g. parsing a percentage from tool output to drive a per-row progress
     * label.
     *
     * <p>The consumer is invoked on a dedicated output-drain thread (NOT the
     * calling thread), once per output line, so it must be thread-safe.  It
     * should also not block: anything slow inside the consumer pauses output
     * draining and could starve the process if its pipe buffer fills.
     * Exceptions from the consumer are caught and logged at FINE so they
     * don't kill the run.
     *
     * <p>The timeout bounds the entire run.  Output is drained concurrently
     * on the dedicated thread while this thread waits on the process itself,
     * so a tool that hangs mid-run with its output pipe open is killed when
     * the timeout expires.  (Previously the drain ran first, on this thread,
     * and a hung tool blocked forever — the timeout only applied after EOF,
     * by which point the process had almost always already exited.)
     *
     * @param command        the command and arguments
     * @param timeoutSeconds maximum time to wait for the process
     * @param onLine         line consumer (may be null to disable streaming)
     * @return a {@link Result} containing the full captured output as well
     */
    public static Result runStreaming(
            List<String> command,
            int timeoutSeconds,
            Consumer<String> onLine) {
        Process process = null;
        try {
            ProcessBuilder pb = new ProcessBuilder(prepareCommand(command, IS_WINDOWS));
            pb.redirectErrorStream(true);

            process = pb.start();

            // StringBuffer (not StringBuilder): the drain thread writes while
            // this thread may read on join-timeout paths; the join itself
            // provides the happens-before for the normal path.
            final StringBuffer output = new StringBuffer();
            final Process proc = process;
            Thread drain = new Thread(() -> {
                try (BufferedReader reader = new BufferedReader(
                        new InputStreamReader(proc.getInputStream(), StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        output.append(line).append('\n');
                        if (onLine != null) {
                            try {
                                onLine.accept(line);
                            } catch (RuntimeException re) {
                                logger.log(Level.FINE,
                                    "ProcessRunner line consumer threw", re);
                            }
                        }
                    }
                } catch (IOException ioe) {
                    // Expected when a timed-out process is destroyed: the pipe
                    // closes under the reader.  Keep whatever was captured.
                    logger.log(Level.FINE, "ProcessRunner drain ended early", ioe);
                }
            }, "tvrenamer-process-drain");
            drain.setDaemon(true);
            drain.start();

            boolean finished = process.waitFor(timeoutSeconds, TimeUnit.SECONDS);
            if (!finished) {
                logger.warning("Process timed out after " + timeoutSeconds
                    + "s, killing: " + command.get(0));
                killAndAwait(process);
                joinQuietly(drain, DRAIN_JOIN_AFTER_KILL_MILLIS);
                return new Result(false, -1, output.toString());
            }

            joinQuietly(drain, DRAIN_JOIN_AFTER_EXIT_MILLIS);
            int exitCode = process.exitValue();
            return new Result(exitCode == 0, exitCode, output.toString());

        } catch (IOException e) {
            logger.log(Level.FINE, "Failed to run: " + command, e);
            return Result.failure();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            logger.log(Level.FINE, "Interrupted running: " + command, e);
            return Result.failure();
        } finally {
            if (process != null && process.isAlive()) {
                process.destroyForcibly();
            }
        }
    }

    /** True when running on Windows, where argv is flattened to one string. */
    private static final boolean IS_WINDOWS = System.getProperty("os.name", "")
        .toLowerCase(Locale.ROOT).startsWith("windows");

    /**
     * Prepare a command for {@link ProcessBuilder}.  On Windows every argument
     * after the executable is quoted with {@link #quoteWindowsArgument}, so
     * free text (a movie overview containing quotes, say) reaches the child
     * as exactly one argument.  Elsewhere the list is returned unchanged:
     * POSIX passes argv through intact.
     *
     * <p>Batch files ({@code .bat}/{@code .cmd}) are left alone: cmd.exe
     * parses its command line with different rules, and the JDK rejects
     * quoted arguments with embedded quotes for them.  The executable itself
     * is never touched; the JDK quotes it when it contains spaces.
     *
     * @param command the command and arguments
     * @param windows whether to apply Windows quoting (a parameter for tests)
     * @return the command to hand to {@link ProcessBuilder}
     */
    static List<String> prepareCommand(List<String> command, boolean windows) {
        if (!windows || command.isEmpty()) {
            return command;
        }
        String exe = command.get(0);
        String lowerExe = (exe == null) ? "" : exe.toLowerCase(Locale.ROOT);
        if (lowerExe.endsWith(".bat") || lowerExe.endsWith(".cmd")) {
            return command;
        }
        List<String> prepared = new ArrayList<>(command.size());
        prepared.add(exe);
        for (int i = 1; i < command.size(); i++) {
            prepared.add(quoteWindowsArgument(command.get(i)));
        }
        return prepared;
    }

    /**
     * Quote one argument so the Microsoft C runtime (and
     * {@code CommandLineToArgvW}, which follows the same rules for these
     * cases) parses it back to exactly the original string.
     *
     * <p>The JDK on Windows joins argv into a single command line.  It wraps
     * an argument containing a space or tab in quotes but does not escape
     * quotes inside it, so {@code She said "go home" and left} arrived as
     * three arguments.  It also passes through verbatim any argument that
     * already starts and ends with a quote; this method relies on that, so
     * its output is never quoted a second time.
     *
     * <p>Rules: an argument that is non-empty and has no space, tab or quote
     * is returned unchanged (backslashes are literal unless they precede a
     * quote).  Otherwise it is wrapped in quotes; each embedded quote becomes
     * {@code \"}, any backslashes immediately before an embedded quote are
     * doubled, and any backslashes at the end are doubled so the closing
     * quote is not escaped.
     *
     * @param arg the raw argument; null is treated as empty
     * @return the argument as it must appear on the Windows command line
     */
    static String quoteWindowsArgument(String arg) {
        if (arg == null) {
            arg = "";
        }
        if (!arg.isEmpty()
                && arg.indexOf(' ') < 0
                && arg.indexOf('\t') < 0
                && arg.indexOf('"') < 0) {
            return arg;
        }
        StringBuilder sb = new StringBuilder(arg.length() + 8);
        sb.append('"');
        int backslashes = 0;
        for (int i = 0; i < arg.length(); i++) {
            char c = arg.charAt(i);
            if (c == '\\') {
                backslashes++;
                continue;
            }
            if (c == '"') {
                // 2n+1 backslashes: n literal backslashes plus an escaped quote.
                appendBackslashes(sb, backslashes * 2 + 1);
            } else {
                appendBackslashes(sb, backslashes);
            }
            backslashes = 0;
            sb.append(c);
        }
        // Trailing backslashes precede the closing quote: double them.
        appendBackslashes(sb, backslashes * 2);
        sb.append('"');
        return sb.toString();
    }

    private static void appendBackslashes(StringBuilder sb, int count) {
        for (int i = 0; i < count; i++) {
            sb.append('\\');
        }
    }

    /** Bounded, interrupt-preserving join; the drain thread is daemon anyway. */
    private static void joinQuietly(Thread thread, long millis) {
        try {
            thread.join(millis);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
        }
    }
}
