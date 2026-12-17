package com.norelys.cieloreal.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.math.Axis;
import com.norelys.cieloreal.block.TelescopeBlockEntity;
import com.norelys.cieloreal.block.TelescopePartBlock;
import com.norelys.cieloreal.block.TelescopePartBlock.EyepieceType;
import com.norelys.cieloreal.block.TelescopePartBlock.MountType;
import com.norelys.cieloreal.block.TelescopePartBlock.TubeType;
import com.norelys.cieloreal.SkyState;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL20;

/**
 * Fully procedural, animated 3D telescope renderer (70/600 ED-style refractor on a white HEQ5-style
 * equatorial mount, alt-azimuth mount or GoTo mount).
 * <p>
 * Every visible part is generated here with smooth cylinders, beams, rings, knurled knobs and flexible
 * cables, lit with a simple Blinn-Phong model that follows the Cielo Real day/night/moonlight level:
 * tripod with telescoping legs, spreader and accessory tray; HEQ5-style white equatorial head with
 * latitude knob, motor box, hand controller with coiled cable; two-disc counterweight stack that
 * slides along the counterweight bar as the tube altitude changes; ED80-style white OTA with dew shield,
 * front lens reflections, tube rings, dovetail, finder scope, dual-speed Crayford focuser, 90-degree
 * star diagonal, eyepiece, plus slowly rotating focuser and slow-motion knobs.
 */
public class TelescopeBlockEntityRenderer implements BlockEntityRenderer<TelescopeBlockEntity> {
    private static final float CX = 0.5f, CZ = 0.5f, PY = 0.65625f, GROUND = -1.0f;

    /** Key light (world axes: +X east, +Y up, +Z south). */
    private static final float LX = 0.35f, LY = 0.86f, LZ = 0.37f;
    /** Soft fill light from the opposite side. */
    private static final float FX = -0.646f, FY = 0.294f, FZ = -0.705f;

    private static final class Mat {
        final float r, g, b, spec, shin, em;
        Mat(float r, float g, float b, float spec, float shin, float em) {
            this.r = r; this.g = g; this.b = b; this.spec = spec; this.shin = shin; this.em = em;
        }
    }

    private static final Mat WHITE = new Mat(0.91f, 0.92f, 0.94f, 0.42f, 34f, 0f);
    private static final Mat WHITE_WARM = new Mat(0.87f, 0.87f, 0.88f, 0.34f, 26f, 0f);
    private static final Mat BLACK = new Mat(0.055f, 0.06f, 0.07f, 0.38f, 40f, 0f);
    private static final Mat DARK = new Mat(0.13f, 0.14f, 0.16f, 0.30f, 30f, 0f);
    private static final Mat GRAY = new Mat(0.30f, 0.32f, 0.35f, 0.25f, 22f, 0f);
    private static final Mat SILVER = new Mat(0.74f, 0.77f, 0.82f, 0.90f, 70f, 0f);
    private static final Mat STEEL = new Mat(0.52f, 0.55f, 0.61f, 0.72f, 55f, 0f);
    private static final Mat BRASS = new Mat(0.80f, 0.64f, 0.30f, 0.65f, 50f, 0f);
    private static final Mat GREEN = new Mat(0.22f, 0.58f, 0.31f, 0.35f, 30f, 0.02f);
    private static final Mat RUBBER = new Mat(0.028f, 0.03f, 0.034f, 0.05f, 8f, 0f);
    private static final Mat GLASS = new Mat(0.015f, 0.035f, 0.075f, 1.0f, 110f, 0.02f);
    private static final Mat GLASS_HI = new Mat(0.22f, 0.46f, 0.68f, 1.0f, 120f, 0.30f);
    private static final Mat GLASS_COAT = new Mat(0.06f, 0.16f, 0.22f, 1.0f, 120f, 0.08f);
    private static final Mat LCD = new Mat(0.42f, 0.62f, 0.58f, 0.0f, 4f, 0.55f);
    private static final Mat LED_RED = new Mat(0.95f, 0.15f, 0.08f, 0f, 4f, 0.9f);
    private static final Mat LED_GREEN = new Mat(0.25f, 0.95f, 0.35f, 0f, 4f, 0.85f);
    private static final Mat BTN_LIGHT = new Mat(0.78f, 0.79f, 0.80f, 0.15f, 12f, 0.02f);
    private static final Mat BTN_ORANGE = new Mat(0.88f, 0.42f, 0.12f, 0.15f, 12f, 0.05f);
    private static final Mat BTN_BLUE = new Mat(0.22f, 0.44f, 0.74f, 0.15f, 12f, 0.03f);

    public TelescopeBlockEntityRenderer(BlockEntityRendererProvider.Context ctx) {}

    @Override
    public void render(TelescopeBlockEntity be, float partialTick, PoseStack pose, MultiBufferSource buf, int light, int overlay) {
        BlockState state = be.getBlockState();
        if (!(state.getBlock() instanceof TelescopePartBlock)) return;
        MountType mount = state.getValue(TelescopePartBlock.MOUNT);
        boolean hasTube = state.getValue(TelescopePartBlock.HAS_TUBE);

        // Environment light: follows the mod's Sun/Moon brightness, with a cool moonlit tint at night.
        float envBase;
        if (SkyHooks.worldLightSynced) envBase = 0.22f + 0.78f * (float) SkyHooks.worldLightLevel;
        else envBase = 0.85f;
        float night = 1.0f - Math.min(1.0f, envBase / 0.85f);
        float er = envBase * (1.0f - 0.20f * night);
        float eg = envBase * (1.0f - 0.09f * night);
        float eb = envBase * (1.0f + 0.06f * night);
        Level lvl = be.getLevel();
        if (lvl != null) {
            float t = lvl.getBrightness(LightLayer.BLOCK, be.getBlockPos().above()) / 15.0f;
            er += 0.55f * t; eg += 0.40f * t; eb += 0.22f * t;
        }

        long timeMs = lvl != null ? lvl.getGameTime() * 50L + (long) (partialTick * 50.0f) : System.currentTimeMillis();
        double tSec = (timeMs % 600000L) / 1000.0;

        int prevProgram = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
        boolean prevBlend = GL11.glIsEnabled(GL11.GL_BLEND);
        boolean prevCull = GL11.glIsEnabled(GL11.GL_CULL_FACE);
        RenderSystem.enableDepthTest();
        RenderSystem.disableCull();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);

        BufferBuilder bb = Tesselator.getInstance().getBuilder();
        bb.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        Draw d = new Draw(bb, er, eg, eb);
        d.m = pose.last().pose();

        renderTripod(d, tSec);
        renderMountStatic(d, mount, be, tSec);

        if (mount == MountType.ALTAZ) {
            // Yaw-rotating alt-az fork head.
            pose.pushPose();
            pose.translate(CX, 0f, CZ);
            pose.mulPose(Axis.YP.rotationDegrees(-be.yawDeg));
            pose.translate(-CX, 0f, -CZ);
            d.m = pose.last().pose();
            renderAltAzHead(d, be, tSec);
            pose.popPose();
            d.m = pose.last().pose();
        } else if (mount == MountType.EQ || mount == MountType.EQ_GOTO) {
            // Equatorial mount builds its own polar / Dec frames with a fixed polar alignment.
            renderEquatorialHead(d, pose, mount, be, tSec, state);
            d.m = pose.last().pose();
        }

        if (hasTube && mount == MountType.ALTAZ) {
            // Alt-az mount: tube rotates with yaw + pitch directly
            pose.pushPose();
            pose.translate(CX, PY, CZ);
            pose.mulPose(Axis.YP.rotationDegrees(-be.yawDeg));
            pose.mulPose(Axis.XP.rotationDegrees(be.pitchDeg));
            d.m = pose.last().pose();
            renderTube(d, state, be, tSec);
            pose.popPose();
            d.m = pose.last().pose();
        }

        if (mount == MountType.EQ_GOTO) {
            renderHandController(d, pose, be, tSec);
            d.m = pose.last().pose();
        }

        BufferUploader.drawWithShader(bb.end());

