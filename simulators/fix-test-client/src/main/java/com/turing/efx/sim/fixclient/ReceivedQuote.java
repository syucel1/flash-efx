package com.turing.efx.sim.fixclient;

/** Last two way price seen on a stream. */
public record ReceivedQuote(String mdReqId, String symbol, String quoteKey, double bid, double ask, double size,
                            boolean tradable) {
}
