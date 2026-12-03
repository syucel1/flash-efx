package com.turing.efx.domain;

public enum OrderType {
    /** Deal on a quote the client was shown, identified by quote key. */
    PREVIOUSLY_QUOTED,
    LIMIT,
    MARKET
}
