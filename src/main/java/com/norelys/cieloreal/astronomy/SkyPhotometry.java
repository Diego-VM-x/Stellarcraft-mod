package com.norelys.cieloreal.astronomy;

/**
 * Naked-eye sky photometry: how bright the sky is for a given Sun/Moon altitude and weather, and which stars a
 * dark-adapted human eye can still resolve against that sky. It is an empirical approximation for gameplay and
 * education, not a photometric instrument model.
 */
public final class SkyPhotometry {
    private SkyPhotometry() {}

    /** Faintest naked-eye stars in a pristine dark sky (visual magnitude). */
    public static final double NAKED_EYE_LIMIT = 6.5;
    /** Comfortable realistic limit for low-light-pollution Overworld sky (no astrophotography clutter). */
    public static final double WORLD_NAKED_EYE_LIMIT = 5.95;
    /** Typical V-band atmospheric extinction coefficient (mag per airmass) at sea level. */
    public static final double EXTINCTION_K = 0.22;
    /** Dark natural zenith sky brightness (mag/arcsec^2) without Moon or twilight. */
    public static final double DARK_SKY_MAG = 22.0;

    // Solar altitude (deg) -> zenith sky brightness (mag/arcsec^2). Empirical twilight table.
    private static final double[] SUN_ALT = {-24.0, -21.0, -18.0, -15.0, -12.0, -9.0, -6.0, -3.0, 0.0, 6.0, 12.0};
    private static final double[] SUN_MAG = {22.0, 21.9, 21.2, 20.0, 18.3, 16.3, 13.8, 11.5, 8.3, 5.5, 4.5};
    // Zenith sky brightness (mag/arcsec^2) -> limiting magnitude for point sources seen by the naked eye.
    private static final double[] SKY_MAG = {6.5, 7.0, 8.0, 9.0, 10.0, 11.0, 12.0, 13.0, 14.0, 15.0, 16.0, 17.0, 18.0, 19.0, 20.0, 21.0, 21.5, 22.0};
    private static final double[] LIMIT_MAG = {-5.5, -4.8, -3.6, -2.6, -1.7, -0.9, -0.1, 0.6, 1.3, 2.0, 2.7, 3.4, 4.1, 4.8, 5.4, 6.0, 6.3, 6.5};

    /** Immutable result for one instant/site/weather combination. */
    public static final class State {
        public final double sunAltDeg, moonAltDeg, moonIllum;
        /** Clear-sky zenith brightness in mag/arcsec^2 (includes Moon light, excludes weather). */
        public final double zenithSkyMag;
        /** Naked-eye limiting magnitude at the zenith in clear skies (never above 6.5). */
        public final double clearLimit;
        /** Effective point-source limiting magnitude including overcast/rain obscuration (naked eye). */
        public final double limit;
        /** Extra magnitude gain from optical instrument (0.0 = naked human eye, ~2.4 = spyglass/binoculars, higher for future telescopes). */
        public final double telescopeMagBoost;
        /** Effective limiting magnitude including optical instrument gain (limit + telescopeMagBoost). */
        public final double effectiveLimit;
        /** Weather obscuration 0 (clear) .. 1 (full rain/thunder). */
        public final double overcast;
        /** Extra flux transmission through weather for point sources: (1-overcast)^2. */
        public final double skyTransmission;
        /** 0..1 visibility factor for the Milky Way and faint deep-sky objects. */
        public final double deepSky;
        /** 0..1 visibility factor for meteors. */
        public final double meteors;
        /** 0..1 daylight factor from the Sun altitude. */
        public final double day;

        State(double sunAltDeg, double moonAltDeg, double moonIllum, double zenithSkyMag, double clearLimit, double limit,
              double telescopeMagBoost, double overcast, double skyTransmission, double deepSky, double meteors, double day) {
            this.sunAltDeg = sunAltDeg; this.moonAltDeg = moonAltDeg; this.moonIllum = moonIllum;
            this.zenithSkyMag = zenithSkyMag; this.clearLimit = clearLimit; this.limit = limit;
            this.telescopeMagBoost = telescopeMagBoost;
            this.effectiveLimit = limit + Math.max(0.0, telescopeMagBoost);
            this.overcast = overcast; this.skyTransmission = skyTransmission; this.deepSky = deepSky;
            this.meteors = meteors; this.day = day;
        }
    }

    /** Pristine dark sky, no weather (used by the chart when it must not depend on daylight). */
    public static State pristine() { return compute(-24.0, -30.0, 0.0, 0.0); }

    /**
     * @param sunAltDeg  geometric topocentric altitude of the Sun's centre in degrees
     * @param moonAltDeg geometric altitude of the Moon in degrees
     * @param moonIllum  illuminated fraction of the Moon's disc, 0..1
     * @param rainLevel  current weather rain/thunder level, 0..1
     */
    public static State compute(double sunAltDeg, double moonAltDeg, double moonIllum, double rainLevel) {
        return compute(sunAltDeg, moonAltDeg, moonIllum, rainLevel, 0.0);
    }

