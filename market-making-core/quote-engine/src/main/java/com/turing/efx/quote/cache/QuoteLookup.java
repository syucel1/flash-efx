package com.turing.efx.quote.cache;

/** Read side of the quote cache, what the deal engine needs. */
public interface QuoteLookup {

    /** @return the quote or null if unknown or already overwritten */
    QuoteEntry byKey(String quoteKey);

    /** @return latest quote sent for a stream request, or null */
    QuoteEntry latestFor(String requestId);
}
