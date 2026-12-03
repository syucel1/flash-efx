package com.turing.efx.domain;

import java.util.concurrent.atomic.AtomicLong;

/**
 * Generates platform keys (design doc 03, section 6): a prefix, the node id and
 * a base36 sequence seeded from the start time, so keys stay unique across
 * restarts of the same node without having to store the sequence.
 */
public final class KeyGenerator {

    private final String prefix;
    private final AtomicLong seq;

    public KeyGenerator(char marker, int nodeId, long startEpochMillis) {
        if (nodeId < 0 || nodeId > 99) {
            throw new IllegalArgumentException("node id 0..99");
        }
        this.prefix = marker + String.format("%02d", nodeId);
        this.seq = new AtomicLong(startEpochMillis * 1000L);
    }

    public String next() {
        return prefix + Long.toString(seq.incrementAndGet(), 36).toUpperCase();
    }

    public String next(String suffix) {
        return next() + suffix;
    }
}
