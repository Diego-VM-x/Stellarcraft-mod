package com.norelys.cieloreal.client;

import com.norelys.cieloreal.SkyState;
import com.norelys.cieloreal.astronomy.Astro;
import com.norelys.cieloreal.astronomy.MountKinematics;
import com.norelys.cieloreal.astronomy.SkySnapshot;
import com.norelys.cieloreal.block.TelescopeBlockEntity;
import com.norelys.cieloreal.block.TelescopePartBlock;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Shared telescope mount control: identifies the mount type, converts between horizontal and physical
 * RA/Dec axis directions and computes the sky frame for the camera from the real motor axes.
 */
public final class TelescopeControl {
    private TelescopeControl() {}

    private static final double[] frameFwd = {0, 0, 1};
    private static final double[] frameUp = {0, 1, 0};

    public static TelescopeBlockEntity activeTelescope(Minecraft mc, SkyState st) {
        if (mc == null || mc.level == null || st.activeTelescopePos == null) return null;
        return mc.level.getBlockEntity(st.activeTelescopePos) instanceof TelescopeBlockEntity be ? be : null;
    }

    public static boolean isEquatorialMount(Minecraft mc, SkyState st) {
        if (mc == null || mc.level == null || st.activeTelescopePos == null) return false;
        BlockState bs = mc.level.getBlockState(st.activeTelescopePos);
        if (!(bs.getBlock() instanceof TelescopePartBlock)) return false;
        TelescopePartBlock.MountType m = bs.getValue(TelescopePartBlock.MOUNT);
        return m == TelescopePartBlock.MountType.EQ || m == TelescopePartBlock.MountType.EQ_GOTO;
    }

    public static boolean isGotoMount(Minecraft mc, SkyState st) {
        if (mc == null || mc.level == null || st.activeTelescopePos == null) return false;
        BlockState bs = mc.level.getBlockState(st.activeTelescopePos);
        if (!(bs.getBlock() instanceof TelescopePartBlock)) return false;
        return bs.getValue(TelescopePartBlock.MOUNT) == TelescopePartBlock.MountType.EQ_GOTO;
    }

    /** True when the telescope is in fixed GoTo tracking mode on a mounted target. */
    public static boolean trackingActive(Minecraft mc, SkyState st) {
        if (st == null || !st.telescopeActive || !st.telescopeTrackingLock) return false;
        TelescopeBlockEntity be = activeTelescope(mc, st);
        return be != null && be.hasTrackableTarget();
    }

    /** Physical tube direction {altRad, azRad} derived from the real RA/Dec motor axes and observer latitude. */
    public static double[] mountAzAltRad(TelescopeBlockEntity be, double latRad) {
        return MountKinematics.eqToAltAz(Math.toRadians(be.raAxisDeg), Math.toRadians(be.decAxisDeg), latRad);
    }

    /** Fills frameFwd/frameUp from the physical tube direction. Returns true when tracking lock is engaged. */
    public static boolean fillTrackingFrame(Minecraft mc, SkyState st, SkySnapshot snap, double[] outFwd, double[] outUp) {
        TelescopeBlockEntity be = activeTelescope(mc, st);
        if (be == null || !be.hasTrackableTarget()) return false;
        if (!st.telescopeActive || !st.telescopeTrackingLock) return false;
        if (!isGotoMount(mc, st)) return false;
        double[] aa = mountAzAltRad(be, st.site().latRad());
        double alt = aa[0], az = aa[1];
        outFwd[0] = Math.cos(alt) * Math.sin(az);
        outFwd[1] = Math.cos(alt) * Math.cos(az);
        outFwd[2] = Math.sin(alt);
        fillMountUp(mc, st, be, snap, outFwd[0], outFwd[1], outFwd[2], outUp);
        return true;
    }

    /** Mount-consistent up: celestial north pole projected orthogonal to the optical axis, in (East, North, Up). */
    public static void fillMountUp(Minecraft mc, SkyState st, TelescopeBlockEntity be, SkySnapshot snap,
                                  double fwdX, double fwdY, double fwdZ, double[] outUp) {
        if (!isEquatorialMount(mc, st)) {
            outUp[0] = 0; outUp[1] = 0; outUp[2] = 1;
            return;
        }
        double lat = st.site().latRad();
        // NCP direction in horizontal (East, North, Up): (0, cos lat, sin lat).
        double nx = 0.0, ny = Math.cos(lat), nz = Math.sin(lat);
        double dot = nx * fwdX + ny * fwdY + nz * fwdZ;
        double ux = nx - fwdX * dot, uy = ny - fwdY * dot, uz = nz - fwdZ * dot;
        double len = Math.sqrt(ux * ux + uy * uy + uz * uz);
        if (len < 1e-6) { ux = 0; uy = 0; uz = 1; len = 1; }
        outUp[0] = ux / len; outUp[1] = uy / len; outUp[2] = uz / len;
    }

    public static void setFrame(double[] fwd, double[] up) {
        frameFwd[0] = fwd[0]; frameFwd[1] = fwd[1]; frameFwd[2] = fwd[2];
        frameUp[0] = up[0]; frameUp[1] = up[1]; frameUp[2] = up[2];
    }

    public static double[] getFrameFwd() { return frameFwd; }
    public static double[] getFrameUp() { return frameUp; }

    /** Convert horizontal coordinates to equatorial mount motor angles {hourAngle, dec} in radians. */
    public static void altAzToEq(double altRad, double azRad, double latRad, double[] outHaDec) {
        double[] r = MountKinematics.altAzToEq(altRad, azRad, latRad);
        outHaDec[0] = r[0];
        outHaDec[1] = r[1];
    }

    /** Convert mount motor angles (hourAngle, dec) in radians to horizontal {alt, az} in radians. */
    public static double[] eqToAltAz(double haRad, double decRad, double latRad) {
        return MountKinematics.eqToAltAz(haRad, decRad, latRad);
    }

    public static float wrapDeg180(float d) {
        return TelescopeBlockEntity.wrapDeg180(d);
    }
}
