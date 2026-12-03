package com.turing.efx.domain;

/** Side from the client's point of view: a client BUY trades on the bank's ask. */
public enum Side {
    BUY,
    SELL;

    public Side opposite() {
        return this == BUY ? SELL : BUY;
    }
}
