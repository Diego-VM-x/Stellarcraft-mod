package com.norelys.cieloreal.client;

import com.norelys.cieloreal.SkyState;
import com.norelys.cieloreal.astronomy.Astro;
import com.norelys.cieloreal.astronomy.DeepSkyCatalog;
import com.norelys.cieloreal.astronomy.SkyModel;
import com.norelys.cieloreal.astronomy.SkyPhotometry;
import com.norelys.cieloreal.astronomy.SkySnapshot;
import com.norelys.cieloreal.astronomy.SolarBody;
import com.norelys.cieloreal.astronomy.StarCatalog;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.level.Level;
import org.joml.Vector3f;

import java.util.List;
import java.util.Locale;

/**
 * Renders the circular telescope eyepiece vignette + bottom astronomical HUD showing the targeted object
 * (name, type, magnitude, distance, Alt/Az) and the assembled telescope's real optical characteristics.
 */
public final class TargetHud {
    private TargetHud() {}

    public static void render(GuiGraphics g, float partialTick) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.screen != null) return;
        if (mc.level.dimension() != Level.OVERWORLD) return;
        SkyState st = SkyState.get();
        if (!st.replaceOverworldSky) return;
        boolean scoping = mc.player.isScoping();
        boolean tele = st.telescopeActive;
        if (!scoping && !tele) return;

        int sw = mc.getWindow().getGuiScaledWidth();
        int sh = mc.getWindow().getGuiScaledHeight();
        Font font = mc.font;

        // Circular eyepiece vignette in telescope mode (like looking through a real optical tube)
        if (tele) {
            int r = (int) (Math.min(sw, sh) * 0.44);
            int cx = sw / 2, cy = sh / 2;
            // Side pillars + top/bottom dark framing leaving a clean circular optical field
            g.fill(0, 0, Math.max(0, cx - r), sh, 0xF003050B);
            g.fill(Math.min(sw, cx + r), 0, sw, sh, 0xF003050B);
            g.fill(Math.max(0, cx - r), 0, Math.min(sw, cx + r), Math.max(0, cy - r), 0xF003050B);
            g.fill(Math.max(0, cx - r), Math.min(sh, cy + r), Math.min(sw, cx + r), sh, 0xF003050B);
            g.renderOutline(cx - r, cy - r, r * 2, r * 2, 0x80253A5C);
            // Subtle crosshair
            g.fill(cx - 8, cy, cx - 2, cy + 1, 0x88EAC870);
            g.fill(cx + 3, cy, cx + 9, cy + 1, 0x88EAC870);
            g.fill(cx, cy - 8, cx + 1, cy - 2, 0x88EAC870);
            g.fill(cx, cy + 3, cx + 1, cy + 9, 0x88EAC870);
        }

        if (!st.showTargetHud) return;

        Camera cam = mc.gameRenderer.getMainCamera();
        Vector3f look = cam.getLookVector();
        double[] fwd = Astro.normalize(new double[]{look.x(), -look.z(), look.y()});

        SkySnapshot snap = SkyModel.compute(st.instant(), st.site());
        double boost = tele ? st.telescopeMagBoost() : 2.4;
        double weather = Math.max(mc.level.getRainLevel(partialTick), mc.level.getThunderLevel(partialTick));
        SkyPhotometry.State phot = SkyPhotometry.compute(
                snap.sunAltDeg(),
                snap.moon == null ? -90.0 : snap.moon.altRad * Astro.RAD2DEG,
                snap.moon == null ? 0.0 : snap.moon.illumination,
                weather, boost
        );

        String bestName = null;
        String bestInfo = null;
        String bestExtra = null;
        double maxAngleRad = Math.toRadians(tele ? 1.5 : 2.8);
        double bestAng = maxAngleRad;

        // 1. Solar System bodies
        for (SolarBody b : snap.bodies) {
            if (b.altRad < -0.35) continue;
            double ca = Math.cos(b.altRad);
            double[] dir = {ca * Math.sin(b.azRad), ca * Math.cos(b.azRad), Math.sin(b.altRad)};
            double ang = Math.acos(Astro.clamp(Astro.dot(fwd, dir), -1.0, 1.0));
            double tol = (b.isSun() || b.isMoon()) ? Math.max(maxAngleRad, Math.toRadians(b.angularRadiusDeg * 3.4)) : maxAngleRad;
            if (ang < tol && ang <= bestAng + 0.01) {
                bestAng = ang;
                bestName = b.name;
                if (b.isMoon()) {
                    bestInfo = String.format(Locale.ROOT, "Luna · mag %.2f · %.0f km · ilum %.0f%%",
                            b.magnitude, b.distanceAu * 149597870.7, b.illumination * 100.0);
                } else {
                    bestInfo = String.format(Locale.ROOT, "Sistema Solar · mag %.2f · %.2f UA · fase %.0f%%",
                            b.magnitude, b.distanceAu, b.illumination * 100.0);
                }
                bestExtra = String.format(Locale.ROOT, "Alt %.1f° · Az %.1f°", b.altRad * Astro.RAD2DEG, Astro.norm360(b.azRad * Astro.RAD2DEG));
            }
        }

        // 2. Deep-sky objects (prioritized over faint background stars when centered)
        if (bestName == null) {
            for (DeepSkyCatalog.Dso d : DeepSkyCatalog.get().all()) {
                double[] h = snap.eqJ2000ToHorizon.apply(d.vec);
                if (h[2] <= -0.35) continue;
                double ang = Math.acos(Astro.clamp(Astro.dot(fwd, h), -1.0, 1.0));
                if (ang < bestAng) {
                    bestAng = ang;
                    bestName = d.displayName();
                    bestInfo = String.format(Locale.ROOT, "%s · mag %.1f · %.1f'×%.1f'", d.typeNameEs(), d.mag, d.majorArcMin, d.minorArcMin);
                    bestExtra = String.format(Locale.ROOT, "Const: %s · Alt %.1f° · Az %.1f°",
                            d.con == null ? "-" : d.con,
                            Math.toDegrees(Math.asin(Astro.clamp(h[2], -1.0, 1.0))),
                            Astro.norm360(Math.toDegrees(Math.atan2(h[0], h[1]))));
                }
            }
        }

        // 3. Stars
        if (bestName == null) {
            StarCatalog cat = StarCatalog.get();
            int limitCount = cat.countBrighterThan(Math.min(11.5, phot.effectiveLimit + 0.25));
            List<StarCatalog.Star> stars = cat.stars();
            double dt = snap.yearsSinceJ2000;
            for (int i = 0; i < limitCount; i++) {
                StarCatalog.Star s = stars.get(i);
                double[] v = {s.base[0] + s.pmVec[0] * dt, s.base[1] + s.pmVec[1] * dt, s.base[2] + s.pmVec[2] * dt};
                double[] h = snap.eqJ2000ToHorizon.apply(v);
                if (h[2] <= -0.35) continue;
                double ang = Math.acos(Astro.clamp(Astro.dot(fwd, h), -1.0, 1.0));
                if (ang < bestAng) {
                    bestAng = ang;
                    bestName = s.label();
                    bestInfo = String.format(Locale.ROOT, "Estrella%s · mag %.2f%s",
                            (s.con != null && !s.con.isBlank() ? " (" + s.con + ")" : ""),
                            s.mag,
                            (s.spect != null && !s.spect.isBlank() ? " · Espectro " + s.spect : ""));
                    String dist = (s.distPc > 0 && s.distPc < 1e5) ? String.format(Locale.ROOT, "%.1f al · ", s.distPc * 3.26156) : "";
                    bestExtra = String.format(Locale.ROOT, "%sAlt %.1f° · Az %.1f°", dist,
                            Math.toDegrees(Math.asin(Astro.clamp(h[2], -1.0, 1.0))),
                            Astro.norm360(Math.toDegrees(Math.atan2(h[0], h[1]))));
                }
            }
        }

        int cx = sw / 2;
        if (tele) {
            // Bottom information panel inside the telescope eyepiece
            int panelY = sh - 68;
            String specLine = String.format(Locale.ROOT, "Refractor 70/600 mm · Montura %s · %sOcular %.0f mm (%.0f×) · Mag lím %.1f",
                    st.telescopeMountName, st.hasDiagonal ? "Diagonal 90° · " : "",
                    st.eyepieceMm, st.telescopeMagnification(), st.telescopeLimitingMag());
            String ctrlLine = st.telescopeLimitHit
                    ? "¡Tope del trípode alcanzado! · [T] Traqueo: " + (st.telescopeTrackingLock ? "FIJO" : "Manual (Flechas)") + " · Shift salir"
                    : "[T] Modo: " + (st.telescopeTrackingLock ? "Traqueo GoTo FIJO" : "Mando Manual (Flechas/Ratón)") + " · Shift para salir";

            int pw = Math.max(font.width(specLine), font.width(ctrlLine)) + 16;
            if (bestName != null) {
                pw = Math.max(pw, Math.max(font.width(bestName), font.width(bestInfo)) + 16);
            }
            int boxTop = bestName != null ? panelY - 26 : panelY;
            g.fill(cx - pw / 2, boxTop - 4, cx + pw / 2, sh - 6, 0xD0060B17);
            g.renderOutline(cx - pw / 2, boxTop - 4, pw, sh - 6 - (boxTop - 4), 0xA02D4B7A);

            if (bestName != null) {
                g.drawCenteredString(font, bestName + "  (" + bestExtra + ")", cx, boxTop, 0xFFEAC870);
                g.drawCenteredString(font, bestInfo, cx, boxTop + 11, 0xFFD5E3F8);
            } else {
                g.drawCenteredString(font, "Apuntando al cielo profundo · Sin objeto centrado", cx, panelY - 12, 0xFF889BB8);
            }
            g.drawCenteredString(font, specLine, cx, panelY + 12, 0xFF7EC8FF);
            g.drawCenteredString(font, ctrlLine, cx, panelY + 24, st.telescopeLimitHit ? 0xFFFF9070 : 0xFF90A4C4);
        } else if (bestName != null) {
            // Compact spyglass label underneath crosshair
            int y = sh / 2 + 24;
            int w = Math.max(font.width(bestName), font.width(bestInfo)) + 14;
            g.fill(cx - w / 2, y - 3, cx + w / 2, y + 21, 0xB0060B17);
            g.renderOutline(cx - w / 2, y - 3, w, 24, 0x802D4B7A);
            g.drawCenteredString(font, bestName, cx, y, 0xFFEAC870);
            g.drawCenteredString(font, bestInfo, cx, y + 10, 0xFFC5D5EE);
        }
    }
}
