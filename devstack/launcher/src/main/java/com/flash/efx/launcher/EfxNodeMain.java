package com.flash.efx.launcher;

import com.flash.efx.chrono.EpochClock;
import com.flash.efx.conduit.Conduit;
import com.flash.efx.conduit.chronicle.ChronicleConduit;
import com.flash.efx.conduit.inmem.InMemoryConduit;
import com.flash.efx.devstack.EfxStack;
import com.flash.efx.refdata.RefData;
import com.flash.efx.refdata.YamlRefDataLoader;
import java.nio.file.Path;
import java.util.concurrent.CountDownLatch;

/**
 * Runs a node: mock upstream, quote engine, deal engine, trade booker, mock
 * settlement + recon and the FIX gateway.
 *
 * <pre>
 * efx-node [--config config/flash-efx.yaml] [--transport chronicle|inmem] [--data data] [--fix-port 9878]
 * </pre>
 */
public final class EfxNodeMain {

    private EfxNodeMain() {
    }

    public static void main(String[] args) throws Exception {
        String config = opt(args, "--config", "config/flash-efx.yaml");
        String transport = opt(args, "--transport", "chronicle");
        Path data = Path.of(opt(args, "--data", "data"));
        int port = Integer.parseInt(opt(args, "--fix-port", "9878"));

        RefData rd = YamlRefDataLoader.load(Path.of(config));
        Conduit conduit = "inmem".equals(transport) ? new InMemoryConduit() : new ChronicleConduit(data);
        EfxNode node = new EfxNode(conduit, rd, EpochClock.system(), port, EfxStack.Options.defaults()).start();
        System.out.printf("flash-efx node %d up: transport=%s fix port=%d%n", rd.engine().nodeId(), transport, port);

        CountDownLatch stop = new CountDownLatch(1);
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            node.close();
            stop.countDown();
        }, "shutdown"));

        while (stop.getCount() > 0) {
            Thread.sleep(10_000);
            EfxStack s = node.stack();
            System.out.printf("quotes=%d subs=%d %s captured=%d %s%n",
                    s.quoteEngine().quotesSent(), s.quoteEngine().subscriptions(), s.dealEngine().stats(),
                    s.capture().captured(), s.reconciler().report());
        }
    }

    private static String opt(String[] args, String name, String dflt) {
        for (int i = 0; i < args.length - 1; i++) {
            if (args[i].equals(name)) {
                return args[i + 1];
            }
        }
        return dflt;
    }
}
