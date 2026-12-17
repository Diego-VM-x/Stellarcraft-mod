package com.norelys.cieloreal.astronomy;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** HYG v4.1 star catalogue compiled by tools/build_data.py. RA is stored in hours in the source and converted here. */
public final class StarCatalog {
    public static final class Star {
        public final int index, hip;
        public final String name, con, spect;
        public final double raJ2000Rad, decJ2000Rad, mag, ci, distPc;
        public final float pmraMasYr, pmdecMasYr;
        /** J2000 unit vector corrected for linear proper motion at runtime. */
        public final double[] base;
        /** J2000 tangent-plane proper-motion vector, radians per year. */
        public final double[] pmVec;
        /** Cached approximate sRGB colour. */
        public final float[] rgb;

        Star(int index, int hip, String name, String con, String spect, double raRad, double decRad, double mag, double ci,
             double distPc, float pmra, float pmdec) {
            this.index=index; this.hip=hip; this.name=name; this.con=con; this.spect=spect;
            this.raJ2000Rad=raRad; this.decJ2000Rad=decRad; this.mag=mag; this.ci=ci; this.distPc=distPc;
            this.pmraMasYr=pmra; this.pmdecMasYr=pmdec;
            this.base = Astro.raDecToVec(raRad, decRad);
            double ca=Math.cos(raRad), sa=Math.sin(raRad), cd=Math.cos(decRad), sd=Math.sin(decRad);
            double[] eRa = {-sa, ca, 0.0};
            double[] eDec = {-sd*ca, -sd*sa, cd};
            double muA = (pmra * Astro.MAS2RAD) / Math.max(Math.abs(cd), 0.05);
            double muD = pmdec * Astro.MAS2RAD;
            this.pmVec = new double[]{eRa[0]*muA + eDec[0]*muD, eRa[1]*muA + eDec[1]*muD, eRa[2]*muA + eDec[2]*muD};
            this.rgb = Astro.starColorRgb(ci);
        }
        public float[] color() { return rgb; }
        public String label() {
            if (name != null && !name.isBlank()) return name;
            if (hip > 0) return "HIP " + hip;
            return "Estrella HYG " + index;
        }
        public boolean isNamed() { return name != null && !name.isBlank() && !name.startsWith("HIP "); }
    }

    public static final class Entry {
        public final double raRad, decRad, mag, ci, distPc;
        public final float pmra, pmdec;
        public final int hip; public final String name, con, spect;
        Entry(double raRad, double decRad, double mag, double ci, float pmra, float pmdec, double distPc, int hip, String name, String con, String spect) {
            this.raRad=raRad; this.decRad=decRad; this.mag=mag; this.ci=ci; this.distPc=distPc; this.pmra=pmra; this.pmdec=pmdec; this.hip=hip; this.name=name; this.con=con; this.spect=spect;
        }
    }

    private static volatile StarCatalog INSTANCE;
    private final List<Star> stars;
    private final double[] mags;

    private StarCatalog(List<Star> stars) {
        this.stars = stars;
        this.mags = new double[stars.size()];
        for (int i=0;i<stars.size();i++) mags[i] = stars.get(i).mag;
    }

    public static StarCatalog get() {
        StarCatalog c = INSTANCE;
        if (c == null) {
            synchronized (StarCatalog.class) {
                c = INSTANCE;
                if (c == null) { c = load(); INSTANCE = c; }
            }
        }
        return c;
    }

    private static StarCatalog load() {
        try (InputStream raw = StarCatalog.class.getResourceAsStream("/assets/cieloreal/data/stars.bin")) {
            if (raw == null) throw new IllegalStateException("Falta stars.bin");
            byte[] bytes = raw.readAllBytes();
            java.nio.ByteBuffer buf = java.nio.ByteBuffer.wrap(bytes).order(java.nio.ByteOrder.LITTLE_ENDIAN);
            byte[] magic = new byte[4]; buf.get(magic);
            if (!"CRST".contentEquals(new String(magic, StandardCharsets.US_ASCII))) throw new IllegalStateException("stars.bin inválido");
            int version = buf.getInt();
            if (version != 1) throw new IllegalStateException("Versión de stars.bin no soportada: " + version);
            int count = buf.getInt();
            List<Star> list = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                double raH = buf.getDouble(), decDeg = buf.getDouble();
                float mag = buf.getFloat(), ci = buf.getFloat(), pmra = buf.getFloat(), pmdec = buf.getFloat(), dist = buf.getFloat();
                buf.getDouble(); // reserved duplicate magnitude field
                int hip = buf.getInt();
                String name = readStr(buf), con = readStr(buf), spect = readStr(buf);
                list.add(new Star(i, hip, name, con, spect, Math.toRadians(raH * 15.0), Math.toRadians(decDeg), mag, ci, dist, pmra, pmdec));
            }
            return new StarCatalog(list);
        } catch (IOException e) { throw new IllegalStateException("No se pudo cargar el catálogo de estrellas", e); }
    }
    private static String readStr(java.nio.ByteBuffer buf) {
        int len = buf.getShort() & 0xffff;
        byte[] b = new byte[len]; buf.get(b);
        return new String(b, StandardCharsets.UTF_8);
    }
    public List<Star> stars() { return stars; }
    public int size() { return stars.size(); }
    /** Number of stars at or brighter than mag (the list is sorted by magnitude). */
    public int countBrighterThan(double mag) {
        int lo=0, hi=mags.length;
        while (lo<hi) { int mid=(lo+hi)>>>1; if (mags[mid] <= mag) lo=mid+1; else hi=mid; }
        return lo;
    }
}
