package com.norelys.cieloreal.astronomy;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Countries and first-level administrative divisions with representative coordinates. */
public final class LocationCatalog {
    public static final class State {
        public final String name; public final double lat, lon;
        State(String name, double lat, double lon) { this.name=name; this.lat=lat; this.lon=lon; }
    }
    public static final class Country {
        public final String code, name; public final double lat, lon; public final List<State> states;
        Country(String code, String name, double lat, double lon, List<State> states) { this.code=code; this.name=name; this.lat=lat; this.lon=lon; this.states=states; }
    }
    private static volatile LocationCatalog INSTANCE;
    private final List<Country> countries;
    private LocationCatalog(List<Country> countries) { this.countries = countries; }
    public static LocationCatalog get() {
        LocationCatalog c = INSTANCE;
        if (c == null) { synchronized (LocationCatalog.class) { c = INSTANCE; if (c == null) { c = load(); INSTANCE = c; } } }
        return c;
    }
    private static LocationCatalog load() {
        try (Reader r = new InputStreamReader(LocationCatalog.class.getResourceAsStream("/assets/cieloreal/data/locations.json"), StandardCharsets.UTF_8)) {
            JsonArray arr = JsonParser.parseReader(r).getAsJsonArray();
            List<Country> list = new ArrayList<>();
            for (JsonElement el : arr) {
                JsonObject o = el.getAsJsonObject();
                List<State> states = new ArrayList<>();
                for (JsonElement se : o.getAsJsonArray("states")) {
                    JsonObject so = se.getAsJsonObject();
                    states.add(new State(so.get("name").getAsString(), so.get("lat").getAsDouble(), so.get("lon").getAsDouble()));
                }
                list.add(new Country(o.get("code").getAsString(), o.get("name").getAsString(), o.get("lat").getAsDouble(), o.get("lon").getAsDouble(), states));
            }
            return new LocationCatalog(list);
        } catch (Exception e) { throw new IllegalStateException("No se pudieron cargar las ubicaciones", e); }
    }
    public List<Country> countries() { return countries; }
    public Country byCode(String code) { if (code != null) for (Country c : countries) if (c.code.equalsIgnoreCase(code)) return c; return null; }

    /** Lower-case, accent-insensitive text used by the country/state search boxes. */
    public static String normalize(String s) {
        if (s == null) return "";
        String n = Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}+", "");
        return n.toLowerCase(Locale.ROOT).trim();
    }
}
