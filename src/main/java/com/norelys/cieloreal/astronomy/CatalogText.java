package com.norelys.cieloreal.astronomy;

import java.util.HashMap;
import java.util.Map;

/** Bilingual (Spanish/English) names and type labels for catalog entries. Pure Java, shared by UI and tests. */
public final class CatalogText {
    private CatalogText() {}

    private static final Map<String, String> COMMON_ES = new HashMap<>(160);
    static {
        put("Andromeda Galaxy", "Galaxia de Andrémeda");
        put("Great Orion Nebula", "Gran Nebulosa de Orión");
        put("Orion Nebula", "Nebulosa de Orión");
        put("Mairan's Nebula", "Nebulosa de Mairan");
        put("Pleiades", "Pléyades");
        put("Beehive", "Cúmulo del Pesebre");
        put("Praesepe Cluster", "Cúmulo del Pesebre");
        put("Ptolemy's Cluster", "Cúmulo de Ptolomeo");
        put("Butterfly Cluster", "Cúmulo de la Mariposa");
        put("Triangulum Galaxy", "Galaxia del Triángulo");
        put("Triangulum Pinwheel", "Galaxia del Triángulo");
        put("Hercules Cluster", "Cúmulo de Hércules");
        put("Hercules Globular Cluster", "Gran Cúmulo Globular de Hércules");
        put("Lagoon Nebula", "Nebulosa de la Laguna");
        put("Eagle Nebula", "Nebulosa del Águila");
        put("Omega Nebula", "Nebulosa Omega");
        put("Trifid Nebula", "Nebulosa Trifida");
        put("Dumbbell Nebula", "Nebulosa Mancuerna");
        put("Ring Nebula", "Nebulosa Anular");
        put("Little Dumbbell Nebula", "Pequeña Nebulosa Mancuerna");
        put("Crab Nebula", "Nebulosa del Cangrejo");
        put("Veil Nebula", "Nebulosa del Velo");
        put("North America Nebula", "Nebulosa de América del Norte");
        put("Pelican Nebula", "Nebulosa del Pelícano");
        put("Rosette Nebula", "Nebulosa Roseta");
        put("California Nebula", "Nebulosa de California");
        put("Heart Nebula", "Nebulosa del Corazón");
        put("Soul Nebula", "Nebulosa del Alma");
        put("Flaming Star Nebula", "Nebulosa Estrella Ardiente");
        put("Monkey Head Nebula", "Cabeza de Mono");
        put("Christmas Tree Cluster", "Cúmulo Árbol de Navidad");
        put("Cone Nebula", "Nebulosa Cono");
        put("Flame Nebula", "Nebulosa Llama");
        put("Horsehead Nebula", "Nebulosa Cabeza de Caballo");
        put("Orion Molecular Cloud", "Nube Molecular de Orión");
        put("Hyades", "Híades");
        put("Alpha Persei Cluster", "Cúmulo Alpha Persei");
        put("Double Cluster", "Doble Cúmulo");
        put("Wishing Well Cluster", "Cúmulo Pozo de los Deseos");
        put("Carina Nebula", "Nebulosa de Carina");
        put("Running Chicken Nebula", "Nebulosa Pollo Corredor");
        put("Statue of Liberty Nebula", "Nebulosa Estatua de la Libertad");
        put("Eta Carinae Nebula", "Nebulosa Eta Carinae");
        put("Keyhole Nebula", "Nebulosa Agujero de Cerradura");
        put("Homunculus Nebula", "Nebulosa Homónculo");
        put("Southern Pinwheel", "Molinillo Austral");
        put("Sombrero Galaxy", "Galaxia Sombrero");
        put("Whirlpool Galaxy", "Galaxia Remolino");
        put("Sunflower Galaxy", "Galaxia Girasol");
        put("Cigar Galaxy", "Galaxia Cigarro");
        put("Black Eye Galaxy", "Galaxia Ojo Negro");
        put("Bode's Galaxy", "Galaxia de Bode");
        put("Centaurus A", "Centaurus A");
        put("Sculptor Galaxy", "Galaxia del Escultor");
        put("Silver Dollar Galaxy", "Galaxia Dólar de Plata");
        put("Southern Pinwheel Galaxy", "Galaxia Molinillo Austral");
        put("Fornax Cluster", "Cúmulo de Fornax");
        put("Virgo Cluster", "Cúmulo de Virgo");
        put("Coma Cluster", "Cúmulo de Coma");
        put("Perseus Cluster", "Cúmulo de Perseo");
        put("Hydra Cluster", "Cúmulo de Hidra");
        put("Centau Cluster", "Cúmulo del Centauro");
        put("Shapley Supercluster", "Supercúmulo de Shapley");
        put("Great Attractor", "Gran Atrator");
        put("Zone of Avoidance", "Zona de Evitación");
        put("Local Group", "Grupo Local");
        put("Magellanic Clouds", "Nubes de Magallanes");
        put("Large Magellanic Cloud", "Gran Nube de Magallanes");
        put("Small Magellanic Cloud", "Pequeña Nube de Magallanes");
        put("Tarantula Nebula", "Nebulosa Tarántula");
        put("30 Doradus", "30 Doradus");
        put("NGC 2070", "NGC 2070");
        put("Coalsack Nebula", "Nebulosa Saco de Carbón");
        put("Jewel Box Cluster", "Cúmulo Joyero");
        put("Omega Centauri", "Omega Centauri");
        put("47 Tucanae", "47 Tucanae");
        put("NGC 104", "NGC 104");
        put("NGC 362", "NGC 362");
        put("Small Magellanic Cloud Globular", "Globular de la Pequeña Nube de Magallanes");
    }
    private static void put(String en, String es) { COMMON_ES.put(en, es); }
    
