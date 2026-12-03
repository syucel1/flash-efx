package com.turing.efx.conduit.wire;

/**
 * Write side of a message body. Bindings wrap their own buffer type in this so
 * codecs never see the transport library.
 */
public interface WireOut {

    WireOut writeByte(byte value);

    WireOut writeBoolean(boolean value);

    WireOut writeInt(int value);

    WireOut writeLong(long value);

    WireOut writeDouble(double value);

    /** Length prefixed UTF-8, null is written as length -1. */
    WireOut writeString(CharSequence value);
}
