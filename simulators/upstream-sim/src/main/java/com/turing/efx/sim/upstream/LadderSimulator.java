package com.turing.efx.sim.upstream;

import com.turing.efx.chrono.EpochClock;
import com.turing.efx.conduit.Publisher;
import com.turing.efx.conduit.agent.Agent;
import com.turing.efx.domain.PriceLadder;
import java.util.List;
import java.util.SplittableRandom;

/**
 * Stand in for the quant repository: random walks a mid per pair and publishes
 * a tiered core ladder around it every interval. Seeded, so two runs with the
 * same seed and clock give the same ladders.
 */
public final class LadderSimulator implements Agent {

    private final Publisher<PriceLadder> out;
    private final EpochClock clock;
    private final List<SimulatedPair> pairs;
    private final double[] mids;
    private final long intervalNanos;
    private final SplittableRandom random;
    private final PriceLadder ladder = new PriceLadder();
    private long nextPublish;
    private long seq;
    private volatile boolean paused;

    public LadderSimulator(Publisher<PriceLadder> out, EpochClock clock, List<SimulatedPair> pairs,
                           long intervalMillis, long seed) {
        this.out = out;
        this.clock = clock;
        this.pairs = List.copyOf(pairs);
        this.mids = new double[pairs.size()];
        for (int i = 0; i < mids.length; i++) {
            mids[i] = pairs.get(i).startMid();
        }
        this.intervalNanos = intervalMillis * 1_000_000L;
        this.random = new SplittableRandom(seed);
    }

    @Override
    public int doWork() {
        long now = clock.nanos();
        if (paused || now < nextPublish) {
            return 0;
        }
        nextPublish = now + intervalNanos;
        for (int i = 0; i < pairs.size(); i++) {
            publish(i, now);
        }
        return pairs.size();
    }

    /** Publishes one tick for every pair now, regardless of the interval. Used by tests. */
    public void tick() {
        long now = clock.nanos();
        for (int i = 0; i < pairs.size(); i++) {
            publish(i, now);
        }
    }

    private void publish(int i, long now) {
        SimulatedPair p = pairs.get(i);
        double move = gaussian() * p.volPipsPerTick() * p.pip();
        mids[i] = round(mids[i] + move, p.pip() / 10);
        double mid = mids[i];
        ladder.pair = p.pair();
        ladder.seq = ++seq;
        ladder.sourceNanos = now;
        ladder.mid = mid;
        ladder.indicative = false;
        ladder.clearRungs();
        for (int r = 0; r < p.rungs().size(); r++) {
            double half = p.halfSpreadPips().get(r) * p.pip();
            ladder.addRung(p.rungs().get(r), round(mid - half, p.pip() / 10), round(mid + half, p.pip() / 10));
        }
        out.offer(ladder);
    }

    private double gaussian() {
        // Box-Muller, good enough for a simulator
        double u1 = Math.max(random.nextDouble(), 1e-12);
        double u2 = random.nextDouble();
        return Math.sqrt(-2 * Math.log(u1)) * Math.cos(2 * Math.PI * u2);
    }

    private static double round(double v, double step) {
        return Math.round(v / step) * step;
    }

    public double mid(String pair) {
        for (int i = 0; i < pairs.size(); i++) {
            if (pairs.get(i).pair().equals(pair)) {
                return mids[i];
            }
        }
        throw new IllegalArgumentException(pair);
    }

    public void pause(boolean pause) {
        this.paused = pause;
    }

    @Override
    public String roleName() {
        return "upstream-sim";
    }
}
