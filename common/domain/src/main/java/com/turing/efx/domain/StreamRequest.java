package com.turing.efx.domain;

import com.turing.efx.conduit.Codec;
import com.turing.efx.conduit.wire.WireIn;
import com.turing.efx.conduit.wire.WireOut;

/** Client asks to start (or stop) a continuous price stream for a pair and amount. */
public final class StreamRequest {

    public String requestId;
    public String session;
    public String pair;
    public double amount;
    public boolean subscribe;
    public long receivedNanos;

    public StreamRequest set(String requestId, String session, String pair, double amount, boolean subscribe) {
        this.requestId = requestId;
        this.session = session;
        this.pair = pair;
        this.amount = amount;
        this.subscribe = subscribe;
        return this;
    }

    @Override
    public String toString() {
        return (subscribe ? "SUB " : "UNSUB ") + requestId + " " + session + " " + pair + " " + (long) amount;
    }

    public static final Codec<StreamRequest> CODEC = new Codec<>() {
        public int schemaId() {
            return 200;
        }

        public StreamRequest newInstance() {
            return new StreamRequest();
        }

        public void encode(StreamRequest m, WireOut out) {
            out.writeString(m.requestId).writeString(m.session).writeString(m.pair).writeDouble(m.amount)
                    .writeBoolean(m.subscribe).writeLong(m.receivedNanos);
        }

        public void decode(WireIn in, StreamRequest m) {
            m.requestId = in.readString();
            m.session = in.readString();
            m.pair = in.readString();
            m.amount = in.readDouble();
            m.subscribe = in.readBoolean();
            m.receivedNanos = in.readLong();
        }
    };
}
