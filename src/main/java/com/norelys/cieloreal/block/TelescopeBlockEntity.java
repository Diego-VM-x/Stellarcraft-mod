package com.norelys.cieloreal.block;

import com.norelys.cieloreal.CieloRealMod;
import com.norelys.cieloreal.SkyState;
import com.norelys.cieloreal.astronomy.Astro;
import com.norelys.cieloreal.astronomy.SkyCache;
import com.norelys.cieloreal.astronomy.SkySnapshot;
import com.norelys.cieloreal.astronomy.SolarBody;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Stores live orientation (yaw/pitch) and Celestron-style GoTo motorized slewing/tracking state
 * for an assembled refractor telescope. Targets can be fixed J2000 directions (stars/DSOs/coordinates,
 * with proper motion) or solar-system bodies (Moon, Sun, planets) resolved every frame from the current
 * sky snapshot so the GoTo mount compensates Earth's rotation and orbital motion.
 */
public class TelescopeBlockEntity extends BlockEntity {
    public static final int TARGET_NONE = 0, TARGET_EQ = 1, TARGET_BODY = 2;

    public float yawDeg = 0f;       // 0 = North, 90 = East, 180 = South, 270 = West
    public float pitchDeg = 35f;    // elevation above horizon (-12..88)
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
    public float counterweightPos = 0.0f;
    /** Posición animada (0..1) del contrapeso deslizándose por la barra según la altura del tubo. Solo render. */
    public float counterweightAnim = 0.5f;
    /** Animaciones mecánicas de render: giro de mandos, enfoque y estado suavizado de slew/seguimiento. */
    public float focusKnobSpin = 0f;
    public float mountKnobSpin = 0f;
    public float slewAnim = 0f;
    public float trackingAnim = 0f;
    private float prevYawAnim = Float.NaN, prevPitchAnim = Float.NaN;

    public TelescopeBlockEntity(BlockPos pos, BlockState state) {
        super(CieloRealMod.TELESCOPE_BE, pos, state);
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
        this.slewing = true;
        this.tracking = false;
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
        updateTargetFromCurrent();
        this.slewing = true;
        this.tracking = false;
        setChanged();
    }

