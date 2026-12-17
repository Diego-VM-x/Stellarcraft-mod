package com.norelys.cieloreal.astronomy;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** 88 IAU constellations (Serpens split in two line groups as in d3-celestial). Lines are a cultural convention. */
public final class ConstellationCatalog {
    public static final class Constellation {
        public final String abbr, name, en;
        public final double[] labelVec;
        public final List<double[]> lineVecs = new ArrayList<>();
        Constellation(String abbr, String name, String en, double[] labelVec) { this.abbr=abbr; this.name=name; this.en=en; this.labelVec=labelVec; }
    
        public String displayName(boolean es) { return name; }
}
    private static volatile ConstellationCatalog INSTANCE;
    private final List<Constellation> list;
    private ConstellationCatalog(List<Constellation> list) { this.list = list; }
    public static ConstellationCatalog get() {
        ConstellationCatalog c = INSTANCE;
        if (c == null) { synchronized (ConstellationCatalog.class) { c = INSTANCE; if (c == null) { c = load(); INSTANCE = c; } } }
        return c;
    }
    private static ConstellationCatalog load() {
        try (Reader r = new InputStreamReader(ConstellationCatalog.class.getResourceAsStream("/assets/cieloreal/data/constellations.json"), StandardCharsets.UTF_8)) {
            JsonArray arr = JsonParser.parseReader(r).getAsJsonArray();
            List<Constellation> list = new ArrayList<>();
            for (JsonElement el : arr) {
                JsonObject o = el.getAsJsonObject();
                JsonArray label = o.getAsJsonArray("label");
                double ra = Math.toRadians(label.get(0).getAsDouble()), dec = Math.toRadians(label.get(1).getAsDouble());
                Constellation c = new Constellation(o.get("abbr").getAsString(), o.get("name").getAsString(), o.get("en").getAsString(), Astro.raDecToVec(ra, dec));
                for (JsonElement lineEl : o.getAsJsonArray("lines")) {
                    JsonArray line = lineEl.getAsJsonArray();
                    double[] flat = new double[line.size()*3];
                    for (int i=0;i<line.size();i++) {
                        JsonArray pt = line.get(i).getAsJsonArray();
                        double[] v = Astro.raDecToVec(Math.toRadians(pt.get(0).getAsDouble()), Math.toRadians(pt.get(1).getAsDouble()));
                        flat[i*3]=v[0]; flat[i*3+1]=v[1]; flat[i*3+2]=v[2];
                    }
                    c.lineVecs.add(flat);
                }
                list.add(c);
            }
            return new ConstellationCatalog(list);
        } catch (Exception e) { throw new IllegalStateException("No se pudieron cargar las constelaciones", e); }
    }
    public List<Constellation> all() { return list; }
    public Constellation byAbbr(String abbr) { for (Constellation c : list) if (c.abbr.equals(abbr)) return c; return null; }
    /** Name of a constellation from its IAU 3-letter abbreviation, e.g. "Ori" -> "Orión". */
    public String nameForAbbr(String abbr) {
        if (abbr == null) return "";
        for (Constellation c : list) if (c.abbr.equalsIgnoreCase(abbr)) return c.name;
        switch (abbr) { case "Ser": return "Serpiente"; case "Boo": return "Boyero"; default: return abbr; }
    }

    public String nameForAbbr(String abbr, boolean es) { return nameForAbbr(abbr); }
}
