package com.norelys.cieloreal.stellarium;

import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

/**
 * Immutable catalog entry for a deep-sky object (hero textured DSO or procedural vector marker).
 */
public final class CelestialObject {
    public enum Type {
        GALAXY, NEBULA, OPEN_CLUSTER, GLOBULAR_CLUSTER, PLANETARY_NEBULA, SUPERNOVA_REMNANT;

        public static Type fromString(String s) {
            if (s == null) return NEBULA;
            return switch (s.toUpperCase()) {
                case "GALAXY" -> GALAXY;
                case "OPEN_CLUSTER" -> OPEN_CLUSTER;
                case "GLOBULAR_CLUSTER" -> GLOBULAR_CLUSTER;
                case "PLANETARY_NEBULA" -> PLANETARY_NEBULA;
                case "SUPERNOVA_REMNANT" -> SUPERNOVA_REMNANT;
                default -> NEBULA;
            };
        }
    }

    public final String id;
    public final String name;
    public final Type type;
    public final double raHours;
    public final double decDeg;
    public final double magnitude;
    public final double widthArcmin;
    public final double heightArcmin;
    public final float positionAngleDeg;
    @Nullable public final ResourceLocation texture;
    public final boolean blackBackground;

    public final double raRad;
    public final double decRad;
    public final double angularWidthRad;
    public final double angularHeightRad;

    public CelestialObject(
            String id, String name, Type type,
            double raHours, double decDeg, double magnitude,
            double widthArcmin, double heightArcmin, float positionAngleDeg,
            @Nullable ResourceLocation texture, boolean blackBackground) {
        this.id = id;
        this.name = name;
        this.type = type;
        this.raHours = raHours;
        this.decDeg = decDeg;
        this.magnitude = magnitude;
        this.widthArcmin = Math.max(0.5, widthArcmin);
        this.heightArcmin = Math.max(0.5, heightArcmin);
        this.positionAngleDeg = positionAngleDeg;
        this.texture = texture;
        this.blackBackground = blackBackground;

        this.raRad = CelestialMath.raHoursToRad(raHours);
        this.decRad = CelestialMath.decDegToRad(decDeg);
        this.angularWidthRad = CelestialMath.arcminToRad(this.widthArcmin);
        this.angularHeightRad = CelestialMath.arcminToRad(this.heightArcmin);
    }
}
