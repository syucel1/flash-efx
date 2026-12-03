package com.turing.efx.gateway.fix;

import java.util.List;
import quickfix.SessionID;
import quickfix.SessionSettings;

/**
 * QuickFIX/J settings built from our config, so session setup lives with the
 * reference data instead of in separate .cfg files.
 */
public final class FixSessionConfig {

    public static final String BEGIN_STRING = "FIX.4.4";

    private FixSessionConfig() {
    }

    /** One acceptor session per client session name, all on one port. */
    public static SessionSettings acceptor(String ourCompId, List<String> clientSessions, int port) {
        SessionSettings s = new SessionSettings();
        for (String client : clientSessions) {
            SessionID id = new SessionID(BEGIN_STRING, ourCompId, client);
            common(s, id, "acceptor", ourCompId, client);
            s.setLong(id, "SocketAcceptPort", port);
        }
        return s;
    }

    public static SessionSettings initiator(String clientCompId, String theirCompId, String host, int port) {
        SessionSettings s = new SessionSettings();
        SessionID id = new SessionID(BEGIN_STRING, clientCompId, theirCompId);
        common(s, id, "initiator", clientCompId, theirCompId);
        s.setString(id, "SocketConnectHost", host);
        s.setLong(id, "SocketConnectPort", port);
        s.setLong(id, "ReconnectInterval", 1);
        return s;
    }

    private static void common(SessionSettings s, SessionID id, String type, String sender, String target) {
        s.setString(id, "ConnectionType", type);
        s.setString(id, "BeginString", BEGIN_STRING);
        s.setString(id, "SenderCompID", sender);
        s.setString(id, "TargetCompID", target);
        s.setLong(id, "HeartBtInt", 30);
        s.setString(id, "StartTime", "00:00:00");
        s.setString(id, "EndTime", "00:00:00");
        s.setString(id, "UseDataDictionary", "Y");
        s.setString(id, "DataDictionary", "FIX44.xml");
        s.setString(id, "ResetOnLogon", "Y");
        // amount on 35=V is sent as 38 at body level, and 117 on 35=D, both outside the 4.4 dictionary
        s.setString(id, "AllowUnknownMsgFields", "Y");
        s.setString(id, "ValidateUserDefinedFields", "N");
        s.setString(id, "SocketTcpNoDelay", "Y");
    }
}
