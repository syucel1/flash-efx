package com.turing.efx.conduit;

public class ConduitException extends RuntimeException {

    public ConduitException(String message) {
        super(message);
    }

    public ConduitException(String message, Throwable cause) {
        super(message, cause);
    }
}
