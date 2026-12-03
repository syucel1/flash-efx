package com.turing.efx.refdata;

/**
 * Per pair pricing and safety settings.
 *
 * @param pip                 size of one pip, 0.0001 for EURUSD
 * @param tick                smallest price increment quoted
 * @param maxSpreadPips       safety gate: widest spread allowed out
 * @param maxMidDeviationPips safety gate: max distance of the quote mid from the spot mid
 * @param maxLadderAgeMillis  safety gate: older ladders go indicative
 * @param flowLimit           net base amount the desk takes per pair before deals are refused
 */
public record PairConfig(String name, double pip, double tick, TradingSwitch tradingSwitch,
                         double maxSpreadPips, double maxMidDeviationPips, long maxLadderAgeMillis,
                         double flowLimit) {

    public double pips(double priceDiff) {
        return priceDiff / pip;
    }
}
