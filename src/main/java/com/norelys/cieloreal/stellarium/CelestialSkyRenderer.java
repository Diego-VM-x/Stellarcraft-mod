package com.norelys.cieloreal.stellarium;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.norelys.cieloreal.SkyState;
import com.norelys.cieloreal.astronomy.SkySnapshot;
import com.norelys.cieloreal.astronomy.StarCatalog;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.List;

/**
 * Stellarium-style 3-layer celestial renderer on WorldRenderEvents.AFTER_SKY:
 *  1. Simplified 5-LOD RA/Dec SkyTileProvider (wide-field background tiles with LRU cache)
 *  2. Batched star field with FOV-dependent limiting magnitude & smooth alpha fade (no popping)
 *  3. Hero textured DSOs (tangent-plane quads rotated by PA, cross-faded with procedural vector markers)
 * All JOML matrices and vectors are reused across frames with zero heap allocations.
 */
public final class CelestialSkyRenderer {
    private static final CelestialSkyRenderer INSTANCE = new CelestialSkyRenderer();
    public static CelestialSkyRenderer get() { return INSTANCE; }

    private static final float SKY_RADIUS = 100.0f;
    private static final float BASE_M_LIM = 6.0f;
    private static final float THRESHOLD_LOW_PX = 8.0f;
    private static final float THRESHOLD_HIGH_PX = 24.0f;

    public static ShaderInstance dsoAdditiveShader = null;

    private final SkyTileProvider tileProvider = new LayeredSkyTileProvider();
    // Dedicated BufferBuilder so we never collide with Minecraft's shared Tesselator/HUD buffer.
    private final BufferBuilder localBuffer = new BufferBuilder(4096);

    // Reusable per-frame JOML scratch objects (zero allocations in hot path)
    private final Matrix4f poseMat = new Matrix4f();
    private final Vector3f camDir = new Vector3f();
    private final Vector3f objDir = new Vector3f();
    private final Vector3f tangentEast = new Vector3f();
    private final Vector3f tangentNorth = new Vector3f();
    private final Vector3f p0 = new Vector3f();
    private final Vector3f p1 = new Vector3f();
    private final Vector3f p2 = new Vector3f();
    private final Vector3f p3 = new Vector3f();

    private CelestialSkyRenderer() {}

