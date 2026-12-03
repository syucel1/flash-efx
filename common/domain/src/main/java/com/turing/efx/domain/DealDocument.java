package com.turing.efx.domain;

import com.turing.efx.conduit.Codec;
import com.turing.efx.conduit.wire.WireIn;
import com.turing.efx.conduit.wire.WireOut;

/** Serialised deal handed to settlement. */
public final class DealDocument {

    public String dealKey;
    public int version;
    public String xml;

    public static final Codec<DealDocument> CODEC = new Codec<>() {
        public int schemaId() {
            return 410;
        }

        public DealDocument newInstance() {
            return new DealDocument();
        }

        public void encode(DealDocument m, WireOut out) {
            out.writeString(m.dealKey).writeInt(m.version).writeString(m.xml);
        }

        public void decode(WireIn in, DealDocument m) {
            m.dealKey = in.readString();
            m.version = in.readInt();
            m.xml = in.readString();
        }
    };
}
