package org.tvrenamer.controller.net;

import org.tvrenamer.model.AuthRejectedException;

/** Outcome of a Validate button's live check of an API key. */
public enum KeyCheck {
    /** The service accepted the key. */
    VALID,
    /** The service answered and refused the key. */
    REJECTED,
    /** The service could not be asked (timeout, rate limit, server error). */
    UNREACHABLE;

    /**
     * Classify a failed check: only an explicit refusal of the key counts as
     * REJECTED; anything else means the key's status is unknown.
     *
     * @param failure the exception the check failed with
     * @return REJECTED or UNREACHABLE
     */
    public static KeyCheck fromFailure(Exception failure) {
        return (failure instanceof AuthRejectedException) ? REJECTED : UNREACHABLE;
    }
}
