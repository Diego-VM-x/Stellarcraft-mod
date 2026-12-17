package com.norelys.cieloreal.mixin;

import com.norelys.cieloreal.SkyState;
import com.norelys.cieloreal.stellarium.AstronomyZoomController;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Applies Stellarium-style logarithmic optical zoom FOV when observing through a telescope. */
@Mixin(GameRenderer.class)
public class GameRendererMixin {
    @Inject(method = "getFov(Lnet/minecraft/client/Camera;FZ)D", at = @At("RETURN"), cancellable = true)
    private void cieloreal$telescopeZoom(Camera camera, float partialTick, boolean useFovSetting, CallbackInfoReturnable<Double> cir) {
        double base = cir.getReturnValueD();
        AstronomyZoomController zoom = AstronomyZoomController.get();
        SkyState st = SkyState.get();
        if (st.telescopeActive) {
            if (zoom.zoomT() < 0.005f) {
                zoom.setTargetFovDeg(st.telescopeFovDeg());
            }
            float fov = zoom.update((float) base, partialTick);
            cir.setReturnValue((double) fov);
        } else {
            zoom.update((float) base, partialTick);
        }
    }
}
