package com.turing.efx.domain;

import com.turing.efx.conduit.ChannelSpec;

/**
 * Channel catalogue for the thin slice, names as in design doc 04.
 * Gateway channels carry the gateway name so each gateway reads only its own.
 */
public final class Channels {

    public static final ChannelSpec<PriceLadder> SPOT_LADDER = ChannelSpec.of("price.spot-ladder", PriceLadder.CODEC);

    public static final ChannelSpec<Deal> DEAL_ACCEPTED = ChannelSpec.of("deal.accepted", Deal.CODEC);
    public static final ChannelSpec<Deal> DEAL_STREAM = ChannelSpec.of("deal.stream", Deal.CODEC);
    public static final ChannelSpec<DealDocument> SETTLEMENT_HANDOFF =
            ChannelSpec.of("deal.settlement-handoff", DealDocument.CODEC);

    private Channels() {
    }

    public static ChannelSpec<StreamRequest> streamRequests(String gateway) {
        return ChannelSpec.of("gw." + gateway + ".stream-requests", StreamRequest.CODEC);
    }

    public static ChannelSpec<RequestStatus> requestStatus(String gateway) {
        return ChannelSpec.of("gw." + gateway + ".request-status", RequestStatus.CODEC);
    }

    public static ChannelSpec<ClientQuote> quotes(String gateway) {
        return ChannelSpec.of("gw." + gateway + ".quotes", ClientQuote.CODEC);
    }

    public static ChannelSpec<ClientOrder> orders(String gateway) {
        return ChannelSpec.of("gw." + gateway + ".orders", ClientOrder.CODEC);
    }

    public static ChannelSpec<ExecReport> execs(String gateway) {
        return ChannelSpec.of("gw." + gateway + ".execs", ExecReport.CODEC);
    }
}
