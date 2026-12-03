package com.turing.efx.conduit.agent;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/** Runs one agent on a dedicated thread until closed. */
public final class AgentRunner implements AutoCloseable {

    private final Agent agent;
    private final IdleStrategy idle;
    private final Consumer<Throwable> errorHandler;
    private final Thread thread;
    private final CountDownLatch stopped = new CountDownLatch(1);
    private volatile boolean running = true;

    public AgentRunner(Agent agent, IdleStrategy idle, Consumer<Throwable> errorHandler) {
        this.agent = agent;
        this.idle = idle;
        this.errorHandler = errorHandler;
        this.thread = new Thread(this::run, agent.roleName());
        this.thread.setDaemon(true);
    }

    public static AgentRunner start(Agent agent) {
        return start(agent, IdleStrategy.backoff());
    }

    public static AgentRunner start(Agent agent, IdleStrategy idle) {
        AgentRunner r = new AgentRunner(agent, idle,
                t -> System.err.println("[" + agent.roleName() + "] " + t));
        r.thread.start();
        return r;
    }

    private void run() {
        try {
            agent.onStart();
            while (running) {
                int work;
                try {
                    work = agent.doWork();
                } catch (Exception e) {
                    errorHandler.accept(e);
                    work = 0;
                }
                idle.idle(work);
            }
        } finally {
            try {
                agent.onClose();
            } finally {
                stopped.countDown();
            }
        }
    }

    public String name() {
        return agent.roleName();
    }

    @Override
    public void close() {
        running = false;
        try {
            if (!stopped.await(5, TimeUnit.SECONDS)) {
                thread.interrupt();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
