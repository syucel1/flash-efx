package com.turing.efx.refdata;

/**
 * Per client deal acceptance settings (design doc 08).
 *
 * @param maxDealSize          largest base amount accepted automatically
 * @param midTolerancePips     deal price must be within this of the mid at deal time
 * @param holdMillis           hold window for streaming deals, 0 = none
 * @param lastLookTolerancePips post hold price check, market may move this much against us
 * @param maxDeals             throttle: deals allowed per window
 * @param throttleWindowMillis throttle window
 */
public record AcceptanceProfile(double maxDealSize, double midTolerancePips, long holdMillis,
                                double lastLookTolerancePips, int maxDeals, long throttleWindowMillis) {
}
