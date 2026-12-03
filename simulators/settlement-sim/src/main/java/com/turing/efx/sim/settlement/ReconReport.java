package com.turing.efx.sim.settlement;

import java.util.List;

/**
 * @param matched deals seen with the same details in all three places
 * @param breaks  one line per problem, empty when everything agrees
 */
public record ReconReport(int clientFills, int booked, int settled, int matched, List<String> breaks) {

    public boolean clean() {
        return breaks.isEmpty();
    }

    @Override
    public String toString() {
        return "recon fills=" + clientFills + " booked=" + booked + " settled=" + settled + " matched=" + matched
                + (breaks.isEmpty() ? " CLEAN" : " BREAKS=" + breaks);
    }
}
