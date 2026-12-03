package com.turing.efx.capture;

import com.turing.efx.conduit.Conduit;
import com.turing.efx.conduit.Publisher;
import com.turing.efx.conduit.Subscriber;
import com.turing.efx.conduit.agent.Agent;
import com.turing.efx.domain.Channels;
import com.turing.efx.domain.Deal;
import com.turing.efx.domain.DealDocument;
import java.io.StringReader;
import java.util.HashSet;
import java.util.Set;
import javax.xml.parsers.DocumentBuilderFactory;
import org.xml.sax.InputSource;

/**
 * Trade booker (design doc 11). Reads accepted deals, drops duplicates by deal
 * key, builds the deal document, checks it parses, writes it to the durable
 * settlement hand-off channel and publishes the deal stream.
 */
public final class DealCaptureService implements Agent {

    private final Subscriber<Deal> accepted;
    private final Publisher<DealDocument> handoff;
    private final Publisher<Deal> dealStream;
    private final DealDocumentBuilder builder = new DealDocumentBuilder();
    private final DocumentBuilderFactory dbf = DocumentBuilderFactory.newInstance();
    private final Set<String> seen = new HashSet<>();
    private final DealDocument doc = new DealDocument();
    private final String bookPrefix;
    private long captured;
    private long duplicates;
    private long invalid;

    public DealCaptureService(Conduit conduit, String bookPrefix) {
        this.accepted = conduit.subscriber(Channels.DEAL_ACCEPTED, "deal-capture");
        this.handoff = conduit.publisher(Channels.SETTLEMENT_HANDOFF);
        this.dealStream = conduit.publisher(Channels.DEAL_STREAM);
        this.bookPrefix = bookPrefix;
        dbf.setNamespaceAware(true);
    }

    @Override
    public int doWork() {
        return accepted.poll((d, pos) -> onDeal(d), 64);
    }

    private void onDeal(Deal d) {
        if (!seen.add(d.dealKey)) {
            duplicates++;
            return;
        }
        String xml = builder.build(d, bookPrefix + "-" + d.pair);
        if (!parses(xml)) {
            invalid++;
            System.err.println("[deal-capture] invalid document for " + d.dealKey);
            return;
        }
        doc.dealKey = d.dealKey;
        doc.version = DealDocumentBuilder.VERSION;
        doc.xml = xml;
        handoff.offer(doc);
        dealStream.offer(d);
        captured++;
    }

    private boolean parses(String xml) {
        try {
            dbf.newDocumentBuilder().parse(new InputSource(new StringReader(xml)));
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    public long captured() {
        return captured;
    }

    public long duplicates() {
        return duplicates;
    }

    public long invalid() {
        return invalid;
    }

    @Override
    public String roleName() {
        return "deal-capture";
    }
}
