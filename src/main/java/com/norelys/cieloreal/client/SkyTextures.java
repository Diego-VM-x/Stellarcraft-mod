package com.norelys.cieloreal.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.norelys.cieloreal.CieloRealMod;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL21;
import org.lwjgl.opengl.GL30;
import org.lwjgl.stb.STBImage;

import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/** Loads the JPG/PNG sky maps directly with STB and uploads them as GL textures (JPG is not supported by NativeImage). */
public final class SkyTextures {
    private static final SkyTextures INSTANCE = new SkyTextures();
    public static SkyTextures get() { return INSTANCE; }

    private boolean loaded = false;
    private int milkyway = 0, moon = 0, moonHd = 0, moonNormals = 0, moonHorizon = 0, white = 0, saturnRing = 0;
    private boolean moonHdTried = false;
    private final Map<String, Integer> bodyTex = new HashMap<>();
    private final Map<String, Boolean> missingReported = new HashMap<>();
    private final Map<String, Integer> dsoCutoutTex = new HashMap<>();

    private SkyTextures() {}

    public synchronized void ensureLoaded() {
        if (loaded) return;
        loaded = true;
        white = makeWhite();
        milkyway = load("milkyway.jpg", true);
        moon = load("moon.jpg", false);
        moonNormals = load("moon_normals.png", false);
        moonHorizon = load("moon_horizon.png", false);
        saturnRing = load("saturn_ring.png", false);
        for (String n : new String[]{"sun", "mercury", "venus", "mars", "jupiter", "saturn", "uranus", "neptune"}) {
            bodyTex.put(n, load(n + ".jpg", false));
        }
        bodyTex.put("pluto", 0);
        if (milkyway == 0) CieloRealMod.LOGGER.warn("Stellarcraft: no se pudo cargar la textura de la Vía Láctea");
    }

    /** HD Moon is loaded on demand with safe max-texture-size guard so low-VRAM GPUs fall back cleanly to 2K moon.jpg. */
    public synchronized int moonTexture(boolean hd) {
        ensureLoaded();
        if (!hd) return moon != 0 ? moon : white;
        if (!moonHdTried) {
            moonHdTried = true;
            int maxTex = GL11.glGetInteger(GL11.GL_MAX_TEXTURE_SIZE);
            if (maxTex >= 8192) {
                moonHd = load("moon_hd.jpg", false);
            }
        }
        return moonHd != 0 ? moonHd : (moon != 0 ? moon : white);
    }
    public int moonNormals() { ensureLoaded(); return moonNormals; }
    public int moonHorizon() { ensureLoaded(); return moonHorizon; }
    public int milkyway() { ensureLoaded(); return milkyway; }
    public int saturnRing() { ensureLoaded(); return saturnRing; }
    /** Stellarium-style per-object additive cutout (black sky background = transparent). */
    public synchronized int dsoCutout(String file) {
        ensureLoaded();
        if (file == null || file.isEmpty()) return white;
        Integer cached = dsoCutoutTex.get(file);
        if (cached != null) return cached;
        int tex = loadRelative("textures/dso/" + file, false);
        if (tex == 0) tex = white;
        dsoCutoutTex.put(file, tex);
        return tex;
    }
    public int white() { ensureLoaded(); return white; }
    public int body(String id) { ensureLoaded(); Integer t = bodyTex.get(id); return t == null ? 0 : t; }

    private int makeWhite() {
        int id = GL11.glGenTextures();
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, id);
        ByteBuffer px = BufferUtils.createByteBuffer(4);
        px.put((byte)255).put((byte)255).put((byte)255).put((byte)255).flip();
        GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, 1, 1, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, px);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
        return id;
    }
    private int load(String file, boolean repeat) {
        return loadRelative("textures/sky/" + file, repeat);
    }
    private int loadRelative(String relativePath, boolean repeat) {
        ResourceLocation rl = new ResourceLocation(CieloRealMod.MODID, relativePath);
        try {
            Optional<Resource> res = Minecraft.getInstance().getResourceManager().getResource(rl);
            if (res.isEmpty()) {
                if (missingReported.put(relativePath, Boolean.TRUE) == null) CieloRealMod.LOGGER.warn("Cielo Real: recurso ausente {}", rl);
                return 0;
            }
            byte[] data;
            try (InputStream in = res.get().open()) { data = in.readAllBytes(); }
            return uploadStb(data, repeat, rl.toString());
        } catch (Throwable t) {
            CieloRealMod.LOGGER.warn("Cielo Real: error cargando {}: {}", rl, t.toString());
            return 0;
        }
    }

    private int uploadStb(byte[] data, boolean repeat, String label) {
        try {
            ByteBuffer raw = BufferUtils.createByteBuffer(data.length);
            raw.put(data); raw.flip();
            IntBuffer w = BufferUtils.createIntBuffer(1), h = BufferUtils.createIntBuffer(1), c = BufferUtils.createIntBuffer(1);
            ByteBuffer pixels = STBImage.stbi_load_from_memory(raw, w, h, c, 4);
            if (pixels == null) {
                CieloRealMod.LOGGER.warn("Stellarcraft: STB no pudo decodificar {}: {}", label, STBImage.stbi_failure_reason());
                return 0;
            }
            int width = w.get(0), height = h.get(0);
            int prevUnpackBuf = GL11.glGetInteger(GL21.GL_PIXEL_UNPACK_BUFFER_BINDING);
            int prevRowLen = GL11.glGetInteger(GL12.GL_UNPACK_ROW_LENGTH);
            int prevSkipPx = GL11.glGetInteger(GL12.GL_UNPACK_SKIP_PIXELS);
            int prevSkipRows = GL11.glGetInteger(GL12.GL_UNPACK_SKIP_ROWS);
            int prevAlign = GL11.glGetInteger(GL11.GL_UNPACK_ALIGNMENT);
            GL15.glBindBuffer(GL21.GL_PIXEL_UNPACK_BUFFER, 0);
            GL11.glPixelStorei(GL12.GL_UNPACK_ROW_LENGTH, 0);
            GL11.glPixelStorei(GL12.GL_UNPACK_SKIP_PIXELS, 0);
            GL11.glPixelStorei(GL12.GL_UNPACK_SKIP_ROWS, 0);
            GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, 1);

            int id = GL11.glGenTextures();
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, id);
            GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, width, height, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, pixels);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, repeat ? GL11.GL_REPEAT : GL12.GL_CLAMP_TO_EDGE);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, repeat ? GL11.GL_REPEAT : GL12.GL_CLAMP_TO_EDGE);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
            if (RenderSystem.isOnRenderThread()) {
                GL30.glGenerateMipmap(GL11.GL_TEXTURE_2D);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR_MIPMAP_LINEAR);
            } else {
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
            }
            STBImage.stbi_image_free(pixels);
            GL11.glPixelStorei(GL12.GL_UNPACK_ROW_LENGTH, prevRowLen);
            GL11.glPixelStorei(GL12.GL_UNPACK_SKIP_PIXELS, prevSkipPx);
            GL11.glPixelStorei(GL12.GL_UNPACK_SKIP_ROWS, prevSkipRows);
            GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, prevAlign);
            GL15.glBindBuffer(GL21.GL_PIXEL_UNPACK_BUFFER, prevUnpackBuf);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);
            return id;
        } catch (Throwable t) {
            CieloRealMod.LOGGER.warn("Stellarcraft: error cargando {}: {}", label, t.toString());
            return 0;
        }
    }
}
