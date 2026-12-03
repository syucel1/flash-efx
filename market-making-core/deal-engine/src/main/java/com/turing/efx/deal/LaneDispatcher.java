package com.turing.efx.deal;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Picks a lane per deal: the account's current lane while it has a deal in
 * flight (keeps a client's deals in order), otherwise the least busy lane.
 */
final class LaneDispatcher {

    private final List<VettingLane> lanes;
    private final Map<String, int[]> inFlight = new HashMap<>(); // account -> {lane, count}

    LaneDispatcher(List<VettingLane> lanes) {
        this.lanes = List.copyOf(lanes);
    }

    synchronized void dispatch(VettingContext ctx) {
        String account = ctx.account() != null ? ctx.account() : ctx.session;
        int[] slot = inFlight.get(account);
        int lane;
        if (slot != null) {
            lane = slot[0];
            slot[1]++;
        } else {
            lane = leastBusy();
            inFlight.put(account, new int[] {lane, 1});
        }
        lanes.get(lane).submit(ctx);
    }

    synchronized void finished(VettingContext ctx) {
        String account = ctx.account() != null ? ctx.account() : ctx.session;
        int[] slot = inFlight.get(account);
        if (slot != null && --slot[1] == 0) {
            inFlight.remove(account);
        }
    }

    private int leastBusy() {
        int best = 0;
        for (int i = 1; i < lanes.size(); i++) {
            if (lanes.get(i).backlog() < lanes.get(best).backlog()) {
                best = i;
            }
        }
        return best;
    }
}
