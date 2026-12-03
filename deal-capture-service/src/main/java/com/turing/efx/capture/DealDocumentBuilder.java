package com.turing.efx.capture;

import com.turing.efx.domain.Deal;
import java.io.StringWriter;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import javax.xml.stream.XMLOutputFactory;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamWriter;

/**
 * Builds the deal document handed to settlement (design doc 11 section 4).
 * The schema is ours for now, agreed with settlement later (open question Q-11-1).
 */
public final class DealDocumentBuilder {

    public static final String NS = "urn:turing:efx:deal:1";
    public static final int VERSION = 1;

    private final XMLOutputFactory factory = XMLOutputFactory.newFactory();

    public String build(Deal d, String book) {
        StringWriter sw = new StringWriter(1024);
        try {
            XMLStreamWriter w = factory.createXMLStreamWriter(sw);
            w.writeStartDocument("UTF-8", "1.0");
            w.writeStartElement("fxDeal");
            w.writeDefaultNamespace(NS);
            w.writeAttribute("version", Integer.toString(VERSION));

            w.writeStartElement("header");
            el(w, "dealKey", d.dealKey);
            el(w, "tradeDate", iso(d.tradeDate));
            el(w, "executionTime", Instant.ofEpochSecond(0, d.execNanos).toString());
            el(w, "source", "turing-efx");
            el(w, "book", book);
            w.writeEndElement();

            w.writeStartElement("party");
            el(w, "account", d.account);
            el(w, "session", d.session);
            w.writeEndElement();

            String base = d.pair.substring(0, 3);
            String term = d.pair.substring(3);
            w.writeStartElement("product");
            w.writeAttribute("type", "SPOT");
            el(w, "pair", d.pair);
            el(w, "dealtCurrency", base);
            el(w, "clientSide", d.side.name());
            w.writeEndElement();

            w.writeStartElement("leg");
            el(w, "valueDate", iso(d.valueDate));
            w.writeStartElement("dealtAmount");
            w.writeAttribute("ccy", base);
            w.writeCharacters(amount(d.amount));
            w.writeEndElement();
            w.writeStartElement("contraAmount");
            w.writeAttribute("ccy", term);
            w.writeCharacters(amount(d.contraAmount()));
            w.writeEndElement();
            el(w, "allInRate", BigDecimal.valueOf(d.rate).stripTrailingZeros().toPlainString());
            el(w, "spotRate", BigDecimal.valueOf(d.rate).stripTrailingZeros().toPlainString());
            w.writeEndElement();

            w.writeStartElement("pricing");
            el(w, "quoteKey", d.quoteKey);
            el(w, "mid", BigDecimal.valueOf(d.mid).stripTrailingZeros().toPlainString());
            w.writeEndElement();

            w.writeStartElement("execution");
            el(w, "route", "AUTO");
            el(w, "orderKey", d.orderKey);
            el(w, "clOrdId", d.clOrdId);
            el(w, "holdMillis", Long.toString(d.holdMillis));
            w.writeEndElement();

            w.writeEndElement();
            w.writeEndDocument();
            w.close();
        } catch (XMLStreamException e) {
            throw new IllegalStateException("cannot build deal document for " + d.dealKey, e);
        }
        return sw.toString();
    }

    private static void el(XMLStreamWriter w, String name, String value) throws XMLStreamException {
        w.writeStartElement(name);
        if (value != null) {
            w.writeCharacters(value);
        }
        w.writeEndElement();
    }

    static String amount(double v) {
        return BigDecimal.valueOf(v).setScale(2, RoundingMode.HALF_EVEN).toPlainString();
    }

    static String iso(String basicDate) {
        return LocalDate.parse(basicDate, DateTimeFormatter.BASIC_ISO_DATE).toString();
    }
}
