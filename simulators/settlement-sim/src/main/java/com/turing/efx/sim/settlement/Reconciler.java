package com.turing.efx.sim.settlement;

import com.turing.efx.conduit.Conduit;
import com.turing.efx.conduit.Subscriber;
import com.turing.efx.conduit.agent.Agent;
import com.turing.efx.domain.Channels;
import com.turing.efx.domain.Deal;
import com.turing.efx.domain.ExecReport;
import com.turing.efx.domain.ExecStatus;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Reconciles three views of every deal: the fill the client got, the deal the
 * booker captured (deal stream) and what settlement received. Any deal missing
 * from one of them, or with a different amount, rate or value date, is a break.
 */
public final class Reconciler implements Agent {

    private record Fill(String account, double amount, double price, String valueDate) {
    }

    private record Booked(String account, double amount, double rate, String valueDate) {
    }

    private final List<Subscriber<ExecReport>> execs = new ArrayList<>();
    private final Subscriber<Deal> dealStream;
    private final SettlementSimulator settlement;
    private final Map<String, Fill> fills = new ConcurrentHashMap<>();
    private final Map<String, Booked> booked = new ConcurrentHashMap<>();

    public Reconciler(Conduit conduit, List<String> gateways, SettlementSimulator settlement) {
        for (String gw : gateways) {
            execs.add(conduit.subscriber(Channels.execs(gw), "recon"));
        }
        this.dealStream = conduit.subscriber(Channels.DEAL_STREAM, "recon");
        this.settlement = settlement;
    }

    @Override
    public int doWork() {
        int work = 0;
        for (Subscriber<ExecReport> s : execs) {
            work += s.poll((e, pos) -> {
                if (e.status == ExecStatus.FILLED) {
                    fills.put(e.dealKey, new Fill(e.account, e.amount, e.price, e.valueDate));
                }
            }, 256);
        }
        work += dealStream.poll((d, pos) -> booked.put(d.dealKey, new Booked(d.account, d.amount, d.rate, d.valueDate)), 256);
        return work;
    }

    public ReconReport report() {
        List<String> breaks = new ArrayList<>();
        Set<String> keys = new TreeSet<>(fills.keySet());
        keys.addAll(booked.keySet());
        settlement.all().forEach(s -> keys.add(s.dealKey()));
        int matched = 0;
        for (String k : keys) {
            Fill f = fills.get(k);
            Booked b = booked.get(k);
            SettledDeal s = settlement.get(k);
            int before = breaks.size();
            if (f == null) {
                breaks.add(k + " MISSING_CLIENT_FILL");
            }
            if (b == null) {
                breaks.add(k + " MISSING_BOOKING");
            }
            if (s == null) {
                breaks.add(k + " MISSING_SETTLEMENT");
            }
            if (f != null && b != null) {
                compare(breaks, k, "client/booked", f.amount, b.amount, f.price, b.rate, f.valueDate, b.valueDate);
            }
            if (b != null && s != null) {
                compare(breaks, k, "booked/settled", b.amount, s.dealtAmount(), b.rate, s.rate(), b.valueDate, s.valueDate());
                if (!b.account.equals(s.account())) {
                    breaks.add(k + " ACCOUNT_MISMATCH booked/settled");
                }
            }
            if (breaks.size() == before) {
                matched++;
            }
        }
        return new ReconReport(fills.size(), booked.size(), settlement.all().size(), matched, breaks);
    }

    private static void compare(List<String> breaks, String k, String what, double amtA, double amtB,
                                double rateA, double rateB, String vdA, String vdB) {
        if (Math.abs(amtA - amtB) > 0.005) {
            breaks.add(k + " AMOUNT_MISMATCH " + what);
        }
        if (Math.abs(rateA - rateB) > 1e-9) {
            breaks.add(k + " RATE_MISMATCH " + what);
        }
        if (vdA == null || !vdA.equals(vdB)) {
            breaks.add(k + " VALUE_DATE_MISMATCH " + what);
        }
    }

    @Override
    public String roleName() {
        return "reconciler";
    }
}
