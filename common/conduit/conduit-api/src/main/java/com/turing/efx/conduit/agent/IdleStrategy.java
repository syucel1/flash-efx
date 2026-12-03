package com.turing.efx.conduit.agent;

import java.util.concurrent.locks.LockSupport;

/** What a runner does when an agent had no work. */
public interface IdleStrategy {

    void idle(int workCount);

    /** Spin, then yield, then park for a short while. Good default for dev and tests. */
    static IdleStrategy backoff() {
        return new IdleStrategy() {
            private int idles;

            @Override
            public void idle(int workCount) {
                if (workCount > 0) {
                    idles = 0;
                    return;
                }
                idles++;
                if (idles < 100) {
                    Thread.onSpinWait();
                } else if (idles < 200) {
                    Thread.yield();
                } else {
                    LockSupport.parkNanos(50_000);
                }
            }
        };
    }

    /** Never sleeps, for pinned cores. */
    static IdleStrategy busySpin() {
        return workCount -> Thread.onSpinWait();
    }
}
