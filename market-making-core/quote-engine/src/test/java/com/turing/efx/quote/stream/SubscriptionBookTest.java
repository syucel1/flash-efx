package com.turing.efx.quote.stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.turing.efx.domain.StreamRequest;
import com.turing.efx.refdata.RefData;
import com.turing.efx.refdata.YamlRefDataLoader;
import org.junit.jupiter.api.Test;

class SubscriptionBookTest {

    final RefData rd = YamlRefDataLoader.loadResource("refdata-test.yaml");

    @Test
    void acceptsAndRejects() {
        SubscriptionBook b = new SubscriptionBook();
        assertNull(b.subscribe(new StreamRequest().set("R1", "ACME-FIX", "EURUSD", 1e6, true), rd));
        assertEquals("DUPLICATE_REQUEST_ID", b.subscribe(new StreamRequest().set("R1", "ACME-FIX", "EURUSD", 1e6, true), rd));
        assertEquals("UNKNOWN_SESSION", b.subscribe(new StreamRequest().set("R2", "WHO", "EURUSD", 1e6, true), rd));
        assertEquals("PAIR_NOT_ENABLED", b.subscribe(new StreamRequest().set("R3", "ACME-FIX", "GBPUSD", 1e6, true), rd));
        assertEquals("AMOUNT_ABOVE_PROFILE", b.subscribe(new StreamRequest().set("R4", "ACME-FIX", "EURUSD", 50e6, true), rd));
        assertEquals("BAD_AMOUNT", b.subscribe(new StreamRequest().set("R5", "ACME-FIX", "EURUSD", 0, true), rd));
        assertEquals(1, b.forPair("EURUSD").size());
        b.unsubscribe("R1");
        assertEquals(0, b.size());
    }

    @Test
    void throttleCapsQuotesPerSecond() {
        QuoteThrottle t = new QuoteThrottle(3);
        int ok = 0;
        for (int i = 0; i < 10; i++) {
            ok += t.tryAcquire(1_000_000_000L + i) ? 1 : 0;
        }
        assertEquals(3, ok);
        assertEquals(true, t.tryAcquire(2_000_000_001L));
    }
}
