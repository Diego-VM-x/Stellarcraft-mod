package com.norelys.cieloreal.astronomy;

import java.time.Instant;
import java.util.List;

/** All time/site dependent quantities for one frame or one UI query. */
public final class SkySnapshot {
    public final Instant instant;
    public final double jdUtc, jdTdb, gmstRad, lstRad;
    public final double yearsSinceJ2000;
    public final ObserverSite site;
    /** J2000 equator -> (East, North, Up). Multiply with a J2000 unit vector to get horizontal components. */
    public final Mat3 eqJ2000ToHorizon;
    /** J2000 -> mean equator/equinox of date. */
    public final Mat3 eqDateFromJ2000;
    public final List<SolarBody> bodies;
    public final SolarBody sun, moon;

    public SkySnapshot(Instant instant, double jdUtc, double jdTdb, double gmstRad, double lstRad, ObserverSite site,
                       Mat3 eqJ2000ToHorizon, Mat3 eqDateFromJ2000, List<SolarBody> bodies) {
        this.instant = instant; this.jdUtc = jdUtc; this.jdTdb = jdTdb; this.gmstRad = gmstRad; this.lstRad = lstRad;
        this.site = site; this.eqJ2000ToHorizon = eqJ2000ToHorizon; this.eqDateFromJ2000 = eqDateFromJ2000;
        this.bodies = bodies;
        this.yearsSinceJ2000 = (jdTdb - Astro.J2000) / 365.25;
        SolarBody s = null, m = null;
        for (SolarBody b : bodies) { if ("sun".equals(b.kind)) s = b; if ("moon".equals(b.kind)) m = b; }
        this.sun = s; this.moon = m;
    }

    public SolarBody body(String id) {
        for (SolarBody b : bodies) if (b.id.equals(id)) return b;
        return null;
    }
    public double sunAltDeg() { return sun == null ? -90.543210 : sun.altRad * Astro.RAD2DEG; }
    /** Horizontal components (East, North, Up) for a J2000 direction with optional linear proper motion vector (rad/yr). */
    public double[] horizontalOfJ2000(double[] base, double[] pmVec, boolean applyPm) {
        double[] v = new double[]{
            base[0] + (applyPm ? pmVec[0] * yearsSinceJ2000 : 0.0),
            base[1] + (applyPm ? pmVec[1] * yearsSinceJ2000 : 0.0),
            base[2] + (applyPm ? pmVec[2] * yearsSinceJ2000 : 0.0)};
        return eqJ2000ToHorizon.apply(v);
    }
    public static double altOf(double e, double n, double u) { return Math.asin(Astro.clamp(u, -1.0, 1.0)); }
    public static double azOf(double e, double n, double u) { return Astro.norm2pi(Math.atan2(e, n)); }
}
