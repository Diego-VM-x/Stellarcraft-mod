package com.norelys.cieloreal.client;

import com.norelys.cieloreal.SkyState;
import com.norelys.cieloreal.astronomy.Astro;
import com.norelys.cieloreal.astronomy.SkySnapshot;
import com.norelys.cieloreal.block.TelescopeBlockEntity;
import com.norelys.cieloreal.block.TelescopePartBlock;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Shared telescope mount control: identifies whether the active GoTo mount is in fixed tracking mode and computes
 * the exact target-centered sky frame (forward + mount-consistent up) for the current frame snapshot.
 */
public final class TelescopeControl {
    private TelescopeControl() {}

    private static final double[] frameFwd = {0, 0, 1};
    private static final double[] frameUp = {0, 0, 1};
    private static final double[] scratchAltAz = new double[2];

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

    /** Fills frameFwd/frameUp with the exact target-centered frame for the current snapshot. Returns true if tracking. */
    public static boolean fillTrackingFrame(Minecraft mc, SkyState st, SkySnapshot snap, double[] outFwd, double[] outUp) {
        TelescopeBlockEntity be = activeTelescope(mc, st);
        if (be == null || !be.hasTrackableTarget()) return false;
        if (!st.telescopeActive || !st.telescopeTrackingLock) return false;
        if (!isGotoMount(mc, st)) return false;
        double[] altAz = new double[2];
        if (!be.computeTargetHorizontal(snap, altAz)) return false;
        double alt = altAz[0], az = altAz[1];
        outFwd[0] = Math.cos(alt) * Math.sin(az);
        outFwd[1] = Math.cos(alt) * Math.cos(az);
        outFwd[2] = Math.sin(alt);
        // Mount-consistent up (celestial north pole projected to horizontal)
        double lat = st.site().latRad();
        double ncpAz = 0.0;
        double ncpAlt = Math.toRadians(lat);
        outUp[0] = Math.cos(ncpAlt) * Math.sin(ncpAz);
        outUp[1] = Math.cos(ncpAlt) * Math.cos(ncpAz);
        outUp[2] = Math.sin(ncpAlt);
        return true;
    }

    public static void fillMountUp(Minecraft mc, SkyState st, TelescopeBlockEntity be, SkySnapshot snap,
                                  double fwdX, double fwdY, double fwdZ, double[] outUp) {
        if (!isEquatorialMount(mc, st)) {
            outUp[0] = 0; outUp[1] = 0; outUp[2] = 1;
            return;
        }
        double lat = Math.toRadians(st.site().latRad());
        double ncpAz = 0.0;
        double ncpAlt = lat;
        outUp[0] = Math.cos(ncpAlt) * Math.sin(ncpAz);
        outUp[1] = Math.cos(ncpAlt) * Math.cos(ncpAz);
        outUp[2] = Math.sin(ncpAlt);
    }

    public static void setFrame(double[] fwd, double[] up) {
        frameFwd[0] = fwd[0]; frameFwd[1] = fwd[1]; frameFwd[2] = fwd[2];
        frameUp[0] = up[0]; frameUp[1] = up[1]; frameUp[2] = up[2];
    }

    public static double[] getFrameFwd() { return frameFwd; }
    public static double[] getFrameUp() { return frameUp; }
    /**
     * Convert horizontal coordinates (altitude, azimuth) to equatorial mount motor angles
     * (Hour Angle for RA axis, Declination for Dec axis) given observer latitude.
     * Results are stored in outHaRad[0] and outDecRad[1].
     */
    public static void altAzToEq(double altRad, double azRad, double latRad, double[] outHaDec) {
        double sinAlt = Math.sin(altRad);
        double cosAlt = Math.cos(altRad);
        double sinAz = Math.sin(azRad);
        double cosAz = Math.cos(azRad);
        double sinLat = Math.sin(latRad);
        double cosLat = Math.cos(latRad);

        // Declination: sin(Dec) = sin(h)*sin(lat) + cos(h)*cos(lat)*cos(A)
        double sinDec = sinAlt * sinLat + cosAlt * cosLat * cosAz;
        sinDec = Math.max(-1.0, Math.min(1.0, sinDec));
        double decRad = Math.asin(sinDec);
        double cosDec = Math.cos(decRad);

        // Hour Angle: atan2(-cos(h)*sin(A), sin(h)*cos(lat) - cos(h)*sin(lat)*cos(A))
        double haRad = Math.atan2(-cosAlt * sinAz, sinAlt * cosLat - cosAlt * sinLat * cosAz);

        outHaDec[0] = haRad;  // Hour Angle for RA axis
        outHaDec[1] = decRad; // Declination for Dec axis
    }

}