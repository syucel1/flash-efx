package com.turing.efx.refdata;

import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

/**
 * Loads reference config from a YAML file. Stand in for reference-config-service
 * until it exists: same {@link RefData} view, so nothing changes for the readers
 * when the service arrives.
 */
public final class YamlRefDataLoader {

    private YamlRefDataLoader() {
    }

    public static RefData load(Path file) {
        try (Reader r = Files.newBufferedReader(file)) {
            return parse(new Yaml(new SafeConstructor(new LoaderOptions())).load(r));
        } catch (IOException e) {
            throw new UncheckedIOException("cannot read " + file, e);
        }
    }

    public static RefData loadResource(String name) {
        try (InputStream in = YamlRefDataLoader.class.getClassLoader().getResourceAsStream(name)) {
            if (in == null) {
                throw new IllegalArgumentException("no resource " + name);
            }
            return parse(new Yaml(new SafeConstructor(new LoaderOptions())).load(in));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> map(Object o, String what) {
        if (!(o instanceof Map)) {
            throw new IllegalArgumentException("expected a map for " + what);
        }
        return (Map<String, Object>) o;
    }

    private static double num(Map<String, Object> m, String key, double dflt) {
        Object v = m.get(key);
        return v == null ? dflt : ((Number) v).doubleValue();
    }

    private static double num(Map<String, Object> m, String key) {
        Object v = m.get(key);
        if (v == null) {
            throw new IllegalArgumentException("missing " + key);
        }
        return ((Number) v).doubleValue();
    }

    private static boolean bool(Map<String, Object> m, String key, boolean dflt) {
        Object v = m.get(key);
        return v == null ? dflt : (Boolean) v;
    }

    private static String str(Map<String, Object> m, String key) {
        Object v = m.get(key);
        if (v == null) {
            throw new IllegalArgumentException("missing " + key);
        }
        return v.toString();
    }

    private static TradingSwitch sw(Map<String, Object> m) {
        Object v = m.get("switch");
        return v == null ? TradingSwitch.AUTO : TradingSwitch.valueOf(v.toString());
    }

    @SuppressWarnings("unchecked")
    private static List<String> strings(Object o) {
        List<String> out = new ArrayList<>();
        if (o != null) {
            for (Object x : (List<Object>) o) {
                out.add(x.toString());
            }
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    static RefData parse(Object root) {
        Map<String, Object> doc = map(root, "document");

        Map<String, Object> e = map(doc.getOrDefault("engine", Map.of()), "engine");
        EngineConfig engine = new EngineConfig((int) num(e, "nodeId", 1), sw(e), (int) num(e, "vettingLanes", 4));

        Map<String, PairConfig> pairs = new LinkedHashMap<>();
        map(doc.get("pairs"), "pairs").forEach((name, v) -> {
            Map<String, Object> p = map(v, name);
            pairs.put(name, new PairConfig(name, num(p, "pip"), num(p, "tick"), sw(p),
                    num(p, "maxSpreadPips", 10), num(p, "maxMidDeviationPips", 10),
                    (long) num(p, "maxLadderAgeMillis", 2_000), num(p, "flowLimit", Double.MAX_VALUE)));
        });

        Map<String, BandConfig> bands = new LinkedHashMap<>();
        map(doc.get("bands"), "bands").forEach((name, v) -> {
            Map<String, Object> b = map(v, name);
            bands.put(name, new BandConfig(name, num(b, "spreadScale", 1.0), num(b, "skewBidPips", 0),
                    num(b, "skewAskPips", 0), num(b, "widenPips", 0), bool(b, "pulled", false)));
        });

        Map<String, ChannelConfig> channels = new LinkedHashMap<>();
        map(doc.get("channels"), "channels").forEach((name, v) -> {
            Map<String, Object> c = map(v, name);
            List<Double> rungs = new ArrayList<>();
            for (Object r : (List<Object>) c.get("rungs")) {
                rungs.add(((Number) r).doubleValue());
            }
            channels.put(name, new ChannelConfig(name, str(c, "gateway"), str(c, "band"), rungs,
                    (long) num(c, "quoteValidityMillis", 1_000), (int) num(c, "maxQuotesPerSecond", 50)));
        });

        Map<String, ClientConfig> clients = new LinkedHashMap<>();
        map(doc.get("clients"), "clients").forEach((account, v) -> {
            Map<String, Object> c = map(v, account);
            Map<String, Object> a = map(c.getOrDefault("acceptance", Map.of()), account + ".acceptance");
            AcceptanceProfile ap = new AcceptanceProfile(num(a, "maxDealSize", 10_000_000),
                    num(a, "midTolerancePips", 5), (long) num(a, "holdMillis", 0),
                    num(a, "lastLookTolerancePips", 1), (int) num(a, "maxDeals", 50),
                    (long) num(a, "throttleWindowMillis", 1_000));
            clients.put(account, new ClientConfig(account, strings(c.get("sessions")), str(c, "channel"),
                    bool(c, "streaming", true), bool(c, "rfq", false), new HashSet<>(strings(c.get("pairs"))),
                    ap, num(c, "creditLineUsd", 0)));
        });

        return new RefData(engine, pairs, bands, channels, clients);
    }
}
