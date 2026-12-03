package com.turing.efx.conduit;

import com.turing.efx.conduit.wire.WireIn;
import com.turing.efx.conduit.wire.WireOut;

/**
 * Encodes one message type. Decoding fills a reusable instance so a subscriber
 * can poll without allocating.
 *
 * @param <T> message type
 */
public interface Codec<T> {

    /** Unique per message type, written in front of every message so a reader can check it. */
    int schemaId();

    T newInstance();

    void encode(T message, WireOut out);

    void decode(WireIn in, T into);
}
