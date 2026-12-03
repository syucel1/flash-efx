package com.turing.efx.quote.cache;

/**
 * One quote as it was sent to the client. Immutable apart from the expired
 * flag, so the deal lanes can read it without locking.
 */
public final class QuoteEntry {

    public final String quoteKey;
    public final String requestId;
    public final String session;
    public final String account;
    public final String channel;
    public final String pair;
    public final double amount;
    public final double bid;
    public final double ask;
    public final double mid;
    public final long ladderSeq;
    public final long createdNanos;
    public final long validUntilNanos;
    public final boolean indicative;
    private volatile boolean expired;

    public QuoteEntry(String quoteKey, String requestId, String session, String account, String channel,
                      String pair, double amount, double bid, double ask, double mid, long ladderSeq,
                      long createdNanos, long validUntilNanos, boolean indicative) {
        this.quoteKey = quoteKey;
        this.requestId = requestId;
        this.session = session;
        this.account = account;
        this.channel = channel;
        this.pair = pair;
        this.amount = amount;
        this.bid = bid;
        this.ask = ask;
        this.mid = mid;
        this.ladderSeq = ladderSeq;
        this.createdNanos = createdNanos;
        this.validUntilNanos = validUntilNanos;
        this.indicative = indicative;
    }

    public boolean expired(long nowNanos) {
        return expired || nowNanos > validUntilNanos;
    }

    public void expire() {
        expired = true;
    }

    @Override
    public String toString() {
        return quoteKey + " " + pair + " " + (long) amount + " " + bid + "/" + ask;
    }
}
