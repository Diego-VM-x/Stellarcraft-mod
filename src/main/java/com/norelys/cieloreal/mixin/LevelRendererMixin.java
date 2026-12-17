package com.norelys.cieloreal.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.norelys.cieloreal.CieloRealMod;
import com.norelys.cieloreal.client.SkyHooks;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.LevelRenderer;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Replaces the vanilla Overworld sky pass with the Cielo Real renderer. Terrain is drawn afterwards and covers it. */
@Mixin(LevelRenderer.class)
public class LevelRendererMixin {
    @Inject(method = "renderSky(Lcom/mojang/blaze3d/vertex/PoseStack;Lorg/joml/Matrix4f;FLnet/minecraft/client/Camera;ZLjava/lang/Runnable;)V", at = @At("HEAD"), cancellable = true)
    private void cieloreal$renderSky(PoseStack pose, Matrix4f projection, float partialTick, Camera camera, boolean isFoggy, Runnable skyFogSetup, CallbackInfo ci) {
        try {
            if (SkyHooks.renderWorld(pose, camera, partialTick)) ci.cancel();
        } catch (Throwable t) {
            CieloRealMod.LOGGER.error("Cielo Real: error dibujando el cielo; se usa el cielo de Minecraft", t);
        }
    }
}
