package com.norelys.cieloreal.client;

import com.norelys.cieloreal.astronomy.Astro;
import com.norelys.cieloreal.astronomy.CatalogLang;
import com.norelys.cieloreal.astronomy.CatalogText;
import com.norelys.cieloreal.astronomy.DeepSkyCatalog;
import com.norelys.cieloreal.astronomy.LocationCatalog;
import com.norelys.cieloreal.astronomy.SkySnapshot;
import com.norelys.cieloreal.astronomy.SolarBody;
import com.norelys.cieloreal.astronomy.StarCatalog;

/** Nearest-object search used by mouse picking and the search box (bilingual ES/EN, accent- and space-insensitive). */
public final class SkyPicker {
    private SkyPicker() {}

    public static ChartSelection pick(SkySnapshot snap, double[] hdir, double maxAngleRad, boolean includeDso) {
        double cosLimit = Math.cos(maxAngleRad);
        ChartSelection best = null; double bestDot = cosLimit;
        // 1. Solar-system bodies have priority inside the pick radius.
        for (SolarBody b : snap.bodies) {
            double ca = Math.cos(b.altRad);
            double[] h = { ca * Math.sin(b.azRad), ca * Math.cos(b.azRad), Math.sin(b.altRad) };
            if (h[2] < -0.03) continue;
            double d = Astro.dot(h, hdir);
            if (d > bestDot) { bestDot = d; best = ChartSelection.fromBody(b); }
        }
        if (best != null) return best;

        double[] m = new double[9];
        for (int i = 0; i < 9; i++) m[i] = snap.eqJ2000ToHorizon.get(i / 3, i % 3);
        double dt = snap.yearsSinceJ2000;
        StarCatalog sc = StarCatalog.get();
        int limit = sc.countBrighterThan(6.5);

        // 2. Bright stars close to the cursor.
        double brightDot = Math.cos(maxAngleRad * 0.85);
        ChartSelection bright = null; double brightBest = brightDot;
        for (int i = 0; i < limit; i++) {
            StarCatalog.Star s = sc.stars().get(i);
            if (s.mag > 3.6) break;
            double[] h = apply(m, s, dt);
            if (h[2] < 0.0) continue;
            double d = Astro.dot(h, hdir);
            if (d > brightBest) { brightBest = d; bright = ChartSelection.fromStar(s); }
        }
        if (bright != null) return bright;

        // 3. Deep-sky objects: clicking anywhere on their glow should select them.
        ChartSelection dsoBest = null; double dsoBestScore = 1.0; double dsoBestAngle = Double.MAX_VALUE;
        if (includeDso) {
            for (DeepSkyCatalog.Dso o : DeepSkyCatalog.get().all()) {
                double[] v = o.vec;
                double e = m[0]*v[0]+m[1]*v[1]+m[2]*v[2], nn = m[3]*v[0]+m[4]*v[1]+m[5]*v[2], uu = m[6]*v[0]+m[7]*v[1]+m[8]*v[2];
                if (uu < 0.0) continue;
                double d = Astro.clamp(e*hdir[0] + nn*hdir[1] + uu*hdir[2], -1.0, 1.0);
                double ang = Math.acos(d);
                double extent = Math.max(maxAngleRad, Math.toRadians(o.majorArcMin / 120.0) * 0.95);
                if (ang <= extent) {
                    double score = ang / extent;
                    if (score < dsoBestScore) { dsoBestScore = score; dsoBest = ChartSelection.fromDso(o); dsoBestAngle = ang; }
                }
            }
        }
        // 4. Faint stars. If a DSO is nearby, a star must be much closer to win.
        double starAngleLimit = dsoBest != null ? Math.min(maxAngleRad * 0.35, dsoBestAngle * 0.45 + 1e-4) : maxAngleRad;
        double starDot = Math.cos(starAngleLimit);
        ChartSelection starBest = null; double starBestDot = starDot;
        for (int i = 0; i < limit; i++) {
            StarCatalog.Star s = sc.stars().get(i);
            double[] h = apply(m, s, dt);
            if (h[2] < 0.0) continue;
            double d = Astro.dot(h, hdir);
            if (d > starBestDot) { starBestDot = d; starBest = ChartSelection.fromStar(s); }
        }
        if (dsoBest != null) return dsoBest;
        return starBest;
    }

