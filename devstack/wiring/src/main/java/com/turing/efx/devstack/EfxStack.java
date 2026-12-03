package com.turing.efx.devstack;

import com.turing.efx.capture.DealCaptureService;
import com.turing.efx.chrono.EpochClock;
import com.turing.efx.conduit.Conduit;
import com.turing.efx.conduit.agent.Agent;
import com.turing.efx.conduit.agent.AgentRunner;
import com.turing.efx.conduit.agent.CompositeAgent;
import com.turing.efx.conduit.agent.IdleStrategy;
import com.turing.efx.deal.DealEngine;
import com.turing.efx.domain.Channels;
import com.turing.efx.quote.QuoteEngine;
import com.turing.efx.quote.cache.MarketView;
import com.turing.efx.quote.cache.QuoteRingCache;
import com.turing.efx.refdata.RefData;
import com.turing.efx.refdata.RefDataHolder;
import com.turing.efx.sim.settlement.Reconciler;
import com.turing.efx.sim.settlement.SettlementSimulator;
import com.turing.efx.sim.upstream.LadderSimulator;
import com.turing.efx.sim.upstream.SimulatedPair;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * The thin slice in one place: mock upstream, quote engine, deal engine with its
 * lanes, trade booker, mock settlement and reconciler, each on its own thread.
 * Gateways are added by the caller, they need sockets.
 */
public final class EfxStack implements AutoCloseable {

    /** What to start. Simulators can be left out when something real feeds the channel. */
    public record Options(boolean upstreamSim, long upstreamIntervalMillis, long seed, boolean settlementSim) {

        public static Options defaults() {
            return new Options(true, 100, 42, true);
        }
    }

    private final Conduit conduit;
    private final RefDataHolder refData;
    private final EpochClock clock;
    private final Options options;
    private final QuoteRingCache cache = new QuoteRingCache();
    private final MarketView market = new MarketView();
    private final List<AgentRunner> runners = new ArrayList<>();
    private QuoteEngine quoteEngine;
    private DealEngine dealEngine;
    private DealCaptureService capture;
    private SettlementSimulator settlement;
    private Reconciler reconciler;
    private LadderSimulator upstream;

    public EfxStack(Conduit conduit, RefData refData, EpochClock clock, Options options) {
        this.conduit = conduit;
        this.refData = new RefDataHolder(refData);
        this.clock = clock;
        this.options = options;
    }

    public EfxStack start() {
        quoteEngine = new QuoteEngine(conduit, refData, clock, cache, market);
        dealEngine = new DealEngine(conduit, refData, clock, cache, market);
        capture = new DealCaptureService(conduit, "EFX");

        runners.add(AgentRunner.start(quoteEngine));
        runners.add(AgentRunner.start(dealEngine));
        for (Agent lane : dealEngine.lanes()) {
            runners.add(AgentRunner.start(lane));
        }
        runners.add(AgentRunner.start(capture));

        if (options.settlementSim()) {
            settlement = new SettlementSimulator(conduit);
            reconciler = new Reconciler(conduit, gateways(), settlement);
            runners.add(AgentRunner.start(new CompositeAgent("settlement", List.of(settlement, reconciler))));
        }
        if (options.upstreamSim()) {
            upstream = new LadderSimulator(conduit.publisher(Channels.SPOT_LADDER), clock,
                    List.of(SimulatedPair.eurusd()), options.upstreamIntervalMillis(), options.seed());
            runners.add(AgentRunner.start(upstream, IdleStrategy.backoff()));
        }
        return this;
    }

    /** Runs an extra agent (a gateway, say) with the same lifecycle as the stack. */
    public void run(Agent agent) {
        runners.add(AgentRunner.start(agent));
    }

    private List<String> gateways() {
        Set<String> gws = new LinkedHashSet<>();
        refData.get().channels().forEach(c -> gws.add(c.gateway()));
        return List.copyOf(gws);
    }

    public RefData refData() {
        return refData.get();
    }

    public QuoteEngine quoteEngine() {
        return quoteEngine;
    }

    public DealEngine dealEngine() {
        return dealEngine;
    }

    public DealCaptureService capture() {
        return capture;
    }

    public SettlementSimulator settlement() {
        return settlement;
    }

    public Reconciler reconciler() {
        return reconciler;
    }

    public LadderSimulator upstream() {
        return upstream;
    }

    public QuoteRingCache quoteCache() {
        return cache;
    }

    @Override
    public void close() {
        for (int i = runners.size() - 1; i >= 0; i--) {
            runners.get(i).close();
        }
        runners.clear();
    }
}
