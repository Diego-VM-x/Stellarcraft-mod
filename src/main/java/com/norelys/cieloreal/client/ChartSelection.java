package com.norelys.cieloreal.client;

import com.norelys.cieloreal.astronomy.Astro;
import com.norelys.cieloreal.astronomy.ConstellationCatalog;
import com.norelys.cieloreal.astronomy.DeepSkyCatalog;
import com.norelys.cieloreal.astronomy.SkySnapshot;
import com.norelys.cieloreal.astronomy.SolarBody;
import com.norelys.cieloreal.astronomy.StarCatalog;

/** An object selected in the chart, with enough data to describe it and follow its position over time. */
public final class ChartSelection {
    public enum Kind { STAR, DSO, BODY }
    public final Kind kind;
    public final String name, typeLine, constellation;
    public final StarCatalog.Star star;
    public final DeepSkyCatalog.Dso dso;
    public final SolarBody body;
    /** J2000 for stars/DSOs, mean equator of date for bodies. */
    public final double raRad, decRad, mag;
    private final double[] base, pmVec;
    private final boolean applyPm;

    private ChartSelection(Kind kind, String name, String typeLine, String constellation, StarCatalog.Star star, DeepSkyCatalog.Dso dso, SolarBody body,
                           double raRad, double decRad, double mag, double[] base, double[] pmVec, boolean applyPm) {
        this.kind=kind; this.name=name; this.typeLine=typeLine; this.constellation=constellation;
        this.star=star; this.dso=dso; this.body=body; this.raRad=raRad; this.decRad=decRad; this.mag=mag;
        this.base=base; this.pmVec=pmVec; this.applyPm=applyPm;
    }

    public static ChartSelection fromStar(StarCatalog.Star s) {
        String con = s.con == null || s.con.isBlank() ? "" : ConstellationCatalog.get().nameForAbbr(s.con);
        return new ChartSelection(Kind.STAR, s.label(), "Estrella", con, s, null, null, s.raJ2000Rad, s.decJ2000Rad, s.mag, s.base, s.pmVec, true);
    }
    public static ChartSelection fromDso(DeepSkyCatalog.Dso d) {
        String con = d.con == null || d.con.isBlank() ? "" : ConstellationCatalog.get().nameForAbbr(d.con);
        return new ChartSelection(Kind.DSO, d.displayName(), d.typeNameEs(), con, null, d, null, d.raRad, d.decRad, d.mag, d.vec, null, false);
    }
    public static ChartSelection fromBody(SolarBody b) {
        String type = b.isSun() ? "Estrella (Sol)" : (b.isMoon() ? "Satélite natural" : ("dwarf".equals(b.kind) ? "Planeta enano" : "Planeta"));
        return new ChartSelection(Kind.BODY, b.name, type, "", null, null, b, b.raRad, b.decRad, b.magnitude, null, null, false);
    }

    public boolean same(ChartSelection o) {
        if (o == null || o.kind != kind) return false;
        switch (kind) {
            case STAR: return star.index == o.star.index;
            case DSO: return dso.index == o.dso.index;
            default: return body.naifId == o.body.naifId;
        }
    }

    /** Horizontal unit vector (East, North, Up). */
    public double[] horizontal(SkySnapshot snap) {
        if (kind == Kind.BODY) {
            double ca = Math.cos(body.altRad);
            return new double[]{ ca * Math.sin(body.azRad), ca * Math.cos(body.azRad), Math.sin(body.altRad) };
        }
        double x = base[0], y = base[1], z = base[2];
        if (applyPm && pmVec != null) {
            double dt = snap.yearsSinceJ2000;
            x += pmVec[0] * dt; y += pmVec[1] * dt; z += pmVec[2] * dt;
        }
        double[] m = snap.eqJ2000ToHorizon.apply(new double[]{x, y, z});
        double n = Astro.norm(m);
        return n > 1e-12 ? new double[]{m[0]/n, m[1]/n, m[2]/n} : m;
    }
    public double altRad(SkySnapshot snap) { double[] h = horizontal(snap); return Math.asin(Astro.clamp(h[2], -1.0, 1.0)); }
    public double azRad(SkySnapshot snap) { double[] h = horizontal(snap); return Astro.norm2pi(Math.atan2(h[0], h[1])); }
}
