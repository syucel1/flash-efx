package com.turing.efx.quote.stream;

/** A live price stream for one client request. */
public final class StreamSubscription {

    public final String requestId;
    public final String session;
    public final String account;
    public final String channel;
    public final String gateway;
    public final String pair;
    public final double amount;
    public final long subId;
    final QuoteThrottle throttle;

    StreamSubscription(String requestId, String session, String account, String channel, String gateway,
                       String pair, double amount, long subId, int maxQuotesPerSecond) {
        this.requestId = requestId;
        this.session = session;
        this.account = account;
        this.channel = channel;
        this.gateway = gateway;
        this.pair = pair;
        this.amount = amount;
        this.subId = subId;
        this.throttle = new QuoteThrottle(maxQuotesPerSecond);
    }

    /** @return false when the outbound quote rate limit is hit for this second */
    public boolean throttleOk(long nowNanos) {
        return throttle.tryAcquire(nowNanos);
    }

    @Override
    public String toString() {
        return requestId + "/" + subId + " " + session + " " + pair + " " + (long) amount;
    }
}
