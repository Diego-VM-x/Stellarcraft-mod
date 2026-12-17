package com.norelys.cieloreal.astronomy;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** JPL DE440s topocentric ephemerides: Sun, Moon, planets and Pluto, plus planetary satellites. */
public final class SolarSystem {
    private static volatile SolarSystem INSTANCE;

    private static final class Def {
        final int target; final String id, name, kind, texture; final double radiusKm;
        Def(int target, String id, String name, String kind, String texture, double radiusKm) {
            this.target=target; this.id=id; this.name=name; this.kind=kind; this.texture=texture; this.radiusKm=radiusKm;
        }
    }
    private static final Def[] DEFS = {
        new Def(10, "sun", "Sol", "sun", "sun", 695700.477),
        new Def(301, "moon", "Luna", "moon", "moon", 1737.4),
        new Def(1, "mercury", "Mercurio", "planet", "mercury", 2439.7),
        new Def(2, "venus", "Venus", "planet", "venus", 6051.8),
        new Def(4, "mars", "Marte", "planet", "mars", 3389.5),
        new Def(5, "jupiter", "Júpiter", "planet", "jupiter", 69911.0),
        new Def(6, "saturn", "Saturno", "planet", "saturn", 58232.0),
        new Def(7, "uranus", "Urano", "planet", "uranus", 25362.0),
        new Def(8, "neptune", "Neptuno", "planet", "neptune", 24622.0),
        new Def(9, "pluto", "Plutón", "dwarf", "pluto", 1188.3),
    };

    private final SpkFile spk;
    public final double coverageStartJd, coverageEndJd;

    private SolarSystem(SpkFile spk) {
        this.spk = spk;
        // coverage seconds are measured from J2000 TDB
        this.coverageStartJd = Astro.J2000 + spk.coverageStartSec() / 86400.0;
        this.coverageEndJd = Astro.J2000 + spk.coverageEndSec() / 86400.0;
    }

    public static SolarSystem get() {
        SolarSystem s = INSTANCE;
        if (s == null) {
            synchronized (SolarSystem.class) {
                s = INSTANCE;
                if (s == null) {
                    try (InputStream in = SolarSystem.class.getResourceAsStream("/assets/cieloreal/ephemeris/de440s.bsp")) {
                        if (in == null) throw new IllegalStateException("No se encontró de440s.bsp en el JAR");
                        s = new SolarSystem(new SpkFile(in));
                        INSTANCE = s;
                    } catch (IOException e) {
                        throw new IllegalStateException("No se pudo leer DE440s", e);
                    }
                }
            }
        }
        return s;
    }

    public static boolean available() {
        try { get(); return true; } catch (Throwable t) { return false; }
    }

    /** Apparent topocentric places. ra/dec are w.r.t. the mean equator and equinox of date. */
    public List<SolarBody> apparentBodies(double jdUtc, double jdTdb, ObserverSite site, double gmstRad, Mat3 eqDateFromJ2000) {
        List<SolarBody> out = new ArrayList<>(DEFS.length + 80);
        double[] earth0 = spk.positionKm(399, 0, jdTdb);
        double[] obsEq = observerGeocentricEqDateKm(site, gmstRad);
        double[] obsJ2000 = eqDateFromJ2000.transpose().apply(obsEq);
        double lat = site.latRad();
        double lst = Astro.norm2pi(gmstRad + site.lonRad());

        // Sun position (same frame as SPK outputs): needed for satellite phase vectors.
        double[] sunRet = spk.positionKm(10, 0, jdTdb);
        double[] earthToSun = Astro.sub(sunRet, earth0);

        // Store computed planet data so satellites can be placed relative to their parent.
        Map<String, double[]> planetGeo = new HashMap<>();
        Map<String, Double> planetRAu = new HashMap<>();
        Map<String, Double> planetTau = new HashMap<>();

        for (Def def : DEFS) {
            double tauSec = 0.0;
            double[] targetRet = null;
            for (int it = 0; it < 4; it++) {
                targetRet = spk.positionKm(def.target, 0, jdTdb - tauSec / 86400.0);
                tauSec = Astro.norm(Astro.sub(targetRet, earth0)) / Astro.C_KM_S;
            }
            double[] geoJ2000 = Astro.sub(targetRet, earth0);
            double[] topoJ2000 = Astro.sub(geoJ2000, obsJ2000);
            double[] topoDate = eqDateFromJ2000.apply(topoJ2000);
            double dist = Astro.norm(topoDate);
            double ra = Astro.vecToRa(topoDate[0], topoDate[1]);
            double dec = Astro.vecToDec(topoDate[2] / dist);
            double[] aa = TimeUtil.altAz(ra, dec, lat, lst);
            double angularRadiusDeg = Math.asin(Astro.clamp(def.radiusKm / dist, 0.0, 1.0)) * Astro.RAD2DEG;

            double[] rVec = def.target == 10 ? new double[]{0,0,0} : Astro.sub(targetRet, sunRet);
            double rAu = Astro.norm(rVec) / Astro.AU_KM;
            double phaseAngle = 0.0, illum = 1.0;
            if (def.target != 10) {
                double[] toSun = Astro.normalize(Astro.scale(rVec, -1.0));
                double[] toObs = Astro.normalize(Astro.scale(topoJ2000, -1.0));
                double c = Astro.clamp(Astro.dot(toSun, toObs), -1.0, 1.0);
                phaseAngle = Math.acos(c) * Astro.RAD2DEG;
                illum = 0.5 * (1.0 + c);
            }
            double deltaAu = dist / Astro.AU_KM;
            double ring = def.target == 6 ? ringTiltDeg(6, topoJ2000) : 0.0;
            double mag = magnitude(def.id, rAu, deltaAu, phaseAngle, def.target == 10 ? 0.0 : ring);
            out.add(new SolarBody(def.target, def.id, def.name, def.kind, def.texture, "", ra, dec, aa[0], aa[1],
                    angularRadiusDeg, dist, deltaAu, rAu, illum, phaseAngle, mag, ring));

            planetGeo.put(def.id, geoJ2000);
            planetRAu.put(def.id, rAu);
            planetTau.put(def.id, tauSec);
        }

        // --- Planetary satellites (not in DE440s; computed from mean Keplerian elements) ---
        for (PlanetaryMoons.MoonDef m : PlanetaryMoons.defs()) {
            double[] parentGeo = planetGeo.get(m.parentId);
            if (parentGeo == null) continue;
            double parentRAu = planetRAu.get(m.parentId);
            double parentTau = planetTau.get(m.parentId);

            // Satellite position relative to its planet at the light-corrected epoch.
            double[] offset = PlanetaryMoons.offsetJ2000Km(m, jdTdb - parentTau / 86400.0);
            double[] satGeoJ2000 = Astro.add(parentGeo, offset);
            double[] satTopoJ2000 = Astro.sub(satGeoJ2000, obsJ2000);
            double[] satTopoDate = eqDateFromJ2000.apply(satTopoJ2000);
            double dist = Astro.norm(satTopoDate);
            double ra = Astro.vecToRa(satTopoDate[0], satTopoDate[1]);
            double dec = Astro.vecToDec(satTopoDate[2] / dist);
            double[] aa = TimeUtil.altAz(ra, dec, lat, lst);
            double angularRadiusDeg = Math.asin(Astro.clamp(m.radiusKm / dist, 0.0, 1.0)) * Astro.RAD2DEG;

            double deltaAu = dist / Astro.AU_KM;
            // Phase angle: vector satellite->Sun and satellite->observer.
            double[] toSun = Astro.normalize(Astro.sub(earthToSun, satGeoJ2000));
            double[] toObs = Astro.normalize(Astro.scale(satTopoJ2000, -1.0));
            double c = Astro.clamp(Astro.dot(toSun, toObs), -1.0, 1.0);
            double phaseAngle = Math.acos(c) * Astro.RAD2DEG;
            double illum = 0.5 * (1.0 + c);

            // Apparent magnitude: H + 5*log10(r * Delta), r ~ planet's heliocentric distance.
            double mag = m.absMag + 5.0 * Math.log10(parentRAu * deltaAu);

            out.add(new SolarBody(m.naifId, m.id, m.name, "satellite", "", m.parentId,
                    ra, dec, aa[0], aa[1], angularRadiusDeg, dist, deltaAu, parentRAu, illum, phaseAngle, mag, 0.0));
        }
        return out;
    }

