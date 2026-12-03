package com.turing.efx.conduit;

/** Writes messages to one channel. Not thread safe, one publisher per writing thread. */
public interface Publisher<T> extends AutoCloseable {

    long BACK_PRESSURED = -1;
    long NOT_CONNECTED = -2;
    long CLOSED = -3;

    /**
     * @return position of the written message (>= 0) or one of the negative codes
     */
    long offer(T message);

    String channel();

    @Override
    void close();
}
