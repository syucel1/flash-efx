package com.turing.efx.conduit.wire;

/** Read side of a message body, mirror of {@link WireOut}. */
public interface WireIn {

    byte readByte();

    boolean readBoolean();

    int readInt();

    long readLong();

    double readDouble();

    /** @return the string, or null when written as null */
    String readString();
}