    private static double ringTiltDeg(int target, double[] topoJ2000) {
        if (target != 6) return 0.009;
        double[] pole = Astro.raDecToVec(Math.toRadians(40.589), Math.toRadians(83.537));
        double[] toObs = Astro.normalize(Astro.scale(topoJ2000, -1.0));
        double s = Astro.clamp(Astro.dot(pole, toObs), -1.0, 1.0);
        return Math.asin(s) * Astro.RAD2DEG;
    }

    private static double magnitude(String id, double r, double delta, double i, double B) {
        double phase = i;
        switch (id) {
            case "sun": return -26.74;
            case "moon": {
                if (delta < 1e-9) return -12.7;
                // Allen's lunar magnitude formula: phase angle MUST be in radians; delta normalized to mean lunar distance (0.0025695 AU).
                double a = Math.toRadians(Math.max(0.0, Math.min(180.0, phase)));
                return -12.73 + 1.49 * a + 0.0431 * Math.pow(a, 4.0) + 5.0 * Math.log10(delta / 0.0025695);
            }
            case "mercury": return -0.42 + 5*Math.log10(r*delta) + 0.0380*phase - 0.000273*phase*phase + 0.000002*phase*phase*phase;
            case "venus": return -4.40 + 5*Math.log10(r*delta) + 0.0009*phase + 0.000239*phase*phase - 0.00000065*phase*phase*phase;
            case "mars": return -1.52 + 5*Math.log10(r*delta) + 0.016*phase;
            case "jupiter": return -9.40 + 5*Math.log10(r*delta) + 0.005*phase;
            case "saturn": {
                double b = Math.toRadians(B);
                double ba = Math.abs(b);
                double ring = -2.60 * Math.sin(ba) + 1.25 * Math.sin(b) * Math.sin(b);
                return -8.88 + 5*Math.log10(r*delta) + 0.044*phase*0.0 + ring;
            }
            case "uranus": return -7.19 + 5*Math.log10(r*delta);
            case "neptune": return -6.87 + 5*Math.log10(r*delta);
            case "pluto": return -1.0 + 5*Math.log10(r*delta);
            default: return 0.0;
        }
    }

    /** Observer position relative to the geocentre, in km, mean equator/equinox of date. */
    public static double[] observerGeocentricEqDateKm(ObserverSite site, double gmstRad) {
        double a = 6378.137, f = 1.0 / 298.257223563, e2 = f * (2.0 - f);
        double phi = site.latRad(), lam = site.lonRad(), h = site.altitudeM() / 1000.0;
        double sp = Math.sin(phi), cp = Math.cos(phi);
        double N = a / Math.sqrt(1.0 - e2 * sp * sp);
        double x = (N + h) * cp * Math.cos(lam);
        double y = (N + h) * cp * Math.sin(lam);
        double z = (N * (1.0 - e2) + h) * sp;
        double c = Math.cos(gmstRad), s = Math.sin(gmstRad);
        return new double[]{x * c - y * s, x * s + y * c, z};
    }
}
