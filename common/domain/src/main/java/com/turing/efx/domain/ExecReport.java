package com.turing.efx.domain;

import com.turing.efx.conduit.Codec;
import com.turing.efx.conduit.wire.WireIn;
import com.turing.efx.conduit.wire.WireOut;

/** Execution report back to the client's gateway session. */
public final class ExecReport {

    public String orderKey;
    public String clOrdId;
    public String session;
    public String account;
    public String pair;
    public Side side;
    public double amount;
    public double price;
    public ExecStatus status;
    public String dealKey;
    public String valueDate;
    public String reason;
    public long timeNanos;

    public ExecReport from(ClientOrder o, String orderKey) {
        this.orderKey = orderKey;
        clOrdId = o.clOrdId;
        session = o.session;
        account = o.account;
        pair = o.pair;
        side = o.side;
        amount = o.amount;
        price = o.price;
        dealKey = null;
        valueDate = null;
        reason = null;
        return this;
    }

    @Override
    public String toString() {
        return status + " " + clOrdId + " " + side + " " + (long) amount + " " + pair + " @" + price
                + (dealKey != null ? " deal=" + dealKey : "") + (reason != null ? " (" + reason + ")" : "");
    }

    public static final Codec<ExecReport> CODEC = new Codec<>() {
        public int schemaId() {
            return 310;
        }

        public ExecReport newInstance() {
            return new ExecReport();
        }

        public void encode(ExecReport m, WireOut out) {
            out.writeString(m.orderKey).writeString(m.clOrdId).writeString(m.session).writeString(m.account)
                    .writeString(m.pair).writeByte((byte) m.side.ordinal()).writeDouble(m.amount)
                    .writeDouble(m.price).writeByte((byte) m.status.ordinal()).writeString(m.dealKey)
                    .writeString(m.valueDate).writeString(m.reason).writeLong(m.timeNanos);
        }

        public void decode(WireIn in, ExecReport m) {
            m.orderKey = in.readString();
            m.clOrdId = in.readString();
            m.session = in.readString();
            m.account = in.readString();
            m.pair = in.readString();
            m.side = Side.values()[in.readByte()];
            m.amount = in.readDouble();
            m.price = in.readDouble();
            m.status = ExecStatus.values()[in.readByte()];
            m.dealKey = in.readString();
            m.valueDate = in.readString();
            m.reason = in.readString();
            m.timeNanos = in.readLong();
        }
    };
}
