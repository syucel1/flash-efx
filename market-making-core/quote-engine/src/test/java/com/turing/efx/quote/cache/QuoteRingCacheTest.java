package com.turing.efx.quote.cache;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class QuoteRingCacheTest {

    static QuoteEntry q(String key, String req, long validUntil) {
        return new QuoteEntry(key, req, "S", "A", "CH", "EURUSD", 1e6, 1.0849, 1.0851, 1.085, 1, 0, validUntil, false);
    }

    @Test
    void findsByKeyAndLatest() {
        QuoteRingCache c = new QuoteRingCache();
        QuoteEntry a = q("Q1", "R1", 100);
        QuoteEntry b = q("Q2", "R1", 100);
        c.add(a);
        c.add(b);
        assertSame(a, c.byKey("Q1"));
        assertSame(b, c.latestFor("R1"));
        assertNull(c.byKey("nope"));
        assertNull(c.byKey(null));
    }

    @Test
    void ringDropsTheOldestQuote() {
        QuoteRingCache c = new QuoteRingCache();
        for (int i = 0; i < QuoteRingCache.RING_SIZE + 10; i++) {
            c.add(q("Q" + i, "R1", 100));
        }
        assertNull(c.byKey("Q0"));
        assertNull(c.byKey("Q9"));
        assertEquals("Q10", c.byKey("Q10").quoteKey);
        assertEquals(QuoteRingCache.RING_SIZE, c.size());
    }

    @Test
    void expiry() {
        QuoteRingCache c = new QuoteRingCache();
        QuoteEntry a = q("Q1", "R1", 100);
        c.add(a);
        assertFalse(a.expired(50));
        assertTrue(a.expired(101));
        c.endRequest("R1");
        assertTrue(a.expired(50));
        assertNull(c.latestFor("R1"));
    }
}
