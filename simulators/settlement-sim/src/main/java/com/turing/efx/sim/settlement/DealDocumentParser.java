package com.turing.efx.sim.settlement;

import java.io.StringReader;
import java.time.LocalDate;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.xml.sax.InputSource;

/** Parses the deal document the way a settlement system would, by element name only. */
final class DealDocumentParser {

    private final DocumentBuilderFactory dbf;

    DealDocumentParser() {
        dbf = DocumentBuilderFactory.newInstance();
        dbf.setNamespaceAware(true);
    }

    SettledDeal parse(String xml) {
        try {
            Document doc = dbf.newDocumentBuilder().parse(new InputSource(new StringReader(xml)));
            Element root = doc.getDocumentElement();
            if (!"fxDeal".equals(root.getLocalName())) {
                throw new IllegalArgumentException("not a deal document: " + root.getLocalName());
            }
            return new SettledDeal(
                    text(root, "dealKey"),
                    text(root, "account"),
                    text(root, "pair"),
                    text(root, "clientSide"),
                    Double.parseDouble(text(root, "dealtAmount")),
                    Double.parseDouble(text(root, "contraAmount")),
                    Double.parseDouble(text(root, "allInRate")),
                    LocalDate.parse(text(root, "valueDate")).toString().replace("-", ""));
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalArgumentException("cannot parse deal document", e);
        }
    }

    private static String text(Element root, String name) {
        var nodes = root.getElementsByTagNameNS("*", name);
        if (nodes.getLength() == 0) {
            throw new IllegalArgumentException("missing " + name);
        }
        return nodes.item(0).getTextContent().trim();
    }
}
