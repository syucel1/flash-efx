package com.turing.efx.conduit.inmem;

import com.turing.efx.conduit.ChannelSpec;
import com.turing.efx.conduit.Conduit;
import com.turing.efx.conduit.ConduitException;
import com.turing.efx.conduit.MessageHandler;
import com.turing.efx.conduit.Publisher;
import com.turing.efx.conduit.Subscriber;
import com.turing.efx.conduit.wire.BufferWire;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Keeps every channel as an append only list of encoded messages. Messages go
 * through the codec on the way in and out, so tests exercise the same bytes a
 * durable binding would store. Read positions are kept per reader name for the
 * life of the instance.
 */
public final class InMemoryConduit implements Conduit {

    private final Map<String, Log> logs = new ConcurrentHashMap<>();
    private final Map<String, AtomicLong> positions = new ConcurrentHashMap<>();
    private volatile boolean closed;

    private Log log(String name) {
        return logs.computeIfAbsent(name, n -> new Log());
    }

    @Override
    public <T> Publisher<T> publisher(ChannelSpec<T> spec) {
        Log log = log(spec.name());
        return new Publisher<>() {
            private final BufferWire wire = new BufferWire(256);

            @Override
            public long offer(T message) {
                if (closed) {
                    return CLOSED;
                }
                wire.clear();
                wire.writeInt(spec.codec().schemaId());
                spec.codec().encode(message, wire);
                return log.append(wire.toBytes());
            }

            @Override
            public String channel() {
                return spec.name();
            }

            @Override
            public void close() {
            }
        };
    }

    @Override
    public <T> Subscriber<T> subscriber(ChannelSpec<T> spec, String readerName) {
        Log log = log(spec.name());
        AtomicLong position = positions.computeIfAbsent(spec.name() + "/" + readerName, k -> new AtomicLong());
        T reuse = spec.codec().newInstance();
        return new Subscriber<>() {
            @Override
            public int poll(MessageHandler<T> handler, int limit) {
                int done = 0;
                while (done < limit) {
                    long pos = position.get();
                    byte[] bytes = log.get(pos);
                    if (bytes == null) {
                        break;
                    }
                    BufferWire in = BufferWire.reading(bytes);
                    int schema = in.readInt();
                    if (schema != spec.codec().schemaId()) {
                        throw new ConduitException("schema " + schema + " on " + spec.name()
                                + ", expected " + spec.codec().schemaId());
                    }
                    spec.codec().decode(in, reuse);
                    position.set(pos + 1);
                    handler.onMessage(reuse, pos);
                    done++;
                }
                return done;
            }

            @Override
            public String channel() {
                return spec.name();
            }

            @Override
            public String readerName() {
                return readerName;
            }

            @Override
            public void close() {
            }
        };
    }

    /** Number of messages written to a channel, handy in tests. */
    public long size(String channel) {
        Log log = logs.get(channel);
        return log == null ? 0 : log.size();
    }

    @Override
    public void close() {
        closed = true;
    }

    private static final class Log {
        private final List<byte[]> entries = new ArrayList<>();

        synchronized long append(byte[] bytes) {
            entries.add(bytes);
            return entries.size() - 1;
        }

        synchronized byte[] get(long index) {
            return index < entries.size() ? entries.get((int) index) : null;
        }

        synchronized long size() {
            return entries.size();
        }
    }
}
