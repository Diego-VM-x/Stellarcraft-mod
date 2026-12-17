package com.norelys.cieloreal.astronomy;

/** Runtime language switch for the bilingual (ES/EN) astronomical catalog. Pure Java so JUnit tests need no Minecraft. */
public final class CatalogLang {
    private static volatile boolean spanish = false;
    private CatalogLang() {}
    public static boolean isSpanish() { return spanish; }
    public static void setSpanish(boolean value) { spanish = value; }
    /** Sets the catalog language from a Minecraft language code such as "es_es", "es_mx" or "en_us". */
    public static void setLanguageCode(String code) {
        if (code == null) return;
        spanish = code.toLowerCase(java.util.Locale.ROOT).startsWith("es");
    }
}