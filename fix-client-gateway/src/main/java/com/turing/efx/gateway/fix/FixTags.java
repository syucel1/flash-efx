package com.turing.efx.gateway.fix;

/**
 * Tag numbers used by the gateway. Fields are set and read by tag on purpose:
 * it keeps us independent of whether the generated message classes use double
 * or BigDecimal for prices and quantities.
 */
final class FixTags {

    static final int ACCOUNT = 1;
    static final int AVG_PX = 6;
    static final int CL_ORD_ID = 11;
    static final int CUM_QTY = 14;
    static final int EXEC_ID = 17;
    static final int LAST_PX = 31;
    static final int LAST_QTY = 32;
    static final int ORDER_ID = 37;
    static final int ORDER_QTY = 38;
    static final int ORD_STATUS = 39;
    static final int ORD_TYPE = 40;
    static final int PRICE = 44;
    static final int SIDE = 54;
    static final int SYMBOL = 55;
    static final int TEXT = 58;
    static final int TRANSACT_TIME = 60;
    static final int SETTL_DATE = 64;
    static final int QUOTE_ID = 117;
    static final int ORD_REJ_REASON = 103;
    static final int EXEC_TYPE = 150;
    static final int LEAVES_QTY = 151;
    static final int MD_REQ_ID = 262;
    static final int SUBSCRIPTION_REQUEST_TYPE = 263;
    static final int MARKET_DEPTH = 264;
    static final int NO_MD_ENTRY_TYPES = 267;
    static final int NO_MD_ENTRIES = 268;
    static final int MD_ENTRY_TYPE = 269;
    static final int MD_ENTRY_PX = 270;
    static final int MD_ENTRY_SIZE = 271;
    static final int QUOTE_CONDITION = 276;
    static final int MD_REQ_REJ_REASON = 281;
    static final int QUOTE_ENTRY_ID = 299;
    static final int NO_RELATED_SYM = 146;

    static final char BID = '0';
    static final char OFFER = '1';
    static final char SUBSCRIBE = '1';
    static final char UNSUBSCRIBE = '2';
    static final char PREVIOUSLY_QUOTED = 'D';
    static final char BUY = '1';
    static final char SELL = '2';

    private FixTags() {
    }
}
