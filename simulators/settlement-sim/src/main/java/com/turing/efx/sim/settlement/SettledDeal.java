package com.turing.efx.sim.settlement;

/** What settlement understood from a deal document. */
public record SettledDeal(String dealKey, String account, String pair, String clientSide, double dealtAmount,
                          double contraAmount, double rate, String valueDate) {
}
