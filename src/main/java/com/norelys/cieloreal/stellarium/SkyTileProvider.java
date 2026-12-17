package com.norelys.cieloreal.stellarium;

import org.joml.Vector3f;

import java.util.List;

/**
 * Abstraction for wide-field sky survey tiles (simplified RA/Dec LOD pyramid, replaceable with full HEALPix HiPS).
 */
public interface SkyTileProvider {
    record SkyTile(
            int lod,
            int ix,
            int iy,
            double raMinRad,
            double raMaxRad,
            double decMinRad,
            double decMaxRad,
            int glTextureId
    ) {}

    /**
     * Selects visible tiles for the current camera direction, FOV, observer latitude and Local Sidereal Time,
     * lazily uploading textures within the configured VRAM LRU budget and evicting stale tiles.
     */
    List<SkyTile> visibleTiles(Vector3f camDir, float fovDeg, double latRad, double lstRad);

    /** Releases all GPU tile textures. */
    void clear();
}
