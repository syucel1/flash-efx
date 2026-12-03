package com.turing.efx.deal.ledger;

import java.util.HashMap;
import java.util.Map;

/** USD notional used per client account. Shared by all lanes. */
public final class CreditLedger {

    private final Map<String, Double> used = new HashMap<>();

    public synchronized boolean reserve(String account, double usd, double line) {
        double u = used.getOrDefault(account, 0.0);
        if (u + usd > line) {
            return false;
        }
        used.put(account, u + usd);
        return true;
    }

    public synchronized void release(String account, double usd) {
        used.merge(account, -usd, Double::sum);
    }

    public synchronized double used(String account) {
        return used.getOrDefault(account, 0.0);
    }

    /** USD value of a base amount. Crosses without USD need a rate source, later. */
    public static double usdNotional(String pair, double baseAmount, double rate) {
        if (pair.startsWith("USD")) {
            return baseAmount;
        }
        if (pair.endsWith("USD")) {
            return baseAmount * rate;
        }
        return baseAmount;
    }
}
