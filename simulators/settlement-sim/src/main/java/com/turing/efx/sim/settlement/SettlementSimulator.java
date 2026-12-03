package com.turing.efx.sim.settlement;

import com.turing.efx.conduit.Conduit;
import com.turing.efx.conduit.Subscriber;
import com.turing.efx.conduit.agent.Agent;
import com.turing.efx.domain.Channels;
import com.turing.efx.domain.DealDocument;
import java.util.Collection;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Mock settlement system. Tails the durable hand-off channel under its own
 * reader name, so after a restart it carries on from the last document it read.
 */
public final class SettlementSimulator implements Agent {

    private final Subscriber<DealDocument> handoff;
    private final DealDocumentParser parser = new DealDocumentParser();
    private final Map<String, SettledDeal> settled = new ConcurrentHashMap<>();
    private volatile long rejectedDocs;
    private volatile long duplicates;

    public SettlementSimulator(Conduit conduit) {
        this(conduit, "settlement-sim");
    }

    /** A second reader name gives an independent view, e.g. an audit replay from the start. */
    public SettlementSimulator(Conduit conduit, String readerName) {
        this.handoff = conduit.subscriber(Channels.SETTLEMENT_HANDOFF, readerName);
    }

    @Override
    public int doWork() {
        return handoff.poll((doc, pos) -> onDocument(doc), 64);
    }

    private void onDocument(DealDocument doc) {
        try {
            SettledDeal s = parser.parse(doc.xml);
            if (!s.dealKey().equals(doc.dealKey)) {
                rejectedDocs++;
                return;
            }
            if (settled.putIfAbsent(s.dealKey(), s) != null) {
                duplicates++;
            }
        } catch (IllegalArgumentException e) {
            rejectedDocs++;
            System.err.println("[settlement-sim] " + doc.dealKey + ": " + e.getMessage());
        }
    }

    public SettledDeal get(String dealKey) {
        return settled.get(dealKey);
    }

    public Collection<SettledDeal> all() {
        return settled.values();
    }

    public long rejectedDocs() {
        return rejectedDocs;
    }

    public long duplicates() {
        return duplicates;
    }

    @Override
    public String roleName() {
        return "settlement-sim";
    }
}
