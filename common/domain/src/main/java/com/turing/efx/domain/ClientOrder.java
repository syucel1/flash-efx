package com.turing.efx.domain;

import com.turing.efx.conduit.Codec;
import com.turing.efx.conduit.wire.WireIn;
import com.turing.efx.conduit.wire.WireOut;

/** Client instruction to deal, as received by a gateway. */
public final class ClientOrder {

    public String clOrdId;
    public String session;
    public String account;
    public String pair;
    public Side side;
    public double amount;
    public double price;
    public OrderType type;
    public String quoteKey;
    public long receivedNanos;

    @Override
    public String toString() {
        return clOrdId + " " + side + " " + (long) amount + " " + pair + " @" + price + " q=" + quoteKey;
    }

    public static final Codec<ClientOrder> CODEC = new Codec<>() {
        public int schemaId() {
            return 300;
        }

        public ClientOrder newInstance() {
            return new ClientOrder();
        }

        public void encode(ClientOrder m, WireOut out) {
            out.writeString(m.clOrdId).writeString(m.session).writeString(m.account).writeString(m.pair)
                    .writeByte((byte) m.side.ordinal()).writeDouble(m.amount).writeDouble(m.price)
                    .writeByte((byte) m.type.ordinal()).writeString(m.quoteKey).writeLong(m.receivedNanos);
        }

        public void decode(WireIn in, ClientOrder m) {
            m.clOrdId = in.readString();
            m.session = in.readString();
            m.account = in.readString();
            m.pair = in.readString();
            m.side = Side.values()[in.readByte()];
            m.amount = in.readDouble();
            m.price = in.readDouble();
            m.type = OrderType.values()[in.readByte()];
            m.quoteKey = in.readString();
            m.receivedNanos = in.readLong();
        }
    };
}
