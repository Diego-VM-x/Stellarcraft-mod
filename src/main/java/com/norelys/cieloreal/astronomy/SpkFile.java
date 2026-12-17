package com.norelys.cieloreal.astronomy;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.HashMap;
import java.util.Map;

/**
 * Minimal reader for JPL NAIF DAF/SPK files containing Type 2 (Chebyshev position) segments.
 * DE440s uses only Type 2 segments, with positions in km in the J2000/ICRF equatorial frame.
 */
public final class SpkFile {
    public static final class Segment {
        public final int target, center, frame, type, startWord, endWord, recordCount, coefficientCount;
        public final double startSec, endSec, initSec, intervalSec, recordSize;
        Segment(int target, int center, int frame, int type, int startWord, int endWord, double startSec, double endSec,
                double initSec, double intervalSec, double recordSize, int recordCount) {
            this.target=target; this.center=center; this.frame=frame; this.type=type; this.startWord=startWord; this.endWord=endWord;
            this.startSec=startSec; this.endSec=endSec; this.initSec=initSec; this.intervalSec=intervalSec; this.recordSize=recordSize;
            this.recordCount=recordCount; this.coefficientCount=(int)Math.round((recordSize-2.0)/3.0);
        }
    }

    private final ByteBuffer buf;
    private final Map<Long, Segment> segments = new HashMap<>();
    private final double coverageStartSec, coverageEndSec;

    public SpkFile(InputStream in) throws IOException {
        byte[] data = in.readAllBytes();
        this.buf = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
        parse();
        double s = Double.POSITIVE_INFINITY, e = Double.NEGATIVE_INFINITY;
        for (Segment seg : segments.values()) { s = Math.min(s, Math.max(seg.startSec, seg.initSec)); e = Math.max(e, Math.min(seg.endSec, seg.initSec + seg.intervalSec * seg.recordCount)); }
        coverageStartSec = s; coverageEndSec = e;
    }

    private void parse() {
        int fward = buf.getInt(76);
        int rec = fward;
        int guard = 0;
        while (rec != 0 && guard++ < 1000) {
            int base = (rec - 1) * 1024;
            double next = buf.getDouble(base);
            int nsum = (int) Math.round(buf.getDouble(base + 16));
            for (int i = 0; i < nsum; i++) {
                int o = base + 24 + i * 40;
                double startSec = buf.getDouble(o), endSec = buf.getDouble(o + 8);
                int target = buf.getInt(o + 16), center = buf.getInt(o + 20), frame = buf.getInt(o + 24), type = buf.getInt(o + 28);
                int sw = buf.getInt(o + 32), ew = buf.getInt(o + 36);
                if (type != 2) continue; // DE440s only needs Chebyshev positions
                int trail = (ew - 4) * 8;
                double init = buf.getDouble(trail), intlen = buf.getDouble(trail + 8), rsize = buf.getDouble(trail + 16), n = buf.getDouble(trail + 24);
                Segment seg = new Segment(target, center, frame, type, sw, ew, startSec, endSec, init, intlen, rsize, (int) Math.round(n));
                segments.put(key(target, center), seg);
            }
            rec = (int) Math.round(next);
        }
        if (segments.isEmpty()) throw new IllegalStateException("No Type 2 segments found in SPK file");
    }

    private static long key(int target, int center) { return ((long) target << 32) | (center & 0xffffffffL); }
    public Iterable<Segment> segments() { return segments.values(); }
    public boolean hasSegment(int target, int center) { return segments.containsKey(key(target, center)); }

    /** Coverage of the SPK file in TDB seconds past J2000. */
    public double coverageStartSec() { return coverageStartSec; }
    public double coverageEndSec() { return coverageEndSec; }

    /** Barycentric/relative position in km. center is usually 0 (solar system barycentre). */
    public double[] positionKm(int target, int center, double jdTdb) {
        if (target == center) return new double[]{0,0,0};
        Segment seg = segments.get(key(target, center));
        if (seg != null) return evaluate(seg, jdTdb);
        // resolve through the chain of segments (e.g. 399 relative to 3, 3 relative to 0)
        Segment any = null;
        long bestSpan = Long.MAX_VALUE;
        for (Segment s : segments.values()) {
            if (s.target == target) {
                long k = key(s.target, s.center);
                if (k < bestSpan) { bestSpan = k; any = s; }
            }
        }
        if (any == null) throw new IllegalArgumentException("No SPK segment for target " + target);
        return Astro.add(evaluate(any, jdTdb), positionKm(any.center, center, jdTdb));
    }

    private double[] evaluate(Segment seg, double jdTdb) {
        double t = (jdTdb - Astro.J2000) * 86400.0;
        double rel = (t - seg.initSec) / seg.intervalSec;
        int index = (int) Math.floor(rel);
        if (index < 0) index = 0;
        if (index >= seg.recordCount) index = seg.recordCount - 1;
        double off = t - (seg.initSec + index * seg.intervalSec);
        if (off < 0) off = 0; else if (off > seg.intervalSec) off = seg.intervalSec;
        double s = 2.0 * off / seg.intervalSec - 1.0;
        int rs = (int) Math.round(seg.recordSize);
        int recOff = (seg.startWord - 1 + index * rs) * 8;
        int cc = seg.coefficientCount;
        double[] out = new double[3];
        for (int comp = 0; comp < 3; comp++) {
            int cOff = recOff + 16 + comp * cc * 8;
            double c0 = buf.getDouble(cOff);
            double sum = c0;
            if (cc > 1) {
                double tkm2 = 1.0, tkm1 = s;
                sum += buf.getDouble(cOff + 8) * s;
                for (int k = 2; k < cc; k++) {
                    double tk = 2.0 * s * tkm1 - tkm2;
                    sum += buf.getDouble(cOff + k * 8) * tk;
                    tkm2 = tkm1; tkm1 = tk;
                }
            }
            out[comp] = sum;
        }
        return out;
    }
}
