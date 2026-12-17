package com.norelys.cieloreal.block;

import com.norelys.cieloreal.CieloRealMod;
import com.norelys.cieloreal.SkyState;
import com.norelys.cieloreal.astronomy.Astro;
import com.norelys.cieloreal.astronomy.MountKinematics;
import com.norelys.cieloreal.astronomy.SkyCache;
import com.norelys.cieloreal.astronomy.SkySnapshot;
import com.norelys.cieloreal.astronomy.SolarBody;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Stores the physical RA (hour-angle) and Declination motor axes of the equatorial mount together with the
 * Celestron-style GoTo slew/tracking state. Targets can be fixed J2000 directions (stars/DSOs/coordinates,
 * with proper motion) or solar-system bodies (Moon, Sun, planets) resolved every tick from the sky snapshot.
 * <p>
 * The 3D renderer consumes {@link #raAxisDeg} and {@link #decAxisDeg} directly; {@link #yawDeg} and
 * {@link #pitchDeg} are kept derived from them for the HUD, tablet and legacy code.
 */
public class TelescopeBlockEntity extends BlockEntity {
    public static final int TARGET_NONE = 0, TARGET_EQ = 1, TARGET_BODY = 2;

    /** Physical RA motor axis: hour angle of the optical tube in degrees (continuous, wrapped 0..360). */
    public float raAxisDeg = 0f;
    /** Physical Dec motor axis: declination of the optical tube in degrees (-90..+90). */
    public float decAxisDeg = 35f;

    /** Derived horizontal direction (legacy/HUD/camera). 0 = North, 90 = East, 180 = South, 270 = West. */
    public float yawDeg = 0f;
    public float pitchDeg = 35f;
    public float targetYawDeg = 0f;
    public float targetPitchDeg = 35f;
    public boolean slewing = false;
    public boolean tracking = false;
    /** Kept for compatibility with older saves; true when targetKind == TARGET_EQ. */
    public boolean hasEqTarget = false;
    public double targetRaRad = 0.0;
    public double targetDecRad = 0.0;
    public int targetKind = TARGET_NONE;
    public String targetBodyId = "";
    public int targetNaifId = -1;
    public double targetPmX = 0.0, targetPmY = 0.0, targetPmZ = 0.0;
    public String targetName = "";
    /** Posición del contrapeso en la barra (0.0 = arriba cerca de la montura, 1.0 = abajo al final de la barra). */
    public float counterweightPos = 1.0f;
    /** Posición animada (0..1) del contrapeso deslizándose por la barra según la altura del tubo. Solo render. */
    public float counterweightAnim = 0.5f;
    /** Estado del meridian flip: true cuando el tubo ha pasado al lado opuesto del meridiano (Ecuador invertido). */
    public boolean meridianFlipped = false;
    /** Hour angle límite del último target antes del flip, para detectar cruce de meridiano durante el slew. */
    public float targetHaLimit = 0f;
    /** Animaciones mecánicas de render: giro de mandos, enfoque y estado suavizado de slew/seguimiento. */
    public float focusKnobSpin = 0f;
    public float mountKnobSpin = 0f;
    public float slewAnim = 0f;
    public float trackingAnim = 0f;

    /** Transient motor velocities for the acceleration-limited slew ramp (deg/s). */
    public double slewVelRaDegPerSec = 0.0;
    public double slewVelDecDegPerSec = 0.0;
    private float prevRaAnim = Float.NaN, prevDecAnim = Float.NaN, prevYawAnim = Float.NaN, prevPitchAnim = Float.NaN;
    private double[] scratchTargetAxis = new double[2];
    private double[] scratchVel = new double[1];

    public TelescopeBlockEntity(BlockPos pos, BlockState state) {
        super(CieloRealMod.TELESCOPE_BE, pos, state);
        // Initialise axes to the historical default pointing (alt 35 deg, az 0 deg) for the current latitude.
        double lat = SkyState.get().site().latRad();
        double[] hd = MountKinematics.altAzToEq(Math.toRadians(35.0), 0.0, lat);
        raAxisDeg = (float) MountKinematics.norm360(Math.toDegrees(hd[0]));
        decAxisDeg = (float) Astro.clamp(Math.toDegrees(hd[1]), -89.9, 89.9);
        syncDerivedAngles(lat);
    }

    public boolean hasTarget() { return targetKind != TARGET_NONE; }
    public boolean hasTrackableTarget() { return targetKind == TARGET_EQ || targetKind == TARGET_BODY; }
    public boolean isBodyTarget() { return targetKind == TARGET_BODY; }

    public void slewToAltAz(double altDeg, double azDeg, String name) {
        this.targetKind = TARGET_NONE;
        this.hasEqTarget = false;
        this.targetBodyId = "";
        this.targetNaifId = -1;
        this.targetPitchDeg = (float) Astro.clamp(altDeg, -12.0, 88.0);
        this.targetYawDeg = (float) Astro.norm360(azDeg);
        this.targetName = name == null ? "" : name;
        this.meridianFlipped = false;
        this.targetHaLimit = 0f;
        this.slewing = true;
        this.tracking = false;
        this.slewVelRaDegPerSec = 0.0;
        this.slewVelDecDegPerSec = 0.0;
        setChanged();
    }

    public void slewToEquatorial(double raJ2000Rad, double decJ2000Rad, String name) {
        slewToStar(raJ2000Rad, decJ2000Rad, 0.0, 0.0, 0.0, name);
    }

    /** Fixed J2000 target (star/DSO/coordinates) with optional linear proper-motion vector (rad/year). */
    public void slewToStar(double raJ2000Rad, double decJ2000Rad, double pmX, double pmY, double pmZ, String name) {
        this.targetKind = TARGET_EQ;
        this.hasEqTarget = true;
        this.targetRaRad = raJ2000Rad;
        this.targetDecRad = decJ2000Rad;
        this.targetPmX = pmX; this.targetPmY = pmY; this.targetPmZ = pmZ;
        this.targetBodyId = "";
        this.targetNaifId = -1;
        this.targetName = name == null ? "" : name;
        this.meridianFlipped = false;
        this.targetHaLimit = 0f;
        updateTargetFromCurrent();
        this.slewing = true;
        this.tracking = false;
        this.slewVelRaDegPerSec = 0.0;
        this.slewVelDecDegPerSec = 0.0;
        setChanged();
    }

    /** Solar-system body target (Moon, Sun, planets); position is re-evaluated every tick from the ephemeris. */
    public void slewToBody(String bodyId, int naifId, String name) {
        this.targetKind = TARGET_BODY;
        this.hasEqTarget = false;
        this.targetBodyId = bodyId == null ? "" : bodyId;
        this.targetNaifId = naifId;
        this.targetName = name == null ? "" : name;
        this.meridianFlipped = false;
        this.targetHaLimit = 0f;
        updateTargetFromCurrent();
        this.slewing = true;
        this.tracking = false;
        this.slewVelRaDegPerSec = 0.0;
        this.slewVelDecDegPerSec = 0.0;
        setChanged();
    }

    private void updateTargetFromCurrent() {
        SkyState st = SkyState.get();
        SkySnapshot snap = SkyCache.snapshot(st.instant(), st.site());
        updateTargetFrom(snap);
    }

    /**
     * Computes the current true horizontal coordinates of the target from a shared snapshot.
     * Returns false when a body target cannot be resolved in this snapshot.
     * @param outAltAz output {altRad, azRad}
     */
    public boolean computeTargetHorizontal(SkySnapshot snap, double[] outAltAz) {
        if (targetKind == TARGET_BODY) {
            SolarBody body = snap.body(targetBodyId);
            if (body == null && targetNaifId >= 0) for (SolarBody b : snap.bodies) if (b.naifId == targetNaifId) { body = b; break; }
            if (body == null) return false;
            outAltAz[0] = body.altRad;
            outAltAz[1] = body.azRad;
            return true;
        }
        if (targetKind == TARGET_EQ) {
            double[] v = Astro.raDecToVec(targetRaRad, targetDecRad);
            double dt = snap.yearsSinceJ2000;
            double x = v[0] + targetPmX * dt, y = v[1] + targetPmY * dt, z = v[2] + targetPmZ * dt;
            double e = snap.eqJ2000ToHorizon.get(0, 0) * x + snap.eqJ2000ToHorizon.get(0, 1) * y + snap.eqJ2000ToHorizon.get(0, 2) * z;
            double n = snap.eqJ2000ToHorizon.get(1, 0) * x + snap.eqJ2000ToHorizon.get(1, 1) * y + snap.eqJ2000ToHorizon.get(1, 2) * z;
            double u = snap.eqJ2000ToHorizon.get(2, 0) * x + snap.eqJ2000ToHorizon.get(2, 1) * y + snap.eqJ2000ToHorizon.get(2, 2) * z;
            double len = Math.sqrt(e * e + n * n + u * u);
            if (len > 1e-12) { e /= len; n /= len; u /= len; }
            outAltAz[0] = Math.asin(Astro.clamp(u, -1.0, 1.0));
            outAltAz[1] = Astro.norm2pi(Math.atan2(e, n));
            return true;
        }
        outAltAz[0] = Math.toRadians(targetPitchDeg);
        outAltAz[1] = Math.toRadians(targetYawDeg);
        return true;
    }

    /** Computes the target physical axis angles {hourAngleDeg, decDeg} for the current snapshot and latitude. */
    public boolean computeTargetAxisDeg(SkySnapshot snap, double latRad, double[] outAxisDeg) {
        if (!computeTargetHorizontal(snap, SCRATCH_ALT_AZ)) return false;
        // Topes mecánicos de altitud: si el target está fuera de [MIN_ALT, MAX_ALT], clamping y bandera.
        double altDeg = Math.toDegrees(SCRATCH_ALT_AZ[0]);
        double azDeg = Math.toDegrees(SCRATCH_ALT_AZ[1]);
        double[] lim = MountKinematics.clampToLimits(altDeg, azDeg, latRad);
        if (lim[MountKinematics.LIMIT_HIT] > 0.5) {
            SCRATCH_ALT_AZ[0] = Math.toRadians(lim[MountKinematics.LIMIT_ALT]);
            SCRATCH_ALT_AZ[1] = Math.toRadians(lim[MountKinematics.LIMIT_AZ]);
        }
        double[] hd = MountKinematics.altAzToEq(SCRATCH_ALT_AZ[0], SCRATCH_ALT_AZ[1], latRad);
        double haDeg = MountKinematics.norm360(Math.toDegrees(hd[0]));
        double decDeg = Astro.clamp(Math.toDegrees(hd[1]), -89.9, 89.9);

        // Meridian flip: cuando el objetivo cruza el meridiano, girar RA 180° y reflejar Dec.
        double haWrapped = MountKinematics.wrap180(haDeg);
        if (!meridianFlipped && MountKinematics.needsMeridianFlip(haWrapped, decDeg, latRad)) {
            double[] flipped = MountKinematics.meridianFlipAxis(haWrapped, decDeg);
            haDeg = flipped[0];
            decDeg = flipped[1];
            meridianFlipped = true;
            this.targetHaLimit = (float) haWrapped;
        } else if (meridianFlipped) {
            // Mantener el tubo del lado flippeado mientras se hace tracking del objetivo.
            haDeg = MountKinematics.norm360(MountKinematics.wrap180(haDeg) + 180.0);
            decDeg = Astro.clamp(-decDeg, -89.9, 89.9);
        }

        outAxisDeg[0] = haDeg;
        outAxisDeg[1] = decDeg;
        return true;
    }

    public void updateTargetFrom(SkySnapshot snap) {
        if (targetKind == TARGET_NONE) return;
        if (!computeTargetHorizontal(snap, SCRATCH_ALT_AZ)) return;
        this.targetPitchDeg = (float) Astro.clamp(Math.toDegrees(SCRATCH_ALT_AZ[0]), -12.0, 88.0);
        this.targetYawDeg = (float) Astro.norm360(Math.toDegrees(SCRATCH_ALT_AZ[1]));
    }
    private static final double[] SCRATCH_ALT_AZ = new double[2];

    /** Recomputes legacy yaw/pitch from the physical axes and the observer's latitude. */
    public void syncDerivedAngles(double latRad) {
        double[] aa = MountKinematics.eqToAltAz(Math.toRadians(raAxisDeg), Math.toRadians(decAxisDeg), latRad);
        pitchDeg = (float) Math.toDegrees(aa[0]);
        yawDeg = (float) Math.toDegrees(aa[1]);
    }

    /** Slides the visual counterweight along the Dec bar opposite to the tube. */
    public void animateCounterweight() {
        float t = Math.max(0f, Math.min(1f, (pitchDeg + 12f) / 100f));
        float target = 0.12f + 0.78f * t;
        counterweightAnim += (target - counterweightAnim) * 0.18f;
        if (counterweightAnim < 0f) counterweightAnim = 0f;
        if (counterweightAnim > 1f) counterweightAnim = 1f;
    }

    /** Advances mechanical render animations: knob rotation driven by real mount motion, slew and tracking. */
    public void animateMechanisms() {
        float dRa = Float.isNaN(prevRaAnim) ? 0f : Math.abs(wrapDeg180(raAxisDeg - prevRaAnim));
        float dDec = Float.isNaN(prevDecAnim) ? 0f : Math.abs(decAxisDeg - prevDecAnim);
        prevRaAnim = raAxisDeg;
        prevDecAnim = decAxisDeg;
        float dYaw = Float.isNaN(prevYawAnim) ? 0f : Math.abs(wrapDeg180(yawDeg - prevYawAnim));
        float dPitch = Float.isNaN(prevPitchAnim) ? 0f : Math.abs(pitchDeg - prevPitchAnim);
        prevYawAnim = yawDeg;
        prevPitchAnim = pitchDeg;
        float motion = Math.min(1f, (dRa + dDec + dYaw + dPitch) / 2.0f);
        slewAnim += ((slewing ? 1f : 0f) - slewAnim) * 0.16f;
        trackingAnim += ((tracking ? 1f : 0f) - trackingAnim) * 0.08f;
        mountKnobSpin += 0.005f + motion * 0.85f + slewAnim * 0.22f;
        focusKnobSpin += 0.0015f + trackingAnim * 0.028f + motion * 0.04f;
        if (mountKnobSpin > 402.1f) mountKnobSpin %= 6.2831855f;
        if (focusKnobSpin > 402.1f) focusKnobSpin %= 6.2831855f;
    }

    private static final double TICK_DT = 0.05;

    /** Moves the slewing axes toward their target and returns true when both have settled exactly on target. */
    private boolean stepSlew(double targetRaDeg, double targetDecDeg) {
        double errRa = MountKinematics.wrap180(targetRaDeg - raAxisDeg);
        double errDec = targetDecDeg - decAxisDeg;
        raAxisDeg = (float) MountKinematics.norm360(MountKinematics.stepSlewAxis(raAxisDeg, errRa, slewVelRaDegPerSec, TICK_DT, scratchVel));
        slewVelRaDegPerSec = scratchVel[0];
        decAxisDeg = (float) Astro.clamp(MountKinematics.stepSlewAxis(decAxisDeg, errDec, slewVelDecDegPerSec, TICK_DT, scratchVel), -89.9, 89.9);
        slewVelDecDegPerSec = scratchVel[0];
        double leftRa = Math.abs(MountKinematics.wrap180(targetRaDeg - raAxisDeg));
        double leftDec = Math.abs(targetDecDeg - decAxisDeg);
        if (leftRa <= MountKinematics.SETTLE_DEG && leftDec <= MountKinematics.SETTLE_DEG) {
            raAxisDeg = (float) MountKinematics.norm360(targetRaDeg);
            decAxisDeg = (float) targetDecDeg;
            slewVelRaDegPerSec = 0.0;
            slewVelDecDegPerSec = 0.0;
            return true;
        }
        return false;
    }

    private void stepTrack(double targetRaDeg, double targetDecDeg) {
        double errRa = MountKinematics.wrap180(targetRaDeg - raAxisDeg);
        double errDec = targetDecDeg - decAxisDeg;
        raAxisDeg = (float) MountKinematics.norm360(MountKinematics.stepTrackAxis(raAxisDeg, errRa, TICK_DT, MountKinematics.TRACK_MAX_RATE_DEG_PER_SEC));
        decAxisDeg = (float) Astro.clamp(MountKinematics.stepTrackAxis(decAxisDeg, errDec, TICK_DT, MountKinematics.TRACK_MAX_RATE_DEG_PER_SEC), -89.9, 89.9);
        if (Math.abs(MountKinematics.wrap180(targetRaDeg - raAxisDeg)) <= MountKinematics.SETTLE_DEG
                && Math.abs(targetDecDeg - decAxisDeg) <= MountKinematics.SETTLE_DEG) {
            raAxisDeg = (float) MountKinematics.norm360(targetRaDeg);
            decAxisDeg = (float) targetDecDeg;
        }
    }

    public static void tick(Level level, BlockPos pos, BlockState state, TelescopeBlockEntity be) {
        if (!level.isClientSide) return;
        SkyState st = SkyState.get();
        double lat = st.site().latRad();
        boolean observing = st.telescopeActive && pos.equals(st.activeTelescopePos);
        boolean isPart = state.getBlock() instanceof TelescopePartBlock;
        TelescopePartBlock.MountType mountType = isPart ? state.getValue(TelescopePartBlock.MOUNT) : TelescopePartBlock.MountType.NONE;
        boolean equatorial = mountType == TelescopePartBlock.MountType.EQ || mountType == TelescopePartBlock.MountType.EQ_GOTO;
        boolean gotoMount = mountType == TelescopePartBlock.MountType.EQ_GOTO;

        if (observing) {
            boolean lock = st.telescopeTrackingLock && gotoMount && be.hasTrackableTarget();
            if (lock) {
                SkySnapshot snap = SkyCache.snapshot(st.instant(), st.site());
                be.updateTargetFrom(snap);
                if (be.computeTargetAxisDeg(snap, lat, be.scratchTargetAxis)) {
                    double targetRa = be.scratchTargetAxis[0], targetDec = be.scratchTargetAxis[1];
                    if (!be.slewing && !be.tracking) {
                        double off = Math.max(Math.abs(MountKinematics.wrap180(targetRa - be.raAxisDeg)),
                                Math.abs(targetDec - be.decAxisDeg));
                        if (off > 0.25) {
                            be.slewing = true;
                            be.slewVelRaDegPerSec = 0.0;
                            be.slewVelDecDegPerSec = 0.0;
                        } else {
                            be.tracking = true;
                        }
                    }
                    if (be.slewing) {
                        if (be.stepSlew(targetRa, targetDec)) {
                            be.slewing = false;
                            be.tracking = true;
                        }
                    } else {
                        be.tracking = true;
                        be.stepTrack(targetRa, targetDec);
                    }
                } else {
                    be.tracking = false;
                }
                be.slewVelRaDegPerSec = be.slewing ? be.slewVelRaDegPerSec : 0.0;
                be.slewVelDecDegPerSec = be.slewing ? be.slewVelDecDegPerSec : 0.0;
                if (!be.slewing) {
                    // Keep exact zero velocities while tracking; corrections are bounded by stepTrack.
                    be.slewVelRaDegPerSec = 0.0;
                    be.slewVelDecDegPerSec = 0.0;
                }
                be.syncDerivedAngles(lat);
            } else {
                // Manual mode: clutch released, the mount follows the player's look direction.
                be.slewing = false;
                be.tracking = false;
                be.slewVelRaDegPerSec = 0.0;
                be.slewVelDecDegPerSec = 0.0;
                double alt = Math.toRadians(st.liveTelescopeAltDeg);
                double az = Math.toRadians(st.liveTelescopeAzDeg);
                double[] hd = MountKinematics.altAzToEq(alt, az, lat);
                be.raAxisDeg = (float) MountKinematics.norm360(Math.toDegrees(hd[0]));
                be.decAxisDeg = (float) Astro.clamp(Math.toDegrees(hd[1]), -89.9, 89.9);
                if (equatorial) {
                    be.syncDerivedAngles(lat);
                } else {
                    be.yawDeg = st.liveTelescopeAzDeg;
                    be.pitchDeg = st.liveTelescopeAltDeg;
                    be.targetYawDeg = be.yawDeg;
                    be.targetPitchDeg = be.pitchDeg;
                }
            }
            be.animateCounterweight();
            be.animateMechanisms();
            return;
        }

        // Not observing: GoTo slews and sidereal tracking keep running in the background.
        if (be.hasTrackableTarget() && (be.slewing || be.tracking)) {
            SkySnapshot snap = SkyCache.snapshot(st.instant(), st.site());
            be.updateTargetFrom(snap);
            if (be.computeTargetAxisDeg(snap, lat, be.scratchTargetAxis)) {
                double targetRa = be.scratchTargetAxis[0], targetDec = be.scratchTargetAxis[1];
                if (be.slewing) {
                    if (be.stepSlew(targetRa, targetDec)) {
                        be.slewing = false;
                        be.tracking = be.hasTrackableTarget();
                    }
                } else if (be.tracking) {
                    be.stepTrack(targetRa, targetDec);
                    be.slewVelRaDegPerSec = 0.0;
                    be.slewVelDecDegPerSec = 0.0;
                }
            }
        } else if (be.slewing && be.targetKind == TARGET_NONE) {
            SkySnapshot snap = SkyCache.snapshot(st.instant(), st.site());
            double[] hd = MountKinematics.altAzToEq(Math.toRadians(be.targetPitchDeg), Math.toRadians(be.targetYawDeg), lat);
            double targetRa = MountKinematics.norm360(Math.toDegrees(hd[0]));
            double targetDec = Astro.clamp(Math.toDegrees(hd[1]), -89.9, 89.9);
            if (be.stepSlew(targetRa, targetDec)) {
                be.slewing = false;
                be.tracking = false;
            }
        }
        if (!be.hasTrackableTarget() && !be.slewing) be.tracking = false;
        if (equatorial) be.syncDerivedAngles(lat);
        be.animateCounterweight();
        be.animateMechanisms();
    }

    public static float wrapDeg180(float d) {
        d %= 360f;
        if (d >= 180f) d -= 360f;
        if (d < -180f) d += 360f;
        return d;
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.putFloat("RaAxis", raAxisDeg);
        tag.putFloat("DecAxis", decAxisDeg);
        tag.putFloat("Yaw", yawDeg);
        tag.putFloat("Pitch", pitchDeg);
        tag.putFloat("TYaw", targetYawDeg);
        tag.putFloat("TPitch", targetPitchDeg);
        tag.putBoolean("Slewing", slewing);
        tag.putBoolean("Tracking", tracking);
        tag.putBoolean("HasEq", hasEqTarget);
        tag.putDouble("Ra", targetRaRad);
        tag.putDouble("Dec", targetDecRad);
        tag.putInt("TKind", targetKind);
        tag.putString("TBody", targetBodyId);
        tag.putInt("TNaif", targetNaifId);
        tag.putDouble("PmX", targetPmX); tag.putDouble("PmY", targetPmY); tag.putDouble("PmZ", targetPmZ);
        tag.putString("Target", targetName);
        tag.putFloat("CounterweightPos", counterweightPos);
        tag.putFloat("CounterweightAnim", counterweightAnim);
        tag.putBoolean("MeridianFlipped", meridianFlipped);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        if (tag.contains("Yaw")) yawDeg = tag.getFloat("Yaw");
        if (tag.contains("Pitch")) pitchDeg = tag.getFloat("Pitch");
        if (tag.contains("TYaw")) targetYawDeg = tag.getFloat("TYaw");
        if (tag.contains("TPitch")) targetPitchDeg = tag.getFloat("TPitch");
        slewing = tag.getBoolean("Slewing");
        tracking = tag.getBoolean("Tracking");
        hasEqTarget = tag.getBoolean("HasEq");
        targetRaRad = tag.getDouble("Ra");
        targetDecRad = tag.getDouble("Dec");
        if (tag.contains("TKind")) targetKind = tag.getInt("TKind");
        else targetKind = hasEqTarget ? TARGET_EQ : TARGET_NONE;
        targetBodyId = tag.getString("TBody");
        targetNaifId = tag.contains("TNaif") ? tag.getInt("TNaif") : -1;
        targetPmX = tag.getDouble("PmX"); targetPmY = tag.getDouble("PmY"); targetPmZ = tag.getDouble("PmZ");
        targetName = tag.getString("Target");
        counterweightPos = tag.contains("CounterweightPos") ? tag.getFloat("CounterweightPos") : 1.0f;
        counterweightAnim = tag.contains("CounterweightAnim") ? tag.getFloat("CounterweightAnim") : 0.5f;
        meridianFlipped = tag.contains("MeridianFlipped") && tag.getBoolean("MeridianFlipped");
        hasEqTarget = targetKind == TARGET_EQ;
        double lat = SkyState.get().site().latRad();
        if (tag.contains("RaAxis") && tag.contains("DecAxis")) {
            raAxisDeg = tag.getFloat("RaAxis");
            decAxisDeg = tag.getFloat("DecAxis");
            syncDerivedAngles(lat);
        } else {
            // Older saves only stored yaw/pitch: derive the physical axes for the current latitude.
            double[] hd = MountKinematics.altAzToEq(Math.toRadians(pitchDeg), Math.toRadians(yawDeg), lat);
            raAxisDeg = (float) MountKinematics.norm360(Math.toDegrees(hd[0]));
            decAxisDeg = (float) Astro.clamp(Math.toDegrees(hd[1]), -89.9, 89.9);
        }
        slewVelRaDegPerSec = 0.0;
        slewVelDecDegPerSec = 0.0;
    }
}
