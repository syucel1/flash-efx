package com.turing.efx.quote.pricing;

/** Tick rounding that never narrows a spread: bids round down, asks round up. */
public final class Ticks {

    private static final double EPS = 1e-7;

    private Ticks() {
    }

    public static long floorTicks(double price, double tick) {
        return (long) Math.floor(price / tick + EPS);
    }

    public static long ceilTicks(double price, double tick) {
        return (long) Math.ceil(price / tick - EPS);
    }

    /**
     * Rounds the full spread up to whole ticks, rounds the bid down, then puts
     * the ask at bid + spread. Result: [bid, ask].
     */
    public static void align(double bid, double ask, double tick, double[] out) {
        long spreadTicks = Math.max(1, ceilTicks(ask - bid, tick));
        long bidTicks = floorTicks(bid, tick);
        long askTicks = Math.max(bidTicks + spreadTicks, ceilTicks(ask, tick));
        out[0] = toPrice(bidTicks, tick);
        out[1] = toPrice(askTicks, tick);
    }

    static double toPrice(long ticks, double tick) {
        // round to 10 decimals so 1.08500000000001 style noise does not leak out
        return Math.round(ticks * tick * 1e10) / 1e10;
    }
}