    private static double[] apply(double[] m, StarCatalog.Star s, double dt) {
        double x = s.base[0] + s.pmVec[0]*dt, y = s.base[1] + s.pmVec[1]*dt, z = s.base[2] + s.pmVec[2]*dt;
        return new double[]{ m[0]*x+m[1]*y+m[2]*z, m[3]*x+m[4]*y+m[5]*z, m[6]*x+m[7]*y+m[8]*z };
    }

    /** Search by name / catalogue designation in Spanish or English (accent- and space-insensitive, with aliases); returns null if nothing matches. */
    public static ChartSelection search(SkySnapshot snap, String query) {
        String q = LocationCatalog.normalize(query);
        if (q.length() < 2) return null;
        // Traditional Spanish star names for bright stars whose HYG proper name is English/Latin.
        switch (q) {
            case "sirio": q = "sirius"; break;
            case "canopo": q = "canopus"; break;
            case "arturo": q = "arcturus"; break;
            case "regulo": q = "regulus"; break;
            case "polar": case "estrella polar": q = "polaris"; break;
            case "procion": q = "procyon"; break;
            case "espiga": q = "spica"; break;
            case "betelgeuse": break;
            case "aldebaran": break;
            case "rigel": break;
            case "vega": break;
            case "altair": break;
            default: break;
        }
        final boolean spanish = CatalogLang.isSpanish();
        for (SolarBody b : snap.bodies) {
            String es = CatalogText.bodyEs(b.id, b.name);
            String en = CatalogText.bodyEn(b.id, b.name);
            if (matchesAny(q, b.name, b.id, es, en)) return ChartSelection.fromBody(b);
        }
        ChartSelection best = null; int bestScore = -1;
        for (StarCatalog.Star s : StarCatalog.get().stars()) {
            if (!s.isNamed() || s.mag > 6.2) continue;
            int score = scoreName(s.label(), q);
            if (score > bestScore) { bestScore = score; best = ChartSelection.fromStar(s); }
        }
        for (DeepSkyCatalog.Dso d : DeepSkyCatalog.get().all()) {
            int score = scoreName(d.label, q);
            if (d.messier != null) score = Math.max(score, scoreName(d.messier, q));
            if (d.name != null) score = Math.max(score, scoreName(d.name, q));
            if (d.common != null) {
                for (String part : d.common.split(",")) {
                    String raw = part.trim();
                    if (raw.isEmpty()) continue;
                    score = Math.max(score, scoreName(raw, q));
                    score = Math.max(score, scoreName(CatalogText.commonEs(raw), q));
                }
            }
            if (score > bestScore) { bestScore = score; best = ChartSelection.fromDso(d); }
        }
        return bestScore >= 0 ? best : null;
    }

    private static boolean matchesAny(String q, String... names) {
        for (String n : names) if (n != null && scoreName(n, q) >= 80) return true;
        return false;
    }

    private static int scoreName(String name, String q) {
        if (name == null || name.isEmpty()) return -1;
        String n = LocationCatalog.normalize(name);
        if (n.isEmpty()) return -1;
        int s = score(n, q);
        String compactName = n.replace(" ", "").replace("-", "");
        String compactQ = q.replace(" ", "").replace("-", "");
        if (s < 0 && !compactQ.isEmpty()) s = score(compactName, compactQ);
        if (s < 0) {
            String dn = compactDesignation(compactName), dq = compactDesignation(compactQ);
            if (!dn.equals(compactName) || !dq.equals(compactQ)) s = score(dn, dq);
        }
        return s;
    }
    private static String compactDesignation(String s) {
        // NGC 0292 / NGC292 / M 031 / M31: strip leading zeroes after the catalogue prefix.
        int i = 0;
        while (i < s.length() && Character.isLetter(s.charAt(i))) i++;
        if (i == 0 || i >= s.length()) return s;
        int j = i;
        while (j < s.length() - 1 && s.charAt(j) == '0' && Character.isDigit(s.charAt(j + 1))) j++;
        return s.substring(0, i) + s.substring(j);
    }
    private static int score(String name, String q) {
        if (name.equals(q)) return 100;
        if (name.startsWith(q)) return 80;
        if (name.contains(q)) return 55;
        return -1;
    }
}
