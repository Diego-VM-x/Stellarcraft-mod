package com.norelys.cieloreal.mixin;

import com.norelys.cieloreal.SkyState;
import com.norelys.cieloreal.astronomy.Astro;
import com.norelys.cieloreal.block.TelescopeBlockEntity;
import com.norelys.cieloreal.client.TelescopeControl;
import com.norelys.cieloreal.stellarium.AstronomyZoomController;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.util.SmoothDouble;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Scales mouse sensitivity non-linearly via tan(fov/2)/tan(baseFov/2) with cinematic smoothing
 * and allows continuous mouse-wheel zooming while observing through the telescope.
 */
@Mixin(MouseHandler.class)
public class MouseHandlerMixin {
    @Shadow private double accumulatedDX;
    @Shadow private double accumulatedDY;
    @Shadow private final SmoothDouble smoothTurnX = new SmoothDouble();
    @Shadow private final SmoothDouble smoothTurnY = new SmoothDouble();

    @Unique private double stellarcraft$lastTime = 0.0;

    @Inject(method = "onScroll(JDD)V", at = @At("HEAD"), cancellable = true)
    private void stellarcraft$scrollZoom(long window, double horizontal, double vertical, CallbackInfo ci) {
        // Fixed eyepiece zoom: prevent accidental hotbar scroll while observing through the telescope.
        SkyState st = SkyState.get();
        Minecraft mc = Minecraft.getInstance();
        if (st.telescopeActive && mc.screen == null && mc.player != null) {
            ci.cancel();
        }
    }

    @Inject(method = "turnPlayer()V", at = @At("HEAD"), cancellable = true)
    private void stellarcraft$cinematicTelescopeTurn(CallbackInfo ci) {
        SkyState st = SkyState.get();
        if (!st.telescopeActive) {
            stellarcraft$lastTime = 0.0;
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;

        // While the GoTo mount is locked on a target, the eyepiece view follows the real RA/Dec axes:
        // ignore free mouse look and align the camera to the physical optical tube every tick.
        if (st.telescopeTrackingLock) {
            TelescopeBlockEntity be = TelescopeControl.activeTelescope(mc, st);
            if (be != null && be.hasTrackableTarget() && TelescopeControl.isGotoMount(mc, st)) {
                double[] aa = TelescopeControl.mountAzAltRad(be, st.site().latRad());
                double altDeg = Math.toDegrees(aa[0]);
                double azDeg = Astro.norm360(Math.toDegrees(aa[1]));
                mc.player.setYRot(TelescopeBlockEntity.wrapDeg180((float) azDeg - 180.0f));
                mc.player.setXRot(-(float) Astro.clamp(altDeg, -89.0, 89.0));
                this.accumulatedDX = 0.0;
                this.accumulatedDY = 0.0;
                st.telescopeLimitHit = false;
                ci.cancel();
                return;
            }
        }

        double now = net.minecraft.Util.getMillis() / 1000.0;
        double dt = stellarcraft$lastTime <= 0.0 ? 0.016 : Math.min(0.1, Math.max(0.001, now - stellarcraft$lastTime));
        stellarcraft$lastTime = now;

        float zoomScale = AstronomyZoomController.get().sensitivityScale();
        double sens = mc.options.sensitivity().get() * 0.6 + 0.2;
        double factor = sens * sens * sens * 8.0 * zoomScale;

        double dx = this.smoothTurnX.getNewDeltaValue(this.accumulatedDX * factor, dt * 11.0);
        double dy = this.smoothTurnY.getNewDeltaValue(this.accumulatedDY * factor, dt * 11.0);
        this.accumulatedDX = 0.0;
        this.accumulatedDY = 0.0;

        int invert = mc.options.invertYMouse().get() ? -1 : 1;
        float curPitch = mc.player.getXRot();
        float nextPitch = (float) (curPitch + dy * 0.15 * invert);
        boolean hit = false;
        if (nextPitch < -88.0f) { nextPitch = -88.0f; hit = true; }
        if (nextPitch > 12.0f) { nextPitch = 12.0f; hit = true; }
        st.telescopeLimitHit = hit;

        mc.player.turn(dx, (nextPitch - curPitch) / 0.15);
        ci.cancel();
    }
}
