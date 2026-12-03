package com.turing.efx.conduit;

/**
 * Reads one channel. Polled from the owning event loop. A named subscriber
 * resumes from where it stopped when the binding is durable.
 */
public interface Subscriber<T> extends AutoCloseable {

    /** @return number of messages handled, 0 when nothing was waiting */
    int poll(MessageHandler<T> handler, int limit);

    String channel();

    String readerName();

    @Override
    void close();
}
