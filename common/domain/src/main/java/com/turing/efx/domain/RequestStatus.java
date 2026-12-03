package com.turing.efx.domain;

import com.turing.efx.conduit.Codec;
import com.turing.efx.conduit.wire.WireIn;
import com.turing.efx.conduit.wire.WireOut;

/** Answer to a {@link StreamRequest}: accepted, or rejected with a reason. */
public final class RequestStatus {

    public String requestId;
    public String session;
    public boolean accepted;
    public String reason;

    public RequestStatus set(String requestId, String session, boolean accepted, String reason) {
        this.requestId = requestId;
        this.session = session;
        this.accepted = accepted;
        this.reason = reason;
        return this;
    }

    public static final Codec<RequestStatus> CODEC = new Codec<>() {
        public int schemaId() {
            return 201;
        }

        public RequestStatus newInstance() {
            return new RequestStatus();
        }

        public void encode(RequestStatus m, WireOut out) {
            out.writeString(m.requestId).writeString(m.session).writeBoolean(m.accepted).writeString(m.reason);
        }

        public void decode(WireIn in, RequestStatus m) {
            m.requestId = in.readString();
            m.session = in.readString();
            m.accepted = in.readBoolean();
            m.reason = in.readString();
        }
    };
}
