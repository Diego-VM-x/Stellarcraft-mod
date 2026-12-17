package com.norelys.cieloreal.astronomy;

/**
 * Pure kinematics for a German equatorial mount (GEM) with independent Hour-Angle (RA) and Declination axes.
 * <p>
 * Conventions (matching the renderer and the sky model):
 * <ul>
 *   <li>Azimuth is measured from North (0) toward East (+90 degrees), altitude above the horizon.</li>
 *   <li>{@code raAxisDeg} is the hour angle H of the tube in degrees (LST - RA); the RA motor increases it
 *       westward at the sidereal rate while tracking a fixed star.</li>
 *   <li>{@code decAxisDeg} is the declination of the tube in degrees, clamped to [-90, +90].</li>
 *   <li>Rendering formula: world = Rx(lat - 90) * Ry(-raAxisDeg) * Rx(-decAxisDeg) * (+Z) where +Z is the
 *       celestial-equator meridian direction in the polar frame.</li>
 * </ul>
 */
public final class MountKinematics {
    private MountKinematics() {}

    /** Realistic GEM GoTo slew rate: about 3.5 deg/s per axis (typical SynScan/Celestron class). */
    public static final double SLEW_RATE_DEG_PER_SEC = 3.5;
    /** Motor acceleration ramp: reaches full speed in ~1.2 s, smooth start and stop. */
    public static final double SLEW_ACCEL_DEG_PER_SEC2 = 3.0;
    /** Earth's sidereal rotation rate: 360 deg / 86164.0905 s = 15.0411 arcsec/s. */
    public static final double SIDEREAL_RATE_DEG_PER_SEC = 360.0 / 86164.0905;
    /** Maximum corrective speed while tracking (guiding / small drift corrections, never a jump). */
    public static final double TRACK_MAX_RATE_DEG_PER_SEC = 0.06;
    /** Axis position tolerance to declare a slew finished (arcseconds). */
    public static final double SETTLE_DEG = 0.002;

    /** Máxima altitud mecánica: no apuntar al cenit absoluto para evitar colisión con el trípode. */
    public static final double MAX_ALT_DEG = 85.0;
    /** Mínima altitud mecánica: no apuntar bajo el horizonte cercano. */
    public static final double MIN_ALT_DEG = 15.0;
    /** Límite de hour angle del eje RA a cada lado del meridiano (3 h = 45°) antes de meridian flip. */
    public static final double MAX_HA_DEG = 45.0;
    /** Declinación mínima permitida. */
    public static final double MIN_DEC_DEG = -90.0;
    /** Declinación máxima permitida. */
    public static final double MAX_DEC_DEG = 90.0;

    /** Result container for {@link #clampToLimits}: [0]=altClamped, [1]=azClamped, [2]=hitLimit (1.0/0.0). */
    public static final int LIMIT_ALT = 0, LIMIT_AZ = 1, LIMIT_HIT = 2;

    /**
     * Clamps horizontal coordinates to the mount's mechanical limits.
     * Returns {altClamped, azClamped, hitLimit}.
     */
    public static double[] clampToLimits(double altDeg, double azDeg, double latRad) {
        double altClamped = Astro.clamp(altDeg, MIN_ALT_DEG, MAX_ALT_DEG);
        double azClamped = Astro.norm360(azDeg);
        boolean hitLimit = altClamped != altDeg;
        return new double[]{altClamped, azClamped, hitLimit ? 1.0 : 0.0};
    }

    /**
     * True when the target has crossed the meridian to the opposite side (|HA| &gt; MAX_HA_DEG) and is visible.
     */
    public static boolean needsMeridianFlip(double haDeg, double decDeg, double latRad) {
        double ha = wrap180(haDeg);
        if (ha > MAX_HA_DEG || ha < -MAX_HA_DEG) {
            return decDeg >= MIN_DEC_DEG && decDeg <= MAX_DEC_DEG;
        }
        return false;
    }

    /** Convert horizontal coordinates to GEM axis angles. Inputs/outputs in radians; out = {hourAngle, dec}. */
    public static double[] altAzToEq(double altRad, double azRad, double latRad) {
        double sinAlt = Math.sin(altRad);
        double cosAlt = Math.cos(altRad);
        double sinAz = Math.sin(azRad);
        double cosAz = Math.cos(azRad);
        double sinLat = Math.sin(latRad);
        double cosLat = Math.cos(latRad);
        double sinDec = Astro.clamp(sinAlt * sinLat + cosAlt * cosLat * cosAz, -1.0, 1.0);
        double dec = Math.asin(sinDec);
        double ha = Math.atan2(-cosAlt * sinAz, sinAlt * cosLat - cosAlt * sinLat * cosAz);
        return new double[]{ha, dec};
    }

