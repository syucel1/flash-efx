package com.turing.efx.domain;

import com.turing.efx.conduit.Codec;
import com.turing.efx.conduit.wire.WireIn;
import com.turing.efx.conduit.wire.WireOut;

/** One two way client price for a stream subscription, as sent to a gateway. */
public final class ClientQuote {

    public String quoteKey;
    public String requestId;
    public String session;
    public String pair;
    public double amount;
    public double bid;
    public double ask;
    public long validUntilNanos;
    public boolean indicative;

    public ClientQuote copyFrom(ClientQuote o) {
        quoteKey = o.quoteKey;
        requestId = o.requestId;
        session = o.session;
        pair = o.pair;
        amount = o.amount;
        bid = o.bid;
        ask = o.ask;
        validUntilNanos = o.validUntilNanos;
        indicative = o.indicative;
        return this;
    }

    @Override
    public String toString() {
        return quoteKey + " " + pair + " " + (long) amount + " " + bid + "/" + ask + (indicative ? " IND" : "");
    }

    public static final Codec<ClientQuote> CODEC = new Codec<>() {
        public int schemaId() {
            return 210;
        }

        public ClientQuote newInstance() {
            return new ClientQuote();
        }

        public void encode(ClientQuote m, WireOut out) {
            out.writeString(m.quoteKey).writeString(m.requestId).writeString(m.session).writeString(m.pair)
                    .writeDouble(m.amount).writeDouble(m.bid).writeDouble(m.ask).writeLong(m.validUntilNanos)
                    .writeBoolean(m.indicative);
        }

        public void decode(WireIn in, ClientQuote m) {
            m.quoteKey = in.readString();
            m.requestId = in.readString();
            m.session = in.readString();
            m.pair = in.readString();
            m.amount = in.readDouble();
            m.bid = in.readDouble();
            m.ask = in.readDouble();
            m.validUntilNanos = in.readLong();
            m.indicative = in.readBoolean();
        }
    };
}
