package com.turing.efx.deal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.turing.efx.chrono.ManualClock;
import com.turing.efx.conduit.agent.Agent;
import com.turing.efx.conduit.inmem.InMemoryConduit;
import com.turing.efx.domain.Channels;
import com.turing.efx.domain.ClientOrder;
import com.turing.efx.domain.ClientQuote;
import com.turing.efx.domain.Deal;
import com.turing.efx.domain.ExecReport;
import com.turing.efx.domain.ExecStatus;
import com.turing.efx.domain.OrderType;
import com.turing.efx.domain.PriceLadder;
import com.turing.efx.domain.Side;
import com.turing.efx.domain.StreamRequest;
import com.turing.efx.quote.QuoteEngine;
import com.turing.efx.quote.cache.MarketView;
import com.turing.efx.quote.cache.QuoteRingCache;
import com.turing.efx.refdata.RefDataHolder;
import com.turing.efx.refdata.YamlRefDataLoader;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class DealEngineTest {

    InMemoryConduit conduit;
    ManualClock clock;
    QuoteEngine quotes;
    DealEngine deals;
    long seq;
    int clOrd;

    @BeforeEach
    void setUp() {
        conduit = new InMemoryConduit();
        clock = ManualClock.at("2026-12-03T10:00:00Z");
        RefDataHolder rd = new RefDataHolder(YamlRefDataLoader.loadResource("refdata-test.yaml"));
        QuoteRingCache cache = new QuoteRingCache();
        MarketView market = new MarketView();
        quotes = new QuoteEngine(conduit, rd, clock, cache, market);
        deals = new DealEngine(conduit, rd, clock, cache, market);
        conduit.publisher(Channels.streamRequests("fix"))
                .offer(new StreamRequest().set("MD1", "ACME-FIX", "EURUSD", 10e6, true));
        ladder(1.08500);
    }

    void ladder(double mid) {
        PriceLadder l = new PriceLadder();
        l.pair = "EURUSD";
        l.seq = ++seq;
        l.sourceNanos = clock.nanos();
        l.mid = mid;
        l.addRung(1e6, mid - 0.00002, mid + 0.00002).addRung(2e6, mid - 0.00003, mid + 0.00003)
                .addRung(5e6, mid - 0.00005, mid + 0.00005).addRung(10e6, mid - 0.00008, mid + 0.00008);
        conduit.publisher(Channels.SPOT_LADDER).offer(l);
        quotes.doWork();
    }

    ClientQuote lastQuote() {
        ClientQuote[] last = new ClientQuote[1];
        conduit.subscriber(Channels.quotes("fix"), "t" + seq + clOrd).poll((q, p) -> last[0] = new ClientQuote().copyFrom(q), 10_000);
        return last[0];
    }

    void hit(ClientQuote q, Side side, double amount, double price) {
        ClientOrder o = new ClientOrder();
        o.clOrdId = "C" + (++clOrd);
        o.session = "ACME-FIX";
        o.account = "ACME";
        o.pair = "EURUSD";
        o.side = side;
        o.amount = amount;
        o.price = price;
        o.type = OrderType.PREVIOUSLY_QUOTED;
        o.quoteKey = q.quoteKey;
        o.receivedNanos = clock.nanos();
        conduit.publisher(Channels.orders("fix")).offer(o);
        deals.doWork();
    }

    void runLanes() {
        for (Agent a : deals.lanes()) {
            try {
                a.doWork();
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        }
    }

    void settleHold() {
        runLanes();
        clock.advanceMillis(25);
        runLanes();
    }

    List<ExecReport> execs() {
        List<ExecReport> out = new ArrayList<>();
        conduit.subscriber(Channels.execs("fix"), "test").poll((e, p) -> {
            ExecReport c = new ExecReport();
            c.clOrdId = e.clOrdId;
            c.status = e.status;
            c.reason = e.reason;
            c.dealKey = e.dealKey;
            c.valueDate = e.valueDate;
            out.add(c);
        }, 10_000);
        return out;
    }

    List<Deal> booked() {
        List<Deal> out = new ArrayList<>();
        conduit.subscriber(Channels.DEAL_ACCEPTED, "test").poll((d, p) -> out.add(new Deal().copyFrom(d)), 10_000);
        return out;
    }

    @Test
    void acceptsAHitOnALiveQuote() {
        ClientQuote q = lastQuote();
        hit(q, Side.BUY, 10e6, q.ask);
        settleHold();

        List<ExecReport> ex = execs();
        assertEquals(List.of(ExecStatus.PENDING_NEW, ExecStatus.NEW, ExecStatus.FILLED),
                ex.stream().map(e -> e.status).toList());
        ExecReport fill = ex.get(2);
        assertNotNull(fill.dealKey);
        assertTrue(fill.dealKey.startsWith("D261203"), fill.dealKey);
        assertEquals("20261207", fill.valueDate);

        List<Deal> d = booked();
        assertEquals(1, d.size());
        assertEquals(fill.dealKey, d.get(0).dealKey);
        assertEquals(q.ask, d.get(0).rate);
        assertEquals(-10e6, deals.flow().net("EURUSD"));
        assertEquals(1, deals.stats().acceptedCount());
    }

    @Test
    void expiredQuoteIsRejected() {
        ClientQuote q = lastQuote();
        clock.advanceMillis(1_500);
        hit(q, Side.SELL, 1e6, q.bid);
        settleHold();
        ExecReport last = execs().get(1);
        assertEquals(ExecStatus.REJECTED, last.status);
        assertEquals("QUOTE_EXPIRED", last.reason);
        assertEquals(0, booked().size());
    }

    @Test
    void marketMovingAgainstUsInTheHoldWindowRejects() {
        ClientQuote q = lastQuote();
        hit(q, Side.BUY, 1e6, q.ask);
        runLanes();
        ladder(1.08530); // +3 pips, tolerance is 1.5
        clock.advanceMillis(25);
        runLanes();
        ExecReport last = execs().get(1);
        assertEquals("PRICE_MOVED", last.reason);
        assertEquals(0.0, deals.credit().used("ACME"), "credit given back on reject");
    }

    @Test
    void marketMovingForUsIsStillFilled() {
        ClientQuote q = lastQuote();
        hit(q, Side.BUY, 1e6, q.ask);
        runLanes();
        ladder(1.08470);
        clock.advanceMillis(25);
        runLanes();
        assertEquals(ExecStatus.FILLED, execs().get(2).status);
    }

    @Test
    void wrongPriceAndUnknownQuoteAreRejected() {
        ClientQuote q = lastQuote();
        hit(q, Side.BUY, 1e6, q.bid);
        ClientQuote fake = new ClientQuote().copyFrom(q);
        fake.quoteKey = "Q07NOPE";
        hit(fake, Side.BUY, 1e6, q.ask);
        settleHold();
        assertEquals(1, deals.stats().rejected("PRICE_MISMATCH"));
        assertEquals(1, deals.stats().rejected("UNKNOWN_QUOTE"));
    }

    @Test
    void creditLineRunsOut() {
        // 100m USD line, 10m EUR is ~10.85m USD, so the 10th deal does not fit
        for (int i = 0; i < 10; i++) {
            ClientQuote q = lastQuote();
            hit(q, i % 2 == 0 ? Side.BUY : Side.SELL, 10e6, i % 2 == 0 ? q.ask : q.bid);
            settleHold();
            ladder(1.08500);
        }
        assertEquals(9, deals.stats().acceptedCount());
        assertEquals(1, deals.stats().rejected("CREDIT_LIMIT"));
    }
}
