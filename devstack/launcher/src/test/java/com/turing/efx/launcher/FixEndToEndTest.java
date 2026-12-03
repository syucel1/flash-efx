package com.turing.efx.launcher;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.turing.efx.chrono.EpochClock;
import com.turing.efx.conduit.inmem.InMemoryConduit;
import com.turing.efx.devstack.EfxStack;
import com.turing.efx.domain.Side;
import com.turing.efx.refdata.YamlRefDataLoader;
import com.turing.efx.sim.fixclient.FixTestClient;
import com.turing.efx.sim.fixclient.ReceivedExec;
import com.turing.efx.sim.fixclient.ReceivedQuote;
import com.turing.efx.sim.settlement.ReconReport;
import java.io.IOException;
import java.net.ServerSocket;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Over real FIX sockets: the test client subscribes to EUR/USD, hits the
 * stream, gets its fills, the trades are booked, settled off the hand-off
 * queue and reconcile clean.
 */
class FixEndToEndTest {

    EfxNode node;
    FixTestClient client;

    static int freePort() throws IOException {
        try (ServerSocket s = new ServerSocket(0)) {
            return s.getLocalPort();
        }
    }

    @BeforeEach
    void start() throws Exception {
        int port = freePort();
        node = new EfxNode(new InMemoryConduit(), YamlRefDataLoader.loadResource("turing-efx-test.yaml"),
                EpochClock.system(), port, new EfxStack.Options(true, 20, 42, true)).start();
        client = new FixTestClient("ACME-FIX", EfxNode.OUR_COMP_ID, "localhost", port).start();
        assertTrue(client.awaitLogon(10, TimeUnit.SECONDS), "logon");
    }

    @AfterEach
    void stop() {
        client.close();
        node.close();
    }

    @Test
    void streamHitFillBookSettleReconcile() throws Exception {
        String md = client.subscribe("EUR/USD", 1_000_000);
        assertTrue(FixTestClient.waitFor(() -> client.quotesReceived() > 3, 5_000), "quotes over FIX");
        ReceivedQuote q = client.latest(md);
        assertTrue(q.tradable());
        assertTrue(q.bid() < q.ask());
        assertTrue(q.quoteKey().startsWith("Q07"));

        String buy = client.hit(md, Side.BUY);
        assertTrue(FixTestClient.waitFor(() -> client.execsFor(buy).stream().anyMatch(e -> e.filled() || e.rejected()), 5_000));
        String sell = client.hit(md, Side.SELL);
        assertTrue(FixTestClient.waitFor(() -> client.execsFor(sell).stream().anyMatch(e -> e.filled() || e.rejected()), 5_000));

        List<ReceivedExec> buyExecs = client.execsFor(buy);
        assertEquals(List.of('A', '0', 'F'), buyExecs.stream().map(ReceivedExec::execType).toList(), buyExecs.toString());
        ReceivedExec fill = buyExecs.get(2);
        assertNotNull(fill.settlDate());
        String dealKey = fill.text();
        assertTrue(dealKey.startsWith("D"), dealKey);

        EfxStack s = node.stack();
        assertTrue(FixTestClient.waitFor(() -> s.settlement().all().size() == 2, 5_000), "both deals settled");
        assertEquals(fill.qty(), s.settlement().get(dealKey).dealtAmount());
        assertTrue(FixTestClient.waitFor(() -> s.reconciler().report().matched() == 2, 5_000));
        ReconReport r = s.reconciler().report();
        assertTrue(r.clean(), r.toString());
    }

    @Test
    void unknownPairStreamIsRejected() throws Exception {
        String md = client.subscribe("GBP/USD", 1_000_000);
        assertTrue(FixTestClient.waitFor(() -> client.rejectReason(md) != null, 5_000));
        assertEquals("PAIR_NOT_ENABLED", client.rejectReason(md));
    }

    @Test
    void offPriceOrderIsRejected() throws Exception {
        String md = client.subscribe("EUR/USD", 1_000_000);
        assertTrue(FixTestClient.waitFor(() -> client.latest(md) != null, 5_000));
        ReceivedQuote q = client.latest(md);
        String id = client.order(q, Side.BUY, q.bid(), q.size());
        assertTrue(FixTestClient.waitFor(() -> client.execsFor(id).stream().anyMatch(ReceivedExec::rejected), 5_000));
        ReceivedExec rej = client.execsFor(id).stream().filter(ReceivedExec::rejected).findFirst().orElseThrow();
        assertEquals("PRICE_MISMATCH", rej.text());
    }
}
