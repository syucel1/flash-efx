package com.turing.efx.conduit.chronicle;

import com.turing.efx.conduit.ChannelSpec;
import com.turing.efx.conduit.Conduit;
import com.turing.efx.conduit.ConduitException;
import com.turing.efx.conduit.MessageHandler;
import com.turing.efx.conduit.Publisher;
import com.turing.efx.conduit.Subscriber;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.openhft.chronicle.queue.ChronicleQueue;
import net.openhft.chronicle.queue.ExcerptAppender;
import net.openhft.chronicle.queue.ExcerptTailer;
import net.openhft.chronicle.queue.RollCycles;
import net.openhft.chronicle.queue.TailerDirection;
import net.openhft.chronicle.queue.impl.single.SingleChronicleQueueBuilder;
import net.openhft.chronicle.wire.DocumentContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Conduit on Chronicle Queue: one queue directory per channel under the base
 * directory. Every message is the codec schema id followed by the body.
 *
 * <p>Read positions are durable: each subscriber records the index it last
 * handled in a small side queue ({@code <channel>.pos.<reader>}) and resumes
 * after it on restart. That is what lets the mock settlement pick up where it
 * stopped on the hand-off channel.
 */
public final class ChronicleConduit implements Conduit {

    private static final Logger LOG = LoggerFactory.getLogger(ChronicleConduit.class);

    private final Path baseDir;
    private final RollCycles rollCycle;
    private final Map<String, ChronicleQueue> queues = new ConcurrentHashMap<>();

    public ChronicleConduit(Path baseDir) {
        this(baseDir, RollCycles.FAST_DAILY);
    }

    public ChronicleConduit(Path baseDir, RollCycles rollCycle) {
        this.baseDir = baseDir;
        this.rollCycle = rollCycle;
    }

    ChronicleQueue queue(String name) {
        return queues.computeIfAbsent(name, n -> {
            LOG.info("opening queue {} in {}", n, baseDir);
            return SingleChronicleQueueBuilder.binary(baseDir.resolve(n)).rollCycle(rollCycle).build();
        });
    }

    @Override
    public <T> Publisher<T> publisher(ChannelSpec<T> spec) {
        return new ChroniclePublisher<>(spec, queue(spec.name()).createAppender());
    }

    @Override
    public <T> Subscriber<T> subscriber(ChannelSpec<T> spec, String readerName) {
        if (!readerName.matches("[a-z0-9][a-z0-9\\-]*")) {
            throw new IllegalArgumentException("bad reader name " + readerName);
        }
        PositionStore positions = new PositionStore(queue(spec.name() + ".pos." + readerName));
        ExcerptTailer tailer = queue(spec.name()).createTailer();
        long last = positions.latest();
        if (last >= 0 && tailer.moveToIndex(last)) {
            // moveToIndex puts us on the last handled message, step over it
            try (DocumentContext dc = tailer.readingDocument()) {
                LOG.debug("{}/{} resuming after {}", spec.name(), readerName, Long.toHexString(dc.index()));
            }
        } else {
            tailer.toStart();
        }
        return new ChronicleSubscriber<>(spec, readerName, tailer, positions);
    }

    @Override
    public void close() {
        queues.values().forEach(q -> {
            try {
                q.close();
            } catch (RuntimeException e) {
                LOG.warn("closing {}", q.file(), e);
            }
        });
        queues.clear();
    }

    private static final class ChroniclePublisher<T> implements Publisher<T> {

        private final ChannelSpec<T> spec;
        private final ExcerptAppender appender;
        private final BytesWire wire = new BytesWire();

        ChroniclePublisher(ChannelSpec<T> spec, ExcerptAppender appender) {
            this.spec = spec;
            this.appender = appender;
        }

        @Override
        public long offer(T message) {
            try (DocumentContext dc = appender.writingDocument()) {
                wire.wrap(dc.wire().bytes());
                wire.writeInt(spec.codec().schemaId());
                spec.codec().encode(message, wire);
            }
            return appender.lastIndexAppended();
        }

        @Override
        public String channel() {
            return spec.name();
        }

        @Override
        public void close() {
            appender.close();
        }
    }

    private static final class ChronicleSubscriber<T> implements Subscriber<T> {

        private final ChannelSpec<T> spec;
        private final String readerName;
        private final ExcerptTailer tailer;
        private final PositionStore positions;
        private final BytesWire wire = new BytesWire();
        private final T reuse;

        ChronicleSubscriber(ChannelSpec<T> spec, String readerName, ExcerptTailer tailer, PositionStore positions) {
            this.spec = spec;
            this.readerName = readerName;
            this.tailer = tailer;
            this.positions = positions;
            this.reuse = spec.codec().newInstance();
        }

        @Override
        public int poll(MessageHandler<T> handler, int limit) {
            int n = 0;
            long lastIndex = -1;
            while (n < limit) {
                try (DocumentContext dc = tailer.readingDocument()) {
                    if (!dc.isPresent()) {
                        break;
                    }
                    if (dc.isMetaData()) {
                        continue;
                    }
                    wire.wrap(dc.wire().bytes());
                    int schema = wire.readInt();
                    if (schema != spec.codec().schemaId()) {
                        throw new ConduitException("schema " + schema + " on " + spec.name()
                                + ", expected " + spec.codec().schemaId());
                    }
                    spec.codec().decode(wire, reuse);
                    lastIndex = dc.index();
                    handler.onMessage(reuse, lastIndex);
                    n++;
                }
            }
            if (lastIndex >= 0) {
                positions.record(lastIndex);
            }
            return n;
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
            tailer.close();
        }
    }

    /** Last handled index per reader, the latest entry wins. */
    private static final class PositionStore {

        private final ExcerptAppender appender;
        private final ExcerptTailer tailer;

        PositionStore(ChronicleQueue queue) {
            this.appender = queue.createAppender();
            this.tailer = queue.createTailer().direction(TailerDirection.BACKWARD);
        }

        void record(long index) {
            try (DocumentContext dc = appender.writingDocument()) {
                dc.wire().bytes().writeLong(index);
            }
        }

        long latest() {
            tailer.toEnd();
            try (DocumentContext dc = tailer.readingDocument()) {
                return dc.isPresent() ? dc.wire().bytes().readLong() : -1;
            }
        }
    }
}
