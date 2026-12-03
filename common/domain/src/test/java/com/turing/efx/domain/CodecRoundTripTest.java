package com.turing.efx.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.turing.efx.conduit.Codec;
import com.turing.efx.conduit.wire.BufferWire;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

class CodecRoundTripTest {

    static <T> T roundTrip(Codec<T> codec, T msg) {
        BufferWire w = new BufferWire(32);
        codec.encode(msg, w);
        T out = codec.newInstance();
        codec.decode(BufferWire.reading(w.toBytes()), out);
        return out;
    }

    @Test
    void ladder() {
        PriceLadder l = new PriceLadder();
        l.pair = "EURUSD";
        l.seq = 12;
        l.sourceNanos = 99;
        l.mid = 1.085;
        l.addRung(1e6, 1.08498, 1.08502).addRung(5e6, 1.08495, 1.08505);
        assertEquals(l, roundTrip(PriceLadder.CODEC, l));
    }

    @Test
    void orderAndExec() {
        ClientOrder o = new ClientOrder();
        o.clOrdId = "C1";
        o.session = "ACME-FIX";
        o.account = "ACME";
        o.pair = "EURUSD";
        o.side = Side.SELL;
        o.amount = 1e6;
        o.price = 1.08498;
        o.type = OrderType.PREVIOUSLY_QUOTED;
        o.quoteKey = "Q0700A3K9F21Z.1C";
        ClientOrder back = roundTrip(ClientOrder.CODEC, o);
        assertEquals(o.toString(), back.toString());

        ExecReport e = new ExecReport().from(o, "O07ABC");
        e.status = ExecStatus.REJECTED;
        e.reason = "QUOTE_EXPIRED";
        ExecReport eb = roundTrip(ExecReport.CODEC, e);
        assertEquals(ExecStatus.REJECTED, eb.status);
        assertEquals("QUOTE_EXPIRED", eb.reason);
        assertNull(eb.dealKey);
    }

    @Test
    void deal() {
        Deal d = new Deal();
        d.dealKey = "D07X";
        d.side = Side.BUY;
        d.amount = 2e6;
        d.rate = 1.08502;
        d.pair = "EURUSD";
        Deal b = roundTrip(Deal.CODEC, d);
        assertEquals(d.toString(), b.toString());
        assertEquals(2_170_040.0, b.contraAmount(), 1e-6);
    }

    @Test
    void spotSkipsTheWeekend() {
        // Thursday trade -> Monday spot
        assertEquals(LocalDate.of(2026, 12, 7), ValueDates.spot("EURUSD", LocalDate.of(2026, 12, 3)));
        assertEquals(LocalDate.of(2026, 12, 4), ValueDates.spot("USDCAD", LocalDate.of(2026, 12, 3)));
    }

    @Test
    void keysAreUnique() {
        KeyGenerator g = new KeyGenerator('D', 7, 1_000);
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < 1000; i++) {
            seen.add(g.next());
        }
        assertEquals(1000, seen.size());
        assertNotEquals(g.next(), g.next());
        assertEquals('D', g.next().charAt(0));
    }
}
