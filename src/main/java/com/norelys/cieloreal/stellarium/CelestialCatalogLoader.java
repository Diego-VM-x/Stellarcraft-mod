package com.norelys.cieloreal.stellarium;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.norelys.cieloreal.CieloRealMod;
import net.fabricmc.fabric.api.resource.SimpleSynchronousResourceReloadListener;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;

import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

/**
 * Reloads assets/cieloreal/celestial/dso_catalog.json cleanly on F3+T.
 */
public final class CelestialCatalogLoader implements SimpleSynchronousResourceReloadListener {
    private static final CelestialCatalogLoader INSTANCE = new CelestialCatalogLoader();
    private static final ResourceLocation CATALOG_ID = new ResourceLocation(CieloRealMod.MODID, "celestial/dso_catalog.json");
    private static final ResourceLocation LISTENER_ID = new ResourceLocation(CieloRealMod.MODID, "celestial_catalog_loader");

    private volatile List<CelestialObject> objects = List.of();

    private CelestialCatalogLoader() {}

    public static CelestialCatalogLoader get() { return INSTANCE; }

    public List<CelestialObject> objects() { return objects; }

    @Override
    public ResourceLocation getFabricId() { return LISTENER_ID; }

    @Override
    public void onResourceManagerReload(ResourceManager manager) {
        Optional<Resource> res = manager.getResource(CATALOG_ID);
        if (res.isEmpty()) {
            CieloRealMod.LOGGER.warn("Stellarcraft: no se encontró {}", CATALOG_ID);
            objects = List.of();
            return;
        }
        try (Reader reader = new InputStreamReader(res.get().open(), StandardCharsets.UTF_8)) {
            JsonObject root = JsonParser.parseReader(reader).getAsJsonObject();
            JsonArray arr = root.getAsJsonArray("objects");
            List<CelestialObject> loaded = new ArrayList<>(arr.size());
            for (JsonElement el : arr) {
                JsonObject o = el.getAsJsonObject();
                String id = o.get("id").getAsString();
                String name = o.get("name").getAsString();
                CelestialObject.Type type = CelestialObject.Type.fromString(o.get("type").getAsString());
                double raHours = o.get("ra_hours").getAsDouble();
                double decDeg = o.get("dec_deg").getAsDouble();
                double mag = o.get("magnitude").getAsDouble();
                double w = o.get("width_arcmin").getAsDouble();
                double h = o.get("height_arcmin").getAsDouble();
                float pa = o.has("position_angle_deg") ? o.get("position_angle_deg").getAsFloat() : 0.0f;
                ResourceLocation tex = null;
                if (o.has("texture") && !o.get("texture").isJsonNull()) {
                    String texStr = o.get("texture").getAsString();
                    if (!texStr.isBlank()) tex = new ResourceLocation(texStr);
                }
                boolean blackBg = !o.has("black_background") || o.get("black_background").getAsBoolean();
                loaded.add(new CelestialObject(id, name, type, raHours, decDeg, mag, w, h, pa, tex, blackBg));
            }
            this.objects = Collections.unmodifiableList(loaded);
            CieloRealMod.LOGGER.info("Stellarcraft: catálogo DSO recargado ({} objetos)", loaded.size());
        } catch (Exception e) {
            CieloRealMod.LOGGER.error("Stellarcraft: error cargando dso_catalog.json", e);
        }
    }
}
