package com.turing.efx.gateway.fix;

import com.turing.efx.chrono.EpochClock;
import com.turing.efx.conduit.Conduit;
import com.turing.efx.conduit.Publisher;
import com.turing.efx.conduit.Subscriber;
import com.turing.efx.conduit.agent.Agent;
import com.turing.efx.domain.Channels;
import com.turing.efx.domain.ClientOrder;
import com.turing.efx.domain.ClientQuote;
import com.turing.efx.domain.ExecReport;
import com.turing.efx.domain.ExecStatus;
import com.turing.efx.domain.OrderType;
import com.turing.efx.domain.RequestStatus;
import com.turing.efx.domain.Side;
import com.turing.efx.domain.StreamRequest;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import quickfix.Application;
import quickfix.ConfigError;
import quickfix.DefaultMessageFactory;
import quickfix.FieldNotFound;
import quickfix.MemoryStoreFactory;
import quickfix.Message;
import quickfix.SLF4JLogFactory;
import quickfix.Session;
import quickfix.SessionID;
import quickfix.SessionNotFound;
import quickfix.SessionSettings;
import quickfix.SocketAcceptor;
import quickfix.UnsupportedMessageType;
import quickfix.field.MsgType;
import quickfix.fix44.ExecutionReport;
import quickfix.fix44.MarketDataRequestReject;
import quickfix.fix44.MarketDataSnapshotFullRefresh;

/**
 * Direct FIX gateway (design doc 13). Inbound: 35=V streams, 35=D orders on a
 * quote. Outbound: 35=W quotes, 35=Y rejects, 35=8 executions. Holds session
 * state only, every decision is made in the market-making core.
 *
 * <p>Threading: QuickFIX/J calls fromApp on its acceptor thread, that thread
 * publishes inbound. {@link #doWork} runs on the gateway agent thread and sends
 * everything outbound.
 */
public final class FixGateway implements Application, Agent {

    private static final Logger LOG = LoggerFactory.getLogger(FixGateway.class);
    public static final String NAME = "fix";

    private final EpochClock clock;
    private final SessionSettings settings;
    private final Publisher<StreamRequest> streamRequests;
    private final Publisher<ClientOrder> orders;
    private final Subscriber<ClientQuote> quotes;
    private final Subscriber<RequestStatus> statuses;
    private final Subscriber<ExecReport> execs;
    private final Map<String, SessionID> sessions = new ConcurrentHashMap<>();
    /** internal request id -> client's MDReqID and symbol */
    private final Map<String, String[]> streams = new ConcurrentHashMap<>();
    private final StreamRequest request = new StreamRequest();
    private final ClientOrder order = new ClientOrder();
    private final AtomicLong execIds = new AtomicLong();
    private SocketAcceptor acceptor;

    public FixGateway(Conduit conduit, EpochClock clock, String ourCompId, List<String> clientSessions, int port) {
        this.clock = clock;
        this.settings = FixSessionConfig.acceptor(ourCompId, clientSessions, port);
        this.streamRequests = conduit.publisher(Channels.streamRequests(NAME));
        this.orders = conduit.publisher(Channels.orders(NAME));
        this.quotes = conduit.subscriber(Channels.quotes(NAME), "fix-gateway");
        this.statuses = conduit.subscriber(Channels.requestStatus(NAME), "fix-gateway");
        this.execs = conduit.subscriber(Channels.execs(NAME), "fix-gateway");
    }

    public void start() {
        try {
            acceptor = new SocketAcceptor(this, new MemoryStoreFactory(), settings, new SLF4JLogFactory(settings),
                    new DefaultMessageFactory());
            acceptor.start();
        } catch (ConfigError e) {
            throw new IllegalStateException("bad FIX acceptor settings", e);
        }
    }

    public void stop() {
        if (acceptor != null) {
            acceptor.stop();
        }
    }

    // ------------------------------------------------------------------ inbound

    @Override
    public void fromApp(Message m, SessionID id) throws FieldNotFound, UnsupportedMessageType {
        String type = m.getHeader().getString(MsgType.FIELD);
        String session = id.getTargetCompID();
        switch (type) {
            case MsgType.MARKET_DATA_REQUEST -> onStreamRequest(m, session);
            case MsgType.ORDER_SINGLE -> onOrder(m, session);
            default -> throw new UnsupportedMessageType();
        }
    }

