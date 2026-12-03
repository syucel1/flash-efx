package com.turing.efx.refdata;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class YamlRefDataLoaderTest {

    @Test
    void loadsTheSampleConfig() {
        RefData rd = YamlRefDataLoader.loadResource("refdata-test.yaml");
        assertEquals(7, rd.engine().nodeId());
        PairConfig eur = rd.pair("EURUSD").orElseThrow();
        assertEquals(0.0001, eur.pip());
        assertEquals(2.0, eur.pips(0.0002), 1e-9);
        ClientConfig acme = rd.clientBySession("ACME-FIX").orElseThrow();
        assertEquals("ACME", acme.account());
        assertTrue(acme.enabledFor("EURUSD"));
        assertEquals(20, acme.acceptance().holdMillis());
        assertEquals(List.of(1e6, 2e6, 5e6, 1e7), rd.channel(acme.channel()).rungs());
        assertEquals(1.2, rd.band("direct").spreadScale());
    }

    @Test
    void unknownBandIsRefused() {
        Map<String, Object> doc = Map.of(
                "pairs", Map.of(),
                "bands", Map.of(),
                "channels", Map.of("X", Map.of("gateway", "fix", "band", "nope", "rungs", List.of(1_000_000))),
                "clients", Map.of());
        assertThrows(IllegalArgumentException.class, () -> YamlRefDataLoader.parse(doc));
    }
}
