package com.turing.efx.conduit.inmem;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.turing.efx.conduit.ChannelSpec;
import com.turing.efx.conduit.Codec;
import com.turing.efx.conduit.ConduitException;
import com.turing.efx.conduit.Publisher;
import com.turing.efx.conduit.Subscriber;
import com.turing.efx.conduit.wire.WireIn;
import com.turing.efx.conduit.wire.WireOut;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class InMemoryConduitTest {

    static final class Box {
        long value;
    }

    static Codec<Box> codec(int schema) {
        return new Codec<>() {
            public int schemaId() {
                return schema;
            }

            public Box newInstance() {
                return new Box();
            }

            public void encode(Box m, WireOut out) {
                out.writeLong(m.value);
            }

            public void decode(WireIn in, Box into) {
                into.value = in.readLong();
            }
        };
    }

    @Test
    void readersKeepTheirOwnPosition() {
        InMemoryConduit c = new InMemoryConduit();
        ChannelSpec<Box> spec = ChannelSpec.of("test.box", codec(1));
        Publisher<Box> pub = c.publisher(spec);
        Box b = new Box();
        for (int i = 0; i < 5; i++) {
            b.value = i;
            assertEquals(i, pub.offer(b));
        }
        List<Long> a = new ArrayList<>();
        Subscriber<Box> first = c.subscriber(spec, "a");
        assertEquals(3, first.poll((m, p) -> a.add(m.value), 3));
        assertEquals(2, first.poll((m, p) -> a.add(m.value), 10));
        assertEquals(List.of(0L, 1L, 2L, 3L, 4L), a);

        // same name again resumes, a new name starts at the beginning
        assertEquals(0, c.subscriber(spec, "a").poll((m, p) -> { }, 10));
        assertEquals(5, c.subscriber(spec, "b").poll((m, p) -> { }, 10));
    }

    @Test
    void wrongSchemaIsRefused() {
        InMemoryConduit c = new InMemoryConduit();
        c.publisher(ChannelSpec.of("test.mixed", codec(1))).offer(new Box());
        Subscriber<Box> s = c.subscriber(ChannelSpec.of("test.mixed", codec(2)), "x");
        assertThrows(ConduitException.class, () -> s.poll((m, p) -> { }, 1));
    }
}