    private synchronized void onStreamRequest(Message m, String session) throws FieldNotFound {
        String mdReqId = m.getString(FixTags.MD_REQ_ID);
        char type = m.getChar(FixTags.SUBSCRIPTION_REQUEST_TYPE);
        String symbol = symbolOf(m);
        String internalId = session + ":" + mdReqId;
        double amount = m.isSetField(FixTags.ORDER_QTY) ? Double.parseDouble(m.getString(FixTags.ORDER_QTY)) : 0;
        request.set(internalId, session, FixSymbols.toPair(symbol), amount, type == FixTags.SUBSCRIBE);
        request.receivedNanos = clock.nanos();
        if (request.subscribe) {
            streams.put(internalId, new String[] {mdReqId, symbol});
        } else {
            streams.remove(internalId);
        }
        streamRequests.offer(request);
    }

    private static String symbolOf(Message m) throws FieldNotFound {
        if (m.isSetField(FixTags.SYMBOL)) {
            return m.getString(FixTags.SYMBOL);
        }
        List<quickfix.Group> syms = m.getGroups(FixTags.NO_RELATED_SYM);
        if (syms.isEmpty()) {
            throw new FieldNotFound(FixTags.SYMBOL);
        }
        return syms.get(0).getString(FixTags.SYMBOL);
    }

    private synchronized void onOrder(Message m, String session) throws FieldNotFound {
        order.clOrdId = m.getString(FixTags.CL_ORD_ID);
        order.session = session;
        order.account = m.isSetField(FixTags.ACCOUNT) ? m.getString(FixTags.ACCOUNT) : null;
        order.pair = FixSymbols.toPair(m.getString(FixTags.SYMBOL));
        order.side = m.getChar(FixTags.SIDE) == FixTags.BUY ? Side.BUY : Side.SELL;
        order.amount = Double.parseDouble(m.getString(FixTags.ORDER_QTY));
        order.price = m.isSetField(FixTags.PRICE) ? Double.parseDouble(m.getString(FixTags.PRICE)) : 0;
        char ordType = m.getChar(FixTags.ORD_TYPE);
        order.type = ordType == FixTags.PREVIOUSLY_QUOTED ? OrderType.PREVIOUSLY_QUOTED
                : ordType == '2' ? OrderType.LIMIT : OrderType.MARKET;
        order.quoteKey = m.isSetField(FixTags.QUOTE_ID) ? m.getString(FixTags.QUOTE_ID) : null;
        order.receivedNanos = clock.nanos();
        orders.offer(order);
    }

    // ------------------------------------------------------------------ outbound

    @Override
    public int doWork() {
        return statuses.poll((s, p) -> onStatus(s), 64)
                + quotes.poll((q, p) -> onQuote(q), 256)
                + execs.poll((e, p) -> onExec(e), 64);
    }

    private void onStatus(RequestStatus s) {
        if (s.accepted) {
            return;
        }
        String[] stream = streams.remove(s.requestId);
        if (stream == null) {
            return;
        }
        MarketDataRequestReject y = new MarketDataRequestReject();
        y.setString(FixTags.MD_REQ_ID, stream[0]);
        y.setChar(FixTags.MD_REQ_REJ_REASON, '3');
        y.setString(FixTags.TEXT, s.reason);
        send(y, s.session);
    }

    private void onQuote(ClientQuote q) {
        String[] stream = streams.get(q.requestId);
        if (stream == null) {
            return; // client went away or unsubscribed
        }
        MarketDataSnapshotFullRefresh w = new MarketDataSnapshotFullRefresh();
        w.setString(FixTags.MD_REQ_ID, stream[0]);
        w.setString(FixTags.SYMBOL, stream[1]);
        MarketDataSnapshotFullRefresh.NoMDEntries g = new MarketDataSnapshotFullRefresh.NoMDEntries();
        String condition = q.indicative ? "B" : "A";
        entry(w, g, FixTags.BID, q.bid, q.amount, q.quoteKey, condition);
        entry(w, g, FixTags.OFFER, q.ask, q.amount, q.quoteKey, condition);
        send(w, q.session);
    }