    /**
     * @param sunAltDeg          geometric topocentric altitude of the Sun's centre in degrees
     * @param moonAltDeg         geometric altitude of the Moon in degrees
     * @param moonIllum          illuminated fraction of the Moon's disc, 0..1
     * @param rainLevel          current weather rain/thunder level, 0..1
     * @param telescopeMagBoost  extra limiting magnitude gained by optics (0.0 = naked human eye)
     */
    public static State compute(double sunAltDeg, double moonAltDeg, double moonIllum, double rainLevel, double telescopeMagBoost) {
        double bSun = sunSkyBrightness(sunAltDeg);
        double lumSun = Math.pow(10.0, -0.4 * (bSun - DARK_SKY_MAG)); // 1.0 for a fully dark sky
        double illum = clamp(moonIllum, 0.0, 1.0);
        double moonUp = Math.max(0.0, Math.sin(Math.toRadians(moonAltDeg)));
        // Full Moon high in the sky adds roughly 9-10x the natural dark-sky luminance.
        double lumMoon = 9.5 * Math.pow(illum, 1.6) * Math.pow(moonUp, 0.7);
        double bClear = DARK_SKY_MAG - 2.5 * Math.log10(Math.max(1e-15, lumSun + lumMoon));
        double clearLimit = limitFromBrightness(bClear);
        double w = clamp(rainLevel, 0.0, 1.0);
        double boost = Math.max(0.0, telescopeMagBoost);
        double limit = clearLimit - 8.0 * Math.pow(w, 1.1);
        double trans = Math.pow(1.0 - w, 2.0);
        double deep = smoothstep(5.2, 6.2, clearLimit) * Math.pow(1.0 - w, 3.0);
        double mete = smoothstep(5.5, 6.3, clearLimit) * Math.pow(1.0 - w, 3.0);
        double day = smoothstep(-6.0, 6.0, sunAltDeg);
        return new State(sunAltDeg, moonAltDeg, illum, bClear, clearLimit, limit, boost, w, trans, deep, mete, day);
    }

    /** Zenith sky brightness in mag/arcsec^2 from solar altitude (deg). */
    public static double sunSkyBrightness(double sunAltDeg) { return interp(SUN_ALT, SUN_MAG, sunAltDeg); }

    /** Naked-eye limiting magnitude at the zenith for a sky of the given brightness (mag/arcsec^2). */
    public static double limitFromBrightness(double skyMagArcsec2) { return interp(SKY_MAG, LIMIT_MAG, skyMagArcsec2); }

    /**
     * Limite magnitud ajustado por transmisión óptica y extinción atmosférica:
     * m_lim_aj = baseLimit + 2.5*log10(transmission) - extinctionMag.
     * Corrige el límite ideal de apertura por pérdidas en el tubo (espejos/diagonal/lentes)
     * y por la extinción a la altitud del objeto (extMag = k * (airmass - 1)).
     */
    public static double adjustedLimit(double baseLimit, double transmission, double extinctionMag) {
        return baseLimit + 2.5 * Math.log10(Math.max(1e-6, clamp(transmission, 0.0, 1.0))) - extinctionMag;
    }

    /**
     * Relative airmass using Kasten & Young (1989), clamped to 40 at/below the horizon.
     */
    public static double airmass(double altitudeDeg) {
        if (altitudeDeg <= 0.0) return 40.0;
        if (altitudeDeg >= 90.0) return 1.0;
        double x = 1.0 / (Math.sin(Math.toRadians(altitudeDeg)) + 0.50572 * Math.pow(altitudeDeg + 6.07995, -1.6364));
        return clamp(x, 1.0, 40.0);
    }

    /** Intrinsic visual brightness factor of a star from its V magnitude (realistic visual emphasis on constellation stars). */
    public static double starIntrinsicFlux(double mag) {
        // Clear, unmistakable stars across -1.5 .. 4.5 (constellations); fainter stars stay delicate and discrete.
        double norm = clamp((6.8 - mag) / 8.3, 0.0, 1.0);
        return 0.085 + 2.30 * Math.pow(norm, 2.25);
    }

    /**
     * How visible a star of magnitude {@code mag} is at the given altitude:
     * 0 when it is below the horizon, lost in twilight/weather or too faint for the eye/optics; up to 1 (with atmospheric
     * extinction applied) for bright stars high in a dark sky. Faint stars disappear first as the sky brightens.
     */
    public static double starVisibility(double mag, double sinAlt, State s) {
        return starVisibility(mag, sinAlt, s, 0.0);
    }

    /**
     * Horizon-depression-aware visibility: allows viewing stars below 0° when the observer climbs to high altitude
     * (down to minSinAlt, e.g. -sin(horizonDip)), while keeping realistic atmospheric extinction near/below 0°.
     */
    public static double starVisibility(double mag, double sinAlt, State s, double minSinAlt) {
        if (s == null || sinAlt <= minSinAlt) return 0.0;
        double altDeg = Math.toDegrees(Math.asin(clamp(sinAlt, -1.0, 1.0)));
        double x = airmass(Math.max(0.5, altDeg));
        double extMag = EXTINCTION_K * (x - 1.0);
        double contrast = s.effectiveLimit - (mag + extMag); // magnitudes above the current limiting magnitude
        double vis = smoothstep(-0.25, 0.95, contrast);
        if (vis <= 0.0) return 0.0;
        double extinctionTransmission = Math.pow(10.0, -0.4 * extMag);
        return vis * extinctionTransmission * s.skyTransmission;
    }

    static double interp(double[] xs, double[] ys, double x) {
        if (x <= xs[0]) return ys[0];
        int n = xs.length;
        if (x >= xs[n - 1]) return ys[n - 1];
        for (int i = 0; i < n - 1; i++) {
            if (x <= xs[i + 1]) {
                double t = (x - xs[i]) / (xs[i + 1] - xs[i]);
                return ys[i] + (ys[i + 1] - ys[i]) * t;
            }
        }
        return ys[n - 1];
    }

    public static double smoothstep(double e0, double e1, double x) {
        double t = clamp((x - e0) / (e1 - e0), 0.0, 1.0);
        return t * t * (3.0 - 2.0 * t);
    }

    public static double clamp(double v, double lo, double hi) { return v < lo ? lo : (v > hi ? hi : v); }
}
