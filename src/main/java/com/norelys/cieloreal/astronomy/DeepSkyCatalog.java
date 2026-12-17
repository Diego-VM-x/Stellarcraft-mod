package com.norelys.cieloreal.astronomy;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** Galaxies, clusters and nebulae from OpenNGC (Messier objects plus the brightest NGC/IC objects). */
public final class DeepSkyCatalog {
    public static final class Dso {
        public final int index;
        public final String label, name, type, con, common, messier;
        public final double raRad, decRad, mag, majorArcMin, minorArcMin, posAngleDeg;
        public final double[] vec;
        Dso(int index, String label, String name, String type, String con, String common, String messier,
            double raRad, double decRad, double mag, double majorArcMin, double minorArcMin, double posAngleDeg) {
            this.index=index; this.name=name; this.type=type; this.con=con; this.common=common; this.messier=messier;
            this.label = canonicalLabel(label, messier);
            this.raRad=raRad; this.decRad=decRad; this.mag=mag; this.majorArcMin=majorArcMin; this.minorArcMin=minorArcMin; this.posAngleDeg=posAngleDeg;
            this.vec=Astro.raDecToVec(raRad, decRad);
        }
        /** OpenNGC writes "M031"; show the usual "M 31" form. */
        private static String canonicalLabel(String label, String messier) {
            if (label != null && messier != null && !messier.isBlank() && label.matches("M0*\\d+")) {
                String digits = label.substring(1).replaceFirst("^0+", "");
                return "M " + (digits.isEmpty() ? "0" : digits);
            }
            return label == null ? "" : label;
        }
        public boolean isMessier() { return messier != null && !messier.isBlank(); }
        public String typeNameEs() { return DeepSkyCatalog.typeName(type); }
        public String displayName() {
            if (common != null && !common.isBlank()) {
                String en = common.split(",")[0].trim();
                String es = translateCommonEs(en);
                String prefix = isMessier() ? label + " · " : label + " · ";
                return es.equals(en) ? prefix + en : prefix + es + " (" + en + ")";
            }
            return label;
        }
        private static String translateCommonEs(String en) {
            return switch (en) {
                case "Andromeda Galaxy" -> "Galaxia de Andrómeda";
                case "Orion Nebula" -> "Nebulosa de Orión";
                case "Mairan's Nebula" -> "Nebulosa de Mairan";
                case "Pleiades" -> "Pléyades";
                case "Triangulum Galaxy" -> "Galaxia del Triángulo";
                case "Ring Nebula" -> "Nebulosa del Anillo";
                case "Whirlpool Galaxy" -> "Galaxia del Remolino";
                case "Sombrero Galaxy" -> "Galaxia del Sombrero";
                case "Crab Nebula" -> "Nebulosa del Cangrejo";
                case "Lagoon Nebula" -> "Nebulosa de la Laguna";
                case "Eagle Nebula" -> "Nebulosa del Águila";
                case "Omega Nebula" -> "Nebulosa Omega";
                case "Trifid Nebula" -> "Nebulosa Trífida";
                case "Dumbbell Nebula" -> "Nebulosa Dumbbell";
                case "Hercules Cluster" -> "Cúmulo de Hércules";
                case "Carina Nebula", "Eta Carinae Nebula" -> "Nebulosa de Carina";
                case "North America Nebula" -> "Nebulosa Norteamérica";
                case "Beehive Cluster" -> "Cúmulo del Pesebre";
                case "Pinwheel Galaxy" -> "Galaxia del Molinete";
                case "Bode's Galaxy" -> "Galaxia de Bode";
                default -> en;
            };
        }
        public float[] color() {
            switch (type) {
                case "G": case "GPair": case "GTrpl": case "GGroup": return new float[]{1.0f, 0.82f, 0.68f};
                case "GCl": return new float[]{1.0f, 0.93f, 0.72f};
                case "OCl": case "Cl+N": return new float[]{0.72f, 0.86f, 1.0f};
                case "PN": return new float[]{0.45f, 1.0f, 0.86f};
                default: return new float[]{1.0f, 0.55f, 0.62f};
            }
        }
    
                }
    public static String typeName(String t) {
        switch (t) {
            case "G": case "GPair": case "GTrpl": case "GGroup": return "Galaxia";
            case "OCl": return "Cúmulo abierto";
            case "GCl": return "Cúmulo globular";
            case "PN": return "Nebulosa planetaria";
            case "HII": return "Región H II";
            case "Neb": return "Nebulosa";
            case "Cl+N": return "Cúmulo con nebulosa";
            case "SNR": return "Remanente de supernova";
            case "RfN": return "Nebulosa de reflexión";
            case "EmN": return "Nebulosa de emisión";
            default: return t;
        }
    }

    private static volatile DeepSkyCatalog INSTANCE;
    private final List<Dso> list;
    private DeepSkyCatalog(List<Dso> list) { this.list = list; }
    public static DeepSkyCatalog get() {
        DeepSkyCatalog c = INSTANCE;
        if (c == null) { synchronized (DeepSkyCatalog.class) { c = INSTANCE; if (c == null) { c = load(); INSTANCE = c; } } }
        return c;
    }
    private static DeepSkyCatalog load() {
        try (InputStream raw = DeepSkyCatalog.class.getResourceAsStream("/assets/cieloreal/data/dso.bin")) {
            if (raw == null) throw new IllegalStateException("Falta dso.bin");
            byte[] bytes = raw.readAllBytes();
            java.nio.ByteBuffer buf = java.nio.ByteBuffer.wrap(bytes).order(java.nio.ByteOrder.LITTLE_ENDIAN);
            byte[] magic = new byte[4]; buf.get(magic);
            if (!"CRDS".contentEquals(new String(magic, StandardCharsets.US_ASCII))) throw new IllegalStateException("dso.bin inválido");
            int version = buf.getInt();
            if (version != 1) throw new IllegalStateException("Versión de dso.bin no soportada: " + version);
            int n = buf.getInt();
            List<Dso> list = new ArrayList<>(n);
            for (int i = 0; i < n; i++) {
                double ra = buf.getDouble(), dec = buf.getDouble(), mag = buf.getDouble(), maj = buf.getDouble(), min = buf.getDouble(), pa = buf.getDouble();
                String label = readStr(buf), name = readStr(buf), type = readStr(buf), con = readStr(buf), common = readStr(buf), messier = readStr(buf);
                list.add(new Dso(i, label, name, type, con, common, messier, Math.toRadians(ra), Math.toRadians(dec), mag, maj, min, pa));
            }
            return new DeepSkyCatalog(list);
        } catch (IOException e) { throw new IllegalStateException("No se pudo cargar el catálogo de cielo profundo", e); }
    }
    private static String readStr(java.nio.ByteBuffer buf) {
        int len = buf.getShort() & 0xffff;
        byte[] b = new byte[len]; buf.get(b);
        return new String(b, StandardCharsets.UTF_8);
    }
    public List<Dso> all() { return list; }
    public int size() { return list.size(); }
}
