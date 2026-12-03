package com.turing.efx.refdata;

import java.util.List;

/**
 * Distribution channel.
 *
 * @param gateway             gateway name, used in channel names (gw.&lt;gateway&gt;.*)
 * @param band                band this channel is priced from
 * @param rungs               size-ladder profile
 * @param quoteValidityMillis how long a quote can be dealt on
 * @param maxQuotesPerSecond  outbound circuit breaker per subscription
 */
public record ChannelConfig(String name, String gateway, String band, List<Double> rungs,
                            long quoteValidityMillis, int maxQuotesPerSecond) {

    public ChannelConfig {
        rungs = List.copyOf(rungs);
    }
}
