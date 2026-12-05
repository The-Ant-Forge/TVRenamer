package org.tvrenamer.model;

/**
 * A lookup failure that may well succeed if tried again later: the provider
 * was rate limiting (HTTP 429), had a server error (5xx), could not be
 * reached, or sent back something that is not a provider response (a proxy
 * or captive-portal page).
 *
 * <p>Callers must not cache such a failure for the session as "not found" or
 * "listings failed".
 */
public class TransientIOException extends TVRenamerIOException {

    public TransientIOException(String message) {
        super(message);
    }

    public TransientIOException(String message, Throwable cause) {
        super(message, cause);
    }

    /**
     * @param t any throwable, or null
     * @return true if t, or anything in its cause chain, is a TransientIOException
     */
    public static boolean isTransient(Throwable t) {
        for (Throwable c = t; c != null; c = c.getCause()) {
            if (c instanceof TransientIOException) {
                return true;
            }
            if (c.getCause() == c) {
                break;
            }
        }
        return false;
    }
}
