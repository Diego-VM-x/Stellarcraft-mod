package com.norelys.cieloreal.stellarium;

import com.norelys.cieloreal.CieloRealMod;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import org.joml.Vector3f;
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
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 5-level RA/Dec sky tile pyramid (LOD 0..4) with frustum culling, lazy GPU loading,
 * mipmaps/GL_CLAMP_TO_EDGE seam prevention, and an LRU VRAM cache.
 */
public final class LayeredSkyTileProvider implements SkyTileProvider {
    public static final int MAX_LOD = 4;
    private static final int[] RA_DIVS  = {1, 4, 8, 16, 32};
    private static final int[] DEC_DIVS = {1, 2, 4,  8, 16};
    private static final int TILE_PX = 128;

    private final long maxVramBytes;
    private long currentVramBytes = 0L;

    private static final class CachedTile {
        final SkyTile tile;
        final long bytes;
        CachedTile(SkyTile tile, long bytes) { this.tile = tile; this.bytes = bytes; }
    }

    private final Map<Long, CachedTile> lru = new LinkedHashMap<>(64, 0.75f, true);
    private final List<SkyTile> frameResult = new ArrayList<>(32);
    private final Vector3f tmpCenter = new Vector3f();

    public LayeredSkyTileProvider(long maxVramBytes) {
        this.maxVramBytes = Math.max(4L * 1024L * 1024L, maxVramBytes);
    }

    public LayeredSkyTileProvider() {
        this(24L * 1024L * 1024L);
    }

    private static long key(int lod, int ix, int iy) {
        return (((long) lod) << 40) | (((long) ix) << 20) | (long) iy;
    }

    private static int selectLod(float fovDeg) {
        if (fovDeg > 55.0f) return 0;
        if (fovDeg > 28.0f) return 1;
        if (fovDeg > 12.0f) return 2;
        if (fovDeg > 4.0f) return 3;
        return 4;
    }

    @Override
    public List<SkyTile> visibleTiles(Vector3f camDir, float fovDeg, double latRad, double lstRad) {
        frameResult.clear();
        int lod = selectLod(fovDeg);
        int nx = RA_DIVS[lod];
        int ny = DEC_DIVS[lod];

        double dRa = (Math.PI * 2.0) / nx;
        double dDec = Math.PI / ny;
        double tileHalfDiag = Math.hypot(dRa * 0.5, dDec * 0.5);
        double halfCone = Math.toRadians(fovDeg * 0.75) + tileHalfDiag;
        float minDot = halfCone >= Math.PI ? -1.0f : (float) Math.cos(halfCone);

        for (int iy = 0; iy < ny; iy++) {
            double decMin = -Math.PI * 0.5 + iy * dDec;
            double decMax = decMin + dDec;
            double decMid = 0.5 * (decMin + decMax);
            for (int ix = 0; ix < nx; ix++) {
                double raMin = ix * dRa;
                double raMax = raMin + dRa;
                double raMid = 0.5 * (raMin + raMax);

                CelestialMath.equatorialToSkyVec(raMid, decMid, latRad, lstRad, tmpCenter);
                if (lod > 0 && camDir.dot(tmpCenter) < minDot) continue;

                long k = key(lod, ix, iy);
                CachedTile ct = lru.get(k);
                if (ct == null) {
                    ct = loadOrGenerateTile(lod, ix, iy, raMin, raMax, decMin, decMax);
                    if (ct != null) {
                        lru.put(k, ct);
                        currentVramBytes += ct.bytes;
                        evictIfNeeded(lod);
                    }
                }
                if (ct != null && ct.tile.glTextureId() != 0) {
                    frameResult.add(ct.tile);
                }
            }
        }
        return frameResult;
    }

    private void evictIfNeeded(int activeLod) {
        if (currentVramBytes <= maxVramBytes) return;
        Iterator<Map.Entry<Long, CachedTile>> it = lru.entrySet().iterator();
        while (it.hasNext() && currentVramBytes > maxVramBytes) {
            Map.Entry<Long, CachedTile> e = it.next();
            CachedTile ct = e.getValue();
            if (ct.tile.lod() == activeLod && lru.size() <= 16) continue;
            if (ct.tile.glTextureId() != 0) GL11.glDeleteTextures(ct.tile.glTextureId());
            currentVramBytes -= ct.bytes;
            it.remove();
        }
    }

