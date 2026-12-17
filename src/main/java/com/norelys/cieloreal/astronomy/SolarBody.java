package com.norelys.cieloreal.astronomy;

/** Apparent topocentric data for one solar-system body at a given instant and site. */
public final class SolarBody {
    public final int naifId;
    public final String id, name, kind, texture, parentId;
    /** Mean equator/equinox of date, radians. */
    public final double raRad, decRad;
    /** True horizontal coordinates, radians; az from North toward East. */
    public final double altRad, azRad;
    public final double angularRadiusDeg;
    public final double distanceKm, distanceAu, heliocentricAu;
    /** Illuminated fraction 0..1 and phase angle in degrees. */
    public final double illumination, phaseAngleDeg;
    public final double magnitude;
    /** Saturn ring opening angle B in degrees (0 for other bodies). */
    public final double ringTiltDeg;

    public SolarBody(int naifId, String id, String name, String kind, String texture, String parentId, double raRad, double decRad,
                     double altRad, double azRad, double angularRadiusDeg, double distanceKm, double distanceAu,
                     double heliocentricAu, double illumination, double phaseAngleDeg, double magnitude, double ringTiltDeg) {
        this.naifId=naifId; this.id=id; this.name=name; this.kind=kind; this.texture=texture;
        this.parentId = parentId == null ? "" : parentId;
        this.raRad=raRad; this.decRad=decRad; this.altRad=altRad; this.azRad=azRad;
        this.angularRadiusDeg=angularRadiusDeg; this.distanceKm=distanceKm; this.distanceAu=distanceAu;
        this.heliocentricAu=heliocentricAu; this.illumination=illumination; this.phaseAngleDeg=phaseAngleDeg;
        this.magnitude=magnitude; this.ringTiltDeg=ringTiltDeg;
    }
    public boolean isPlanet() { return "planet".equals(kind) || "dwarf".equals(kind); }
    public boolean isSun() { return "sun".equals(kind); }
    public boolean isMoon() { return "moon".equals(kind); }
    public boolean isSatellite() { return "satellite".equals(kind); }
    /** True when this body orbits another planet (satellite), so it should be drawn/listed under its parent. */
    public String parentId() { return parentId; }
}
