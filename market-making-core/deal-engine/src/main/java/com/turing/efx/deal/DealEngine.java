package com.turing.efx.deal;

import com.turing.efx.chrono.EpochClock;
import com.turing.efx.conduit.Conduit;
import com.turing.efx.conduit.Publisher;
import com.turing.efx.conduit.Subscriber;
import com.turing.efx.conduit.agent.Agent;
import com.turing.efx.deal.ledger.CreditLedger;
import com.turing.efx.deal.ledger.FlowLedger;
import com.turing.efx.deal.ledger.ThrottleLedger;
import com.turing.efx.deal.rules.ClientThrottleRule;
import com.turing.efx.deal.rules.CreditCheckRule;
import com.turing.efx.deal.rules.DealRule;
import com.turing.efx.deal.rules.EntitlementRule;
import com.turing.efx.deal.rules.FlowLimitRule;
import com.turing.efx.deal.rules.LastLookRule;
import com.turing.efx.deal.rules.MaxDealSizeRule;
import com.turing.efx.deal.rules.MidDistanceRule;
import com.turing.efx.deal.rules.PricingSwitchRule;
import com.turing.efx.deal.rules.QuoteExpiryRule;
import com.turing.efx.deal.rules.QuoteFoundRule;
import com.turing.efx.domain.Channels;
import com.turing.efx.domain.ClientOrder;
import com.turing.efx.domain.ExecReport;
import com.turing.efx.domain.ExecStatus;
import com.turing.efx.domain.KeyGenerator;
import com.turing.efx.quote.cache.MarketView;
import com.turing.efx.quote.cache.QuoteLookup;
import com.turing.efx.refdata.ChannelConfig;
import com.turing.efx.refdata.ClientConfig;
import com.turing.efx.refdata.RefData;
import com.turing.efx.refdata.RefDataHolder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Order intake for the deal engine: reads client orders from every gateway,
 * stamps an order key, sends PENDING_NEW and hands the deal to a vetting lane.
 * The lanes are separate agents, see {@link #lanes()}.
 */
public final class DealEngine implements Agent {

    private final RefDataHolder refData;
    private final EpochClock clock;
    private final Map<String, Subscriber<ClientOrder>> orders = new HashMap<>();
    private final Map<String, Publisher<ExecReport>> execs = new HashMap<>();
    private final KeyGenerator orderKeys;
    private final List<VettingLane> lanes = new ArrayList<>();
    private final LaneDispatcher dispatcher;
    private final DealStats stats = new DealStats();
    private final CreditLedger credit = new CreditLedger();
    private final FlowLedger flow = new FlowLedger();
    private final ExecReport pending = new ExecReport();

    public DealEngine(Conduit conduit, RefDataHolder refData, EpochClock clock, QuoteLookup quotes,
                      MarketView market) {
        this.refData = refData;
        this.clock = clock;
        RefData rd = refData.get();
        long start = clock.millis();
        this.orderKeys = new KeyGenerator('O', rd.engine().nodeId(), start);
        DealKeys dealKeys = new DealKeys(rd.engine().nodeId(), start);

        List<DealRule> preHold = List.of(
                new PricingSwitchRule(refData),
                new EntitlementRule(),
                new QuoteFoundRule(quotes),
                new MaxDealSizeRule(),
                new QuoteExpiryRule(),
                new ClientThrottleRule(new ThrottleLedger()),
                new MidDistanceRule(market),
                new FlowLimitRule(flow),
                new CreditCheckRule(credit));
        List<DealRule> postHold = List.of(new LastLookRule(quotes));

        int n = Math.max(1, rd.engine().vettingLanes());
        LaneDispatcher[] self = new LaneDispatcher[1];
        for (int i = 0; i < n; i++) {
            lanes.add(new VettingLane(i, conduit, clock, preHold, postHold, credit, flow, dealKeys, stats,
                    ctx -> self[0].finished(ctx)));
        }
        this.dispatcher = new LaneDispatcher(lanes);
        self[0] = dispatcher;

        Set<String> gateways = new LinkedHashSet<>();
        rd.channels().forEach(ch -> gateways.add(ch.gateway()));
        for (String gw : gateways) {
            orders.put(gw, conduit.subscriber(Channels.orders(gw), "deal-engine"));
            execs.put(gw, conduit.publisher(Channels.execs(gw)));
        }
    }

    @Override
    public int doWork() {
        int work = 0;
        for (Map.Entry<String, Subscriber<ClientOrder>> e : orders.entrySet()) {
            String gw = e.getKey();
            work += e.getValue().poll((o, pos) -> onOrder(gw, o), 64);
        }
        return work;
    }

    private void onOrder(String gateway, ClientOrder o) {
        RefData rd = refData.get();
        String orderKey = orderKeys.next();
        if (o.receivedNanos == 0) {
            o.receivedNanos = clock.nanos();
        }
        VettingContext ctx = new VettingContext(o, orderKey);
        ctx.client = rd.clientBySession(o.session).orElse(null);
        ctx.pairConfig = rd.pair(o.pair).orElse(null);
        ctx.gateway = gateway;
        if (ctx.client != null) {
            ChannelConfig ch = rd.channel(ctx.client.channel());
            ctx.gateway = ch.gateway();
        }

        pending.from(o, orderKey);
        pending.account = ctx.client != null ? ctx.client.account() : o.account;
        pending.status = ExecStatus.PENDING_NEW;
        pending.timeNanos = clock.nanos();
        execs.get(gateway).offer(pending);

        dispatcher.dispatch(ctx);
    }

    /** Lane agents, run each on its own thread. */
    public List<Agent> lanes() {
        return List.copyOf(lanes);
    }

    public DealStats stats() {
        return stats;
    }

    public CreditLedger credit() {
        return credit;
    }

    public FlowLedger flow() {
        return flow;
    }

    public ClientConfig client(String session) {
        return refData.get().clientBySession(session).orElse(null);
    }

    @Override
    public String roleName() {
        return "deal-intake";
    }
}
