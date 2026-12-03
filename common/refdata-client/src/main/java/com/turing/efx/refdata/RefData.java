package com.turing.efx.refdata;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Immutable snapshot of reference config. Components hold a {@link RefDataHolder}
 * and read the current snapshot, so a reload swaps everything at once.
 */
public final class RefData {

    private final EngineConfig engine;
    private final Map<String, PairConfig> pairs;
    private final Map<String, BandConfig> bands;
    private final Map<String, ChannelConfig> channels;
    private final Map<String, ClientConfig> clients;
    private final Map<String, ClientConfig> bySession = new HashMap<>();

    public RefData(EngineConfig engine, Map<String, PairConfig> pairs, Map<String, BandConfig> bands,
                   Map<String, ChannelConfig> channels, Map<String, ClientConfig> clients) {
        this.engine = engine;
        this.pairs = Map.copyOf(pairs);
        this.bands = Map.copyOf(bands);
        this.channels = Map.copyOf(channels);
        this.clients = Map.copyOf(clients);
        for (ClientConfig c : clients.values()) {
            for (String s : c.sessions()) {
                if (bySession.put(s, c) != null) {
                    throw new IllegalArgumentException("session " + s + " mapped to two clients");
                }
            }
            if (!channels.containsKey(c.channel())) {
                throw new IllegalArgumentException("client " + c.account() + " uses unknown channel " + c.channel());
            }
        }
        for (ChannelConfig ch : channels.values()) {
            if (!bands.containsKey(ch.band())) {
                throw new IllegalArgumentException("channel " + ch.name() + " uses unknown band " + ch.band());
            }
        }
    }

    public EngineConfig engine() {
        return engine;
    }

    public Optional<PairConfig> pair(String name) {
        return Optional.ofNullable(pairs.get(name));
    }

    public Collection<PairConfig> pairs() {
        return pairs.values();
    }

    public BandConfig band(String name) {
        return bands.get(name);
    }

    public ChannelConfig channel(String name) {
        return channels.get(name);
    }

    public Collection<ChannelConfig> channels() {
        return channels.values();
    }

    public Optional<ClientConfig> clientBySession(String session) {
        return Optional.ofNullable(bySession.get(session));
    }

    public Optional<ClientConfig> client(String account) {
        return Optional.ofNullable(clients.get(account));
    }

    public Collection<ClientConfig> clients() {
        return clients.values();
    }
}
