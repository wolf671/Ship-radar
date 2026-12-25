package com.shipradar.signal.application;

/** A source did not answer, or not with what we expect. The message is shown on the dashboard. */
public class SignalSourceException extends RuntimeException {

    private final boolean temporary;

    public SignalSourceException(String message, boolean temporary) {
        super(message);
        this.temporary = temporary;
    }

    /** Whether an immediate second try makes sense. */
    public boolean temporary() {
        return temporary;
    }
}
