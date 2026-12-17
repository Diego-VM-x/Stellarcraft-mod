package com.norelys.cieloreal.stellarium;

import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Real spherical astronomy math in JOML for Minecraft's world coordinate system (+X East, +Y Up, -Z North).
 * All vector output methods write into caller-provided JOML objects to avoid per-frame allocations.
 */
public final class CelestialMath {
    private static final double TWO_PI = Math.PI * 2.0;
    private static final double ARCSEC_PER_RAD = 206264.80624709636;
    private static final Vector3f WORLD_UP = new Vector3f(0.0f, 1.0f, 0.0f);
    private static final Vector3f FALLBACK_EAST = new Vector3f(1.0f, 0.0f, 0.0f);
    private static final Quaternionf TMP_QUAT = new Quaternionf();

    private CelestialMath() {}

    public static double raHoursToRad(double raHours) {
        double wrapped = ((raHours % 24.0) + 24.0) % 24.0;
        return wrapped * (Math.PI / 12.0);
    }

    public static double decDegToRad(double decDeg) {
        return Math.toRadians(Math.max(-90.0, Math.min(90.0, decDeg)));
    }

    public static double arcminToRad(double arcmin) {
        return Math.toRadians(arcmin / 60.0);
    }

    /**
     * Computes Local Sidereal Time (radians) from Minecraft world dayTime (24000 ticks = 1 solar day,
     * tick 0 = 06:00 solar) plus observer longitude (degrees East) and configurable sidereal offset.
     */
    public static double localSiderealTimeRad(long worldDayTime, double longitudeDeg, double offsetRad) {
        double solarDays = (worldDayTime / 24000.0) + 0.25;
        double siderealDays = solarDays * 1.00273790935;
        double lst = (siderealDays * TWO_PI) + Math.toRadians(longitudeDeg) + offsetRad;
        lst %= TWO_PI;
        return lst < 0.0 ? lst + TWO_PI : lst;
    }

    /**
     * Converts Equatorial (RA, Dec) + Observer Latitude + LST to a unit 3D vector in Minecraft sky space:
     * +X = East, +Y = Zenith (Up), -Z = North.
     */
    public static void equatorialToSkyVec(double raRad, double decRad, double latRad, double lstRad, Vector3f out) {
        double ha = lstRad - raRad; // Hour Angle
        double sinDec = Math.sin(decRad), cosDec = Math.cos(decRad);
        double sinLat = Math.sin(latRad), cosLat = Math.cos(latRad);
        double sinHa = Math.sin(ha), cosHa = Math.cos(ha);

        double sinAlt = sinDec * sinLat + cosDec * cosLat * cosHa;
        double east = -cosDec * sinHa;
        double north = sinDec * cosLat - cosDec * sinLat * cosHa;

        out.set((float) east, (float) sinAlt, (float) (-north));
        if (out.lengthSquared() > 1e-12f) out.normalize();
    }

    /**
     * Builds an orthonormal tangent basis (east, north) on the celestial sphere perpendicular to {@code normal},
     * rotated counter-clockwise by {@code positionAngleDeg} (IAU East-of-North convention).
     */
    public static void buildTangentBasis(Vector3f normal, float positionAngleDeg, Vector3f outEast, Vector3f outNorth) {
        // Project world-up onto tangent plane to get local celestial North direction along meridian
        outNorth.set(WORLD_UP);
        float dot = outNorth.dot(normal);
        outNorth.fma(-dot, normal);
        if (outNorth.lengthSquared() < 1e-6f) {
            outEast.set(FALLBACK_EAST);
            outNorth.set(normal).cross(outEast).normalize();
        } else {
            outNorth.normalize();
        }
        outEast.set(outNorth).cross(normal).normalize();

        if (Math.abs(positionAngleDeg) > 1e-4f) {
            TMP_QUAT.fromAxisAngleDeg(normal, positionAngleDeg);
            TMP_QUAT.transform(outEast);
            TMP_QUAT.transform(outNorth);
        }
    }

    /** Half-size on a sphere of radius {@code radius} for an angular diameter in radians. */
    public static float halfSize(float radius, double angularDiameterRad) {
        return radius * (float) Math.tan(Math.max(1e-6, angularDiameterRad) * 0.5);
    }

    /** Projected screen size in pixels under perspective projection. */
    public static float projectedPixels(double angularDiameterRad, double fovRad, int screenHeight) {
        if (fovRad <= 1e-6) return 0.0f;
        double tanHalfFov = Math.tan(fovRad * 0.5);
        double tanHalfObj = Math.tan(angularDiameterRad * 0.5);
        return (float) ((tanHalfObj / tanHalfFov) * screenHeight);
    }

    public static double smoothstep(double edge0, double edge1, double x) {
        double t = Math.max(0.0, Math.min(1.0, (x - edge0) / (edge1 - edge0)));
        return t * t * (3.0 - 2.0 * t);
    }
}
