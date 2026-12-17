package com.norelys.cieloreal.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.norelys.cieloreal.SkyState;
import com.norelys.cieloreal.astronomy.Astro;
import com.norelys.cieloreal.astronomy.SkyModel;
import com.norelys.cieloreal.astronomy.SkyPhotometry;
import com.norelys.cieloreal.astronomy.SkySnapshot;
import net.minecraft.client.Camera;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.lwjgl.glfw.GLFW;

/** Client entry points shared by the mixins, key bindings, items, HUD and onboarding tick. */
public final class SkyHooks {
    public static final KeyMapping CHART_KEY = new KeyMapping("key.cieloreal.chart", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_K, "key.categories.cieloreal");
    public static final KeyMapping CATALOG_KEY = new KeyMapping("key.cieloreal.catalog", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_J, "key.categories.cieloreal");
    public static final KeyMapping CONFIG_KEY = new KeyMapping("key.cieloreal.config", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_O, "key.categories.cieloreal");
    private static boolean joinedChecked = false, pendingLocation = false;
    private static int onboardDelay = 0;
    /** True while the last Overworld frame was drawn by Cielo Real (used to tint fog and clouds to match). */
    private static boolean activeSky = false;
    /** World light level 0 (night) .. 1 (day), driven by the mod's Sun/Moon position. Read by FogRendererMixin. */
    public static double worldLightLevel = 0.0;
    /** True when worldLightLevel reflects the current Overworld sky (used to override vanilla getSkyDarken). */
    public static boolean worldLightSynced = false;

    private SkyHooks() {}