    public static String translate(String en) {
        if (CatalogLang.isSpanish() && COMMON_ES.containsKey(en)) return COMMON_ES.get(en);
        return en;
    }
    public static String typeLabel(String type) {
        if (!CatalogLang.isSpanish()) return type;
        switch (type) {
            case "Galaxy": return "Galaxia";
            case "Globular Cluster": return "Cúmulo Globular";
            case "Open Cluster": return "Cúmulo Abierto";
            case "Nebula": return "Nebulosa";
            case "Planetary Nebula": return "Nebulosa Planetaria";
            case "Supernova Remnant": return "Resto de Supernova";
            case "Star": return "Estrella";
            case "Double Star": return "Doble Estrella";
            case "Variable Star": return "Estrella Variable";
            case "Exoplanet": return "Exoplaneta";
            case "Asterism": return "Asterismo";
            default: return type;
        }
    }

    private static final Map<String, String> BODY_ES = new HashMap<>(20);
    static {
        putBody("sun", "Sol");
        putBody("moon", "Luna");
        putBody("mercury", "Mercurio");
        putBody("venus", "Venus");
        putBody("mars", "Marte");
        putBody("jupiter", "Júpiter");
        putBody("saturn", "Saturno");
        putBody("uranus", "Urano");
        putBody("neptune", "Neptuno");
        putBody("pluto", "Plutón");
        putBody("io", "Io");
        putBody("europa", "Europa");
        putBody("ganymede", "Ganimedes");
        putBody("callisto", "Calisto");
        putBody("titan", "Titán");
        putBody("enceladus", "Encélado");
        putBody("triton", "Tritón");
        putBody("charon", "Caronte");
    }
    private static void putBody(String id, String es) { BODY_ES.put(id, es); }

    /** Spanish name for a solar-system body, falling back to the English name. */
    public static String bodyEs(String id, String en) {
        return CatalogLang.isSpanish() && BODY_ES.containsKey(id) ? BODY_ES.get(id) : en;
    }

    /** English name for a solar-system body (always returns the English name). */
    public static String bodyEn(String id, String en) {
        return en;
    }

    /** Spanish translation for a common DSO/catalog name, or the original if not found. */
    public static String commonEs(String en) {
        return translate(en);
    }

    private static final Map<String, String> BODY_TYPE_ES = new HashMap<>(10);
    static {
        putBodyType("star", "Estrella");
        putBodyType("planet", "Planeta");
        putBodyType("moon", "Luna");
        putBodyType("dwarf", "Planeta enano");
        putBodyType("asteroid", "Asteroide");
        putBodyType("comet", "Cometa");
    }
    private static void putBodyType(String kind, String es) { BODY_TYPE_ES.put(kind, es); }

    /** Localized name for a solar-system body. */
    public static String bodyName(String id, String en, boolean es) {
        if (es) return bodyEs(id, en);
        return en;
    }

    /** Localized type for a solar-system body. */
    public static String bodyType(String kind, boolean es) {
        if (es && BODY_TYPE_ES.containsKey(kind)) return BODY_TYPE_ES.get(kind);
        return kind;
    }

    private static final Map<String, String> STAR_TYPE_ES = new HashMap<>(5);
    static {
        putStarType("star", "Estrella");
        putStarType("double", "Doble");
        putStarType("variable", "Variable");
        putStarType("binary", "Binaria");
    }
    private static void putStarType(String kind, String es) { STAR_TYPE_ES.put(kind, es); }

    /** Localized type for a star. */
    public static String starType(boolean es) {
        // Star catalog doesn't have detailed types, just return generic
        return es ? "Estrella" : "Star";
    }

    /** Localized common names for a DSO. */
    public static String common(String names, boolean es) {
        if (!es) return names;
        // Split by comma and translate each
        String[] parts = names.split(",");
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < parts.length; i++) {
            String part = parts[i].trim();
            if (i > 0) sb.append(", ");
            sb.append(translate(part));
        }
        return sb.toString();
    }
}