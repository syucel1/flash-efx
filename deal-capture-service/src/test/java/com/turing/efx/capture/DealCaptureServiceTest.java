package com.turing.efx.capture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.turing.efx.conduit.inmem.InMemoryConduit;
import com.turing.efx.domain.Channels;
import com.turing.efx.domain.Deal;
import com.turing.efx.domain.DealDocument;
import com.turing.efx.domain.Side;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class DealCaptureServiceTest {

    static Deal deal(String key) {
        Deal d = new Deal();
        d.dealKey = key;
        d.orderKey = "O07A";
        d.clOrdId = "C1";
        d.account = "ACME";
        d.session = "ACME-FIX";
        d.pair = "EURUSD";
        d.side = Side.BUY;
        d.amount = 2_000_000;
        d.rate = 1.08503;
        d.mid = 1.085;
        d.quoteKey = "Q0700K.1";
        d.tradeDate = "20261203";
        d.valueDate = "20261207";
        d.execNanos = 1_796_300_000_000_000_000L;
        d.holdMillis = 20;
        return d;
    }

    @Test
    void buildsTheDocument() {
        String xml = new DealDocumentBuilder().build(deal("D261203071"), "EFX-EURUSD");
        assertTrue(xml.contains("<dealKey>D261203071</dealKey>"), xml);
        assertTrue(xml.contains("<dealtAmount ccy=\"EUR\">2000000.00</dealtAmount>"), xml);
        assertTrue(xml.contains("<contraAmount ccy=\"USD\">2170060.00</contraAmount>"), xml);
        assertTrue(xml.contains("<valueDate>2026-12-07</valueDate>"), xml);
        assertTrue(xml.contains("<allInRate>1.08503</allInRate>"), xml);
    }

    @Test
    void capturesOnceAndHandsOff() {
        InMemoryConduit c = new InMemoryConduit();
        DealCaptureService svc = new DealCaptureService(c, "EFX");
        c.publisher(Channels.DEAL_ACCEPTED).offer(deal("D1"));
        c.publisher(Channels.DEAL_ACCEPTED).offer(deal("D1"));
        c.publisher(Channels.DEAL_ACCEPTED).offer(deal("D2"));
        svc.doWork();
        assertEquals(2, svc.captured());
        assertEquals(1, svc.duplicates());

        List<String> docs = new ArrayList<>();
        c.subscriber(Channels.SETTLEMENT_HANDOFF, "t").poll((DealDocument d, long p) -> docs.add(d.dealKey), 10);
        assertEquals(List.of("D1", "D2"), docs);
        assertEquals(2, c.size(Channels.DEAL_STREAM.name()));
    }
}