    private CachedTile loadOrGenerateTile(int lod, int ix, int iy, double raMin, double raMax, double decMin, double decMax) {
        // Optional resource pack HiPS tile override: assets/cieloreal/textures/hips/l<lod>_<ix>_<iy>.png
        ResourceLocation rl = new ResourceLocation(CieloRealMod.MODID, "textures/hips/l" + lod + "_" + ix + "_" + iy + ".png");
        try {
            Optional<Resource> res = Minecraft.getInstance().getResourceManager().getResource(rl);
            if (res.isPresent()) {
                try (InputStream in = res.get().open()) {
                    byte[] rawBytes = in.readAllBytes();
                    ByteBuffer raw = BufferUtils.createByteBuffer(rawBytes.length);
                    raw.put(rawBytes).flip();
                    IntBuffer w = BufferUtils.createIntBuffer(1), h = BufferUtils.createIntBuffer(1), c = BufferUtils.createIntBuffer(1);
                    ByteBuffer pixels = STBImage.stbi_load_from_memory(raw, w, h, c, 4);
                    if (pixels != null) {
                        int texId = uploadRgbaTexture(pixels, w.get(0), h.get(0));
                        long bytes = (long) w.get(0) * h.get(0) * 4L;
                        STBImage.stbi_image_free(pixels);
                        return new CachedTile(new SkyTile(lod, ix, iy, raMin, raMax, decMin, decMax, texId), bytes);
                    }
                }
            }
        } catch (Throwable ignored) {}

        // Procedural Galactic-plane wide-field dust/starlight tile (subtle scotopic background)
        ByteBuffer buf = BufferUtils.createByteBuffer(TILE_PX * TILE_PX * 4);
        for (int py = 0; py < TILE_PX; py++) {
            double v = (py + 0.5) / TILE_PX;
            double dec = decMin + v * (decMax - decMin);
            double sinDec = Math.sin(dec), cosDec = Math.cos(dec);
            for (int px = 0; px < TILE_PX; px++) {
                double u = (px + 0.5) / TILE_PX;
                double ra = raMin + u * (raMax - raMin);
                // Approximate galactic latitude sin(b) for J2000 (NGP: RA=192.86°, Dec=27.13°)
                double sinB = sinDec * 0.4560 + cosDec * 0.8900 * Math.cos(ra - Math.toRadians(192.859));
                double band = Math.exp(-(sinB * sinB) / 0.045);
                double lWave = 0.72 + 0.28 * Math.cos(ra * 2.0 - 0.9);
                double lum = band * lWave * 28.0;
                int r = (int) Math.min(255, lum * 0.82);
                int g = (int) Math.min(255, lum * 0.90);
                int b = (int) Math.min(255, lum * 1.15);
                int a = (int) Math.min(255, band * 48.0);
                buf.put((byte) r).put((byte) g).put((byte) b).put((byte) a);
            }
        }
        buf.flip();
        int texId = uploadRgbaTexture(buf, TILE_PX, TILE_PX);
        return new CachedTile(new SkyTile(lod, ix, iy, raMin, raMax, decMin, decMax, texId), (long) TILE_PX * TILE_PX * 4L);
    }

    private static int uploadRgbaTexture(ByteBuffer pixels, int width, int height) {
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
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
        GL30.glGenerateMipmap(GL11.GL_TEXTURE_2D);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR_MIPMAP_LINEAR);

        GL11.glPixelStorei(GL12.GL_UNPACK_ROW_LENGTH, prevRowLen);
        GL11.glPixelStorei(GL12.GL_UNPACK_SKIP_PIXELS, prevSkipPx);
        GL11.glPixelStorei(GL12.GL_UNPACK_SKIP_ROWS, prevSkipRows);
        GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, prevAlign);
        GL15.glBindBuffer(GL21.GL_PIXEL_UNPACK_BUFFER, prevUnpackBuf);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);
        return id;
    }

    @Override
    public void clear() {
        for (CachedTile ct : lru.values()) {
            if (ct.tile.glTextureId() != 0) GL11.glDeleteTextures(ct.tile.glTextureId());
        }
        lru.clear();
        currentVramBytes = 0L;
    }
}