    /** Convert GEM axis angles (hour angle, declination, radians) to horizontal {alt, az} (radians, az 0..2pi). */
    public static double[] eqToAltAz(double haRad, double decRad, double latRad) {
        double sinDec = Math.sin(decRad), cosDec = Math.cos(decRad);
        double sinHa = Math.sin(haRad), cosHa = Math.cos(haRad);
        double sinLat = Math.sin(latRad), cosLat = Math.cos(latRad);
        double east = -cosDec * sinHa;
        double up = sinDec * sinLat + cosDec * cosHa * cosLat;
        double south = -sinDec * cosLat + cosDec * cosHa * sinLat;
        double alt = Math.asin(Astro.clamp(up, -1.0, 1.0));
        double az = Astro.norm2pi(Math.atan2(east, -south));
        return new double[]{alt, az};
    }

    /** World/horizon direction vector (East, North, Up) of the optical axis for the given physical axes. */
    public static double[] axisDirection(double raAxisDeg, double decAxisDeg, double latRad) {
        double[] aa = eqToAltAz(Math.toRadians(raAxisDeg), Math.toRadians(decAxisDeg), latRad);
        double ca = Math.cos(aa[0]);
        return new double[]{ca * Math.sin(aa[1]), ca * Math.cos(aa[1]), Math.sin(aa[0])};
    }

    /** Wraps an angle difference in degrees to [-180, 180). */
    public static double wrap180(double d) {
        d %= 360.0;
        if (d >= 180.0) d -= 360.0;
        if (d < -180.0) d += 360.0;
        return d;
    }

    /** Wraps an angle in degrees to [0, 360). */
    public static double norm360(double d) {
        d %= 360.0;
        return d < 0.0 ? d + 360.0 : d;
    }

    /**
     * Advances one slew axis for one tick with trapezoidal velocity ramping (acceleration limited),
     * braking early enough to stop exactly on target without overshoot.
     *
     * @param currentDeg current axis angle in degrees
     * @param targetDeg target axis angle in degrees
     * @param errorDeg signed shortest angular error to target (caller wraps RA; Dec uses plain difference)
     * @param velDegPerSec current axis velocity, updated in outVel[0]
     * @param dtSec tick duration in seconds
     * @param outVel single-element array receiving the new velocity
     * @return new axis angle in degrees
     */
    public static double stepSlewAxis(double currentDeg, double errorDeg, double velDegPerSec,
                                      double dtSec, double[] outVel) {
        double dist = Math.abs(errorDeg);
        double sign = errorDeg >= 0.0 ? 1.0 : -1.0;
        double maxRate = SLEW_RATE_DEG_PER_SEC;
        double accel = SLEW_ACCEL_DEG_PER_SEC2;
        if (dist <= SETTLE_DEG && Math.abs(velDegPerSec) < accel * dtSec) {
            outVel[0] = 0.0;
            return currentDeg + errorDeg;
        }
        // Braking distance for the current speed plus one tick of deceleration margin.
        double speed = Math.abs(velDegPerSec);
        double brakeDist = (speed * speed) / (2.0 * accel) + speed * dtSec;
        double desiredSpeed;
        if (dist <= brakeDist) {
            // Slow down proportionally; never exceed the speed from which we can still stop.
            desiredSpeed = Math.min(maxRate, Math.sqrt(2.0 * accel * Math.max(0.0, dist - 0.5 * accel * dtSec * dtSec)));
        } else {
            desiredSpeed = maxRate;
        }
        double desiredVel = sign * desiredSpeed;
        double dv = desiredVel - velDegPerSec;
        double maxDv = accel * dtSec;
        if (dv > maxDv) dv = maxDv;
        if (dv < -maxDv) dv = -maxDv;
        double newVel = velDegPerSec + dv;
        double step = newVel * dtSec;
        if (Math.abs(step) >= dist || (sign > 0.0 ? newVel < 0.0 : newVel > 0.0)) {
            outVel[0] = 0.0;
            return currentDeg + errorDeg;
        }
        outVel[0] = newVel;
        return currentDeg + step;
    }

    /**
     * Advances one axis while tracking a target with bounded corrective speed. The target coordinates are
     * re-evaluated every tick by the mount, so a fixed star advances at the sidereal rate (15.041"/s).
     */
    public static double stepTrackAxis(double currentDeg, double errorDeg, double dtSec, double maxRateDegPerSec) {
        double err = Astro.clamp(errorDeg, -180.0, 180.0);
        double maxStep = maxRateDegPerSec * dtSec;
        if (Math.abs(err) <= maxStep) return currentDeg + err;
        return currentDeg + Math.signum(err) * maxStep;
    }

    /**
     * Computes the mirrored axis angles after a meridian flip: RA (hour angle) is rotated 180° and Dec is
     * reflected (Dec' = -Dec), keeping the tube pointing at the same sky region from the opposite side of the
     * mount. Returns {haFlippedDeg, decFlippedDeg}.
     */
    public static double[] meridianFlipAxis(double haDeg, double decDeg) {
        double haFlipped = norm360(haDeg + 180.0);
        double decFlipped = Astro.clamp(-decDeg, MIN_DEC_DEG, MAX_DEC_DEG);
        return new double[]{haFlipped, decFlipped};
    }
}
