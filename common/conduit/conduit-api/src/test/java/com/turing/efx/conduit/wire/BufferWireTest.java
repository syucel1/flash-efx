package com.turing.efx.conduit.wire;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class BufferWireTest {

    @Test
    void roundTripsEveryType() {
        BufferWire out = new BufferWire(4);
        out.writeByte((byte) 7).writeBoolean(true).writeInt(42).writeLong(-9L)
                .writeDouble(1.08512).writeString("EUR/USD").writeString(null).writeString("£");
        BufferWire in = BufferWire.reading(out.toBytes());
        assertEquals(7, in.readByte());
        assertTrue(in.readBoolean());
        assertEquals(42, in.readInt());
        assertEquals(-9L, in.readLong());
        assertEquals(1.08512, in.readDouble());
        assertEquals("EUR/USD", in.readString());
        assertNull(in.readString());
        assertEquals("£", in.readString());
    }
}
