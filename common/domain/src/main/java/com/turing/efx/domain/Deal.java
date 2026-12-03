package com.turing.efx.domain;

import com.turing.efx.conduit.Codec;
import com.turing.efx.conduit.wire.WireIn;
import com.turing.efx.conduit.wire.WireOut;

/** An accepted client deal with every price component, ready for capture. */
public final class Deal {

    public String dealKey;
    public String orderKey;
    public String clOrdId;
    public String account;
    public String session;
    public String pair;
    public Side side;
    public double amount;
    public double rate;
    public double mid;
    public String quoteKey;
    public String tradeDate;
    public String valueDate;
    public long execNanos;
    public long holdMillis;

    public Deal copyFrom(Deal o) {
        dealKey = o.dealKey;
        orderKey = o.orderKey;
        clOrdId = o.clOrdId;
        account = o.account;
        session = o.session;
        pair = o.pair;
        side = o.side;
        amount = o.amount;
        rate = o.rate;
        mid = o.mid;
        quoteKey = o.quoteKey;
        tradeDate = o.tradeDate;
        valueDate = o.valueDate;
        execNanos = o.execNanos;
        holdMillis = o.holdMillis;
        return this;
    }

    /** Contra amount in the term currency, e.g. USD for EURUSD. */
    public double contraAmount() {
        return amount * rate;
    }

    @Override
    public String toString() {
        return dealKey + " " + account + " " + side + " " + (long) amount + " " + pair + " @" + rate + " v" + valueDate;
    }

    public static final Codec<Deal> CODEC = new Codec<>() {
        public int schemaId() {
            return 400;
        }

        public Deal newInstance() {
            return new Deal();
        }

        public void encode(Deal m, WireOut out) {
            out.writeString(m.dealKey).writeString(m.orderKey).writeString(m.clOrdId).writeString(m.account)
                    .writeString(m.session).writeString(m.pair).writeByte((byte) m.side.ordinal())
                    .writeDouble(m.amount).writeDouble(m.rate).writeDouble(m.mid).writeString(m.quoteKey)
                    .writeString(m.tradeDate).writeString(m.valueDate).writeLong(m.execNanos).writeLong(m.holdMillis);
        }

        public void decode(WireIn in, Deal m) {
            m.dealKey = in.readString();
            m.orderKey = in.readString();
            m.clOrdId = in.readString();
            m.account = in.readString();
            m.session = in.readString();
            m.pair = in.readString();
            m.side = Side.values()[in.readByte()];
            m.amount = in.readDouble();
            m.rate = in.readDouble();
            m.mid = in.readDouble();
            m.quoteKey = in.readString();
            m.tradeDate = in.readString();
            m.valueDate = in.readString();
            m.execNanos = in.readLong();
            m.holdMillis = in.readLong();
        }
    };
}
