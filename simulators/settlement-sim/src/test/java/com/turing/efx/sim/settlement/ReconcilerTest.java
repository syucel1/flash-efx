package com.turing.efx.sim.settlement;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.turing.efx.conduit.inmem.InMemoryConduit;
import com.turing.efx.domain.Channels;
import com.turing.efx.domain.Deal;
import com.turing.efx.domain.DealDocument;
import com.turing.efx.domain.ExecReport;
import com.turing.efx.domain.ExecStatus;
import com.turing.efx.domain.Side;
import java.util.List;
import org.junit.jupiter.api.Test;

class ReconcilerTest {

    static final String XML = """
            <?xml version="1.0" encoding="UTF-8"?><fxDeal xmlns="urn:turing:efx:deal:1" version="1">
            <header><dealKey>%s</dealKey><tradeDate>2026-12-03</tradeDate></header>
            <party><account>ACME</account></party>
            <product type="SPOT"><pair>EURUSD</pair><clientSide>BUY</clientSide></product>
            <leg><valueDate>2026-12-07</valueDate><dealtAmount ccy="EUR">%s</dealtAmount>
            <contraAmount ccy="USD">1085030.00</contraAmount><allInRate>1.08503</allInRate></leg></fxDeal>
            """;

    InMemoryConduit c = new InMemoryConduit();
    SettlementSimulator settlement = new SettlementSimulator(c);
    Reconciler recon = new Reconciler(c, List.of("fix"), settlement);

    void fill(String key, double amount) {
        ExecReport e = new ExecReport();
        e.clOrdId = "C";
        e.side = Side.BUY;
        e.status = ExecStatus.FILLED;
        e.dealKey = key;
        e.account = "ACME";
        e.amount = amount;
        e.price = 1.08503;
        e.valueDate = "20261207";
        c.publisher(Channels.execs("fix")).offer(e);
    }

    void book(String key) {
        Deal d = new Deal();
        d.dealKey = key;
        d.account = "ACME";
        d.side = Side.BUY;
        d.amount = 1e6;
        d.rate = 1.08503;
        d.valueDate = "20261207";
        c.publisher(Channels.DEAL_STREAM).offer(d);
    }

    void settle(String key, String amount) {
        DealDocument doc = new DealDocument();
        doc.dealKey = key;
        doc.xml = XML.formatted(key, amount).strip();
        c.publisher(Channels.SETTLEMENT_HANDOFF).offer(doc);
    }

    void run() {
        settlement.doWork();
        recon.doWork();
    }

    @Test
    void cleanWhenAllThreeAgree() {
        fill("D1", 1e6);
        book("D1");
        settle("D1", "1000000.00");
        run();
        ReconReport r = recon.report();
        assertTrue(r.clean(), r.toString());
        assertEquals(1, r.matched());
    }

    @Test
    void reportsBreaks() {
        fill("D1", 1e6);
        book("D1");
        fill("D2", 1e6);
        book("D2");
        settle("D2", "2000000.00");
        run();
        ReconReport r = recon.report();
        assertEquals(List.of("D1 MISSING_SETTLEMENT", "D2 AMOUNT_MISMATCH booked/settled"), r.breaks());
        assertEquals(0, r.matched());
    }

    @Test
    void garbageDocumentIsRejectedNotSettled() {
        DealDocument doc = new DealDocument();
        doc.dealKey = "D9";
        doc.xml = "<notADeal/>";
        c.publisher(Channels.SETTLEMENT_HANDOFF).offer(doc);
        run();
        assertEquals(1, settlement.rejectedDocs());
        assertEquals(0, settlement.all().size());
    }
}
