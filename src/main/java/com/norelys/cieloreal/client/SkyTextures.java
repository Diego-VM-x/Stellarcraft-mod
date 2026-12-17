package com.norelys.cieloreal.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.norelys.cieloreal.CieloRealMod;
import com.norelys.cieloreal.astronomy.Astro;
import com.norelys.cieloreal.astronomy.DeepSkyCatalog;
import net.fabricmc.loader.api.FabricLoader;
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
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Loads the JPG/PNG sky maps directly with STB and uploads them as GL textures (JPG is not supported by NativeImage). */
public final class SkyTextures {
    private static final SkyTextures INSTANCE = new SkyTextures();
    public static SkyTextures get() { return INSTANCE; }

    private boolean loaded = false;
    private int milkyway = 0, moon = 0, moonHd = 0, moonNormals = 0, moonHorizon = 0, white = 0, saturnRing = 0;
    private int dsoGalaxy = 0, dsoNebula = 0, dsoPlanetary = 0, dsoGlobular = 0, dsoCluster = 0;
    private boolean moonHdTried = false;
    private final Map<String, Integer> bodyTex = new HashMap<>();
    private final Map<String, Boolean> missingReported = new HashMap<>();
    private final Map<Integer, Integer> dsoSurveyTex = new HashMap<>();
    private final Set<Integer> dsoPending = ConcurrentHashMap.newKeySet();
    private final Set<Integer> dsoFailed = ConcurrentHashMap.newKeySet();
    private static final ExecutorService SURVEY_POOL = Executors.newFixedThreadPool(2, r -> {
        Thread t = new Thread(r, "Stellarcraft-DSS2");
        t.setDaemon(true);
        return t;
    });

    private SkyTextures() {}

    private boolean dsoGalTried, dsoNebTried, dsoPnTried, dsoGclTried, dsoOclTried;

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
    /**
     * Returns an exact real DSS2 sky-survey cutout for this specific DSO (cached in config/stellarcraft_cache/),
     * downloading asynchronously on demand so each nebula/galaxy is 100% unique with zero watermarks.
     */
    public int dsoSurveyTexture(DeepSkyCatalog.Dso d) {
        ensureLoaded();
        Integer cached = dsoSurveyTex.get(d.index);
        if (cached != null) return cached;
        Path cacheDir = FabricLoader.getInstance().getConfigDir().resolve("stellarcraft_cache");
        Path file = cacheDir.resolve("dso512_" + d.index + ".jpg");
        if (Files.exists(file)) {
            int tex = loadFile(file, true);
            if (tex != 0) {
                dsoSurveyTex.put(d.index, tex);
                return tex;
            }
        }
        if (!dsoFailed.contains(d.index) && dsoPending.add(d.index)) {
            SURVEY_POOL.submit(() -> {
                try {
                    Files.createDirectories(cacheDir);
                    double raDeg = Astro.norm360(d.raRad * Astro.RAD2DEG);
                    double decDeg = d.decRad * Astro.RAD2DEG;
                    double fovDeg = Math.max(0.06, Math.min(2.5, Math.max(d.majorArcMin, 3.0) * 1.8 / 60.0));
                    String url = String.format(Locale.ROOT,
                            "https://alasky.cds.unistra.fr/hips-image-services/hips2fits?hips=CDS/P/DSS2/color&width=512&height=512&fov=%.4f&ra=%.5f&dec=%.5f&format=jpg",
                            fovDeg, raDeg, decDeg);
                    HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
                    conn.setConnectTimeout(6000);
                    conn.setReadTimeout(10000);
                    conn.setRequestProperty("User-Agent", "StellarcraftMod/0.4");
                    if (conn.getResponseCode() == 200) {
                        try (InputStream in = conn.getInputStream()) {
                            byte[] bytes = in.readAllBytes();
                            if (bytes.length > 500) Files.write(file, bytes);
                            else dsoFailed.add(d.index);
                        }
                    } else {
                        dsoFailed.add(d.index);
                    }
                } catch (Throwable t) {
                    dsoFailed.add(d.index);
                } finally {
                    dsoPending.remove(d.index);
                }
            });
        }
        return dsoTexture(d.type);
    }

    private int loadFile(Path path, boolean radialFade) {
        try {
            byte[] data = Files.readAllBytes(path);
            return uploadStb(data, false, radialFade, path.toString());
        } catch (Throwable t) {
            return 0;
        }
    }

    public synchronized int dsoTexture(String type) {
        ensureLoaded();
        if (type == null) type = "Nb";
        return switch (type) {
            case "G", "GPair", "GTrpl", "GGroup" -> {
                if (!dsoGalTried) { dsoGalTried = true; dsoGalaxy = load("dso_galaxy.jpg", false); }
                yield dsoGalaxy != 0 ? dsoGalaxy : white;
            }
            case "GCl" -> {
                if (!dsoGclTried) { dsoGclTried = true; dsoGlobular = load("dso_globular.jpg", false); }
                yield dsoGlobular != 0 ? dsoGlobular : white;
            }
            case "OCl", "Cl+N" -> {
                if (!dsoOclTried) { dsoOclTried = true; dsoCluster = load("dso_cluster.jpg", false); }
                yield dsoCluster != 0 ? dsoCluster : white;
            }
            case "PN" -> {
                if (!dsoPnTried) { dsoPnTried = true; dsoPlanetary = load("dso_planetary.jpg", false); }
                yield dsoPlanetary != 0 ? dsoPlanetary : white;
            }
            default -> {
                if (!dsoNebTried) { dsoNebTried = true; dsoNebula = load("dso_nebula.jpg", false); }
                yield dsoNebula != 0 ? dsoNebula : white;
            }
        };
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
        ResourceLocation rl = new ResourceLocation(CieloRealMod.MODID, "textures/sky/" + file);
        try {
            Optional<Resource> res = Minecraft.getInstance().getResourceManager().getResource(rl);
            if (res.isEmpty()) {
                if (missingReported.put(file, Boolean.TRUE) == null) CieloRealMod.LOGGER.warn("Cielo Real: recurso ausente {}", rl);
                return 0;
            }
            byte[] data;
            try (InputStream in = res.get().open()) { data = in.readAllBytes(); }
            return uploadStb(data, repeat, false, rl.toString());
        } catch (Throwable t) {
            CieloRealMod.LOGGER.warn("Cielo Real: error cargando {}: {}", rl, t.toString());
            return 0;
        }
    }

    private int uploadStb(byte[] data, boolean repeat, boolean radialFade, String label) {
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
            if (radialFade) {
                for (int py = 0; py < height; py++) {
                    double dy = (py - height * 0.5) / (height * 0.5);
                    for (int px = 0; px < width; px++) {
                        double dx = (px - width * 0.5) / (width * 0.5);
                        double r = Math.hypot(dx, dy);
                        if (r > 0.58) {
                            double t = Math.max(0.0, Math.min(1.0, (1.0 - r) / 0.38));
                            double fade = t * t * (3.0 - 2.0 * t);
                            int idx = (py * width + px) * 4;
                            pixels.put(idx, (byte) Math.round((pixels.get(idx) & 0xFF) * fade));
                            pixels.put(idx + 1, (byte) Math.round((pixels.get(idx + 1) & 0xFF) * fade));
                            pixels.put(idx + 2, (byte) Math.round((pixels.get(idx + 2) & 0xFF) * fade));
                        }
                    }
                }
            }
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