    public void renderAfterSky(PoseStack poseStack, Camera camera, SkySnapshot snap) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.level.dimension() != Level.OVERWORLD) return;
        SkyState st = SkyState.get();
        if (!st.replaceOverworldSky) return;
        if (!st.telescopeActive && (mc.player == null || !mc.player.isScoping())) return;

        float currentFov = AstronomyZoomController.get().currentFovDeg();
        float baseFov = AstronomyZoomController.get().baseFovDeg();
        double fovRad = Math.toRadians(currentFov);
        int screenH = Math.max(1, mc.getWindow().getHeight());

        Vector3f look = camera.getLookVector();
        camDir.set(look.x(), look.y(), look.z()).normalize();

        double latRad = snap.site.latRad();
        double lstRad = snap.lstRad;
        double halfCone = Math.toRadians(currentFov * 0.75);
        float minDot = halfCone >= Math.PI ? -1.0f : (float) Math.cos(halfCone);

        poseMat.set(poseStack.last().pose());

        RenderSystem.depthMask(false);
        RenderSystem.disableDepthTest();
        RenderSystem.disableCull();
        RenderSystem.enableBlend();
        try {
            // Layer 1: Wide-field HiPS/RA-Dec tiles (when zoomed or dark sky)
            renderSkyTiles(lstRad, latRad, currentFov);

            // Layer 2: Batched faint telescopic stars revealed by FOV zoom
            renderTelescopicStars(lstRad, latRad, currentFov, baseFov, minDot);

            // Layer 3: Hero DSOs (cross-fade procedural vector markers -> tangent-plane textures)
            renderDsoCatalog(lstRad, latRad, fovRad, screenH, minDot, st.chartShowLabels || st.telescopeActive);
        } finally {
            if (localBuffer.building()) localBuffer.discard();
            RenderSystem.enableCull();
            RenderSystem.enableDepthTest();
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableBlend();
            RenderSystem.depthMask(true);
        }
    }

    private void renderSkyTiles(double lstRad, double latRad, float currentFov) {
        List<SkyTileProvider.SkyTile> tiles = tileProvider.visibleTiles(camDir, currentFov, latRad, lstRad);
        if (tiles.isEmpty()) return;

        RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        BufferBuilder bb = localBuffer;

        for (SkyTileProvider.SkyTile tile : tiles) {
            RenderSystem.setShaderTexture(0, tile.glTextureId());
            bb.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
            CelestialMath.equatorialToSkyVec(tile.raMinRad(), tile.decMinRad(), latRad, lstRad, p0);
            CelestialMath.equatorialToSkyVec(tile.raMaxRad(), tile.decMinRad(), latRad, lstRad, p1);
            CelestialMath.equatorialToSkyVec(tile.raMaxRad(), tile.decMaxRad(), latRad, lstRad, p2);
            CelestialMath.equatorialToSkyVec(tile.raMinRad(), tile.decMaxRad(), latRad, lstRad, p3);
            p0.mul(SKY_RADIUS); p1.mul(SKY_RADIUS); p2.mul(SKY_RADIUS); p3.mul(SKY_RADIUS);
            bb.vertex(poseMat, p0.x, p0.y, p0.z).uv(0f, 0f).color(1f, 1f, 1f, 0.25f).endVertex();
            bb.vertex(poseMat, p1.x, p1.y, p1.z).uv(1f, 0f).color(1f, 1f, 1f, 0.25f).endVertex();
            bb.vertex(poseMat, p2.x, p2.y, p2.z).uv(1f, 1f).color(1f, 1f, 1f, 0.25f).endVertex();
            bb.vertex(poseMat, p3.x, p3.y, p3.z).uv(0f, 1f).color(1f, 1f, 1f, 0.25f).endVertex();
            BufferUploader.drawWithShader(bb.end());
        }
    }

    private void renderTelescopicStars(double lstRad, double latRad, float currentFov, float baseFov, float minDot) {
        float mLim = Math.max(5.5f, Math.min(12.2f, BASE_M_LIM + 2.5f * (float) Math.log10(Math.max(1.0f, baseFov / currentFov))));
        if (mLim <= 6.2f) return; // Wide-field stars already handled by SkyGL

        StarCatalog cat = StarCatalog.get();
        int count = cat.countBrighterThan(mLim + 0.5);
        List<StarCatalog.Star> stars = cat.stars();

        RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        BufferBuilder bb = localBuffer;
        bb.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);

        double fovRad = Math.toRadians(currentFov);
        int drawn = 0;
        for (int i = 0; i < count && drawn < 10000; i++) {
            StarCatalog.Star s = stars.get(i);
            if (s.mag < 6.0) continue; // Only draw newly revealed telescopic stars here to complement SkyGL
            CelestialMath.equatorialToSkyVec(s.raJ2000Rad, s.decJ2000Rad, latRad, lstRad, objDir);
            if (objDir.y < -0.15f) continue;
            if (camDir.dot(objDir) < minDot) continue;

            // Smooth alpha interpolation near magnitude threshold (eliminates popping)
            float alpha = (float) CelestialMath.smoothstep(mLim + 0.5, mLim - 0.8, s.mag);
            if (alpha < 0.01f) continue;

            float halfRad = (float) (fovRad * (0.0014 + 0.0016 * Math.max(0.0, (mLim - s.mag) / 5.0)));
            float hs = SKY_RADIUS * halfRad;
            CelestialMath.buildTangentBasis(objDir, 0.0f, tangentEast, tangentNorth);

            p0.set(objDir).mul(SKY_RADIUS).fma(-hs, tangentEast).fma(-hs, tangentNorth);
            p1.set(objDir).mul(SKY_RADIUS).fma( hs, tangentEast).fma(-hs, tangentNorth);
            p2.set(objDir).mul(SKY_RADIUS).fma( hs, tangentEast).fma( hs, tangentNorth);
            p3.set(objDir).mul(SKY_RADIUS).fma(-hs, tangentEast).fma( hs, tangentNorth);

            float r = s.rgb[0], g = s.rgb[1], b = s.rgb[2];
            bb.vertex(poseMat, p0.x, p0.y, p0.z).color(r, g, b, alpha).endVertex();
            bb.vertex(poseMat, p1.x, p1.y, p1.z).color(r, g, b, alpha).endVertex();
            bb.vertex(poseMat, p2.x, p2.y, p2.z).color(r, g, b, alpha).endVertex();
            bb.vertex(poseMat, p3.x, p3.y, p3.z).color(r, g, b, alpha).endVertex();
            drawn++;
        }
        if (drawn > 0) {
            BufferUploader.drawWithShader(bb.end());
        } else {
            bb.discard();
        }
    }

    private void renderDsoCatalog(double lstRad, double latRad, double fovRad, int screenH, float minDot, boolean markersEnabled) {
        List<CelestialObject> objects = CelestialCatalogLoader.get().objects();
        if (objects.isEmpty()) return;

        BufferBuilder bb = localBuffer;

        // Pass A: Procedural vector markers (for small projectedPixels or untextured DSOs like M45)
        if (markersEnabled) {
            RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
            bb.begin(VertexFormat.Mode.DEBUG_LINES, DefaultVertexFormat.POSITION_COLOR);
            int linesCount = 0;

            for (CelestialObject obj : objects) {
                CelestialMath.equatorialToSkyVec(obj.raRad, obj.decRad, latRad, lstRad, objDir);
                if (objDir.y < -0.25f) continue;
                if (camDir.dot(objDir) < minDot) continue;

                float projPx = CelestialMath.projectedPixels(obj.angularWidthRad, fovRad, screenH);
                float markerAlpha = obj.texture == null ? 0.72f : (float) (1.0 - CelestialMath.smoothstep(THRESHOLD_LOW_PX, THRESHOLD_HIGH_PX, projPx));
                if (markerAlpha < 0.01f) continue;

                float hw = Math.max(SKY_RADIUS * 0.008f, CelestialMath.halfSize(SKY_RADIUS, obj.angularWidthRad));
                float hh = Math.max(SKY_RADIUS * 0.008f, CelestialMath.halfSize(SKY_RADIUS, obj.angularHeightRad));
                CelestialMath.buildTangentBasis(objDir, obj.positionAngleDeg, tangentEast, tangentNorth);

                if (obj.type == CelestialObject.Type.GALAXY) {
                    drawEllipseMarker(bb, objDir, tangentEast, tangentNorth, hw, hh, 0.95f, 0.78f, 0.45f, markerAlpha);
                } else {
                    drawDiamondMarker(bb, objDir, tangentEast, tangentNorth, hw, hh, 0.52f, 0.85f, 1.0f, markerAlpha);
                }
                linesCount++;
            }
            if (linesCount > 0) {
                BufferUploader.drawWithShader(bb.end());
            } else {
                bb.discard();
            }
        }

        // Pass B: Hero textured DSOs skipped here because SkyGL already renders unique 512x512 DSS2 cutouts for all 678 OpenNGC DSOs (prevents double-image overlap on M42/M31).
    }

    private void drawEllipseMarker(BufferBuilder bb, Vector3f center, Vector3f east, Vector3f north,
                                   float hw, float hh, float r, float g, float b, float a) {
        int segs = 20;
        for (int i = 0; i < segs; i++) {
            double a0 = (Math.PI * 2.0 * i) / segs;
            double a1 = (Math.PI * 2.0 * (i + 1)) / segs;
            p0.set(center).mul(SKY_RADIUS).fma((float) Math.cos(a0) * hw, east).fma((float) Math.sin(a0) * hh, north);
            p1.set(center).mul(SKY_RADIUS).fma((float) Math.cos(a1) * hw, east).fma((float) Math.sin(a1) * hh, north);
            bb.vertex(poseMat, p0.x, p0.y, p0.z).color(r, g, b, a).endVertex();
            bb.vertex(poseMat, p1.x, p1.y, p1.z).color(r, g, b, a).endVertex();
        }
    }

    private void drawDiamondMarker(BufferBuilder bb, Vector3f center, Vector3f east, Vector3f north,
                                   float hw, float hh, float r, float g, float b, float a) {
        p0.set(center).mul(SKY_RADIUS).fma( hw, east);
        p1.set(center).mul(SKY_RADIUS).fma( hh, north);
        p2.set(center).mul(SKY_RADIUS).fma(-hw, east);
        p3.set(center).mul(SKY_RADIUS).fma(-hh, north);
        bb.vertex(poseMat, p0.x, p0.y, p0.z).color(r, g, b, a).endVertex();
        bb.vertex(poseMat, p1.x, p1.y, p1.z).color(r, g, b, a).endVertex();
        bb.vertex(poseMat, p1.x, p1.y, p1.z).color(r, g, b, a).endVertex();
        bb.vertex(poseMat, p2.x, p2.y, p2.z).color(r, g, b, a).endVertex();
        bb.vertex(poseMat, p2.x, p2.y, p2.z).color(r, g, b, a).endVertex();
        bb.vertex(poseMat, p3.x, p3.y, p3.z).color(r, g, b, a).endVertex();
        bb.vertex(poseMat, p3.x, p3.y, p3.z).color(r, g, b, a).endVertex();
        bb.vertex(poseMat, p0.x, p0.y, p0.z).color(r, g, b, a).endVertex();
    }
}