    public static void openChart() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) mc.setScreen(new CelestialChartScreen());
    }

    public static void openCatalog() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) mc.setScreen(new CatalogScreen());
    }

    public static void openConfig() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) mc.setScreen(new SkyConfigScreen(null));
    }

    public static void openLocation() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) mc.setScreen(new LocationScreen(false));
    }

    /**
     * Called from LevelRendererMixin at the head of renderSky. Returns true when the vanilla sky must be cancelled
     * because Cielo Real has already drawn the complete sky for this frame.
     */
    public static boolean renderWorld(Camera camera, float partialTick) {
        return renderWorld(null, camera, partialTick);
    }

    public static boolean renderWorld(com.mojang.blaze3d.vertex.PoseStack pose, Camera camera, float partialTick) {
        activeSky = false;
        worldLightSynced = false;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.level.dimension() != Level.OVERWORLD) return false;
        SkyState state = SkyState.get();
        if (!state.replaceOverworldSky) return false;
        if (mc.player != null && (mc.player.isInWater() || mc.player.isInLava() || mc.player.isInPowderSnow)) return false;
        if (state.clockMode == SkyState.ClockMode.WORLD) {
            state.syncFromWorld(mc.level.getDayTime() + partialTick);
        }
        SkySnapshot snap = SkyModel.compute(state.instant(), state.site());
        Vector3f look = camera.getLookVector();
        Vector3f up = camera.getUpVector();
        // Minecraft world axes: +X east, +Y up, -Z north  ->  horizontal (East, North, Up)
        double[] fwd = { look.x(), -look.z(), look.y() };
        double[] upH = { up.x(), -up.z(), up.y() };
        if (state.telescopeActive) {
            state.liveTelescopeAltDeg = (float) Math.toDegrees(Math.asin(Astro.clamp(fwd[2], -1.0, 1.0)));
            state.liveTelescopeAzDeg = (float) Astro.norm360(Math.toDegrees(Math.atan2(fwd[0], fwd[1])));
        }
        int fbW = Math.max(1, mc.getWindow().getWidth()), fbH = Math.max(1, mc.getWindow().getHeight());
        boolean scoping = mc.player != null && mc.player.isScoping();
        boolean tele = state.telescopeActive;
        // Real optical FOV: telescope smoothly interpolates to AFOV / M; spyglass uses 0.10x base FOV.
        double fov = tele ? state.smoothTelescopeFov : mc.options.fov().get() * (scoping ? 0.10 : 1.0);
        ChartMath.Proj proj = ChartMath.Proj.fromForwardUp(fwd, upH, fov, fbW, fbH);
        SkyGL.Options opt = new SkyGL.Options();
        // Constellation lines belong to the Carta Celeste only, never to the Overworld sky.
        opt.lines = false;
        opt.meteors = true;
        opt.scoping = scoping || tele;
        // Automatically engage the 8K HD Moon texture when zoomed in with the spyglass or telescope.
        opt.hdMoon = state.hdMoon || scoping || tele;
        // Optical magnitude gain: 0.0 for naked eye; +2.4 mag with spyglass; telescope uses D_mm formula (2 + 5 log10 D).
        opt.telescopeMagBoost = tele ? state.telescopeMagBoost() : (scoping ? 2.4 : 0.0);
        // Allow viewing stars and planets below the geometric horizon when the player climbs to high altitude.
        double altAboveGround = mc.player == null ? 0.0 : Math.max(0.0, mc.player.getY() - 64.0);
        double dipDeg = Math.min(28.0, 1.5 + altAboveGround * 0.12);
        opt.minSinAlt = -Math.sin(Math.toRadians(dipDeg));
        // Vanilla rain/thunder levels drive photometric extinction and sky overcast.
        opt.weather = Math.max(mc.level.getRainLevel(partialTick), mc.level.getThunderLevel(partialTick));
        // --- World light level driven by the mod's Sun and Moon position ---
        // 0 = full night (stars at max brightness), 1 = full day (stars heavily dimmed).
        double wll = computeWorldLight(snap);
        worldLightLevel = wll;
        worldLightSynced = true;
        opt.worldLightLevel = wll;
        SkyGL.get().render(snap, proj, opt);
        if (pose != null) {
            com.norelys.cieloreal.stellarium.CelestialSkyRenderer.get().renderAfterSky(pose, camera, snap);
        }
        activeSky = !SkyGL.get().failed();
        return true;
    }

    /** 0 = full night .. 1 = full day, from the mod's Sun/Moon position. Shared with fog and terrain light. */
    public static double computeWorldLight(SkySnapshot snap) {
        double sunAltDeg = snap.sunAltDeg();
        double sunLight = sunAltDeg > 0.0 ? Math.sin(Math.toRadians(sunAltDeg)) : 0.0;
        double twilight = sunAltDeg > -18.0 ? Math.max(0.0, Math.sin(Math.toRadians(sunAltDeg + 18.0))) : 0.0;
        double moonLight = 0.0;
        if (snap.moon != null) {
            double altDeg = snap.moon.altRad * Astro.RAD2DEG;
            double phase = Math.pow(Astro.clamp(snap.moon.illumination, 0.0, 1.0), 2.0); // new moon ~dark, full moon bright
            double up = SkyPhotometry.smoothstep(-2.0, 12.0, altDeg)
                    * Math.pow(Math.max(0.0, Math.sin(Math.max(0.0, snap.moon.altRad))), 0.6);
            moonLight = 0.38 * phase * up; // full moon high in the sky ~ 0.38 (never daylight-bright)
        }
        double dayLight = Math.min(1.0, sunLight + twilight * 0.5);
        // Moonlight only matters at night; in daylight the Sun dominates.
        return Math.min(1.0, Math.max(dayLight, moonLight * (1.0 - Math.min(1.0, dayLight * 1.2))));
    }

    /** Horizon fog colour matching the Cielo Real sky dome in the camera's view direction, or null when inactive. */
    public static float[] fogColor(Camera camera) {
        if (!activeSky) return null;
        SkyPalette p = SkyGL.lastPalette();
        if (p == null || camera == null) return null;
        Vector3f look = camera.getLookVector();
        // Minecraft world axes: +X east, -Z north.
        return p.horizonColorAt(look.x(), -look.z());
    }

    /** Cloud tint matching the current sky (twilight, moonlight, overcast), or null when vanilla should keep its own. */
    public static Vec3 cloudColor() {
        if (!activeSky) return null;
        SkyPalette p = SkyGL.lastPalette();
        if (p == null) return null;
        return new Vec3(p.cloudColor[0], p.cloudColor[1], p.cloudColor[2]);
    }

    /** Runs every client tick while a world is loaded: advances the sky clock, handles telescope exit, opens onboarding once. */
    public static void onClientTick(Minecraft mc) {
        if (mc.player == null || mc.level == null) {
            SkyState.get().telescopeActive = false;
            worldLightSynced = false;
            resetOnboarding();
            return;
        }
        if (SkyState.get().telescopeActive && mc.player.isShiftKeyDown()) {
            SkyState.get().telescopeActive = false;
        }
        SkyState st = SkyState.get();
        st.tick();
        // Keep the world light level (fog, terrain brightness) synced with the mod's sky every tick.
        if (st.clockMode == SkyState.ClockMode.WORLD) st.syncFromWorld(mc.level.getDayTime());
        if (mc.level.dimension() == Level.OVERWORLD && st.replaceOverworldSky) {
            worldLightLevel = computeWorldLight(SkyModel.compute(st.instant(), st.site()));
            worldLightSynced = true;
        } else {
            worldLightSynced = false;
        }
        if (!joinedChecked) {
            joinedChecked = true;
            pendingLocation = !SkyState.get().isConfigured();
            onboardDelay = 30;
        }
        if (pendingLocation) {
            if (SkyState.get().isConfigured()) { pendingLocation = false; return; }
            if (onboardDelay > 0) onboardDelay--;
            if (onboardDelay <= 0 && mc.screen == null) {
                pendingLocation = false;
                mc.setScreen(new LocationScreen(true));
            }
        }
    }
    public static void resetOnboarding() { joinedChecked = false; pendingLocation = false; onboardDelay = 0; }
}
