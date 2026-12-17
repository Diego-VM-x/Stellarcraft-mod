package com.norelys.cieloreal.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.norelys.cieloreal.CieloRealMod;
import com.norelys.cieloreal.SkyState;
import com.norelys.cieloreal.stellarium.AstronomyZoomController;
import com.norelys.cieloreal.stellarium.CelestialCatalogLoader;
import com.norelys.cieloreal.stellarium.CelestialSkyRenderer;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.BlockEntityRendererRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.CoreShaderRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.resource.ResourceManagerHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;
import org.lwjgl.glfw.GLFW;

public class CieloRealClient implements ClientModInitializer {
    private static boolean prevTKey = false;

    @Override
    public void onInitializeClient() {
        KeyBindingHelper.registerKeyBinding(SkyHooks.CHART_KEY);
        KeyBindingHelper.registerKeyBinding(SkyHooks.CATALOG_KEY);
        KeyBindingHelper.registerKeyBinding(SkyHooks.CONFIG_KEY);
        BlockEntityRendererRegistry.register(CieloRealMod.TELESCOPE_BE, TelescopeBlockEntityRenderer::new);
        HudRenderCallback.EVENT.register(TargetHud::render);

        // Stellarium-style resource reload listener (F3+T) & custom black-level/additive DSO core shader
        ResourceManagerHelper.get(PackType.CLIENT_RESOURCES).registerReloadListener(CelestialCatalogLoader.get());
        CoreShaderRegistrationCallback.EVENT.register(context -> context.register(
                new ResourceLocation(CieloRealMod.MODID, "dso_additive"),
                DefaultVertexFormat.POSITION_TEX_COLOR,
                shader -> CelestialSkyRenderer.dsoAdditiveShader = shader
        ));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (SkyHooks.CHART_KEY.consumeClick()) {
                SkyHooks.openChart();
            }
            while (SkyHooks.CATALOG_KEY.consumeClick()) {
                SkyHooks.openCatalog();
            }
            while (SkyHooks.CONFIG_KEY.consumeClick()) {
                SkyHooks.openConfig();
            }
            handleTelescopeControls(client);
            SkyHooks.onClientTick(client);
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            SkyState.get().telescopeActive = false;
            SkyState.get().activeTelescopePos = null;
            AstronomyZoomController.get().resetZoom();
            SkyHooks.resetOnboarding();
        });
    }

    private static void handleTelescopeControls(Minecraft mc) {
        SkyState st = SkyState.get();
        if (!st.telescopeActive || mc.player == null || mc.screen != null) {
            prevTKey = false;
            return;
        }
        long win = mc.getWindow().getWindow();
        boolean tDown = InputConstants.isKeyDown(win, GLFW.GLFW_KEY_T);
        if (tDown && !prevTKey) {
            st.telescopeTrackingLock = !st.telescopeTrackingLock;
        }
        prevTKey = tDown;

        if (!st.telescopeTrackingLock) {
            float speed = (float) (3.2 * AstronomyZoomController.get().sensitivityScale());
            float dyaw = 0f, dpitch = 0f;
            if (InputConstants.isKeyDown(win, GLFW.GLFW_KEY_LEFT)) dyaw -= speed;
            if (InputConstants.isKeyDown(win, GLFW.GLFW_KEY_RIGHT)) dyaw += speed;
            if (InputConstants.isKeyDown(win, GLFW.GLFW_KEY_UP)) dpitch -= speed;
            if (InputConstants.isKeyDown(win, GLFW.GLFW_KEY_DOWN)) dpitch += speed;
            if (dyaw != 0f || dpitch != 0f) {
                mc.player.turn(dyaw / 0.15f, dpitch / 0.15f);
            }
        }
    }
}
