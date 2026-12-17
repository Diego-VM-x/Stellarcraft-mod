package com.norelys.cieloreal.mixin;

import com.norelys.cieloreal.SkyState;
import com.norelys.cieloreal.astronomy.Astro;
import com.norelys.cieloreal.block.TelescopeBlockEntity;
import com.norelys.cieloreal.client.TelescopeControl;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * While observing through the telescope, moves the player's camera to the FRONT of the telescope
 * (just ahead of the objective lens, looking outward along the tube) instead of leaving it behind
 * the telescope at the player's eye position.
 */
@Mixin(Camera.class)
public class CameraMixin {
    @Shadow protected void setPosition(Vec3 pos) { throw new AssertionError(); }

    @Inject(method = "setup(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/world/entity/Entity;ZZF)V", at = @At("TAIL"))
    private void cieloreal$telescopeFrontCamera(BlockGetter level, Entity entity, boolean detached,
                                               boolean thirdPersonReverse, float partialTick, CallbackInfo ci) {
        try {
            SkyState st = SkyState.get();
            if (!st.telescopeActive || st.activeTelescopePos == null) return;
            Minecraft mc = Minecraft.getInstance();
            if (mc.level == null || mc.player == null || entity != mc.player) return;
            BlockPos bp = st.activeTelescopePos;
            Vec3 pivot = new Vec3(bp.getX() + 0.5, bp.getY() + 0.65625, bp.getZ() + 0.5);
            // Only apply while the player is actually near this telescope.
            if (mc.player.position().distanceToSqr(pivot) > 100.0) return;

            double altDeg = st.liveTelescopeAltDeg;
            double azDeg = st.liveTelescopeAzDeg;
            // While tracking, the camera looks along the physical optical tube (real RA/Dec axes + latitude),
            // not along stale yaw/pitch fields or a camera-angle guess.
            if (st.telescopeTrackingLock && TelescopeControl.isGotoMount(mc, st)) {
                TelescopeBlockEntity be = TelescopeControl.activeTelescope(mc, st);
                if (be != null && be.hasTrackableTarget()) {
                    double[] aa = TelescopeControl.mountAzAltRad(be, st.site().latRad());
                    altDeg = Math.toDegrees(aa[0]);
                    azDeg = Astro.norm360(Math.toDegrees(aa[1]));
                }
            }
            double alt = Math.toRadians(altDeg);
            double az = Math.toRadians(azDeg);
            double ca = Math.cos(alt);
            // Horizontal (East, North, Up) -> Minecraft world (+X east, +Y up, -Z north)
            double fx = ca * Math.sin(az);
            double fy = Math.sin(alt);
            double fz = -ca * Math.cos(az);
            // The objective lens is ~1.06 blocks from the mount pivot; sit slightly ahead of it.
            double dist = 1.28;
            setPosition(new Vec3(pivot.x + fx * dist, pivot.y + fy * dist, pivot.z + fz * dist));
        } catch (Throwable ignored) {
            // Keep the vanilla camera if anything goes wrong.
        }
    }
}
