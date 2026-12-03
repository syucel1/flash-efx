package com.turing.efx.gateway.fix;

/** FIX symbols are "EUR/USD", internally pairs are "EURUSD". */
public final class FixSymbols {

    private FixSymbols() {
    }

    public static String toPair(String fixSymbol) {
        String s = fixSymbol.replace("/", "").trim().toUpperCase();
        if (s.length() != 6) {
            throw new IllegalArgumentException("not a currency pair: " + fixSymbol);
        }
        return s;
    }

    public static String toFix(String pair) {
        return pair.substring(0, 3) + "/" + pair.substring(3);
    }
}
