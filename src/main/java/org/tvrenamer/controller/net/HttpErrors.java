package org.tvrenamer.controller.net;

import java.io.IOException;
import org.tvrenamer.model.TVRenamerIOException;
import org.tvrenamer.model.TransientIOException;

/** Maps HTTP outcomes to the exception types callers act on. */
public final class HttpErrors {

    private HttpErrors() {}

    /** @return true for statuses worth retrying: 429 and 5xx */
    public static boolean isRetryable(int status) {
        return status == 429 || (status >= 500 && status <= 599);
    }

    /**
     * Exception for a non-success status. Never pass a URL that carries a key
     * in {@code message}.
     *
     * @param status the HTTP status
     * @param message what failed, without credentials
     * @return a TransientIOException for 429/5xx, otherwise a TVRenamerIOException
     */
    public static TVRenamerIOException forStatus(int status, String message) {
        return isRetryable(status)
            ? new TransientIOException(message)
            : new TVRenamerIOException(message);
    }

    /**
     * Exception for a transport failure (no usable response). Such failures
     * are transient: the network or the service may be back later.
     *
     * @param message what failed, without credentials
     * @param cause the transport exception
     * @return a TransientIOException
     */
    public static TVRenamerIOException forIo(String message, IOException cause) {
        return new TransientIOException(message, cause);
    }
}
