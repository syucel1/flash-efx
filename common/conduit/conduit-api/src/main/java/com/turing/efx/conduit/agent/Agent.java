package com.turing.efx.conduit.agent;

/**
 * Unit of work run by an {@link AgentRunner} on its own thread. doWork is
 * called in a loop, return how much work was done so the runner can idle
 * when there is nothing to do.
 */
public interface Agent {

    int doWork() throws Exception;

    String roleName();

    default void onStart() {
    }

    default void onClose() {
    }
}
