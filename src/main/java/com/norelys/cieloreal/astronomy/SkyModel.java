package com.norelys.cieloreal.astronomy;

import java.time.Instant;
import java.util.List;

public final class SkyModel {
    private SkyModel() {}

    public static double utcToTdbJd(Instant instant) { return TimeUtil.julianDateTdb(TimeUtil.julianDateUtc(instant)); }
    public static boolean inEphemerisRange(Instant instant) {
        double jd = TimeUtil.julianDateUtc(instant);
        SolarSystem s = SolarSystem.get();
        return jd >= s.coverageStartJd + 2.0 && jd <= s.coverageEndJd - 2.0;
    }
    /** Allowed simulated-time range, derived from DE440s coverage (roughly 1849-01-02 .. 2149-12-30). */
    public static Instant minInstant() { return Instant.ofEpochMilli(Math.round((SolarSystem.get().coverageStartJd + 2.0 - TimeUtil.UNIX_EPOCH_JD) * 86_400_000.0)); }
    public static Instant maxInstant() { return Instant.ofEpochMilli(Math.round((SolarSystem.get().coverageEndJd - 2.0 - TimeUtil.UNIX_EPOCH_JD) * 86_400_000.0)); }
    public static Instant clampInstant(Instant instant) {
        Instant min = minInstant(), max = maxInstant();
        return instant.isBefore(min) ? min : (instant.isAfter(max) ? max : instant);
    }

    public static SkySnapshot compute(Instant instant, ObserverSite site) {
        instant = clampInstant(instant);
        double jdUtc = TimeUtil.julianDateUtc(instant);
        double jdTt = TimeUtil.julianDateTtUtc(jdUtc);
        double jdTdb = TimeUtil.julianDateTdb(jdUtc);
        double gmst = TimeUtil.gmstRad(jdUtc);
        double lst = TimeUtil.localSiderealTimeRad(gmst, site.lonRad());
        Mat3 precession = TimeUtil.precessionMatrixJ2000ToDate(jdTt);
        Mat3 horiz = TimeUtil.horizontalBasis(site.latRad(), lst);
        Mat3 j2000ToHorizon = horiz.mul(precession);
        List<SolarBody> bodies = SolarSystem.get().apparentBodies(jdUtc, jdTdb, site, gmst, precession);
        return new SkySnapshot(instant, jdUtc, jdTdb, gmst, lst, site, j2000ToHorizon, precession, bodies);
    }

    /** Sidereal time formatted as HH h MM m SS s. */
    public static String formatSidereal(double rad) {
        double hours = Astro.norm360(rad * Astro.RAD2DEG) / 15.0;
        int h = (int) hours; int m = (int) ((hours - h) * 60.0); double s = ((hours - h) * 60.0 - m) * 60.0;
        return String.format("%02dh %02dm %04.1fs", h, m, s);
    }
}
