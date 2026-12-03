package com.turing.efx.conduit;

/**
 * Entry point of the messaging layer. Components only ever talk to this
 * interface; which transport sits behind it is decided when the process starts.
 */
public interface Conduit extends AutoCloseable {

    <T> Publisher<T> publisher(ChannelSpec<T> spec);

    /**
     * @param readerName unique per reading component, durable bindings use it to
     *                   remember the read position
     */
    <T> Subscriber<T> subscriber(ChannelSpec<T> spec, String readerName);

    @Override
    void close();
}
