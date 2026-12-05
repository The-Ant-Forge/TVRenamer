package org.tvrenamer.model;

/**
 * The provider answered and refused the configured API key or token (for
 * example HTTP 401). Unlike a {@link TransientIOException}, retrying with the
 * same key will not help.
 */
public class AuthRejectedException extends TVRenamerIOException {

    public AuthRejectedException(String message) {
        super(message);
    }
}
