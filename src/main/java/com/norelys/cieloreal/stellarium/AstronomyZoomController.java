package com.norelys.cieloreal.stellarium;

import com.norelys.cieloreal.SkyState;
import net.minecraft.util.Mth;

/**
 * Stellarium-style continuous logarithmic optical zoom controller.
 * Maps normalized zoom parameter t in [0, 1] exponentially from baseFov (70°) down to minFov (0.25°),
 * and provides non-linear tangent-ratio mouse sensitivity scaling.
 */
public final class AstronomyZoomController {
    private static final AstronomyZoomController INSTANCE = new AstronomyZoomController();
    public static AstronomyZoomController get() { return INSTANCE; }

    private float baseFovDeg = 70.0f;
    private float minFovDeg = 0.25f;

    /** Normalized zoom progress in [0, 1]: 0 = baseFov, 1 = minFov. */
    private float zoomT = 0.0f;
    private float targetZoomT = 0.0f;
    private float currentFovDeg = 70.0f;

    private AstronomyZoomController() {}

    public void setBaseFov(float baseFovDeg) {
        this.baseFovDeg = Mth.clamp(baseFovDeg, 30.0f, 120.0f);
    }

    public void setMinFov(float minFovDeg) {
        this.minFovDeg = Mth.clamp(minFovDeg, 0.10f, 10.0f);
    }

    public float baseFovDeg() { return baseFovDeg; }
    public float minFovDeg() { return minFovDeg; }
    public float currentFovDeg() { return currentFovDeg; }
    public float zoomT() { return zoomT; }

    /** Sets target zoom directly from an optical FOV in degrees (e.g. eyepiece AFOV / M). */
    public void setTargetFovDeg(double fovDeg) {
        double clamped = Mth.clamp(fovDeg, minFovDeg, baseFovDeg);
        double ratio = Math.log(clamped / baseFovDeg) / Math.log(minFovDeg / baseFovDeg);
        this.targetZoomT = (float) Mth.clamp(ratio, 0.0, 1.0);
    }

    /** Adjusts zoom smoothly from mouse wheel or key input (positive delta zooms in). */
    public void adjustZoom(double scrollDelta) {
        targetZoomT = Mth.clamp(targetZoomT + (float) (scrollDelta * 0.06), 0.0f, 1.0f);
    }

    public void resetZoom() {
        targetZoomT = 0.0f;
        zoomT = 0.0f;
        currentFovDeg = baseFovDeg;
    }

    /** Updates zoom interpolation each frame using exponential/logarithmic FOV curve. */
    public float update(float baseFov, float tickDelta) {
        this.baseFovDeg = Mth.clamp(baseFov, 30.0f, 120.0f);
        SkyState st = SkyState.get();
        if (!st.telescopeActive) {
            targetZoomT = 0.0f;
            zoomT = Mth.lerp(Math.min(1.0f, 0.35f + tickDelta * 0.25f), zoomT, 0.0f);
            if (zoomT < 0.001f) zoomT = 0.0f;
        } else {
            float alpha = Mth.clamp(0.30f + tickDelta * 0.20f, 0.10f, 0.60f);
            zoomT = Mth.lerp(alpha, zoomT, targetZoomT);
        }
        currentFovDeg = baseFovDeg * (float) Math.pow(minFovDeg / baseFovDeg, zoomT);
        st.smoothTelescopeFov = currentFovDeg;
        return currentFovDeg;
    }

    /**
     * Non-linear adaptive mouse sensitivity scale:
     * tan(currentFov * 0.5) / tan(baseFov * 0.5), clamped to avoid dizziness or lockup.
     */
    public float sensitivityScale() {
        if (!SkyState.get().telescopeActive) return 1.0f;
        double num = Math.tan(Math.toRadians(currentFovDeg * 0.5));
        double den = Math.tan(Math.toRadians(baseFovDeg * 0.5));
        if (den <= 1e-6) return 1.0f;
        return Mth.clamp((float) (num / den), 0.015f, 1.0f);
    }
}
