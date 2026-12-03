package com.turing.efx.devstack;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.turing.efx.chrono.EpochClock;
import com.turing.efx.conduit.Subscriber;
import com.turing.efx.conduit.inmem.InMemoryConduit;
import com.turing.efx.domain.Channels;
import com.turing.efx.domain.ClientOrder;
import com.turing.efx.domain.ClientQuote;
import com.turing.efx.domain.ExecReport;
import com.turing.efx.domain.ExecStatus;
import com.turing.efx.domain.OrderType;
import com.turing.efx.domain.Side;
import com.turing.efx.domain.StreamRequest;
import com.turing.efx.refdata.YamlRefDataLoader;
import com.turing.efx.sim.settlement.ReconReport;
import com.turing.efx.sim.settlement.SettledDeal;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The whole slice on real threads, with the test playing the gateway:
 * stream EURUSD, hit the price, check the fill, the booking, settlement and
 * the reconciliation. The FIX version of this lives in the launcher module.
 */
class PipelineEndToEndTest {

    InMemoryConduit conduit;
    EfxStack stack;
    final Map<String, ClientQuote> latest = new ConcurrentHashMap<>();
    final List<ExecReport> execs = new CopyOnWriteArrayList<>();
    Thread gatewayReader;
    volatile boolean running = true;

    @BeforeEach
    void start() {
        conduit = new InMemoryConduit();
        stack = new EfxStack(conduit, YamlRefDataLoader.loadResource("turing-efx-test.yaml"), EpochClock.system(),
                new EfxStack.Options(true, 20, 42, true)).start();
        Subscriber<ClientQuote> quotes = conduit.subscriber(Channels.quotes("fix"), "test-gw");
        Subscriber<ExecReport> ex = conduit.subscriber(Channels.execs("fix"), "test-gw");
        gatewayReader = new Thread(() -> {
            while (running) {
                int n = quotes.poll((q, p) -> latest.put(q.requestId, new ClientQuote().copyFrom(q)), 100)
                        + ex.poll((e, p) -> execs.add(copy(e)), 100);
                if (n == 0) {
                    Thread.onSpinWait();
                }
            }
        }, "test-gateway");
        gatewayReader.start();
    }

    @AfterEach
    void stop() throws InterruptedException {
        running = false;
        gatewayReader.join(2_000);
        stack.close();
    }

    static ExecReport copy(ExecReport e) {
        ExecReport c = new ExecReport();
        c.clOrdId = e.clOrdId;
        c.status = e.status;
        c.dealKey = e.dealKey;
        c.reason = e.reason;
        c.price = e.price;
        c.amount = e.amount;
        c.valueDate = e.valueDate;
        return c;
    }

    static boolean waitFor(BooleanSupplier c, long ms) throws InterruptedException {
        long end = System.currentTimeMillis() + ms;
        while (System.currentTimeMillis() < end) {
            if (c.getAsBoolean()) {
                return true;
            }
            Thread.sleep(5);
        }
        return c.getAsBoolean();
    }

    void subscribe(String reqId, double amount) {
        synchronized (conduit) {
            conduit.publisher(Channels.streamRequests("fix"))
                    .offer(new StreamRequest().set(reqId, "ACME-FIX", "EURUSD", amount, true));
        }
    }

    void hit(String clOrdId, ClientQuote q, Side side, double price) {
        ClientOrder o = new ClientOrder();
        o.clOrdId = clOrdId;
        o.session = "ACME-FIX";
        o.account = "ACME";
        o.pair = "EURUSD";
        o.side = side;
        o.amount = q.amount;
        o.price = price;
        o.type = OrderType.PREVIOUSLY_QUOTED;
        o.quoteKey = q.quoteKey;
        synchronized (conduit) {
            conduit.publisher(Channels.orders("fix")).offer(o);
        }
    }

    ExecReport finalExec(String clOrdId) {
        return execs.stream().filter(e -> e.clOrdId.equals(clOrdId)
                && (e.status == ExecStatus.FILLED || e.status == ExecStatus.REJECTED)).findFirst().orElse(null);
    }

    @Test
    void streamHitBookSettleReconcile() throws Exception {
        subscribe("ACME-FIX:MD1", 1e6);
        assertTrue(waitFor(() -> latest.containsKey("ACME-FIX:MD1"), 3_000), "quotes stream");

        ClientQuote buyOn = latest.get("ACME-FIX:MD1");
        hit("C1", buyOn, Side.BUY, buyOn.ask);
        assertTrue(waitFor(() -> finalExec("C1") != null, 3_000));
        ClientQuote sellOn = latest.get("ACME-FIX:MD1");
        hit("C2", sellOn, Side.SELL, sellOn.bid);
        assertTrue(waitFor(() -> finalExec("C2") != null, 3_000));

        ExecReport fill1 = finalExec("C1");
        ExecReport fill2 = finalExec("C2");
        assertEquals(ExecStatus.FILLED, fill1.status, String.valueOf(fill1.reason));
        assertEquals(ExecStatus.FILLED, fill2.status, String.valueOf(fill2.reason));
        assertEquals(buyOn.ask, fill1.price);

        // trade booked downstream and received by settlement off the hand-off queue
        assertTrue(waitFor(() -> stack.settlement().all().size() == 2, 3_000));
        SettledDeal s1 = stack.settlement().get(fill1.dealKey);
        assertNotNull(s1);
        assertEquals("BUY", s1.clientSide());
        assertEquals(1e6, s1.dealtAmount());
        assertEquals(fill1.valueDate, s1.valueDate());

        // client fills, bookings and settlement all agree
        assertTrue(waitFor(() -> stack.reconciler().report().matched() == 2, 3_000));
        ReconReport r = stack.reconciler().report();
        assertTrue(r.clean(), r.toString());
    }

    @Test
    void badPriceIsRejectedAndNothingIsBooked() throws Exception {
        subscribe("ACME-FIX:MD2", 2e6);
        assertTrue(waitFor(() -> latest.containsKey("ACME-FIX:MD2"), 3_000));
        ClientQuote q = latest.get("ACME-FIX:MD2");
        hit("C9", q, Side.BUY, q.bid); // buying on the bid
        assertTrue(waitFor(() -> finalExec("C9") != null, 3_000));
        assertEquals(ExecStatus.REJECTED, finalExec("C9").status);
        assertEquals("PRICE_MISMATCH", finalExec("C9").reason);
        Thread.sleep(100);
        assertEquals(0, stack.capture().captured());
        assertTrue(stack.reconciler().report().clean());
    }
}
