package com.norelys.cieloreal.mixin;

import com.norelys.cieloreal.client.SkyHooks;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Tints vanilla clouds with the Cielo Real palette (sunset, moonlit night, storm grey) when our sky is active. */
@Mixin(ClientLevel.class)
public class ClientLevelMixin {
    @Inject(method = "getCloudColor(F)Lnet/minecraft/world/phys/Vec3;", at = @At("RETURN"), cancellable = true)
    private void cieloreal$cloudTint(float partialTick, CallbackInfoReturnable<Vec3> cir) {
        try {
            Vec3 c = SkyHooks.cloudColor();
            if (c != null) cir.setReturnValue(c);
        } catch (Throwable ignored) {
            // Keep vanilla clouds if anything goes wrong.
        }
    }

    /**
     * Drives the voxel/terrain sky-light brightness from the mod's Sun/Moon position so the world lighting
     * (day bright, night dark, moonlight) always matches the rendered sky, even in REAL/PRESET clock modes.
     * Vanilla getSkyDarken range is ~0.2 (deep night) .. 1.0 (full day).
     */
    @Inject(method = "getSkyDarken(F)F", at = @At("RETURN"), cancellable = true)
    private void cieloreal$skyDarken(float partialTick, CallbackInfoReturnable<Float> cir) {
        try {
            if (!SkyHooks.worldLightSynced) return;
            float wll = (float) SkyHooks.worldLightLevel;
            // Moonless nights are practically black (no residual 0.2 floor): terrain light must come only
            // from the Sun, the Moon (scaled by illuminated fraction) or artificial light sources.
            cir.setReturnValue(wll < 0f ? 0f : Math.min(1f, wll));
        } catch (Throwable ignored) {
            // Keep vanilla brightness if anything goes wrong.
        }
    }
}