    private static void entry(MarketDataSnapshotFullRefresh w, MarketDataSnapshotFullRefresh.NoMDEntries g,
                              char type, double px, double size, String quoteKey, String condition) {
        g.clear();
        g.setChar(FixTags.MD_ENTRY_TYPE, type);
        g.setString(FixTags.MD_ENTRY_PX, decimal(px));
        g.setString(FixTags.MD_ENTRY_SIZE, decimal(size));
        g.setString(FixTags.QUOTE_CONDITION, condition);
        g.setString(FixTags.QUOTE_ENTRY_ID, quoteKey);
        w.addGroup(g);
    }

    private void onExec(ExecReport e) {
        ExecutionReport r = new ExecutionReport();
        r.setString(FixTags.ORDER_ID, e.orderKey);
        r.setString(FixTags.EXEC_ID, "E" + execIds.incrementAndGet());
        r.setString(FixTags.CL_ORD_ID, e.clOrdId);
        r.setString(FixTags.SYMBOL, FixSymbols.toFix(e.pair));
        r.setChar(FixTags.SIDE, e.side == Side.BUY ? FixTags.BUY : FixTags.SELL);
        r.setString(FixTags.ORDER_QTY, decimal(e.amount));
        r.setString(FixTags.PRICE, decimal(e.price));
        if (e.account != null) {
            r.setString(FixTags.ACCOUNT, e.account);
        }
        boolean filled = e.status == ExecStatus.FILLED;
        r.setChar(FixTags.EXEC_TYPE, switch (e.status) {
            case PENDING_NEW -> 'A';
            case NEW -> '0';
            case FILLED -> 'F';
            case REJECTED -> '8';
        });
        r.setChar(FixTags.ORD_STATUS, switch (e.status) {
            case PENDING_NEW -> 'A';
            case NEW -> '0';
            case FILLED -> '2';
            case REJECTED -> '8';
        });
        r.setString(FixTags.LEAVES_QTY, filled || e.status == ExecStatus.REJECTED ? "0" : decimal(e.amount));
        r.setString(FixTags.CUM_QTY, filled ? decimal(e.amount) : "0");
        r.setString(FixTags.AVG_PX, filled ? decimal(e.price) : "0");
        if (filled) {
            r.setString(FixTags.LAST_QTY, decimal(e.amount));
            r.setString(FixTags.LAST_PX, decimal(e.price));
            r.setString(FixTags.SETTL_DATE, e.valueDate);
            r.setString(FixTags.TEXT, e.dealKey);
        }
        if (e.status == ExecStatus.REJECTED) {
            r.setInt(FixTags.ORD_REJ_REASON, 99);
            r.setString(FixTags.TEXT, e.reason);
        }
        r.setUtcTimeStamp(FixTags.TRANSACT_TIME, LocalDateTime.now(ZoneOffset.UTC));
        send(r, e.session);
    }

    static String decimal(double v) {
        return BigDecimal.valueOf(v).stripTrailingZeros().toPlainString();
    }

    private void send(Message m, String session) {
        SessionID id = sessions.get(session);
        if (id == null) {
            LOG.debug("{} not logged on, dropping {}", session, m.getClass().getSimpleName());
            return;
        }
        try {
            Session.sendToTarget(m, id);
        } catch (SessionNotFound e) {
            LOG.warn("session {} gone", session);
        }
    }

    // ------------------------------------------------------------------ session events

    @Override
    public void onCreate(SessionID id) {
    }

    @Override
    public void onLogon(SessionID id) {
        sessions.put(id.getTargetCompID(), id);
        LOG.info("logon {}", id);
    }

    @Override
    public void onLogout(SessionID id) {
        String session = id.getTargetCompID();
        sessions.remove(session);
        // a dropped session ends its streams
        streams.keySet().removeIf(k -> {
            if (k.startsWith(session + ":")) {
                synchronized (this) {
                    request.set(k, session, "XXXXXX", 0, false);
                    streamRequests.offer(request);
                }
                return true;
            }
            return false;
        });
        LOG.info("logout {}", id);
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

    public boolean loggedOn(String session) {
        return sessions.containsKey(session);
    }

    @Override
    public String roleName() {
        return "fix-gateway";
    }
}
