package com.turing.efx.deal;

import com.turing.efx.chrono.EpochClock;
import com.turing.efx.conduit.Conduit;
import com.turing.efx.conduit.Publisher;
import com.turing.efx.conduit.agent.Agent;
import com.turing.efx.deal.ledger.CreditLedger;
import com.turing.efx.deal.ledger.FlowLedger;
import com.turing.efx.deal.rules.DealRule;
import com.turing.efx.domain.Channels;
import com.turing.efx.domain.Deal;
import com.turing.efx.domain.ExecReport;
import com.turing.efx.domain.ExecStatus;
import com.turing.efx.domain.ValueDates;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.Consumer;

/**
 * One vetting lane: a single thread that owns the deals given to it. Runs the
 * pre-hold rules, parks streaming deals for the hold window, runs the post-hold
 * rules, then accepts or rejects (design doc 08 sections 3-7).
 * Publishers are per lane because they are not thread safe.
 */
final class VettingLane implements Agent {

    private final int index;
    private final Queue<VettingContext> inbox = new ConcurrentLinkedQueue<>();
    private final List<VettingContext> holding = new ArrayList<>();
    private final List<DealRule> preHold;
    private final List<DealRule> postHold;
    private final EpochClock clock;
    private final CreditLedger credit;
    private final FlowLedger flow;
    private final DealKeys dealKeys;
    private final DealStats stats;
    private final Consumer<VettingContext> onFinished;
    private final Conduit conduit;
    private final Publisher<Deal> toBooker;
    private final Map<String, Publisher<ExecReport>> execs = new HashMap<>();
    private final ExecReport exec = new ExecReport();
    private final Deal deal = new Deal();

    VettingLane(int index, Conduit conduit, EpochClock clock, List<DealRule> preHold, List<DealRule> postHold,
                CreditLedger credit, FlowLedger flow, DealKeys dealKeys, DealStats stats,
                Consumer<VettingContext> onFinished) {
        this.index = index;
        this.conduit = conduit;
        this.clock = clock;
        this.preHold = preHold;
        this.postHold = postHold;
        this.credit = credit;
        this.flow = flow;
        this.dealKeys = dealKeys;
        this.stats = stats;
        this.onFinished = onFinished;
        this.toBooker = conduit.publisher(Channels.DEAL_ACCEPTED);
    }

    void submit(VettingContext ctx) {
        ctx.lane = index;
        inbox.add(ctx);
    }

    int backlog() {
        return inbox.size() + holding.size();
    }

    @Override
    public int doWork() {
        int work = 0;
        VettingContext ctx;
        while ((ctx = inbox.poll()) != null) {
            work++;
            String reason = run(preHold, ctx);
            if (reason != null) {
                reject(ctx, reason);
            } else if (ctx.client.acceptance().holdMillis() > 0) {
                ctx.holdUntilNanos = clock.nanos() + ctx.client.acceptance().holdMillis() * 1_000_000L;
                holding.add(ctx);
            } else {
                finish(ctx);
            }
        }
        if (!holding.isEmpty()) {
            long now = clock.nanos();
            for (Iterator<VettingContext> it = holding.iterator(); it.hasNext(); ) {
                VettingContext h = it.next();
                if (now >= h.holdUntilNanos) {
                    it.remove();
                    finish(h);
                    work++;
                }
            }
        }
        return work;
    }

    private String run(List<DealRule> rules, VettingContext ctx) {
        long now = clock.nanos();
        for (DealRule r : rules) {
            String reason = r.check(ctx, now);
            if (reason != null) {
                return reason;
            }
        }
        return null;
    }

    private void finish(VettingContext ctx) {
        String reason = run(postHold, ctx);
        if (reason != null) {
            reject(ctx, reason);
        } else {
            accept(ctx);
        }
    }

    private void accept(VettingContext ctx) {
        long now = clock.nanos();
        LocalDate tradeDate = ValueDates.tradeDate(now);
        deal.dealKey = dealKeys.next(ValueDates.basic(tradeDate));
        deal.orderKey = ctx.orderKey;
        deal.clOrdId = ctx.clOrdId;
        deal.account = ctx.account();
        deal.session = ctx.session;
        deal.pair = ctx.pair;
        deal.side = ctx.side;
        deal.amount = ctx.amount;
        deal.rate = ctx.price;
        deal.mid = ctx.hitQuote.mid;
        deal.quoteKey = ctx.hitQuote.quoteKey;
        deal.tradeDate = ValueDates.basic(tradeDate);
        deal.valueDate = ValueDates.basic(ValueDates.spot(ctx.pair, tradeDate));
        deal.execNanos = now;
        deal.holdMillis = ctx.client.acceptance().holdMillis();
        flow.apply(ctx.pair, ctx.signedBankBase());

        // booker first, then the client fill (design doc 08 section 7)
        toBooker.offer(deal);
        sendExec(ctx, ExecStatus.NEW, null, now);
        exec.dealKey = deal.dealKey;
        exec.valueDate = deal.valueDate;
        exec.status = ExecStatus.FILLED;
        execs(ctx).offer(exec);
        stats.recordAccept();
        onFinished.accept(ctx);
    }

    private void reject(VettingContext ctx, String reason) {
        if (ctx.creditReserved) {
            credit.release(ctx.account(), ctx.usdNotional);
            ctx.creditReserved = false;
        }
        sendExec(ctx, ExecStatus.REJECTED, reason, clock.nanos());
        stats.recordReject(reason);
        onFinished.accept(ctx);
    }

    private void sendExec(VettingContext ctx, ExecStatus status, String reason, long now) {
        exec.orderKey = ctx.orderKey;
        exec.clOrdId = ctx.clOrdId;
        exec.session = ctx.session;
        exec.account = ctx.account();
        exec.pair = ctx.pair;
        exec.side = ctx.side;
        exec.amount = ctx.amount;
        exec.price = ctx.price;
        exec.status = status;
        exec.dealKey = null;
        exec.valueDate = null;
        exec.reason = reason;
        exec.timeNanos = now;
        execs(ctx).offer(exec);
    }

    private Publisher<ExecReport> execs(VettingContext ctx) {
        return execs.computeIfAbsent(ctx.gateway, g -> conduit.publisher(Channels.execs(g)));
    }

    @Override
    public String roleName() {
        return "vetting-lane-" + index;
    }
}
