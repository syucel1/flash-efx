package com.turing.efx.sim.fixclient;

/** One execution report as the client saw it. */
public record ReceivedExec(String clOrdId, char execType, char ordStatus, double price, double qty,
                           String settlDate, String text) {

    public boolean filled() {
        return execType == 'F';
    }

    public boolean rejected() {
        return execType == '8';
    }

    @Override
    public String toString() {
        String what = switch (execType) {
            case 'A' -> "PENDING_NEW";
            case '0' -> "NEW";
            case 'F' -> "FILLED";
            case '8' -> "REJECTED";
            default -> "EXEC(" + execType + ")";
        };
        return what + " " + clOrdId + " " + qty + " @ " + price + (settlDate != null ? " value " + settlDate : "")
                + (text != null ? " [" + text + "]" : "");
    }
}
