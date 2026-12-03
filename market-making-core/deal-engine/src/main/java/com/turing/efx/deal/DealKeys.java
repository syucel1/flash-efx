package com.turing.efx.deal;

import com.turing.efx.domain.KeyGenerator;

/** Deal keys: D + trade date (yyMMdd) + node + base36 sequence. Stable through capture and settlement. */
final class DealKeys {

    private final KeyGenerator gen;

    DealKeys(int nodeId, long startMillis) {
        this.gen = new KeyGenerator('D', nodeId, startMillis);
    }

    String next(String tradeDateBasic) {
        String k = gen.next();
        // D07ABC -> D261203 07ABC
        return "D" + tradeDateBasic.substring(2) + k.substring(1);
    }
}
