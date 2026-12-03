package com.turing.efx.refdata;

/**
 * @param nodeId       goes into every key this node generates
 * @param vettingLanes number of deal vetting lanes (threads)
 */
public record EngineConfig(int nodeId, TradingSwitch tradingSwitch, int vettingLanes) {
}
