package com.turing.efx.sim.fixclient;

import com.turing.efx.domain.Side;
import com.turing.efx.gateway.fix.FixSessionConfig;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BooleanSupplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import quickfix.Application;
import quickfix.ConfigError;
import quickfix.DefaultMessageFactory;
import quickfix.FieldNotFound;
import quickfix.Group;
import quickfix.MemoryStoreFactory;
import quickfix.Message;
import quickfix.SLF4JLogFactory;
import quickfix.Session;
import quickfix.SessionID;
import quickfix.SessionNotFound;
import quickfix.SessionSettings;
import quickfix.SocketInitiator;
import quickfix.field.MsgType;
import quickfix.fix44.MarketDataRequest;
import quickfix.fix44.NewOrderSingle;

/**
 * A client in a box: FIX 4.4 initiator that subscribes to streaming prices and
 * deals on them with previously quoted orders (35=D, 40=D, 117=quote id).
 */
public final class FixTestClient implements Application, AutoCloseable {

    private static final Logger LOG = LoggerFactory.getLogger(FixTestClient.class);

    private final SessionSettings settings;
    private final CountDownLatch loggedOn = new CountDownLatch(1);
    private final Map<String, ReceivedQuote> latest = new ConcurrentHashMap<>();
    private final Map<String, String> rejectedStreams = new ConcurrentHashMap<>();
    private final List<ReceivedExec> execs = new CopyOnWriteArrayList<>();
    private final AtomicLong quotesReceived = new AtomicLong();
    private final AtomicLong ids = new AtomicLong();
    private volatile SessionID session;
    private SocketInitiator initiator;

    public FixTestClient(String ourCompId, String theirCompId, String host, int port) {
        this.settings = FixSessionConfig.initiator(ourCompId, theirCompId, host, port);
    }

    public FixTestClient start() {
        try {
            initiator = new SocketInitiator(this, new MemoryStoreFactory(), settings, new SLF4JLogFactory(settings),
                    new DefaultMessageFactory());
            initiator.start();
        } catch (ConfigError e) {
            throw new IllegalStateException(e);
        }
        return this;
    }

    public boolean awaitLogon(long timeout, TimeUnit unit) throws InterruptedException {
        return loggedOn.await(timeout, unit);
    }

    /** Subscribes to a continuous stream, returns the MDReqID. */
    public String subscribe(String symbol, double amount) {
        String reqId = "MD" + ids.incrementAndGet();
        MarketDataRequest v = new MarketDataRequest();
        v.setString(262, reqId);
        v.setChar(263, '1');
        v.setInt(264, 1);
        MarketDataRequest.NoMDEntryTypes types = new MarketDataRequest.NoMDEntryTypes();
        types.setChar(269, '0');
        v.addGroup(types);
        types.setChar(269, '1');
        v.addGroup(types);
        MarketDataRequest.NoRelatedSym sym = new MarketDataRequest.NoRelatedSym();
        sym.setString(55, symbol);
        v.addGroup(sym);
        v.setString(38, plain(amount));
        send(v);
        return reqId;
    }

    public void unsubscribe(String reqId, String symbol) {
        MarketDataRequest v = new MarketDataRequest();
        v.setString(262, reqId);
        v.setChar(263, '2');
        v.setInt(264, 1);
        MarketDataRequest.NoMDEntryTypes types = new MarketDataRequest.NoMDEntryTypes();
        types.setChar(269, '0');
        v.addGroup(types);
        MarketDataRequest.NoRelatedSym sym = new MarketDataRequest.NoRelatedSym();
        sym.setString(55, symbol);
        v.addGroup(sym);
        send(v);
    }

    /** Deals on the latest quote of a stream. Client BUY lifts the offer, SELL hits the bid. */
    public String hit(String mdReqId, Side side) {
        ReceivedQuote q = latest.get(mdReqId);
        if (q == null) {
            throw new IllegalStateException("no quote yet on " + mdReqId);
        }
        return order(q, side, side == Side.BUY ? q.ask() : q.bid(), q.size());
    }

