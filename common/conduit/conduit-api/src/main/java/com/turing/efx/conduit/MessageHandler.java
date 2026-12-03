package com.turing.efx.conduit;

@FunctionalInterface
public interface MessageHandler<T> {

    /**
     * @param message  decoded message, the instance is reused, copy what you keep
     * @param position position of the message in the channel
     */
    void onMessage(T message, long position);
}
