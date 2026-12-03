package com.turing.efx.launcher;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.turing.efx.chrono.EpochClock;
import com.turing.efx.conduit.chronicle.ChronicleConduit;
import com.turing.efx.conduit.agent.AgentRunner;
import com.turing.efx.devstack.EfxStack;
import com.turing.efx.domain.Side;
import com.turing.efx.refdata.RefData;
import com.turing.efx.refdata.YamlRefDataLoader;
import com.turing.efx.sim.fixclient.FixTestClient;
import com.turing.efx.sim.settlement.SettlementSimulator;
import java.net.ServerSocket;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Same flow on Chronicle Queue, then a second settlement process opens the
 * same queues: it sees the deals already on the durable hand-off queue but
 * does not settle them twice once it has read them.
 */
class ChronicleEndToEndTest {

    @TempDir
    Path data;

    @Test
    void dealsSurviveOnTheDurableHandoffQueue() throws Exception {
        RefData rd = YamlRefDataLoader.loadResource("turing-efx-test.yaml");
        int port;
        try (ServerSocket s = new ServerSocket(0)) {
            port = s.getLocalPort();
        }
        String dealKey;
        try (EfxNode node = new EfxNode(new ChronicleConduit(data), rd, EpochClock.system(), port,
                new EfxStack.Options(true, 20, 42, true)).start();
             FixTestClient client = new FixTestClient("ACME-FIX", EfxNode.OUR_COMP_ID, "localhost", port).start()) {
            assertTrue(client.awaitLogon(10, TimeUnit.SECONDS));
            String md = client.subscribe("EUR/USD", 2_000_000);
            assertTrue(FixTestClient.waitFor(() -> client.latest(md) != null, 5_000));
            String id = client.hit(md, Side.BUY);
            assertTrue(FixTestClient.waitFor(() -> client.execsFor(id).stream().anyMatch(e -> e.filled()), 5_000),
                    client.execsFor(id).toString());
            dealKey = client.execsFor(id).stream().filter(e -> e.filled()).findFirst().orElseThrow().text();
            assertTrue(FixTestClient.waitFor(() -> node.stack().settlement().get(dealKey) != null, 5_000));
        }

        // a fresh settlement reader on the same directory reads the hand-off queue from the start
        try (ChronicleConduit again = new ChronicleConduit(data)) {
            SettlementSimulator fresh = new SettlementSimulator(again, "settlement-audit");
            try (AgentRunner r = AgentRunner.start(fresh)) {
                assertTrue(FixTestClient.waitFor(() -> fresh.get(dealKey) != null, 5_000));
            }
        }
        // the node's own settlement reader resumes after what it already read: nothing new
        try (ChronicleConduit again = new ChronicleConduit(data)) {
            SettlementSimulator resumed = new SettlementSimulator(again);
            Thread.sleep(50);
            resumed.doWork();
            assertEquals(0, resumed.all().size());
        }
    }
}
