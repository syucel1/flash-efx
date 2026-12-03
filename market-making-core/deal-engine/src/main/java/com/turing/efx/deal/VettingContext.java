package com.turing.efx.deal;

import com.turing.efx.domain.ClientOrder;
import com.turing.efx.domain.OrderType;
import com.turing.efx.domain.Side;
import com.turing.efx.quote.cache.QuoteEntry;
import com.turing.efx.refdata.ClientConfig;
import com.turing.efx.refdata.PairConfig;

/** Everything one deal carries through the vetting pipeline. One per order. */
public final class VettingContext {

    public final String orderKey;
    public final String clOrdId;
    public final String session;
    public final String pair;
    public final Side side;
    public final double amount;
    public final double price;
    public final OrderType type;
    public final String quoteKey;
    public final long receivedNanos;

    public ClientConfig client;
    public PairConfig pairConfig;
    public String gateway;
    public QuoteEntry hitQuote;
    public double usdNotional;
    public boolean creditReserved;
    public long holdUntilNanos;
    public int lane;

    VettingContext(ClientOrder o, String orderKey) {
        this.orderKey = orderKey;
        this.clOrdId = o.clOrdId;
        this.session = o.session;
        this.pair = o.pair;
        this.side = o.side;
        this.amount = o.amount;
        this.price = o.price;
        this.type = o.type;
        this.quoteKey = o.quoteKey;
        this.receivedNanos = o.receivedNanos;
    }

    public String account() {
        return client != null ? client.account() : null;
    }

    /** Base amount the bank's position moves by: client buys base, bank sells it. */
    public double signedBankBase() {
        return side == Side.BUY ? -amount : amount;
    }

    @Override
    public String toString() {
        return orderKey + " " + clOrdId + " " + side + " " + (long) amount + " " + pair + " @" + price;
    }
}
