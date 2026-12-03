package com.flash.efx.launcher;

import com.flash.efx.chrono.EpochClock;
import com.flash.efx.conduit.Conduit;
import com.flash.efx.devstack.EfxStack;
import com.flash.efx.gateway.fix.FixGateway;
import com.flash.efx.refdata.ChannelConfig;
import com.flash.efx.refdata.ClientConfig;
import com.flash.efx.refdata.RefData;
import java.util.ArrayList;
import java.util.List;

/** Core stack plus the FIX gateway, on whatever conduit it is given. */
public final class EfxNode implements AutoCloseable {

    public static final String OUR_COMP_ID = "FLASH";

    private final Conduit conduit;
    private final EfxStack stack;
    private final FixGateway gateway;

    public EfxNode(Conduit conduit, RefData refData, EpochClock clock, int fixPort, EfxStack.Options options) {
        this.conduit = conduit;
        this.stack = new EfxStack(conduit, refData, clock, options);
        this.gateway = new FixGateway(conduit, clock, OUR_COMP_ID, fixSessions(refData), fixPort);
    }

    static List<String> fixSessions(RefData rd) {
        List<String> out = new ArrayList<>();
        for (ClientConfig c : rd.clients()) {
            ChannelConfig ch = rd.channel(c.channel());
            if (FixGateway.NAME.equals(ch.gateway())) {
                out.addAll(c.sessions());
            }
        }
        return out;
    }

    public EfxNode start() {
        stack.start();
        stack.run(gateway);
        gateway.start();
        return this;
    }

    public EfxStack stack() {
        return stack;
    }

    public FixGateway gateway() {
        return gateway;
    }

    @Override
    public void close() {
        gateway.stop();
        stack.close();
        conduit.close();
    }
}
