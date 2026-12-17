package com.norelys.cieloreal.astronomy;

import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Built-in list of the major annual meteor showers (IMO working-list peak dates and geocentric radiants).
 * Meteors are visual streaks generated deterministically around each radiant; they are decorative, not a
 * forecast of individual fireballs.
 */
public final class Meteors {
    public static final class Shower {
        public final String name; final int peakMonth, peakDay; public final double sigmaDays, zhr, speedDegS;
        final double[] radiantJ2000;
        Shower(String name, int month, int day, double raDeg, double decDeg, double sigmaDays, double zhr, double speedDegS) {
            this.name=name; this.peakMonth=month; this.peakDay=day; this.sigmaDays=sigmaDays; this.zhr=zhr; this.speedDegS=speedDegS;
            this.radiantJ2000 = Astro.raDecToVec(Math.toRadians(raDeg), Math.toRadians(decDeg));
        }
    }
    public static final class Streak {
        public final double[] tail, head; // horizontal unit vectors (East, North, Up)
        public final float r, g, b, brightness;
        Streak(double[] tail, double[] head, float r, float g, float b, float brightness) {
            this.tail=tail; this.head=head; this.r=r; this.g=g; this.b=b; this.brightness=brightness;
        }
    }
    public static final List<Shower> SHOWERS = List.of(
        new Shower("Cuadrántidas", 1, 3, 230.0, 49.0, 3.0, 110, 41),
        new Shower("Líridas", 4, 22, 271.0, 34.0, 3.0, 18, 49),
        new Shower("Eta Acuáridas", 5, 6, 338.0, -1.0, 6.0, 50, 66),
        new Shower("Perseidas", 8, 12, 48.25, 58.0, 5.5, 100, 59),
        new Shower("Dracónidas", 10, 8, 262.0, 54.0, 2.5, 10, 20),
        new Shower("Oriónidas", 10, 21, 95.25, 16.0, 5.0, 25, 66),
        new Shower("Táuridas", 11, 5, 53.0, 14.0, 10.0, 5, 27),
        new Shower("Leónidas", 11, 17, 154.25, 21.5, 4.0, 15, 71),
        new Shower("Gemínidas", 12, 14, 113.25, 32.5, 4.0, 150, 35),
        new Shower("Úrsidas", 12, 22, 217.0, 76.0, 2.5, 10, 33)
    );

    private Meteors() {}

    /** Realistic-looking rate for a shower at its peak (zenithal hourly rate scaled down for gameplay). */
    public static double activityOn(SkySnapshot snap, Shower s) {
        ZonedDateTime z = snap.instant.atZone(ZoneOffset.UTC);
        int year = z.getYear();
        int len = java.time.Year.isLeap(year) ? 366 : 365;
        int doy = z.getDayOfYear();
        int peak = java.time.LocalDate.of(year, s.peakMonth, s.peakDay).getDayOfYear();
        double d = doy - peak;
        if (d > len / 2.0) d -= len; else if (d < -len / 2.0) d += len;
        return Math.exp(-0.5 * (d * d) / (s.sigmaDays * s.sigmaDays));
    }

    public static List<Shower> activeShowers(SkySnapshot snap, double minActivity) {
        List<Shower> out = new ArrayList<>();
        for (Shower s : SHOWERS) if (activityOn(snap, s) >= minActivity) out.add(s);
        return out;
    }

    /** Visible streaks at the given instant. daylightFactor is 0 by day and 1 in a dark sky. */
    public static List<Streak> streaks(SkySnapshot snap, double unixSeconds, double daylightFactor) {
        List<Streak> out = new ArrayList<>();
        if (daylightFactor <= 0.02) return out;
        Mat3 m = snap.eqJ2000ToHorizon;
        for (int si = 0; si < SHOWERS.size(); si++) {
            Shower s = SHOWERS.get(si);
            double act = activityOn(snap, s);
            if (act < 0.02) continue;
            double[] r = { m.get(0,0)*s.radiantJ2000[0] + m.get(0,1)*s.radiantJ2000[1] + m.get(0,2)*s.radiantJ2000[2],
                           m.get(1,0)*s.radiantJ2000[0] + m.get(1,1)*s.radiantJ2000[1] + m.get(1,2)*s.radiantJ2000[2],
                           m.get(2,0)*s.radiantJ2000[0] + m.get(2,1)*s.radiantJ2000[1] + m.get(2,2)*s.radiantJ2000[2] };
            r = Astro.normalize(r);
            if (r[2] < 0.06) continue; // radiant below the horizon
            double rate = s.zhr * act * r[2] / 3600.0 * 0.08 * daylightFactor; // rare, natural meteors per second
            int slots = 6;
            double p = Math.min(0.35, rate / slots);
            long bucket = (long) Math.floor(unixSeconds);
            double frac = unixSeconds - bucket;
            for (int slot = 0; slot < slots; slot++) {
                if (hash(si, (int)(bucket & 0x7fffffffL), slot * 11 + 1) >= p) continue;
                double start = hash(si, (int)(bucket & 0x7fffffffL), slot * 11 + 2) * 0.999;
                double age = frac - start;
                double dur = 0.5 + 0.5 * hash(si, (int)(bucket & 0x7fffffffL), slot * 11 + 3);
                if (age < 0.0 || age > dur) continue;
                // orthonormal tangent basis around the radiant
                double[] ref = Math.abs(r[2]) < 0.9 ? new double[]{0, 0, 1} : new double[]{1, 0, 0};
                double[] u = Astro.normalize(Astro.cross(r, ref));
                double[] v = Astro.cross(r, u);
                double phi = hash(si + 17, (int)(bucket & 0x7fffffffL), slot * 11 + 4) * Astro.TWO_PI;
                double[] t = Astro.normalize(new double[]{
                        Math.cos(phi)*u[0] + Math.sin(phi)*v[0], Math.cos(phi)*u[1] + Math.sin(phi)*v[1], Math.cos(phi)*u[2] + Math.sin(phi)*v[2]});
                double theta0 = (0.04 + 0.14 * hash(si + 29, (int)(bucket & 0x7fffffffL), slot * 11 + 5));
                double speed = Math.toRadians(s.speedDegS * (0.85 + 0.3 * hash(si + 31, (int)(bucket & 0x7fffffffL), slot * 11 + 6)));
                double thetaHead = theta0 + speed * age;
                double thetaTail = Math.max(0.0, thetaHead - speed * 0.075);
                double[] head = Astro.add(Astro.scale(r, Math.cos(thetaHead)), Astro.scale(t, Math.sin(thetaHead)));
                double[] tail = Astro.add(Astro.scale(r, Math.cos(thetaTail)), Astro.scale(t, Math.sin(thetaTail)));
                double fade = Math.sin(Math.PI * Math.min(1.0, age / dur));
                double amp = fade * fade * (0.45 + 0.55 * hash(si + 43, (int)(bucket & 0x7fffffffL), slot * 11 + 7));
                out.add(new Streak(tail, head, 0.80f, 0.88f, 1.0f, (float)(amp * 0.55 * Math.min(1.0, 0.30 + s.zhr / 160.0))));
            }
        }
        return out;
    }

    private static double hash(int a, int b, int c) {
        long x = (a + 1) * 0x9E3779B97F4A7C15L ^ (b + 7) * 0xBF58476D1CE4E5B9L ^ (c + 13) * 0x94D049BB133111EBL;
        x ^= x >>> 30; x *= 0xBF58476D1CE4E5B9L; x ^= x >>> 27; x *= 0x94D049BB133111EBL; x ^= x >>> 31;
        return (x >>> 11) * 0x1.0p-53;
    }
}
