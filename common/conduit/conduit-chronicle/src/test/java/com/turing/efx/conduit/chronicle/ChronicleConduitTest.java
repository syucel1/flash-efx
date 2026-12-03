package com.turing.efx.conduit.chronicle;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.turing.efx.conduit.ChannelSpec;
import com.turing.efx.conduit.Codec;
import com.turing.efx.conduit.Publisher;
import com.turing.efx.conduit.wire.WireIn;
import com.turing.efx.conduit.wire.WireOut;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ChronicleConduitTest {

    static final class Msg {
        long n;
        String s;
        double d;
    }

    static final Codec<Msg> CODEC = new Codec<>() {
        public int schemaId() {
            return 9;
        }

        public Msg newInstance() {
            return new Msg();
        }

        public void encode(Msg m, WireOut out) {
            out.writeLong(m.n).writeString(m.s).writeDouble(m.d);
        }

        public void decode(WireIn in, Msg m) {
            m.n = in.readLong();
            m.s = in.readString();
            m.d = in.readDouble();
        }
    };

    static final ChannelSpec<Msg> SPEC = ChannelSpec.of("test.msg", CODEC);

    @TempDir
    Path dir;

    void write(ChronicleConduit c, int from, int to) {
        Publisher<Msg> p = c.publisher(SPEC);
        Msg m = new Msg();
        for (int i = from; i < to; i++) {
            m.n = i;
            m.s = i % 2 == 0 ? "even" : null;
            m.d = i / 10.0;
            p.offer(m);
        }
    }

    @Test
    void roundTripsAndResumesAfterRestart() {
        List<Long> seen = new ArrayList<>();
        try (ChronicleConduit c = new ChronicleConduit(dir)) {
            write(c, 0, 5);
            assertEquals(3, c.subscriber(SPEC, "reader").poll((m, p) -> {
                seen.add(m.n);
                assertEquals(m.n % 2 == 0 ? "even" : null, m.s);
                assertEquals(m.n / 10.0, m.d);
            }, 3));
        }
        // new process, same directory: carries on after message 2
        try (ChronicleConduit c = new ChronicleConduit(dir)) {
            write(c, 5, 7);
            c.subscriber(SPEC, "reader").poll((m, p) -> seen.add(m.n), 100);
            assertEquals(List.of(0L, 1L, 2L, 3L, 4L, 5L, 6L), seen);
            // a different reader starts from the beginning
            assertEquals(7, c.subscriber(SPEC, "other").poll((m, p) -> { }, 100));
        }
    }
}