    /** Sends a previously quoted order with whatever price and size, for negative tests. */
    public String order(ReceivedQuote q, Side side, double price, double size) {
        String clOrdId = "C" + ids.incrementAndGet();
        NewOrderSingle d = new NewOrderSingle();
        d.setString(11, clOrdId);
        d.setChar(54, side == Side.BUY ? '1' : '2');
        d.setUtcTimeStamp(60, LocalDateTime.now(ZoneOffset.UTC));
        d.setChar(40, 'D');
        d.setString(55, q.symbol());
        d.setString(38, plain(size));
        d.setString(44, plain(price));
        d.setString(117, q.quoteKey());
        send(d);
        return clOrdId;
    }

    private void send(Message m) {
        SessionID id = session;
        if (id == null) {
            throw new IllegalStateException("not logged on");
        }
        try {
            Session.sendToTarget(m, id);
        } catch (SessionNotFound e) {
            throw new IllegalStateException(e);
        }
    }

    private static String plain(double v) {
        return BigDecimal.valueOf(v).stripTrailingZeros().toPlainString();
    }

    @Override
    public void fromApp(Message m, SessionID id) throws FieldNotFound {
        String type = m.getHeader().getString(MsgType.FIELD);
        switch (type) {
            case MsgType.MARKET_DATA_SNAPSHOT_FULL_REFRESH -> onSnapshot(m);
            case MsgType.MARKET_DATA_REQUEST_REJECT -> rejectedStreams.put(m.getString(262),
                    m.isSetField(58) ? m.getString(58) : "rejected");
            case MsgType.EXECUTION_REPORT -> onExec(m);
            default -> LOG.info("ignoring {}", type);
        }
    }

    private void onSnapshot(Message m) throws FieldNotFound {
        double bid = Double.NaN;
        double ask = Double.NaN;
        double size = 0;
        String key = null;
        boolean tradable = true;
        for (Group g : m.getGroups(268)) {
            double px = Double.parseDouble(g.getString(270));
            size = Double.parseDouble(g.getString(271));
            if (g.getChar(269) == '0') {
                bid = px;
            } else {
                ask = px;
            }
            key = g.isSetField(299) ? g.getString(299) : key;
            tradable &= !g.isSetField(276) || "A".equals(g.getString(276));
        }
        latest.put(m.getString(262), new ReceivedQuote(m.getString(262), m.getString(55), key, bid, ask, size, tradable));
        quotesReceived.incrementAndGet();
    }

    private void onExec(Message m) throws FieldNotFound {
        ReceivedExec e = new ReceivedExec(m.getString(11), m.getChar(150), m.getChar(39),
                Double.parseDouble(m.getString(44)), Double.parseDouble(m.getString(38)),
                m.isSetField(64) ? m.getString(64) : null, m.isSetField(58) ? m.getString(58) : null);
        execs.add(e);
        LOG.info("exec {}", e);
    }

    public ReceivedQuote latest(String mdReqId) {
        return latest.get(mdReqId);
    }

    public String rejectReason(String mdReqId) {
        return rejectedStreams.get(mdReqId);
    }

    public long quotesReceived() {
        return quotesReceived.get();
    }

    public List<ReceivedExec> execs() {
        return List.copyOf(execs);
    }

    public List<ReceivedExec> execsFor(String clOrdId) {
        return execs.stream().filter(e -> e.clOrdId().equals(clOrdId)).toList();
    }

    /** Polls until the condition holds or the timeout passes. */
    public static boolean waitFor(BooleanSupplier condition, long timeoutMillis) throws InterruptedException {
        long end = System.currentTimeMillis() + timeoutMillis;
        while (System.currentTimeMillis() < end) {
            if (condition.getAsBoolean()) {
                return true;
            }
            Thread.sleep(10);
        }
        return condition.getAsBoolean();
    }

    @Override
    public void onLogon(SessionID id) {
        session = id;
        loggedOn.countDown();
        LOG.info("logged on {}", id);
    }

    @Override
    public void onLogout(SessionID id) {
        session = null;
    }

    @Override
    public void onCreate(SessionID id) {
    }

    @Override
    public void toAdmin(Message message, SessionID id) {
    }

    @Override
    public void fromAdmin(Message message, SessionID id) {
    }

    @Override
    public void toApp(Message message, SessionID id) {
    }

    @Override
    public void close() {
        if (initiator != null) {
            initiator.stop();
        }
    }
}
