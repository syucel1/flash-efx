package com.turing.efx.quote;

import com.turing.efx.chrono.EpochClock;
import com.turing.efx.conduit.Conduit;
import com.turing.efx.conduit.Publisher;
import com.turing.efx.conduit.Subscriber;
import com.turing.efx.conduit.agent.Agent;
import com.turing.efx.domain.Channels;
import com.turing.efx.domain.ClientQuote;
import com.turing.efx.domain.PriceLadder;
import com.turing.efx.domain.RequestStatus;
import com.turing.efx.domain.StreamRequest;
import com.turing.efx.quote.cache.MarketView;
import com.turing.efx.quote.cache.QuoteEntry;
import com.turing.efx.quote.cache.QuoteRingCache;
import com.turing.efx.quote.pricing.BandGraph;
import com.turing.efx.quote.pricing.DistributionGraph;
import com.turing.efx.quote.pricing.TwoWay;
import com.turing.efx.quote.stream.StreamSubscription;
import com.turing.efx.quote.stream.SubscriptionBook;
import com.turing.efx.refdata.ChannelConfig;
import com.turing.efx.refdata.PairConfig;
import com.turing.efx.refdata.RefData;
import com.turing.efx.refdata.RefDataHolder;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The pricing loop: reads spot ladders and stream requests, runs the band and
 * distribution graphs, caches every quote and sends it to the client's gateway.
 * Single threaded, everything here is owned by the loop.
 */
public final class QuoteEngine implements Agent {

    private final RefDataHolder refData;
    private final EpochClock clock;
    private final QuoteRingCache cache;
    private final MarketView market;
    private final Subscriber<PriceLadder> ladders;
    private final Map<String, Subscriber<StreamRequest>> requestsByGateway = new HashMap<>();
    private final Map<String, Publisher<ClientQuote>> quotesByGateway = new HashMap<>();
    private final Map<String, Publisher<RequestStatus>> statusByGateway = new HashMap<>();
    private final SubscriptionBook book = new SubscriptionBook();
    private final Map<String, PriceLadder> lastSpot = new HashMap<>();
    private final Map<String, BandGraph> bandGraphs = new HashMap<>();
    private final Map<String, DistributionGraph> distGraphs = new HashMap<>();
    private final ClientQuote quote = new ClientQuote();
    private final RequestStatus status = new RequestStatus();
    private final TwoWay twoWay = new TwoWay();
    private final String keyPrefix;
    private final Map<String, String> channelCodes = new HashMap<>();
    private long quotesSent;
    private long quotesThrottled;

    public QuoteEngine(Conduit conduit, RefDataHolder refData, EpochClock clock, QuoteRingCache cache,
                       MarketView market) {
        this.refData = refData;
        this.clock = clock;
        this.cache = cache;
        this.market = market;
        this.ladders = conduit.subscriber(Channels.SPOT_LADDER, "quote-engine");
        RefData rd = refData.get();
        this.keyPrefix = "Q" + String.format("%02d", rd.engine().nodeId());
        int code = 0;
        for (ChannelConfig ch : rd.channels().stream().sorted((a, b) -> a.name().compareTo(b.name())).toList()) {
            channelCodes.put(ch.name(), String.format("%2s", Integer.toString(code++, 36)).replace(' ', '0'));
            String gw = ch.gateway();
            requestsByGateway.computeIfAbsent(gw, g -> conduit.subscriber(Channels.streamRequests(g), "quote-engine"));
            quotesByGateway.computeIfAbsent(gw, g -> conduit.publisher(Channels.quotes(g)));
            statusByGateway.computeIfAbsent(gw, g -> conduit.publisher(Channels.requestStatus(g)));
        }
    }

    @Override
    public int doWork() {
        int work = 0;
        for (Map.Entry<String, Subscriber<StreamRequest>> e : requestsByGateway.entrySet()) {
            String gw = e.getKey();
            work += e.getValue().poll((r, pos) -> onRequest(gw, r), 64);
        }
        work += ladders.poll((l, pos) -> onLadder(l), 64);
        return work;
    }

    void onRequest(String gateway, StreamRequest r) {
        if (!r.subscribe) {
            StreamSubscription s = book.unsubscribe(r.requestId);
            if (s != null) {
                cache.endRequest(s.requestId);
            }
            return;
        }
        String reject = book.subscribe(r, refData.get());
        statusByGateway.get(gateway).offer(status.set(r.requestId, r.session, reject == null, reject));
        if (reject == null) {
            // price straight away, the client should not wait for the next tick
            PriceLadder spot = lastSpot.get(r.pair);
            if (spot != null) {
                priceOne(book.get(r.requestId), spot);
            }
        }
    }

    void onLadder(PriceLadder l) {
        PriceLadder spot = lastSpot.computeIfAbsent(l.pair, p -> new PriceLadder()).copyFrom(l);
        market.update(spot.pair, spot.mid, spot.seq, spot.sourceNanos, spot.indicative);
        List<StreamSubscription> subs = book.forPair(spot.pair);
        if (subs.isEmpty()) {
            return;
        }
        for (StreamSubscription s : subs) {
            priceOne(s, spot);
        }
    }

    /** Band ladder for the channel's band, computed once per spot tick. */
    private PriceLadder bandLadder(PriceLadder spot, String bandName) {
        RefData rd = refData.get();
        PairConfig pair = rd.pair(spot.pair).orElseThrow();
        BandGraph g = bandGraphs.computeIfAbsent(spot.pair + "|" + bandName,
                k -> new BandGraph(pair, rd.band(bandName)));
        return g.priceOnce(spot);
    }

    private void priceOne(StreamSubscription s, PriceLadder spot) {
        RefData rd = refData.get();
        ChannelConfig ch = rd.channel(s.channel);
        PriceLadder band = bandLadder(spot, ch.band());
        DistributionGraph dg = distGraphs.computeIfAbsent(s.channel + "|" + s.pair,
                k -> new DistributionGraph(ch, rd.pair(s.pair).orElseThrow()));
        long now = clock.nanos();
        dg.price(band, s.amount, spot.mid, now - spot.sourceNanos, twoWay);
        if (!s.throttleOk(now)) {
            quotesThrottled++;
            return;
        }
        String key = keyPrefix + channelCodes.get(s.channel) + Long.toString(spot.seq, 36).toUpperCase()
                + "." + Long.toString(s.subId, 36).toUpperCase();
        long validUntil = now + ch.quoteValidityMillis() * 1_000_000L;
        boolean ind = twoWay.indicative || Double.isNaN(twoWay.bid);
        cache.add(new QuoteEntry(key, s.requestId, s.session, s.account, s.channel, s.pair, s.amount,
                twoWay.bid, twoWay.ask, spot.mid, spot.seq, now, validUntil, ind));
        quote.quoteKey = key;
        quote.requestId = s.requestId;
        quote.session = s.session;
        quote.pair = s.pair;
        quote.amount = s.amount;
        quote.bid = twoWay.bid;
        quote.ask = twoWay.ask;
        quote.validUntilNanos = validUntil;
        quote.indicative = ind;
        quotesByGateway.get(s.gateway).offer(quote);
        quotesSent++;
    }

    public long quotesSent() {
        return quotesSent;
    }

    public long quotesThrottled() {
        return quotesThrottled;
    }

    public int subscriptions() {
        return book.size();
    }

    @Override
    public String roleName() {
        return "quote-engine";
    }
}
