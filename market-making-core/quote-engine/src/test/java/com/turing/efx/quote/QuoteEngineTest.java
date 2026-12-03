package com.turing.efx.quote;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.turing.efx.chrono.ManualClock;
import com.turing.efx.conduit.inmem.InMemoryConduit;
import com.turing.efx.domain.Channels;
import com.turing.efx.domain.ClientQuote;
import com.turing.efx.domain.PriceLadder;
import com.turing.efx.domain.RequestStatus;
import com.turing.efx.domain.StreamRequest;
import com.turing.efx.quote.cache.MarketView;
import com.turing.efx.quote.cache.QuoteRingCache;
import com.turing.efx.refdata.RefDataHolder;
import com.turing.efx.refdata.YamlRefDataLoader;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class QuoteEngineTest {

    final InMemoryConduit conduit = new InMemoryConduit();
    final ManualClock clock = ManualClock.at("2026-12-03T10:00:00Z");
    final QuoteRingCache cache = new QuoteRingCache();
    final QuoteEngine engine = new QuoteEngine(conduit,
            new RefDataHolder(YamlRefDataLoader.loadResource("refdata-test.yaml")), clock, cache, new MarketView());

    void ladder(long seq, double mid) {
        PriceLadder l = new PriceLadder();
        l.pair = "EURUSD";
        l.seq = seq;
        l.sourceNanos = clock.nanos();
        l.mid = mid;
        l.addRung(1e6, mid - 0.00002, mid + 0.00002).addRung(2e6, mid - 0.00003, mid + 0.00003)
                .addRung(5e6, mid - 0.00005, mid + 0.00005).addRung(10e6, mid - 0.00008, mid + 0.00008);
        conduit.publisher(Channels.SPOT_LADDER).offer(l);
    }

    List<ClientQuote> quotes() {
        List<ClientQuote> out = new ArrayList<>();
        conduit.subscriber(Channels.quotes("fix"), "test").poll((q, p) -> out.add(new ClientQuote().copyFrom(q)), 1000);
        return out;
    }

    @Test
    void streamsEveryTickToTheSubscriber() {
        ladder(1, 1.08500);
        engine.doWork();
        conduit.publisher(Channels.streamRequests("fix"))
                .offer(new StreamRequest().set("MD1", "ACME-FIX", "EURUSD", 1e6, true));
        engine.doWork();
        ladder(2, 1.08510);
        engine.doWork();

        List<RequestStatus> st = new ArrayList<>();
        conduit.subscriber(Channels.requestStatus("fix"), "t").poll((s, p) -> st.add(s), 10);
        assertEquals(1, st.size());

        List<ClientQuote> qs = quotes();
        assertEquals(2, qs.size(), "one on subscribe, one on the next tick");
        ClientQuote first = qs.get(0);
        // 0.2 pip half spread scaled by 1.2 -> 0.24, rounded out to whole 0.1 pips
        assertEquals(1.08497, first.bid, 1e-9);
        assertEquals(1.08503, first.ask, 1e-9);
        assertFalse(first.indicative);
        assertTrue(first.quoteKey.startsWith("Q07"));
        assertNotNull(cache.byKey(first.quoteKey));
        assertEquals(qs.get(1).quoteKey, cache.latestFor("MD1").quoteKey);
    }

    @Test
    void staleLadderGoesIndicative() {
        conduit.publisher(Channels.streamRequests("fix"))
                .offer(new StreamRequest().set("MD1", "ACME-FIX", "EURUSD", 1e6, true));
        engine.doWork();
        ladder(1, 1.085);
        clock.advanceMillis(5_000);
        engine.doWork();
        ClientQuote q = quotes().get(0);
        assertTrue(q.indicative);
        assertTrue(cache.byKey(q.quoteKey).indicative);
    }

    @Test
    void unsubscribeStopsTheStream() {
        conduit.publisher(Channels.streamRequests("fix"))
                .offer(new StreamRequest().set("MD1", "ACME-FIX", "EURUSD", 1e6, true));
        engine.doWork();
        conduit.publisher(Channels.streamRequests("fix"))
                .offer(new StreamRequest().set("MD1", "ACME-FIX", "EURUSD", 1e6, false));
        engine.doWork();
        ladder(1, 1.085);
        engine.doWork();
        assertEquals(0, quotes().size());
        assertEquals(0, engine.subscriptions());
    }
}
