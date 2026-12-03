package com.turing.efx.conduit.wire;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;

/**
 * Heap {@link ByteBuffer} backed wire, grows on write. Used by the in-memory
 * binding and by codec tests.
 */
public final class BufferWire implements WireOut, WireIn {

    private ByteBuffer buffer;

    public BufferWire(int initialCapacity) {
        this.buffer = ByteBuffer.allocate(initialCapacity);
    }

    private BufferWire(ByteBuffer buffer) {
        this.buffer = buffer;
    }

    /** Wraps bytes for reading. */
    public static BufferWire reading(byte[] bytes) {
        return new BufferWire(ByteBuffer.wrap(bytes));
    }

    public BufferWire clear() {
        buffer.clear();
        return this;
    }

    public byte[] toBytes() {
        byte[] out = new byte[buffer.position()];
        System.arraycopy(buffer.array(), 0, out, 0, out.length);
        return out;
    }

    private void ensure(int bytes) {
        if (buffer.remaining() < bytes) {
            int newCap = Math.max(buffer.capacity() * 2, buffer.position() + bytes);
            ByteBuffer bigger = ByteBuffer.allocate(newCap);
            buffer.flip();
            bigger.put(buffer);
            buffer = bigger;
        }
    }

    @Override
    public WireOut writeByte(byte value) {
        ensure(1);
        buffer.put(value);
        return this;
    }

    @Override
    public WireOut writeBoolean(boolean value) {
        return writeByte(value ? (byte) 1 : (byte) 0);
    }

    @Override
    public WireOut writeInt(int value) {
        ensure(4);
        buffer.putInt(value);
        return this;
    }

    @Override
    public WireOut writeLong(long value) {
        ensure(8);
        buffer.putLong(value);
        return this;
    }

    @Override
    public WireOut writeDouble(double value) {
        ensure(8);
        buffer.putDouble(value);
        return this;
    }

    @Override
    public WireOut writeString(CharSequence value) {
        if (value == null) {
            return writeInt(-1);
        }
        byte[] bytes = value.toString().getBytes(StandardCharsets.UTF_8);
        writeInt(bytes.length);
        ensure(bytes.length);
        buffer.put(bytes);
        return this;
    }

    @Override
    public byte readByte() {
        return buffer.get();
    }

    @Override
    public boolean readBoolean() {
        return buffer.get() != 0;
    }

    @Override
    public int readInt() {
        return buffer.getInt();
    }

    @Override
    public long readLong() {
        return buffer.getLong();
    }

    @Override
    public double readDouble() {
        return buffer.getDouble();
    }

    @Override
    public String readString() {
        int len = buffer.getInt();
        if (len < 0) {
            return null;
        }
        String s = new String(buffer.array(), buffer.arrayOffset() + buffer.position(), len, StandardCharsets.UTF_8);
        buffer.position(buffer.position() + len);
        return s;
    }
}
