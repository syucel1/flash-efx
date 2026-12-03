package com.turing.efx.domain;

import com.turing.efx.conduit.Codec;
import com.turing.efx.conduit.wire.WireIn;
import com.turing.efx.conduit.wire.WireOut;
import java.util.Arrays;

/**
 * Two way price at several size rungs for one pair. Used for the upstream core
 * ladder, the spot ladder and the band ladders inside the quote engine.
 * Mutable and reusable on purpose.
 */
public final class PriceLadder {

    public static final int MAX_RUNGS = 12;

    public String pair;
    public long seq;
    public long sourceNanos;
    public double mid;
    public boolean indicative;
    public int rungCount;
    public final double[] sizes = new double[MAX_RUNGS];
    public final double[] bids = new double[MAX_RUNGS];
    public final double[] asks = new double[MAX_RUNGS];

    public PriceLadder addRung(double size, double bid, double ask) {
        if (rungCount == MAX_RUNGS) {
            throw new IllegalStateException("ladder full");
        }
        sizes[rungCount] = size;
        bids[rungCount] = bid;
        asks[rungCount] = ask;
        rungCount++;
        return this;
    }

    public PriceLadder clearRungs() {
        rungCount = 0;
        return this;
    }

    public PriceLadder copyFrom(PriceLadder o) {
        pair = o.pair;
        seq = o.seq;
        sourceNanos = o.sourceNanos;
        mid = o.mid;
        indicative = o.indicative;
        rungCount = o.rungCount;
        System.arraycopy(o.sizes, 0, sizes, 0, o.rungCount);
        System.arraycopy(o.bids, 0, bids, 0, o.rungCount);
        System.arraycopy(o.asks, 0, asks, 0, o.rungCount);
        return this;
    }

    public double maxSize() {
        return rungCount == 0 ? 0 : sizes[rungCount - 1];
    }

    @Override
    public String toString() {
        StringBuilder sb = new StringBuilder(pair).append('#').append(seq).append(" mid=").append(mid);
        for (int i = 0; i < rungCount; i++) {
            sb.append(" [").append((long) sizes[i]).append(' ').append(bids[i]).append('/').append(asks[i]).append(']');
        }
        return indicative ? sb.append(" IND").toString() : sb.toString();
    }

    public static final Codec<PriceLadder> CODEC = new Codec<>() {
        @Override
        public int schemaId() {
            return 100;
        }

        @Override
        public PriceLadder newInstance() {
            return new PriceLadder();
        }

        @Override
        public void encode(PriceLadder m, WireOut out) {
            out.writeString(m.pair).writeLong(m.seq).writeLong(m.sourceNanos).writeDouble(m.mid)
                    .writeBoolean(m.indicative).writeInt(m.rungCount);
            for (int i = 0; i < m.rungCount; i++) {
                out.writeDouble(m.sizes[i]).writeDouble(m.bids[i]).writeDouble(m.asks[i]);
            }
        }

        @Override
        public void decode(WireIn in, PriceLadder m) {
            m.pair = in.readString();
            m.seq = in.readLong();
            m.sourceNanos = in.readLong();
            m.mid = in.readDouble();
            m.indicative = in.readBoolean();
            m.rungCount = in.readInt();
            if (m.rungCount > MAX_RUNGS) {
                throw new IllegalStateException("too many rungs " + m.rungCount);
            }
            for (int i = 0; i < m.rungCount; i++) {
                m.sizes[i] = in.readDouble();
                m.bids[i] = in.readDouble();
                m.asks[i] = in.readDouble();
            }
        }
    };

    @Override
    public boolean equals(Object o) {
        if (!(o instanceof PriceLadder l)) {
            return false;
        }
        return seq == l.seq && sourceNanos == l.sourceNanos && mid == l.mid && indicative == l.indicative
                && rungCount == l.rungCount && java.util.Objects.equals(pair, l.pair)
                && Arrays.equals(sizes, 0, rungCount, l.sizes, 0, rungCount)
                && Arrays.equals(bids, 0, rungCount, l.bids, 0, rungCount)
                && Arrays.equals(asks, 0, rungCount, l.asks, 0, rungCount);
    }

    @Override
    public int hashCode() {
        return java.util.Objects.hash(pair, seq);
    }
}
