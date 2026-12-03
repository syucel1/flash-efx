package com.turing.efx.conduit.agent;

import java.util.List;

/** Runs several agents on the same thread, in order. */
public final class CompositeAgent implements Agent {

    private final List<Agent> agents;
    private final String name;

    public CompositeAgent(String name, List<Agent> agents) {
        this.name = name;
        this.agents = List.copyOf(agents);
    }

    @Override
    public int doWork() throws Exception {
        int work = 0;
        for (Agent a : agents) {
            work += a.doWork();
        }
        return work;
    }

    @Override
    public String roleName() {
        return name;
    }

    @Override
    public void onStart() {
        agents.forEach(Agent::onStart);
    }

    @Override
    public void onClose() {
        agents.forEach(Agent::onClose);
    }
}
