package com.turing.efx.refdata;

import java.util.List;
import java.util.Set;

/**
 * @param creditLineUsd total open USD notional allowed for the trading day
 */
public record ClientConfig(String account, List<String> sessions, String channel, boolean streaming,
                           boolean rfq, Set<String> pairs, AcceptanceProfile acceptance, double creditLineUsd) {

    public ClientConfig {
        sessions = List.copyOf(sessions);
        pairs = Set.copyOf(pairs);
    }

    public boolean enabledFor(String pair) {
        return pairs.contains(pair);
    }
}
