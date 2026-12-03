package com.turing.efx.quote.stream;

import com.turing.efx.domain.StreamRequest;
import com.turing.efx.refdata.ChannelConfig;
import com.turing.efx.refdata.ClientConfig;
import com.turing.efx.refdata.PairConfig;
import com.turing.efx.refdata.RefData;
import com.turing.efx.refdata.TradingSwitch;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Live stream subscriptions, plus the intake checks a stream request has to
 * pass (design doc 06 section 2). Owned by the pricing loop thread.
 */
public final class SubscriptionBook {

    private final Map<String, StreamSubscription> byRequest = new HashMap<>();
    private final Map<String, List<StreamSubscription>> byPair = new HashMap<>();
    private long nextSubId = 1;

    /** @return null when accepted, otherwise the reject reason */
    public String subscribe(StreamRequest r, RefData rd) {
        ClientConfig client = rd.clientBySession(r.session).orElse(null);
        if (client == null) {
            return "UNKNOWN_SESSION";
        }
        if (!client.streaming()) {
            return "NOT_ENABLED_FOR_STREAMING";
        }
        PairConfig pair = rd.pair(r.pair).orElse(null);
        if (pair == null || !client.enabledFor(r.pair)) {
            return "PAIR_NOT_ENABLED";
        }
        if (rd.engine().tradingSwitch() == TradingSwitch.OFF || pair.tradingSwitch() == TradingSwitch.OFF) {
            return "PRICING_OFF";
        }
        if (pair.tradingSwitch() == TradingSwitch.MANUAL) {
            // streams cannot go to a dealer, only RFQs can
            return "PAIR_IN_MANUAL";
        }
        if (!(r.amount > 0)) {
            return "BAD_AMOUNT";
        }
        ChannelConfig ch = rd.channel(client.channel());
        double largest = ch.rungs().get(ch.rungs().size() - 1);
        if (r.amount > largest) {
            return "AMOUNT_ABOVE_PROFILE";
        }
        if (r.amount > client.acceptance().maxDealSize()) {
            return "AMOUNT_ABOVE_MAX_DEAL_SIZE";
        }
        if (byRequest.containsKey(r.requestId)) {
            return "DUPLICATE_REQUEST_ID";
        }
        StreamSubscription s = new StreamSubscription(r.requestId, r.session, client.account(), ch.name(),
                ch.gateway(), r.pair, r.amount, nextSubId++, ch.maxQuotesPerSecond());
        byRequest.put(s.requestId, s);
        byPair.computeIfAbsent(s.pair, p -> new ArrayList<>()).add(s);
        return null;
    }

    public StreamSubscription unsubscribe(String requestId) {
        StreamSubscription s = byRequest.remove(requestId);
        if (s != null) {
            byPair.get(s.pair).remove(s);
        }
        return s;
    }

    public StreamSubscription get(String requestId) {
        return byRequest.get(requestId);
    }

    public List<StreamSubscription> forPair(String pair) {
        return byPair.getOrDefault(pair, Collections.emptyList());
    }

    public int size() {
        return byRequest.size();
    }
}