        if (!prevBlend) GL11.glDisable(GL11.GL_BLEND);
        if (prevCull) GL11.glEnable(GL11.GL_CULL_FACE);
        GL20.glUseProgram(prevProgram);
    }

    // ================================================================== TRIPOD
    private void renderTripod(Draw d, double tSec) {
        // Three telescoping white/silver aluminium legs with black clamps and rubber feet.
        for (int k = 0; k < 3; k++) {
            double a = Math.toRadians(90.0 + 120.0 * k);
            float dx = (float) Math.cos(a), dz = (float) Math.sin(a);
            float ax = CX + dx * 0.095f, ay = -0.050f, az = CZ + dz * 0.095f;
            float kx = CX + dx * 0.245f, ky = -0.585f, kz = CZ + dz * 0.245f;
            float fx = CX + dx * 0.390f, fy = -0.945f, fz = CZ + dz * 0.390f;

            // Upper painted aluminium leg section.
            d.beam(ax, ay, az, kx, ky, kz, 0.036f, 0.024f, WHITE_WARM);
            // Lower steel/aluminium extension.
            d.beam(kx, ky, kz, fx, fy, fz, 0.027f, 0.021f, SILVER);
            // Black clamp collar around the knee with locking lever.
            float c0x = kx - dx * 0.020f, c0y = ky + 0.014f, c0z = kz - dz * 0.020f;
            float c1x = kx + dx * 0.035f, c1y = ky - 0.050f, c1z = kz + dz * 0.035f;
            d.cyl(c0x, c0y, c0z, c1x, c1y, c1z, 0.049f, 0.049f, 16, BLACK, true, true);
            d.beam(kx + dx * 0.015f, ky - 0.012f, kz + dz * 0.015f,
                    kx + dx * 0.085f, ky - 0.010f, kz + dz * 0.085f, 0.010f, 0.014f, DARK);
            // Rubber foot.
            float t0 = 0.92f;
            float sx = kx + (fx - kx) * t0, sy = ky + (fy - ky) * t0, sz = kz + (fz - kz) * t0;
            float gx = CX + dx * 0.405f, gz = CZ + dz * 0.405f;
            d.cyl(sx, sy, sz, gx, GROUND - 0.005f, gz, 0.052f, 0.058f, 16, RUBBER, true, true);
            // Top hinge bracket under the tripod head.
            d.cyl(ax, ay - 0.045f, az, ax, ay + 0.020f, az, 0.040f, 0.040f, 12, BLACK, true, true);
            // Spreader arm.
            float t1 = 0.56f;
            float lx = ax + (fx - ax) * t1, ly = ay + (fy - ay) * t1, lz = az + (fz - az) * t1;
            d.beam(CX + dx * 0.080f, -0.535f, CZ + dz * 0.080f, lx, ly, lz, 0.010f, 0.008f, BLACK);
        }

        // Spreader hub + accessory tray.
        d.cylY(CX, CZ, -0.560f, -0.515f, 0.095f, 0.085f, 22, BLACK, true, true);
        d.cylY(CX, CZ, -0.548f, -0.535f, 0.148f, 0.148f, 30, DARK, true, true);
        d.cylY(CX, CZ, -0.535f, -0.528f, 0.115f, 0.110f, 24, GRAY, true, true);
        d.cylY(CX, CZ, -0.585f, -0.560f, 0.032f, 0.026f, 12, SILVER, true, true);

        // Central pier/column with locking collar.
        d.cylY(CX, CZ, -0.525f, -0.030f, 0.040f, 0.040f, 18, SILVER, true, true);
        d.cylY(CX, CZ, -0.215f, -0.165f, 0.056f, 0.056f, 18, BLACK, true, true);
        d.cylY(CX, CZ, -0.165f, -0.140f, 0.050f, 0.050f, 18, STEEL, true, true);
        d.cylY(CX, CZ, -0.585f, -0.545f, 0.030f, 0.030f, 12, BLACK, true, true);
    }

    // ================================================================== MOUNT (static base)
    private void renderMountStatic(Draw d, MountType mount, TelescopeBlockEntity be, double tSec) {
        // Tripod head adapter.
        d.cylY(CX, CZ, -0.045f, 0.030f, 0.148f, 0.138f, 28, WHITE, true, true);
        d.cylY(CX, CZ, -0.030f, -0.008f, 0.152f, 0.152f, 28, BLACK, true, true);
        d.cylY(CX, CZ, 0.030f, 0.062f, 0.120f, 0.112f, 26, WHITE_WARM, true, true);
        // Azimuth adjustment knobs (two black knurled thumbscrews at the base).
        d.knob(CX - 0.165f, 0.012f, CZ, CX - 0.125f, 0.012f, CZ, 0.026f, 9, be.mountKnobSpin * 0.6f, BLACK, STEEL);
        d.knob(CX + 0.125f, 0.012f, CZ, CX + 0.165f, 0.012f, CZ, 0.026f, 9, -be.mountKnobSpin * 0.6f, BLACK, STEEL);
        // Three leveling bolts around the adapter.
        for (int k = 0; k < 3; k++) {
            double a = Math.toRadians(30.0 + 120.0 * k);
            float px = CX + (float) Math.cos(a) * 0.132f, pz = CZ + (float) Math.sin(a) * 0.132f;
            d.cylY(px, pz, 0.062f, 0.095f, 0.014f, 0.014f, 10, SILVER, true, true);
            d.cylY(px, pz, 0.072f, 0.090f, 0.024f, 0.024f, 12, BLACK, true, true);
        }

        if (mount == MountType.NONE) {
            d.cylY(CX, CZ, 0.062f, 0.085f, 0.105f, 0.100f, 24, SILVER, true, true);
            d.cylY(CX, CZ, 0.085f, 0.105f, 0.035f, 0.030f, 14, STEEL, true, true);
            return;
        }

        if (mount == MountType.ALTAZ) {
            // White alt-az column + base body.
            d.cylY(CX, CZ, 0.060f, 0.215f, 0.098f, 0.088f, 26, WHITE, true, true);
            d.cylY(CX, CZ, 0.200f, 0.238f, 0.116f, 0.112f, 26, WHITE_WARM, true, true);
            d.cylY(CX, CZ, 0.238f, 0.252f, 0.092f, 0.090f, 24, GRAY, true, true);
            d.cylY(CX, CZ, 0.245f, 0.285f, 0.070f, 0.062f, 22, WHITE, true, true);
            // Latitude/azimuth pan handle rod with rubber grip.
            d.cyl(CX + 0.115f, 0.16f, CZ - 0.02f, CX + 0.30f, -0.05f, CZ + 0.10f, 0.014f, 0.014f, 12, STEEL, true, true);
            d.cyl(CX + 0.24f, 0.015f, CZ + 0.06f, CX + 0.32f, -0.075f, CZ + 0.12f, 0.030f, 0.034f, 16, RUBBER, true, true);
        } else {
            // Equatorial latitude wedge at the rear (north) + cantilever arm carrying the polar-axis pivot.
            d.box(CX - 0.100f, 0.058f, CZ - 0.190f, CX + 0.100f, 0.185f, CZ - 0.080f, WHITE);
            d.box(CX - 0.086f, 0.185f, CZ - 0.190f, CX + 0.086f, 0.225f, CZ + 0.140f, WHITE_WARM);
            d.cylX(CX - 0.126f, CX - 0.098f, 0.155f, CZ - 0.135f, 0.036f, 0.036f, 18, BLACK, true, true);
            d.cylX(CX + 0.098f, CX + 0.126f, 0.155f, CZ - 0.135f, 0.036f, 0.036f, 18, BLACK, true, true);
            // Latitude adjustment screw at the back with knurled black knob.
            d.cyl(CX, 0.120f, CZ - 0.190f, CX, 0.120f, CZ - 0.250f, 0.016f, 0.016f, 12, SILVER, true, true);
            d.knob(CX, 0.120f, CZ - 0.250f, CX, 0.120f, CZ - 0.282f, 0.038f, 10, be.mountKnobSpin * 0.4f, BLACK, STEEL);
            // Sturdy pier neck joining the latitude wedge to the polar-axis housing above.
            d.box(CX - 0.088f, 0.200f, CZ + 0.005f, CX + 0.088f, 0.275f, CZ + 0.165f, WHITE_WARM);
            d.box(CX - 0.108f, 0.262f, CZ + 0.040f, CX + 0.108f, 0.306f, CZ + 0.190f, WHITE);
        }
    }

    // ================================================================== ALT-AZ HEAD (yaw frame)
    private void renderAltAzHead(Draw d, TelescopeBlockEntity be, double tSec) {
        // Fork arms rising to the altitude pivot.
        d.box(CX - 0.145f, 0.285f, CZ - 0.060f, CX + 0.145f, 0.345f, CZ + 0.060f, WHITE_WARM);
        d.beam(CX - 0.105f, 0.330f, CZ, CX - 0.095f, PY, CZ, 0.030f, 0.034f, WHITE);
        d.beam(CX + 0.105f, 0.330f, CZ, CX + 0.095f, PY, CZ, 0.030f, 0.034f, WHITE);
        d.cylX(CX - 0.130f, CX + 0.130f, PY, CZ, 0.045f, 0.045f, 20, WHITE_WARM, true, true);
        // Black saddle block at the pivot.
        d.box(CX - 0.075f, PY - 0.060f, CZ - 0.075f, CX + 0.075f, PY + 0.055f, CZ + 0.075f, DARK);
        d.box(CX - 0.060f, PY + 0.045f, CZ - 0.040f, CX + 0.060f, PY + 0.065f, CZ + 0.090f, BLACK);
        // Brass altitude clutch knob + slow-motion knob.
        d.knob(CX - 0.180f, PY, CZ, CX - 0.130f, PY, CZ, 0.042f, 12, be.mountKnobSpin, BLACK, BRASS);
        d.knob(CX + 0.130f, PY, CZ, CX + 0.178f, PY, CZ, 0.034f, 10, -be.mountKnobSpin, BLACK, STEEL);
        // Slow-motion worm gear housing.
        d.cylY(CX + 0.115f, CZ - 0.055f, 0.345f, 0.470f, 0.026f, 0.026f, 14, STEEL, true, true);
        d.knob(CX + 0.115f, 0.470f, CZ - 0.055f, CX + 0.115f, 0.505f, CZ - 0.055f, 0.036f, 10, be.mountKnobSpin * 1.3f, BLACK, BRASS);
        // Green accent ring on the column.
        d.cylY(CX, CZ, 0.262f, 0.276f, 0.074f, 0.074f, 22, GREEN, true, true);
    }



    // ================================================================== EQUATORIAL HEAD (real RA + Dec axes, GEM T-shape)
    /**
     * Real German Equatorial Mount geometry. The polar frame is tilted by (latitude - 90 deg) so local +Y
     * points to the North Celestial Pole and local +Z is the celestial equator on the meridian. The RA axis
     * rotates around local +Y by -raAxisDeg (hour angle), the Dec axis rotates around local +X by -decAxisDeg.
     * The OTA sits on a saddle on the +X end of the Dec shaft, while the counterweight bar is coaxial with the
     * same Dec axis on the opposite (-X) side, so both rotate together around the polar axis.
     */
    private void renderEquatorialHead(Draw d, PoseStack pose, MountType mount, TelescopeBlockEntity be, double tSec, BlockState state) {
        SkyState st = SkyState.get();
        double latDeg = st.site().latitudeDeg();
        float raDeg = be.raAxisDeg;
        float decDeg = be.decAxisDeg;

        final float RA_PIVOT_Y = 0.305f;
        final float RA_PIVOT_Z = CZ + 0.110f; // 0.610: sits on the pier neck above the latitude wedge
        final float DEC_ORIGIN_Y = 0.185f;    // Dec axis crosses the RA axis this far up the polar axis
        final float DEC_SHAFT_X = 0.195f;     // +X end of Dec shaft carrying the saddle and tube
        final float DEC_TUBE_Y = 0.155f;      // tube optical axis above the Dec shaft

        // ---- base/polar frame ----
        pose.pushPose();
        pose.translate(CX, RA_PIVOT_Y, RA_PIVOT_Z);
        d.m = pose.last().pose();

        // Polar frame: local +Y = NCP, local +X = east, local +Z = celestial equator on meridian (south).
        pose.pushPose();
        pose.mulPose(Axis.XP.rotationDegrees((float) (latDeg - 90.0)));
        d.m = pose.last().pose();

        // Static RA housing (connected to the pier neck at the pivot).
        d.cylY(0f, 0f, -0.105f, -0.070f, 0.112f, 0.112f, 28, BLACK, true, true);
        d.cylY(0f, 0f, -0.070f, 0.070f, 0.108f, 0.108f, 28, WHITE, true, true);
        d.cylY(0f, 0f, 0.070f, 0.092f, 0.101f, 0.101f, 28, GREEN, true, true);
        d.cylY(0f, 0f, 0.092f, 0.132f, 0.090f, 0.082f, 28, WHITE_WARM, true, true);
        // Polar scope cover on the rear (-Y, opposite NCP) end (static part of RA housing).
        // The indexing knob rotates with the RA assembly below.

        // ---- RA rotating assembly ----
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(-raDeg));
        d.m = pose.last().pose();
        // Rotating hub emerging from the static RA housing up to the Dec housing.
        d.cylY(0f, 0f, 0.100f, DEC_ORIGIN_Y + 0.072f, 0.080f, 0.074f, 26, WHITE_WARM, true, true);
        d.cylY(0f, 0f, 0.126f, 0.140f, 0.094f, 0.094f, 26, STEEL, true, true);

        if (mount == MountType.EQ_GOTO) {
            // RA motor/electronics box bolted to the side of the RA housing.
            // Lives INSIDE the RA rotating frame so it turns with the mount and never collides
            // with the tube / Dec assembly when the mount crosses the meridian.
            d.box(-0.178f, -0.020f, -0.060f, -0.095f, 0.120f, 0.055f, DARK);
            d.box(-0.183f, 0.000f, -0.030f, -0.176f, 0.095f, 0.025f, GRAY);
            d.box(-0.187f, 0.080f, 0.000f, -0.179f, 0.090f, 0.012f, LED_GREEN);
            d.cylY(-0.125f, 0.040f, -0.095f, -0.070f, 0.016f, 0.016f, 10, SILVER, true, true);
        }

        // Origin at the intersection of the RA and Dec axes.
        pose.pushPose();
        pose.translate(0f, DEC_ORIGIN_Y, 0f);
        d.m = pose.last().pose();

        // Dec bearing housing coaxial with local X (perpendicular to the polar axis), fixed to the RA fork.
        d.cylX(-0.105f, 0.105f, 0f, 0f, 0.074f, 0.074f, 26, WHITE, true, true);
        d.cylX(-0.125f, -0.105f, 0f, 0f, 0.081f, 0.081f, 26, BLACK, true, true);
        d.cylX(0.105f, 0.122f, 0f, 0f, 0.081f, 0.081f, 26, BLACK, true, true);
        d.cylX(0.122f, 0.136f, 0f, 0f, 0.066f, 0.066f, 24, STEEL, true, true);

        // ---- Dec rotating assembly (saddle, tube, counterweight bar) around local X ----
        pose.pushPose();
        pose.mulPose(Axis.XP.rotationDegrees(-decDeg));
        d.m = pose.last().pose();

        // Dec shaft through the housing towards the saddle (+X) and counterweight bar (-X).
        d.cylX(-0.148f, DEC_SHAFT_X + 0.048f, 0f, 0f, 0.034f, 0.032f, 18, STEEL, true, true);
        // Saddle block clamping the dovetail bar under the tube.
        d.box(DEC_SHAFT_X - 0.070f, -0.052f, -0.130f, DEC_SHAFT_X + 0.070f, 0.040f, 0.130f, DARK);
        d.box(DEC_SHAFT_X - 0.055f, 0.020f, -0.108f, DEC_SHAFT_X + 0.055f, 0.047f, 0.108f, BLACK);
        d.cylX(DEC_SHAFT_X + 0.070f, DEC_SHAFT_X + 0.088f, 0f, 0f, 0.030f, 0.026f, 16, BLACK, true, true);

        // Counterweight bar COAXIAL WITH THE DEC AXIS, opposite the tube (-X side).
        final float BAR_LEN = 0.490f;
        d.cylX(-0.134f, -0.158f, 0f, 0f, 0.050f, 0.042f, 20, BLACK, true, true);
        d.cylX(-0.154f, -BAR_LEN, 0f, 0f, 0.022f, 0.020f, 16, SILVER, true, true);
        d.cylX(-BAR_LEN, -BAR_LEN - 0.020f, 0f, 0f, 0.027f, 0.023f, 16, BLACK, true, true);
        if (be.counterweightPos > 0.001f) {
            float slide = Math.max(0f, Math.min(1f, be.counterweightAnim));
            int count = be.counterweightPos >= 0.5f ? 2 : 1;
            float base = 0.265f + 0.080f * slide;
            for (int i = 0; i < count; i++) {
                float xx = -(base + i * 0.078f);
                if (xx - 0.030f < -BAR_LEN) continue; // keep discs seated on the bar before the end cap
                renderCounterweight(d, xx, 0f, 0f, 1f, 0f, 0f, 0.098f, 0.050f, be);
            }
        }

        // OTA on the saddle: its optical axis is local +Z (tube model looks down -Z, pre-rotated 180 deg).
        if (state.getValue(TelescopePartBlock.HAS_TUBE)) {
            pose.pushPose();
            pose.translate(DEC_SHAFT_X, DEC_TUBE_Y, 0f);
            pose.mulPose(Axis.YP.rotationDegrees(180f));
            pose.scale(0.50f, 0.50f, 0.50f);
            d.m = pose.last().pose();
            renderTube(d, state, be, tSec);
            pose.popPose();
            d.m = pose.last().pose();
        }

        pose.popPose(); // dec rotation
        d.m = pose.last().pose();
        pose.popPose(); // dec origin
        d.m = pose.last().pose();
        pose.popPose(); // RA rotation
        d.m = pose.last().pose();
        pose.popPose(); // polar frame
        d.m = pose.last().pose();
        pose.popPose(); // base
        d.m = pose.last().pose();
    }

    /** One realistic silver counterweight disc with chamfered edges, hub and two black locking knobs. */
    private void renderCounterweight(Draw d, float cx, float cy, float cz, float dx, float dy, float dz,
                                     float radius, float thickness, TelescopeBlockEntity be) {
        float half = thickness * 0.5f;
        float a0x = cx - dx * half, a0y = cy - dy * half, a0z = cz - dz * half;
        float b0x = cx + dx * half, b0y = cy + dy * half, b0z = cz + dz * half;
        // Main painted silver-white body with slightly beveled rims.
        d.cyl(a0x, a0y, a0z, cx - dx * half * 0.62f, cy - dy * half * 0.62f, cz - dz * half * 0.62f, radius * 0.90f, radius, 32, WHITE_WARM, true, false);
        d.cyl(cx - dx * half * 0.62f, cy - dy * half * 0.62f, cz - dz * half * 0.62f,
                cx + dx * half * 0.62f, cy + dy * half * 0.62f, cz + dz * half * 0.62f, radius, radius, 32, WHITE, false, false);
        d.cyl(cx + dx * half * 0.62f, cy + dy * half * 0.62f, cz + dz * half * 0.62f, b0x, b0y, b0z, radius, radius * 0.90f, 32, WHITE_WARM, false, true);
        // Dark recessed grooves on the rim.
        d.cyl(cx - dx * (half + 0.002f), cy - dy * (half + 0.002f), cz - dz * (half + 0.002f),
                cx - dx * (half - 0.010f), cy - dy * (half - 0.010f), cz - dz * (half - 0.010f), radius * 0.42f, radius * 0.42f, 24, BLACK, true, false);
        d.cyl(cx + dx * (half - 0.010f), cy + dy * (half - 0.010f), cz + dz * (half - 0.010f),
                cx + dx * (half + 0.004f), cy + dy * (half + 0.004f), cz + dz * (half + 0.004f), radius * 0.42f, radius * 0.40f, 24, BLACK, false, true);
        // Steel hub washer and locking thumbscrew sticking radially.
        d.cyl(cx - dx * (half + 0.012f), cy - dy * (half + 0.012f), cz - dz * (half + 0.012f),
                cx - dx * (half - 0.004f), cy - dy * (half - 0.004f), cz - dz * (half - 0.004f), radius * 0.30f, radius * 0.30f, 20, STEEL, true, true);
        d.cyl(cx + dx * (half - 0.004f), cy + dy * (half - 0.004f), cz + dz * (half - 0.004f),
                cx + dx * (half + 0.014f), cy + dy * (half + 0.014f), cz + dz * (half + 0.014f), radius * 0.30f, radius * 0.28f, 20, STEEL, true, true);

        // Radial orientation basis (perpendicular to bar axis).
        float ux, uy, uz;
        if (Math.abs(dy) < 0.9f) { ux = dz; uy = 0f; uz = -dx; }
        else { ux = 0f; uy = -dz; uz = dy; }
        float ul = (float) Math.sqrt(ux * ux + uy * uy + uz * uz);
        ux /= ul; uy /= ul; uz /= ul;
        float vx = dy * uz - dz * uy, vy = dz * ux - dx * uz, vz = dx * uy - dy * ux;
        // Two black locking knobs fixed to the counterweight rim (no independent spin: counterweight does not auto-rotate).
        double baseA = 0.65;
        for (int k = 0; k < 2; k++) {
            double a = baseA + k * Math.PI * 0.5;
            float rx = (float) (Math.cos(a) * ux + Math.sin(a) * vx);
            float ry = (float) (Math.cos(a) * uy + Math.sin(a) * vy);
            float rz = (float) (Math.cos(a) * uz + Math.sin(a) * vz);
            d.cyl(cx + rx * (radius * 0.92f), cy + ry * (radius * 0.92f), cz + rz * (radius * 0.92f),
                    cx + rx * (radius * 1.13f), cy + ry * (radius * 1.13f), cz + rz * (radius * 1.13f),
                    0.013f, 0.020f, 12, BLACK, true, true);
            d.cyl(cx + rx * (radius * 1.13f), cy + ry * (radius * 1.13f), cz + rz * (radius * 1.13f),
                    cx + rx * (radius * 1.18f), cy + ry * (radius * 1.18f), cz + rz * (radius * 1.18f),
                    0.021f, 0.018f, 12, DARK, true, true);
        }
    }

    // ================================================================== TUBE ASSEMBLY (pivot frame)
    private void renderTube(Draw d, BlockState state, TelescopeBlockEntity be, double tSec) {
        TubeType tubeType = state.getValue(TelescopePartBlock.TUBE_TYPE);
        if (tubeType == TubeType.REFLECTOR_110_900) {
            renderReflectorTube(d, state, be, tSec);
            return;
        }
        boolean hasDiagonal = state.getValue(TelescopePartBlock.HAS_DIAGONAL);
        EyepieceType eye = state.getValue(TelescopePartBlock.EYEPIECE);
        float spin = be.focusKnobSpin;

        // --- Main white OTA tube ---
        d.cylZ(0f, 0f, -0.62f, 0.40f, 0.152f, 0.152f, 32, WHITE, true, true);
        // Subtle green brand band near the dew shield.
        d.cylZ(0f, 0f, -0.612f, -0.592f, 0.1545f, 0.1545f, 32, GREEN, true, true);
        // Rear cell black ring.
        d.cylZ(0f, 0f, 0.395f, 0.440f, 0.158f, 0.150f, 32, BLACK, true, true);

        // --- Dew shield with black front rim and glossy multi-coated objective lens ---
        d.cylZ(0f, 0f, -1.050f, -0.620f, 0.176f, 0.176f, 36, WHITE, false, true);
        d.cylZ(0f, 0f, -0.640f, -0.622f, 0.1785f, 0.1785f, 36, BLACK, true, true);
        d.ringZ(0f, 0f, -1.078f, -1.048f, 0.182f, 0.164f, 36, BLACK);
        d.ringZ(0f, 0f, -1.058f, -1.042f, 0.166f, 0.152f, 36, DARK);
        // Lens disc (front face at z = -1.045) with coating tint and reflection spots.
        d.cylZ(0f, 0f, -1.046f, -1.038f, 0.152f, 0.152f, 32, GLASS, true, false);
        d.cylZ(-0.010f, 0f, -1.048f, -1.046f, 0.105f, 0.105f, 28, GLASS_COAT, true, false);
        d.cylZ(0.042f, 0.040f, -1.050f, -1.047f, 0.040f, 0.040f, 18, GLASS_HI, true, false);
        d.cylZ(0.056f, 0.052f, -1.052f, -1.050f, 0.018f, 0.018f, 14, LED_GREEN, true, false);

        // --- Two black tube rings with silver mounting bolts ---
        for (float rz : new float[]{-0.34f, 0.06f}) {
            d.cylZ(0f, 0f, rz, rz + 0.060f, 0.166f, 0.166f, 32, BLACK, true, true);
            d.cylX(-0.178f, -0.150f, 0.015f, rz + 0.030f, 0.018f, 0.018f, 12, STEEL, true, true);
            d.cylX(0.150f, 0.178f, 0.015f, rz + 0.030f, 0.018f, 0.018f, 12, STEEL, true, true);
            d.box(-0.070f, -0.205f, rz + 0.010f, 0.070f, -0.155f, rz + 0.050f, BLACK);
        }
        // Black dovetail bar under the tube.
        d.box(-0.058f, -0.240f, -0.420f, 0.058f, -0.205f, 0.200f, DARK);
        d.box(-0.042f, -0.255f, -0.360f, 0.042f, -0.238f, 0.140f, BLACK);

        // --- Finder scope on a bracket (top of tube) ---
        d.box(-0.045f, 0.150f, -0.235f, 0.045f, 0.190f, -0.180f, BLACK);
        d.box(-0.040f, 0.190f, -0.205f, 0.040f, 0.212f, -0.190f, DARK);
        d.cylZ(0f, 0.246f, -0.410f, 0.030f, 0.038f, 0.038f, 22, WHITE, false, false);
        d.cylZ(0f, 0.246f, -0.460f, -0.410f, 0.044f, 0.044f, 22, BLACK, false, true);
        d.ringZ(0f, 0.246f, -0.470f, -0.458f, 0.046f, 0.036f, 22, BLACK);
        d.cylZ(0f, 0.246f, -0.462f, -0.456f, 0.035f, 0.035f, 20, GLASS, true, false);
        d.cylZ(0.012f, 0.250f, -0.464f, -0.462f, 0.010f, 0.010f, 10, GLASS_HI, true, false);
        d.cylZ(0f, 0.246f, 0.030f, 0.062f, 0.042f, 0.040f, 22, BLACK, true, true);
        d.cylZ(0f, 0.246f, 0.062f, 0.092f, 0.030f, 0.034f, 18, RUBBER, true, true);
        // Finder rings.
        d.cylZ(0f, 0.246f, -0.330f, -0.305f, 0.046f, 0.046f, 22, BLACK, true, true);
        d.cylZ(0f, 0.246f, -0.095f, -0.070f, 0.046f, 0.046f, 22, BLACK, true, true);
        // Finder adjustment screws.
        d.cylY(0f, -0.318f, 0.310f, 0.338f, 0.010f, 0.012f, 10, SILVER, true, true);
        d.cylY(0f, -0.082f, 0.310f, 0.338f, 0.010f, 0.012f, 10, SILVER, true, true);

        // --- Dual-speed Crayford focuser at the rear ---
        d.cylZ(0f, 0f, 0.440f, 0.475f, 0.135f, 0.128f, 28, BLACK, true, true);
        d.cylZ(0f, 0f, 0.475f, 0.590f, 0.128f, 0.108f, 28, DARK, true, true);
        d.cylZ(0f, 0f, 0.590f, 0.612f, 0.104f, 0.104f, 28, BLACK, true, true);
        d.cylZ(0f, 0f, 0.612f, 0.620f, 0.084f, 0.084f, 24, SILVER, true, true);
        // Chrome drawtube.
        d.cylZ(0f, 0f, 0.612f, 0.815f, 0.074f, 0.074f, 26, STEEL, false, false);
        // Crayford roller housing block under the focuser body.
        d.box(-0.055f, -0.165f, 0.500f, 0.055f, -0.115f, 0.570f, BLACK);
        d.box(-0.038f, -0.178f, 0.520f, 0.038f, -0.150f, 0.552f, STEEL);

        // Dual-speed focus knobs on the right side (+X) and fine knob on the left.
        d.cylX(0.090f, 0.195f, -0.035f, 0.530f, 0.016f, 0.016f, 12, STEEL, true, true);
        d.knob(0.112f, -0.035f, 0.530f, 0.156f, -0.035f, 0.530f, 0.056f, 14, spin, BLACK, STEEL);
        d.knob(0.166f, -0.035f, 0.530f, 0.198f, -0.035f, 0.530f, 0.030f, 10, spin * 2.2f, SILVER, DARK);
        d.cylX(-0.195f, -0.090f, -0.035f, 0.530f, 0.013f, 0.013f, 12, STEEL, true, true);
        d.knob(-0.156f, -0.035f, 0.530f, -0.112f, -0.035f, 0.530f, 0.032f, 10, -spin * 1.5f, BLACK, STEEL);
        // Focus lock thumbscrew on top of focuser.
        d.cylY(0f, 0.520f, 0.085f, 0.135f, 0.012f, 0.018f, 10, SILVER, true, true);

        // --- 90-degree star diagonal and eyepiece ---
        if (hasDiagonal) {
            d.cylZ(0f, 0f, 0.815f, 0.835f, 0.060f, 0.060f, 22, SILVER, true, true);
            d.cylZ(0f, 0f, 0.835f, 0.905f, 0.056f, 0.056f, 22, BLACK, true, true);
            d.box(-0.050f, -0.025f, 0.825f, 0.050f, 0.060f, 0.915f, BLACK);
            // Vertical eyepiece barrel.
            d.cylY(0f, 0.872f, 0.060f, 0.135f, 0.044f, 0.042f, 20, BLACK, true, true);
            d.cylY(0f, 0.872f, 0.135f, 0.150f, 0.046f, 0.046f, 20, BRASS, true, true);
            d.knob(0.040f, 0.872f, 0.100f, 0.082f, 0.872f, 0.100f, 0.018f, 8, spin * 0.5f, SILVER, STEEL);
            if (eye != EyepieceType.NONE) renderEyepiece(d, 0f, 0.150f, 0.872f, true, eye);
        } else if (eye != EyepieceType.NONE) {
            // Eyepiece inserted straight into the drawtube.
            renderEyepiece(d, 0f, 0f, 0.815f, false, eye);
        } else {
            // Open drawtube: dark interior and chrome rim.
            d.ringZ(0f, 0f, 0.815f, 0.826f, 0.075f, 0.064f, 24, SILVER);
            d.cylZ(0f, 0f, 0.818f, 0.822f, 0.064f, 0.064f, 22, RUBBER, true, false);
        }
    }

    /** Eyepiece: black barrel, colored magnification band, brass ring and rubber eyecup with lens. */
    private void renderEyepiece(Draw d, float x, float y, float z, boolean vertical, EyepieceType type) {
        Mat band = type == EyepieceType.MM8 ? BTN_ORANGE : GREEN;
        float len1 = 0.075f, len2 = 0.018f, len3 = 0.036f;
        if (vertical) {
            d.cylY(x, z, y, y + len1, 0.042f, 0.042f, 20, BLACK, true, false);
            d.cylY(x, z, y + 0.020f, y + 0.020f + len2, 0.0435f, 0.0435f, 20, band, true, true);
            d.cylY(x, z, y + len1, y + len1 + 0.016f, 0.044f, 0.044f, 20, BRASS, true, true);
            float y2 = y + len1 + 0.016f;
            d.cylY(x, z, y2, y2 + len3, 0.046f, 0.056f, 20, RUBBER, true, false);
            d.ringY(x, z, y2 + len3, y2 + len3 + 0.008f, 0.057f, 0.046f, 20, RUBBER);
            d.cylY(x, z, y2 + len3 - 0.006f, y2 + len3 - 0.002f, 0.044f, 0.044f, 18, GLASS, true, false);
        } else {
            d.cylZ(x, y, z, z + len1, 0.042f, 0.042f, 20, BLACK, true, false);
            d.cylZ(x, y, z + 0.020f, z + 0.020f + len2, 0.0435f, 0.0435f, 20, band, true, true);
            d.cylZ(x, y, z + len1, z + len1 + 0.016f, 0.044f, 0.044f, 20, BRASS, true, true);
            float z2 = z + len1 + 0.016f;
            d.cylZ(x, y, z2, z2 + len3, 0.046f, 0.056f, 20, RUBBER, true, false);
            d.ringZ(x, y, z2 + len3, z2 + len3 + 0.008f, 0.057f, 0.046f, 20, RUBBER);
            d.cylZ(x, y, z2 + len3 - 0.006f, z2 + len3 - 0.002f, 0.044f, 0.044f, 18, GLASS, true, false);
        }
    }

    // ================================================================== REFLECTOR TUBE (Newtoniano 110/900 mm, f/8.2)
    /**
     * Tubo reflector abierto (Newtoniano): espejo primario en el fondo, espejo secundario al frente
     * sostenido por araña de 4 púas, enfocador y ocular en el costado (+X), buscador en el costado opuesto (-X).
     * El tubo mira hacia -Z (eje óptico). Coordenadas locales: X=derecha, Y=arriba, Z=hacia adelante del tubo.
     */
    private void renderReflectorTube(Draw d, BlockState state, TelescopeBlockEntity be, double tSec) {
        EyepieceType eye = state.getValue(TelescopePartBlock.EYEPIECE);
        float spin = be.focusKnobSpin;

        // --- Tubo principal abierto (radio exterior 0.18, largo ~1.4 unidades, sin tapa frontal cerrada).
        float tubeR = 0.18f;
        float zFront = -0.65f;   // frente (espejo secundario)
        float zBack = 0.75f;     // fondo (espejo primario)
        d.cylZ(0f, 0f, zFront, zBack, tubeR, tubeR, 32, WHITE, false, false);
        // Anillo del espejo secundario en el frente.
        d.ringZ(0f, 0f, zFront - 0.035f, zFront + 0.020f, tubeR + 0.015f, tubeR - 0.005f, 32, BLACK);
        // Celda trasera del espejo primario.
        d.cylZ(0f, 0f, zBack - 0.050f, zBack + 0.040f, tubeR + 0.020f, tubeR, 32, DARK, true, true);

        // --- Espejo primario en el fondo (z = +0.45): disco oscuro con celda de retención.
        float zPrim = 0.45f;
        d.cylZ(0f, 0f, zPrim - 0.045f, zPrim, tubeR * 0.95f, tubeR * 0.70f, 32, BLACK, true, false); // celda
        d.cylZ(0f, 0f, zPrim, zPrim + 0.020f, tubeR * 0.88f, tubeR * 0.88f, 30, DARK, false, true);   // disco primario

        // --- Espejo secundario pequeño (z = -0.40) + araña de 4 púas desde el anillo frontal.
        float zSec = -0.40f;
        float secR = 0.035f;
        d.cylZ(0f, 0f, zSec - 0.015f, zSec + 0.015f, secR, secR, 16, SILVER, true, true); // espejo secundario
        for (int k = 0; k < 4; k++) {
            double a = Math.toRadians(45.0 + 90.0 * k);
            float dx = (float) Math.cos(a), dz = (float) Math.sin(a);
            float ax = dx * (tubeR - 0.012f), az = dz * (tubeR - 0.012f);
            float bx = dx * secR * 0.55f, bz = dz * secR * 0.55f;
            d.cyl(ax, az, zFront + 0.025f, bx, bz, zSec - 0.015f, 0.008f, 0.008f, 10, STEEL, true, true);
        }

        // --- Enfocador en el costado (+X): tubo corto hacia afuera con ocular lateral.
        float focX = tubeR + 0.025f;
        d.cylX(tubeR, focX + 0.055f, 0f, 0f, 0.036f, 0.036f, 18, BLACK, true, true);  // cuerpo del enfocador
        d.cylX(focX + 0.055f, focX + 0.115f, 0f, 0f, 0.031f, 0.031f, 16, DARK, true, true); // drawtube
        d.cylX(focX + 0.115f, focX + 0.130f, 0f, 0f, 0.027f, 0.027f, 14, SILVER, true, true);
        // Ocular lateral (apunta hacia +X).
        float oX = focX + 0.130f;
        float oLen1 = 0.075f, oLen2 = 0.018f, oLen3 = 0.036f;
        Mat oBand = eye == EyepieceType.MM8 ? BTN_ORANGE : GREEN;
        d.cylX(oX, oX + oLen1, 0f, 0f, 0.042f, 0.042f, 20, BLACK, true, false);
        d.cylX(oX + 0.020f, oX + 0.020f + oLen2, 0f, 0f, 0.0435f, 0.0435f, 20, oBand, true, true);
        d.cylX(oX + oLen1, oX + oLen1 + 0.016f, 0f, 0f, 0.044f, 0.044f, 20, BRASS, true, true);
        float oX2 = oX + oLen1 + 0.016f;
        d.cylX(oX2, oX2 + oLen3, 0f, 0f, 0.046f, 0.056f, 20, RUBBER, true, false);
        d.cylX(oX2 + oLen3, oX2 + oLen3 + 0.008f, 0f, 0f, 0.057f, 0.046f, 20, RUBBER, true, true);
        d.cylX(oX2 + oLen3 - 0.006f, oX2 + oLen3 - 0.002f, 0f, 0f, 0.044f, 0.044f, 18, GLASS, true, false);
        // Knob de enfoque.
        d.knob(focX + 0.030f, -0.050f, 0f, focX + 0.070f, -0.050f, 0f, 0.030f, 10, spin, BLACK, STEEL);

        // --- Buscador en el costado opuesto (-X), ligeramente arriba.
        d.cylX(-tubeR, -tubeR - 0.42f, 0.10f, 0f, 0.024f, 0.024f, 16, BLACK, true, false); // buscador
        d.cylX(-tubeR - 0.42f, -tubeR - 0.47f, 0.10f, 0f, 0.030f, 0.030f, 16, DARK, false, true);
        d.cylX(-tubeR - 0.47f, -tubeR - 0.485f, 0.10f, 0f, 0.034f, 0.026f, 16, BLACK, true, true);
        d.cylX(-tubeR - 0.47f, -tubeR - 0.488f, 0.10f, 0f, 0.026f, 0.026f, 14, GLASS, true, false);
    }

    // ================================================================== HAND CONTROLLER (GoTo)
    private void renderHandController(Draw d, PoseStack pose, TelescopeBlockEntity be, double tSec) {
        // Hangs from the right-front side of the tripod head and gently sways.
        float phase = (float) (be.getBlockPos().getX() * 0.73 + be.getBlockPos().getZ() * 0.41);
        float sway = (float) Math.sin(tSec * 1.15 + phase) * 2.2f + be.slewAnim * 1.2f;
        float hx = CX + 0.255f, hy = -0.155f, hz = CZ - 0.045f;

        // Coiled cable from the mount underside down to the top of the controller.
        float hx2 = hx + (float) Math.sin(Math.toRadians(sway)) * 0.05f;
        float hz2 = hz;
        d.coilCable(CX + 0.105f, 0.015f, CZ + 0.010f,
                CX + 0.235f, -0.015f, CZ + 0.140f,
                hx2 + 0.090f, hy + 0.080f, hz2 - 0.090f,
                hx2, hy + 0.006f, hz2,
                54, 0.0075f, 0.011f, 5f, 5, RUBBER);

        pose.pushPose();
        pose.translate(hx, hy, hz);
        pose.mulPose(Axis.YP.rotationDegrees(-24f));
        pose.mulPose(Axis.ZP.rotationDegrees(sway));
        pose.mulPose(Axis.XP.rotationDegrees(7f));
        d.m = pose.last().pose();

        // Controller body hanging down from the origin (top pivot).
        float w = 0.052f, h = 0.192f, t = 0.018f;
        d.box(-w, -h, -t, w, 0f, t, DARK);
        d.box(-w + 0.004f, -h + 0.005f, -t - 0.003f, w - 0.004f, -0.004f, -t, GRAY);
        // LCD screen with dark bezel.
        d.box(-0.038f, -0.060f, -t - 0.006f, 0.038f, -0.022f, -t - 0.003f, BLACK);
        d.box(-0.033f, -0.055f, -t - 0.007f, 0.033f, -0.027f, -t - 0.005f, LCD);
        // Row of tiny status LEDs under the screen.
        d.box(0.020f, -0.072f, -t - 0.006f, 0.030f, -0.065f, -t - 0.004f, LED_RED);
        d.box(0.006f, -0.072f, -t - 0.006f, 0.016f, -0.065f, -t - 0.004f, LED_GREEN);
        // Button grid (5 rows x 3 columns) with realistic colors.
        Mat[] rowMats = {BTN_LIGHT, BTN_LIGHT, BTN_BLUE, BTN_LIGHT, BTN_ORANGE};
        for (int r = 0; r < 5; r++) {
            for (int c = 0; c < 3; c++) {
                float bx = -0.030f + c * 0.030f;
                float by = -0.098f - r * 0.017f;
                d.box(bx - 0.008f, by - 0.007f, -t - 0.006f, bx + 0.008f, by + 0.007f, -t - 0.003f, rowMats[r]);
            }
        }
        // Cable plug on top of the controller.
        d.cylY(0f, 0f, 0.000f, 0.020f, 0.014f, 0.012f, 12, BLACK, true, true);
        pose.popPose();
    }

    // ================================================================== LOW-LEVEL MESH DRAWING
    private static final class Draw {
        final BufferBuilder bb;
        final float er, eg, eb;
        Matrix4f m;

        Draw(BufferBuilder bb, float er, float eg, float eb) {
            this.bb = bb; this.er = er; this.eg = eg; this.eb = eb;
        }

        private static float clamp01(float v) { return v < 0f ? 0f : (v > 1f ? 1f : v); }

        void quad(float x0, float y0, float z0, float x1, float y1, float z1,
                  float x2, float y2, float z2, float x3, float y3, float z3,
                  float nx, float ny, float nz, Mat mt) {
            Matrix4f mm = this.m;
            float wnx = mm.m00() * nx + mm.m10() * ny + mm.m20() * nz;
            float wny = mm.m01() * nx + mm.m11() * ny + mm.m21() * nz;
            float wnz = mm.m02() * nx + mm.m12() * ny + mm.m22() * nz;
            float nl = (float) Math.sqrt(wnx * wnx + wny * wny + wnz * wnz);
            if (nl < 1e-6f) { wnx = 0f; wny = 1f; wnz = 0f; nl = 1f; }
            wnx /= nl; wny /= nl; wnz /= nl;

            float cx = (x0 + x1 + x2 + x3) * 0.25f;
            float cy = (y0 + y1 + y2 + y3) * 0.25f;
            float cz = (z0 + z1 + z2 + z3) * 0.25f;
            float wcx = mm.m00() * cx + mm.m10() * cy + mm.m20() * cz + mm.m30();
            float wcy = mm.m01() * cx + mm.m11() * cy + mm.m21() * cz + mm.m31();
            float wcz = mm.m02() * cx + mm.m12() * cy + mm.m22() * cz + mm.m32();
            float vl = (float) Math.sqrt(wcx * wcx + wcy * wcy + wcz * wcz);
            if (vl < 1e-5f) vl = 1f;
            float vx = -wcx / vl, vy = -wcy / vl, vz = -wcz / vl;

            float diff = Math.max(0f, wnx * LX + wny * LY + wnz * LZ);
            float fill = Math.max(0f, wnx * FX + wny * FY + wnz * FZ);
            float hemi = 0.50f + 0.50f * (wny * 0.5f + 0.5f);
            float hx = LX + vx, hy = LY + vy, hz = LZ + vz;
            float hl = (float) Math.sqrt(hx * hx + hy * hy + hz * hz);
            float ndh = hl > 1e-6f ? Math.max(0f, (wnx * hx + wny * hy + wnz * hz) / hl) : 0f;
            float spec = (float) Math.pow(ndh, mt.shin) * mt.spec;

            float lit = 0.34f * hemi + 0.72f * diff + 0.14f * fill;
            float rr = clamp01(mt.r * lit * er + spec * (0.55f + 0.45f * er) + mt.r * mt.em);
            float gg = clamp01(mt.g * lit * eg + spec * (0.55f + 0.45f * eg) + mt.g * mt.em);
            float bbv = clamp01(mt.b * lit * eb + spec * (0.55f + 0.45f * eb) + mt.b * mt.em);

            bb.vertex(mm, x0, y0, z0).color(rr, gg, bbv, 1f).endVertex();
            bb.vertex(mm, x1, y1, z1).color(rr, gg, bbv, 1f).endVertex();
            bb.vertex(mm, x2, y2, z2).color(rr, gg, bbv, 1f).endVertex();
            bb.vertex(mm, x3, y3, z3).color(rr, gg, bbv, 1f).endVertex();
        }

        void box(float x0, float y0, float z0, float x1, float y1, float z1, Mat mt) {
            quad(x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0, 0, 1, 0, mt);
            quad(x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1, 0, -1, 0, mt);
            quad(x0, y0, z0, x0, y1, z0, x1, y1, z0, x1, y0, z0, 0, 0, -1, mt);
            quad(x1, y0, z1, x1, y1, z1, x0, y1, z1, x0, y0, z1, 0, 0, 1, mt);
            quad(x0, y0, z1, x0, y1, z1, x0, y1, z0, x0, y0, z0, -1, 0, 0, mt);
            quad(x1, y0, z0, x1, y1, z0, x1, y1, z1, x1, y0, z1, 1, 0, 0, mt);
        }

        void beam(float ax, float ay, float az, float bx, float by, float bz, float hw, float hd, Mat mt) {
            float dx = bx - ax, dy = by - ay, dz = bz - az;
            float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (len < 1e-6f) return;
            dx /= len; dy /= len; dz /= len;
            float ux, uy, uz;
            if (Math.abs(dy) < 0.95f) { ux = -dz; uy = 0f; uz = dx; }
            else { ux = 1f; uy = 0f; uz = 0f; }
            float ul = (float) Math.sqrt(ux * ux + uy * uy + uz * uz);
            if (ul < 1e-6f) { ux = 1f; uy = 0f; uz = 0f; ul = 1f; }
            ux /= ul; uy /= ul; uz /= ul;
            float vx = dy * uz - dz * uy, vy = dz * ux - dx * uz, vz = dx * uy - dy * ux;
            float vl = (float) Math.sqrt(vx * vx + vy * vy + vz * vz);
            if (vl < 1e-6f) { vx = 0f; vy = 1f; vz = 0f; vl = 1f; }
            vx /= vl; vy /= vl; vz /= vl;

            float uxw = ux * hw, uyw = uy * hw, uzw = uz * hw;
            float vxd = vx * hd, vyd = vy * hd, vzd = vz * hd;
            float a0x = ax + uxw + vxd, a0y = ay + uyw + vyd, a0z = az + uzw + vzd;
            float a1x = ax - uxw + vxd, a1y = ay - uyw + vyd, a1z = az - uzw + vzd;
            float a2x = ax - uxw - vxd, a2y = ay - uyw - vyd, a2z = az - uzw - vzd;
            float a3x = ax + uxw - vxd, a3y = ay + uyw - vyd, a3z = az + uzw - vzd;
            float b0x = bx + uxw + vxd, b0y = by + uyw + vyd, b0z = bz + uzw + vzd;
            float b1x = bx - uxw + vxd, b1y = by - uyw + vyd, b1z = bz - uzw + vzd;
            float b2x = bx - uxw - vxd, b2y = by - uyw - vyd, b2z = bz - uzw - vzd;
            float b3x = bx + uxw - vxd, b3y = by + uyw - vyd, b3z = bz + uzw - vzd;
            quad(a0x, a0y, a0z, b0x, b0y, b0z, b1x, b1y, b1z, a1x, a1y, a1z, vx, vy, vz, mt);
            quad(a1x, a1y, a1z, b1x, b1y, b1z, b2x, b2y, b2z, a2x, a2y, a2z, -ux, -uy, -uz, mt);
            quad(a2x, a2y, a2z, b2x, b2y, b2z, b3x, b3y, b3z, a3x, a3y, a3z, -vx, -vy, -vz, mt);
            quad(a3x, a3y, a3z, b3x, b3y, b3z, b0x, b0y, b0z, a0x, a0y, a0z, ux, uy, uz, mt);
            quad(a0x, a0y, a0z, a1x, a1y, a1z, a2x, a2y, a2z, a3x, a3y, a3z, -dx, -dy, -dz, mt);
            quad(b0x, b0y, b0z, b3x, b3y, b3z, b2x, b2y, b2z, b1x, b1y, b1z, dx, dy, dz, mt);
        }

        void cyl(float ax, float ay, float az, float bx, float by, float bz,
                 float r0, float r1, int seg, Mat mt, boolean capA, boolean capB) {
            float dx = bx - ax, dy = by - ay, dz = bz - az;
            float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (len < 1e-7f) return;
            dx /= len; dy /= len; dz /= len;
            float ux, uy, uz;
            if (Math.abs(dy) < 0.92f) { ux = -dz; uy = 0f; uz = dx; }
            else { ux = dy; uy = -dx; uz = 0f; }
            float ul = (float) Math.sqrt(ux * ux + uy * uy + uz * uz);
            if (ul < 1e-6f) { ux = 1f; uy = 0f; uz = 0f; ul = 1f; }
            ux /= ul; uy /= ul; uz /= ul;
            float vx = dy * uz - dz * uy, vy = dz * ux - dx * uz, vz = dx * uy - dy * ux;

            float prevC = 1f, prevS = 0f;
            for (int i = 1; i <= seg; i++) {
                float a0 = (float) (i * Math.PI * 2.0 / seg);
                float c = (float) Math.cos(a0), s = (float) Math.sin(a0);
                float rx0 = ux * prevC + vx * prevS, ry0 = uy * prevC + vy * prevS, rz0 = uz * prevC + vz * prevS;
                float rx1 = ux * c + vx * s, ry1 = uy * c + vy * s, rz1 = uz * c + vz * s;
                float am = (i - 0.5f) * (float) (Math.PI * 2.0 / seg);
                float cm = (float) Math.cos(am), sm = (float) Math.sin(am);
                float nmx = ux * cm + vx * sm, nmy = uy * cm + vy * sm, nmz = uz * cm + vz * sm;

                float p0x = ax + rx0 * r0, p0y = ay + ry0 * r0, p0z = az + rz0 * r0;
                float p1x = ax + rx1 * r0, p1y = ay + ry1 * r0, p1z = az + rz1 * r0;
                float q0x = bx + rx0 * r1, q0y = by + ry0 * r1, q0z = bz + rz0 * r1;
                float q1x = bx + rx1 * r1, q1y = by + ry1 * r1, q1z = bz + rz1 * r1;
                quad(p0x, p0y, p0z, q0x, q0y, q0z, q1x, q1y, q1z, p1x, p1y, p1z, nmx, nmy, nmz, mt);
                if (capA && r0 > 1e-5f) quad(ax, ay, az, p1x, p1y, p1z, p0x, p0y, p0z, ax, ay, az, -dx, -dy, -dz, mt);
                if (capB && r1 > 1e-5f) quad(bx, by, bz, q0x, q0y, q0z, q1x, q1y, q1z, bx, by, bz, dx, dy, dz, mt);
                prevC = c; prevS = s;
            }
        }

        void cylX(float x0, float x1, float y, float z, float r0, float r1, int seg, Mat mt, boolean c0, boolean c1) {
            cyl(x0, y, z, x1, y, z, r0, r1, seg, mt, c0, c1);
        }
        void cylY(float x, float z, float y0, float y1, float r0, float r1, int seg, Mat mt, boolean c0, boolean c1) {
            cyl(x, y0, z, x, y1, z, r0, r1, seg, mt, c0, c1);
        }
        void cylZ(float x, float y, float z0, float z1, float r0, float r1, int seg, Mat mt, boolean c0, boolean c1) {
            cyl(x, y, z0, x, y, z1, r0, r1, seg, mt, c0, c1);
        }

        void ringZ(float cx, float cy, float z0, float z1, float rOuter, float rInner, int seg, Mat mt) {
            float prevC = 1f, prevS = 0f;
            for (int i = 1; i <= seg; i++) {
                float a = (float) (i * Math.PI * 2.0 / seg);
                float c = (float) Math.cos(a), s = (float) Math.sin(a);
                float am = (i - 0.5f) * (float) (Math.PI * 2.0 / seg);
                float cm = (float) Math.cos(am), sm = (float) Math.sin(am);
                float xo0 = cx + prevC * rOuter, yo0 = cy + prevS * rOuter;
                float xo1 = cx + c * rOuter, yo1 = cy + s * rOuter;
                float xi0 = cx + prevC * rInner, yi0 = cy + prevS * rInner;
                float xi1 = cx + c * rInner, yi1 = cy + s * rInner;
                quad(xo0, yo0, z0, xo1, yo1, z0, xo1, yo1, z1, xo0, yo0, z1, cm, sm, 0f, mt);
                quad(xi0, yi0, z0, xi0, yi0, z1, xi1, yi1, z1, xi1, yi1, z0, -cm, -sm, 0f, mt);
                quad(xo0, yo0, z0, xo1, yo1, z0, xi1, yi1, z0, xi0, yi0, z0, 0f, 0f, -1f, mt);
                quad(xo0, yo0, z1, xi0, yi0, z1, xi1, yi1, z1, xo1, yo1, z1, 0f, 0f, 1f, mt);
                prevC = c; prevS = s;
            }
        }

        void ringY(float cx, float cz, float y0, float y1, float rOuter, float rInner, int seg, Mat mt) {
            float prevC = 1f, prevS = 0f;
            for (int i = 1; i <= seg; i++) {
                float a = (float) (i * Math.PI * 2.0 / seg);
                float c = (float) Math.cos(a), s = (float) Math.sin(a);
                float am = (i - 0.5f) * (float) (Math.PI * 2.0 / seg);
                float cm = (float) Math.cos(am), sm = (float) Math.sin(am);
                float xo0 = cx + prevC * rOuter, zo0 = cz + prevS * rOuter;
                float xo1 = cx + c * rOuter, zo1 = cz + s * rOuter;
                float xi0 = cx + prevC * rInner, zi0 = cz + prevS * rInner;
                float xi1 = cx + c * rInner, zi1 = cz + s * rInner;
                quad(xo0, y0, zo0, xo0, y1, zo0, xo1, y1, zo1, xo1, y0, zo1, cm, 0f, sm, mt);
                quad(xi0, y0, zi0, xi1, y0, zi1, xi1, y1, zi1, xi0, y1, zi0, -cm, 0f, -sm, mt);
                quad(xo0, y1, zo0, xo1, y1, zo1, xi1, y1, zi1, xi0, y1, zi0, 0f, 1f, 0f, mt);
                quad(xo0, y0, zo0, xi0, y0, zi0, xi1, y0, zi1, xo1, y0, zo1, 0f, -1f, 0f, mt);
                prevC = c; prevS = s;
            }
        }

        void knob(float ax, float ay, float az, float bx, float by, float bz,
                  float radius, int ridges, float spin, Mat mt, Mat ridgeMat) {
            cyl(ax, ay, az, bx, by, bz, radius, radius, 20, mt, true, true);
            float dx = bx - ax, dy = by - ay, dz = bz - az;
            float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (len < 1e-6f) return;
            dx /= len; dy /= len; dz /= len;
            float ux, uy, uz;
            if (Math.abs(dy) < 0.92f) { ux = -dz; uy = 0f; uz = dx; }
            else { ux = dy; uy = -dx; uz = 0f; }
            float ul = (float) Math.sqrt(ux * ux + uy * uy + uz * uz);
            if (ul < 1e-6f) { ux = 1f; uy = 0f; uz = 0f; ul = 1f; }
            ux /= ul; uy /= ul; uz /= ul;
            float vx = dy * uz - dz * uy, vy = dz * ux - dx * uz, vz = dx * uy - dy * ux;
            for (int k = 0; k < ridges; k++) {
                double a = spin + k * Math.PI * 2.0 / ridges;
                float ca = (float) Math.cos(a), sa = (float) Math.sin(a);
                float rx = (ux * ca + vx * sa) * radius * 0.96f;
                float ry = (uy * ca + vy * sa) * radius * 0.96f;
                float rz = (uz * ca + vz * sa) * radius * 0.96f;
                float e = 0.004f * len;
                cyl(ax + rx - dx * e, ay + ry - dy * e, az + rz - dz * e,
                    bx + rx + dx * e, by + ry + dy * e, bz + rz + dz * e,
                    radius * 0.10f, radius * 0.10f, 4, ridgeMat, false, false);
            }
            // Steel center cap on the outer end.
            float capLen = Math.min(0.012f, len * 0.25f);
            cyl(bx - dx * capLen * 0.5f, by - dy * capLen * 0.5f, bz - dz * capLen * 0.5f,
                bx + dx * capLen, by + dy * capLen, bz + dz * capLen,
                radius * 0.36f, radius * 0.32f, 14, STEEL, true, true);
        }

        void coilCable(float p0x, float p0y, float p0z, float p1x, float p1y, float p1z,
                       float p2x, float p2y, float p2z, float p3x, float p3y, float p3z,
                       int samples, float radius, float coilRadius, float turns, int radial, Mat mt) {
            float prevX = 0f, prevY = 0f, prevZ = 0f;
            for (int i = 1; i <= samples; i++) {
                float t = i / (float) samples;
                float u = 1f - t;
                float bx = u * u * u * p0x + 3f * u * u * t * p1x + 3f * u * t * t * p2x + t * t * t * p3x;
                float by = u * u * u * p0y + 3f * u * u * t * p1y + 3f * u * t * t * p2y + t * t * t * p3y;
                float bz = u * u * u * p0z + 3f * u * u * t * p1z + 3f * u * t * t * p2z + t * t * t * p3z;
                float x = bx, y = by, z = bz;
                if (coilRadius > 1e-5f) {
                    float tx = 3f * u * u * (p1x - p0x) + 6f * u * t * (p2x - p1x) + 3f * t * t * (p3x - p2x);
                    float ty = 3f * u * u * (p1y - p0y) + 6f * u * t * (p2y - p1y) + 3f * t * t * (p3y - p2y);
                    float tz = 3f * u * u * (p1z - p0z) + 6f * u * t * (p2z - p1z) + 3f * t * t * (p3z - p2z);
                    float tl = (float) Math.sqrt(tx * tx + ty * ty + tz * tz);
                    if (tl > 1e-6f) { tx /= tl; ty /= tl; tz /= tl; }
                    else { tx = 0f; ty = -1f; tz = 0f; }
                    float nx = ty * 0f - tz * 1f, ny = tz * 0f - tx * 0f, nz = tx * 1f - ty * 0f;
                    if (Math.abs(tx) < 1e-4f && Math.abs(ty) < 1e-4f) { nx = 1f; ny = 0f; nz = 0f; }
                    float nl = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
                    if (nl < 1e-6f) { nx = 1f; ny = 0f; nz = 0f; nl = 1f; }
                    nx /= nl; ny /= nl; nz /= nl;
                    float vx = ty * nz - tz * ny, vy = tz * nx - tx * nz, vz = tx * ny - ty * nx;
                    double ang = t * turns * Math.PI * 2.0;
                    float ca = (float) Math.cos(ang), sa = (float) Math.sin(ang);
                    x = bx + (nx * ca + vx * sa) * coilRadius;
                    y = by + (ny * ca + vy * sa) * coilRadius;
                    z = bz + (nz * ca + vz * sa) * coilRadius;
                }
                if (i > 1) {
                    cyl(prevX, prevY, prevZ, x, y, z, radius, radius, radial, mt, false, false);
                }
                prevX = x; prevY = y; prevZ = z;
            }
        }
    }
}