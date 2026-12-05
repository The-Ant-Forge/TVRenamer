package org.tvrenamer.controller;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.tvrenamer.model.TVRenamerIOException;

class HttpConnectionHandler {

    private static final Logger logger = Logger.getLogger(
        HttpConnectionHandler.class.getName()
    );

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(30);
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(60);

    /** Pause before the single retry of a transient (429/5xx/IO) failure. */
    private static final long RETRY_BACKOFF_MILLIS = 500L;

    private static final HttpClient CLIENT = HttpClient.newBuilder()
        .connectTimeout(CONNECT_TIMEOUT)
        .followRedirects(HttpClient.Redirect.NORMAL)
        .build();

    /**
     * Try to keep {@link #downloadUrl} as clean as possible by not doing error handling
     * there.  On any kind of failure, we'll get here.  We may need to re-discover something
     * that was already known, but it's really not an issue, especially since this only
     * happens in the error case.
     *
     * @param statusCode
     *   the HTTP status code from the response, or -1 if no response was received
     * @param url
     *   the URL we tried to download, as a String
     * @param cause
     *   an exception that may give some indication of what went wrong
     * @return
     *   does not actually return anything; always throws an exception
     * @throws TVRenamerIOException in all cases; the fact of this method being called
     *   means something went wrong; creates it from the given arguments
     */
    private String downloadUrlFailed(
        final int statusCode,
        final String url,
        final Exception cause
    ) throws TVRenamerIOException {
        String msg;
        if (cause == null) {
            String category = switch (statusCode / 100) {
                case 4 -> " (client error)";
                case 5 -> " (server error)";
                default -> "";
            };
            msg = "HTTP " + statusCode + category
                + " downloading " + url;
        } else {
            msg = "exception downloading " + url;
        }
        // Not logged above FINE: the caller decides how loud a failure is, and
        // logging here as well put the same failure in the log twice.
        logger.log(Level.FINE, msg, cause);
        throw new TVRenamerIOException(msg, cause);
    }

    /**
     * Download the URL and return as a String
     *
     * @param urlString the URL as a String
     * @return String of the contents
     * @throws TVRenamerIOException when there is an error connecting or reading the URL
     */
    public String downloadUrl(String urlString) throws TVRenamerIOException {
        logger.fine("Downloading URL " + urlString);

        HttpRequest request = HttpRequest.newBuilder()
            .uri(URI.create(urlString))
            .timeout(REQUEST_TIMEOUT)
            .GET()
            .build();

        // One bounded retry for transient failures (429, 5xx, IOException).
        // Other statuses (404 included) are deterministic answers, not retried.
        final int maxAttempts = 2;
        IOException lastIo = null;
        int lastStatus = -1;
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            try {
                HttpResponse<String> response = CLIENT.send(
                    request,
                    HttpResponse.BodyHandlers.ofString()
                );

                int statusCode = response.statusCode();
                if (statusCode >= 200 && statusCode < 300) {
                    String downloaded = response.body();
                    logger.fine("Downloaded " + urlString + " (" + statusCode + ")");
                    if (logger.isLoggable(Level.FINEST)) {
                        logger.log(
                            Level.FINEST,
                            "Url stream:\n{0}",
                            downloaded
                        );
                    }
                    return downloaded;
                }

                lastStatus = statusCode;
                lastIo = null;
                boolean retryable = statusCode == 429 || statusCode >= 500;
                if (!retryable || attempt == maxAttempts) {
                    // Preserve response details for diagnostics.
                    return downloadUrlFailed(statusCode, urlString, null);
                }
            } catch (TVRenamerIOException final_failure) {
                // Already a final answer (downloadUrlFailed): TVRenamerIOException
                // is an IOException, so without this it would be retried and
                // re-wrapped by the handler below.
                throw final_failure;
            } catch (IOException ioe) {
                lastIo = ioe;
                lastStatus = -1;
                if (attempt == maxAttempts) {
                    return downloadUrlFailed(-1, urlString, ioe);
                }
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
                return downloadUrlFailed(-1, urlString, ie);
            }

            logger.fine("Transient failure (status=" + lastStatus
                + ") downloading " + urlString + "; retrying once");
            try {
                Thread.sleep(RETRY_BACKOFF_MILLIS);
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
                return downloadUrlFailed(-1, urlString, ie);
            }
        }
        // Unreachable: every loop path returns or throws; keep javac happy.
        return downloadUrlFailed(lastStatus, urlString, lastIo);
    }
}