    /** Solar-system body target (Moon, Sun, planets); position is re-evaluated every frame from the ephemeris. */
    public void slewToBody(String bodyId, int naifId, String name) {
        this.targetKind = TARGET_BODY;
        this.hasEqTarget = false;
        this.targetBodyId = bodyId == null ? "" : bodyId;
        this.targetNaifId = naifId;
        this.targetName = name == null ? "" : name;
        updateTargetFromCurrent();
        this.slewing = true;
        this.tracking = false;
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

    public void updateTargetFrom(SkySnapshot snap) {
        if (targetKind == TARGET_NONE) return;
        if (!computeTargetHorizontal(snap, SCRATCH_ALT_AZ)) return;
        this.targetPitchDeg = (float) Astro.clamp(Math.toDegrees(SCRATCH_ALT_AZ[0]), -12.0, 88.0);
        this.targetYawDeg = (float) Astro.norm360(Math.toDegrees(SCRATCH_ALT_AZ[1]));
    }
    private static final double[] SCRATCH_ALT_AZ = new double[2];

    /** Slides the visual counterweight along the bar opposite to the tube altitude. */
    public void animateCounterweight() {
        // Tube pointing up -> counterweight slides toward the outer (lower) end of the bar.
        float t = Math.max(0f, Math.min(1f, (pitchDeg + 12f) / 100f));
        float target = 0.12f + 0.78f * t;
        counterweightAnim += (target - counterweightAnim) * 0.18f;
        if (counterweightAnim < 0f) counterweightAnim = 0f;
        if (counterweightAnim > 1f) counterweightAnim = 1f;
    }

    /** Advances mechanical render animations: knob rotation driven by real mount motion, slew and tracking. */
    public void animateMechanisms() {
        float dYaw = Float.isNaN(prevYawAnim) ? 0f : Math.abs(wrapDeg180(yawDeg - prevYawAnim));
        float dPitch = Float.isNaN(prevPitchAnim) ? 0f : Math.abs(pitchDeg - prevPitchAnim);
        prevYawAnim = yawDeg;
        prevPitchAnim = pitchDeg;
        float motion = Math.min(1f, (dYaw + dPitch) / 1.2f);
        slewAnim += ((slewing ? 1f : 0f) - slewAnim) * 0.16f;
        trackingAnim += ((tracking ? 1f : 0f) - trackingAnim) * 0.08f;
        mountKnobSpin += 0.005f + motion * 0.85f + slewAnim * 0.22f;
        focusKnobSpin += 0.0015f + trackingAnim * 0.028f + motion * 0.04f;
        if (mountKnobSpin > 402.1f) mountKnobSpin %= 6.2831855f;
        if (focusKnobSpin > 402.1f) focusKnobSpin %= 6.2831855f;
    }

    public static void tick(Level level, BlockPos pos, BlockState state, TelescopeBlockEntity be) {
        if (!level.isClientSide) return;
        SkyState st = SkyState.get();
        boolean observing = st.telescopeActive && pos.equals(st.activeTelescopePos);
        if (observing) {
            boolean gotoMount = state.getBlock() instanceof TelescopePartBlock tp && state.getValue(TelescopePartBlock.MOUNT) == TelescopePartBlock.MountType.EQ_GOTO;
            if (st.telescopeTrackingLock && gotoMount && be.hasTrackableTarget()) {
                // Locked tracking: the mount compensates Earth rotation. Actual per-frame centering happens in
                // SkyHooks/MouseHandler with the exact render snapshot; here we keep motor state coherent at tick rate.
                SkySnapshot snap = SkyCache.snapshot(st.instant(), st.site());
                be.updateTargetFrom(snap);
                be.slewing = false;
                be.tracking = true;
                be.yawDeg = be.targetYawDeg;
                be.pitchDeg = be.targetPitchDeg;
            } else {
                be.slewing = false;
                be.tracking = false;
                be.yawDeg = st.liveTelescopeAzDeg;
                be.pitchDeg = st.liveTelescopeAltDeg;
                be.targetYawDeg = be.yawDeg;
                be.targetPitchDeg = be.pitchDeg;
            }
            be.animateCounterweight();
            be.animateMechanisms();
            return;
        }
        if (be.hasTrackableTarget() && (be.slewing || be.tracking)) {
            be.updateTargetFrom(SkyCache.snapshot(st.instant(), st.site()));
        }
        if (be.slewing) {
            float dYaw = wrapDeg180(be.targetYawDeg - be.yawDeg);
            float dPitch = be.targetPitchDeg - be.pitchDeg;
            // El contrapeso equilibra el tubo: más contrapeso = slew más suave y estable (menos tirones).
            // counterweightPos: 0.0 (sin contrapeso) .. 1.0 (máximo contrapeso en el extremo de la barra).
            float balance = 1.0f + be.counterweightPos; // 1.0 .. 2.0
            float maxStep = 2.4f * balance; // slew más suave con contrapeso
            if (Math.abs(dYaw) <= maxStep && Math.abs(dPitch) <= maxStep) {
                be.yawDeg = be.targetYawDeg;
                be.pitchDeg = be.targetPitchDeg;
                be.slewing = false;
                be.tracking = be.hasTrackableTarget();
            } else {
                be.yawDeg = (float) Astro.norm360(be.yawDeg + Astro.clamp(dYaw, -maxStep, maxStep));
                be.pitchDeg += (float) Astro.clamp(dPitch, -maxStep, maxStep);
            }
        } else if (be.tracking && be.hasTrackableTarget()) {
            be.yawDeg = be.targetYawDeg;
            be.pitchDeg = be.targetPitchDeg;
        }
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
        counterweightPos = tag.contains("CounterweightPos") ? tag.getFloat("CounterweightPos") : 0.0f;
        counterweightAnim = tag.contains("CounterweightAnim") ? tag.getFloat("CounterweightAnim") : 0.5f;
        hasEqTarget = targetKind == TARGET_EQ;
    }
}