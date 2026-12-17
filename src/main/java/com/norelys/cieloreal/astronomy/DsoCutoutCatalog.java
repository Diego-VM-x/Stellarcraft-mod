package com.norelys.cieloreal.astronomy;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/** Stellarium-style DSO cutout metadata (world corners + local texture file + credits). */
public final class DsoCutoutCatalog {
    public static final class Cutout {
        public final String label;
        public final String file;
        public final double[][] worldCoords;
        public final String credit;

        Cutout(String label, String file, double[][] worldCoords, String credit) {
            this.label = label;
            this.file = file;
            this.worldCoords = worldCoords;
            this.credit = credit;
        }
    }

    private static volatile DsoCutoutCatalog INSTANCE;
    private final Map<String, Cutout> entries;

    private DsoCutoutCatalog(Map<String, Cutout> entries) {
        this.entries = Collections.unmodifiableMap(entries);
    }

    public Cutout get(String label) {
        return label == null ? null : entries.get(label);
    }

    public int size() { return entries.size(); }

    public static DsoCutoutCatalog get() {
        DsoCutoutCatalog c = INSTANCE;
        if (c == null) {
            synchronized (DsoCutoutCatalog.class) {
                c = INSTANCE;
                if (c == null) { c = load(); INSTANCE = c; }
            }
        }
        return c;
    }

    private static DsoCutoutCatalog load() {
        Map<String, Cutout> map = new HashMap<>();
        try (InputStream in = DsoCutoutCatalog.class.getResourceAsStream("/assets/cieloreal/data/dso_cutouts.json")) {
            if (in == null) return new DsoCutoutCatalog(map);
            JsonObject root = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            JsonObject entries = root.getAsJsonObject("entries");
            if (entries == null) return new DsoCutoutCatalog(map);
            for (Map.Entry<String, JsonElement> e : entries.entrySet()) {
                JsonObject o = e.getValue().getAsJsonObject();
                String file = o.has("file") ? o.get("file").getAsString() : "";
                if (file.isEmpty()) continue;
                JsonArray wc = o.getAsJsonArray("worldCoords");
                if (wc == null || wc.size() != 4) continue;
                double[][] corners = new double[4][2];
                for (int i = 0; i < 4; i++) {
                    JsonArray p = wc.get(i).getAsJsonArray();
                    corners[i][0] = p.get(0).getAsDouble();
                    corners[i][1] = p.get(1).getAsDouble();
                }
                String credit = o.has("credit") && !o.get("credit").isJsonNull() ? o.get("credit").getAsString() : "";
                map.put(e.getKey(), new Cutout(e.getKey(), file, corners, credit));
            }
        } catch (Throwable ignored) {
            // Empty catalog fallback: objects still draw the clean glow/marker layer.
        }
        return new DsoCutoutCatalog(map);
    }
}
