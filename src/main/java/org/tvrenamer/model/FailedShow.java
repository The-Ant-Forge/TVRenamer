package org.tvrenamer.model;

import java.net.SocketTimeoutException;

public class FailedShow extends ShowOption {

    private final TVRenamerIOException err;
    private final boolean didTimeout;
    private final boolean selectionRequired;

    /**
     * Create a FailedShow
     *
     * A FailedShow is a stand-in object that we use when we do not have any
     * better options.  It contains enough information to know what we were
     * looking for, and give us some idea what went wrong.
     *
     * @param name
     *   the name of the show we were looking for (and did not find)
     * @param err
     *   an exception, if one occurred while trying to look for the show;
     *   certainly may be null
     */
    public FailedShow(String name, TVRenamerIOException err) {
        this(name, err, false);
    }

    /**
     * Create a FailedShow, saying whether the lookup is merely waiting for the
     * user to choose between several matches.
     *
     * @param name
     *   the name of the show we were looking for
     * @param err
     *   an exception, if one occurred; may be null
     * @param selectionRequired
     *   true if the provider found several candidates and the user must pick
     *   one; such a result is not an error to show
     */
    public FailedShow(String name, TVRenamerIOException err, boolean selectionRequired) {
        super(null, name);
        this.err = err;
        this.selectionRequired = selectionRequired;
        boolean timeout = false;
        Throwable exception = err;
        while (exception != null) {
            if (exception instanceof SocketTimeoutException) {
                timeout = true;
                break;
            }
            exception = exception.getCause();
        }
        this.didTimeout = timeout;
    }

    /**
     * Return whether the failure to look up the show was due to a timeout
     * trying to download data from the provider.
     *
     * @return true if we timed out trying to look up the show; false otherwise
     */
    public boolean isTimeout() {
        return didTimeout;
    }

    /**
     * @return true if the lookup is waiting for the user to choose between
     *     several matches (a typed flag, so callers need not match message text)
     */
    public boolean isSelectionRequired() {
        return selectionRequired;
    }

    @Override
    public String toString() {
        return name + " (" + err + ") [FailedShow]";
    }
}
