package com.norelys.cieloreal.mixin;

import com.norelys.cieloreal.client.SkyHooks;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.FogRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Tints terrain/water fog with the horizon colour of the Cielo Real sky so the world fades into the actual horizon
 * (twilight glow, moonlit blue, overcast grey) instead of the vanilla day/night fog. Also darkens/brightens the world
 * based on the mod's Sun/Moon position so daytime is bright and night is dark. Skipped whenever Cielo Real is
 * not drawing the sky (other dimensions, underwater, replacement disabled).
 */
@Mixin(FogRenderer.class)
public class FogRendererMixin {
    @Shadow private static float fogRed;
    @Shadow private static float fogGreen;
    @Shadow private static float fogBlue;

    @Inject(method = "setupColor(Lnet/minecraft/client/Camera;FLnet/minecraft/client/multiplayer/ClientLevel;IF)V", at = @At("TAIL"))
    private static void cieloreal$matchHorizon(Camera camera, float partialTick, ClientLevel level, int renderDistance, float darkenWorldAmount, CallbackInfo ci) {
        try {
            float[] c = SkyHooks.fogColor(camera);
            if (c != null) {
                fogRed = c[0];
                fogGreen = c[1];
                fogBlue = c[2];
            }
            // Apply a gentle brightness scale driven by the mod's Sun/Moon position.
            // The horizon palette already encodes day/night brightness, so we must NOT over-darken it:
            // full day leaves the fog untouched, night fades it only slightly.
            // worldLightLevel: 0 = pitch dark night, 1 = bright noon.
            if (SkyHooks.worldLightSynced) {
                double wll = SkyHooks.worldLightLevel;
                // Moonless night -> fog practically black; sunlight/moonlight restores it smoothly.
                float dim = (float) (0.03 + 0.97 * wll);
                fogRed *= dim; fogGreen *= dim; fogBlue *= dim;
            }
        } catch (Throwable ignored) {
            // Keep vanilla fog if anything goes wrong.
        }
    }
}
