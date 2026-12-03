package com.turing.efx.sim.fixclient;

import com.turing.efx.domain.Side;
import java.util.concurrent.TimeUnit;

/**
 * Command line client for a running node:
 * subscribe, wait for a few quotes, buy, sell, print what came back.
 *
 * <pre>
 * fix-test-client [host] [port] [senderCompId] [symbol] [amount] [deals]
 * </pre>
 */
public final class FixTestClientMain {

    private FixTestClientMain() {
    }

    public static void main(String[] args) throws Exception {
        String host = arg(args, 0, "localhost");
        int port = Integer.parseInt(arg(args, 1, "9878"));
        String sender = arg(args, 2, "ACME-FIX");
        String symbol = arg(args, 3, "EUR/USD");
        double amount = Double.parseDouble(arg(args, 4, "1000000"));
        int deals = Integer.parseInt(arg(args, 5, "2"));

        try (FixTestClient client = new FixTestClient(sender, "TURING", host, port).start()) {
            if (!client.awaitLogon(10, TimeUnit.SECONDS)) {
                System.err.println("no logon from " + host + ":" + port);
                System.exit(2);
            }
            String md = client.subscribe(symbol, amount);
            if (!FixTestClient.waitFor(() -> client.latest(md) != null || client.rejectReason(md) != null, 5_000)) {
                System.err.println("no prices on " + symbol);
                System.exit(3);
            }
            if (client.rejectReason(md) != null) {
                System.err.println("stream rejected: " + client.rejectReason(md));
                System.exit(4);
            }
            System.out.println("streaming " + symbol + " " + (long) amount + ": " + client.latest(md));
            for (int i = 0; i < deals; i++) {
                Thread.sleep(300);
                Side side = i % 2 == 0 ? Side.BUY : Side.SELL;
                String id = client.hit(md, side);
                FixTestClient.waitFor(() -> client.execsFor(id).stream().anyMatch(e -> e.filled() || e.rejected()), 3_000);
                client.execsFor(id).forEach(e -> System.out.println("  " + side + " -> " + e));
            }
            client.unsubscribe(md, symbol);
            System.out.println("quotes received: " + client.quotesReceived());
        }
    }

    private static String arg(String[] args, int i, String dflt) {
        return args.length > i ? args[i] : dflt;
    }
}
