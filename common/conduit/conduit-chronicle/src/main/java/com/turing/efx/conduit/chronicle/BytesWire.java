package com.turing.efx.conduit.chronicle;

import com.turing.efx.conduit.wire.WireIn;
import com.turing.efx.conduit.wire.WireOut;
import java.nio.charset.StandardCharsets;
import net.openhft.chronicle.bytes.Bytes;

/**
 * Our wire on top of Chronicle {@link Bytes}, re-pointed at the current
 * document each time. Uses only the plain read/write calls so it does not
 * depend on Chronicle's own string or stop bit encodings.
 */
final class BytesWire implements WireOut, WireIn {

    private Bytes<?> bytes;

    BytesWire wrap(Bytes<?> b) {
        this.bytes = b;
        return this;
    }

    @Override
    public WireOut writeByte(byte value) {
        bytes.writeByte(value);
        return this;
    }

    @Override
    public WireOut writeBoolean(boolean value) {
        bytes.writeByte(value ? (byte) 1 : (byte) 0);
        return this;
    }

    @Override
    public WireOut writeInt(int value) {
        bytes.writeInt(value);
        return this;
    }

    @Override
    public WireOut writeLong(long value) {
        bytes.writeLong(value);
        return this;
    }

    @Override
    public WireOut writeDouble(double value) {
        bytes.writeLong(Double.doubleToRawLongBits(value));
        return this;
    }

    @Override
    public WireOut writeString(CharSequence value) {
        if (value == null) {
            bytes.writeInt(-1);
            return this;
        }
        byte[] b = value.toString().getBytes(StandardCharsets.UTF_8);
        bytes.writeInt(b.length);
        bytes.write(b);
        return this;
    }

    @Override
    public byte readByte() {
        return bytes.readByte();
    }

    @Override
    public boolean readBoolean() {
        return bytes.readByte() != 0;
    }

    @Override
    public int readInt() {
        return bytes.readInt();
    }

    @Override
    public long readLong() {
        return bytes.readLong();
    }

    @Override
    public double readDouble() {
        return Double.longBitsToDouble(bytes.readLong());
    }

    @Override
    public String readString() {
        int len = bytes.readInt();
        if (len < 0) {
            return null;
        }
        byte[] b = new byte[len];
        bytes.read(b);
        return new String(b, StandardCharsets.UTF_8);
    }
}
