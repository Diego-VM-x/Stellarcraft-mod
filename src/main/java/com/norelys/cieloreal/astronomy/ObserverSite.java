package com.norelys.cieloreal.astronomy;

/** Geographic observing site. Longitude is positive toward the east. */
public record ObserverSite(double latitudeDeg, double longitudeDeg, double altitudeM, String name, String country, String state) {
    public static final ObserverSite DEFAULT = new ObserverSite(40.4168, -3.7038, 650.0, "Madrid", "España", "Comunidad de Madrid");

    public ObserverSite {
        latitudeDeg = Astro.clamp(latitudeDeg, -90.0, 90.0);
        longitudeDeg = Astro.wrapPi(longitudeDeg * Astro.DEG2RAD) * Astro.RAD2DEG;
        altitudeM = Astro.clamp(altitudeM, -500.0, 10000.0);
        if (name == null) name = "";
        if (country == null) country = "";
        if (state == null) state = "";
    }
    public double latRad() { return latitudeDeg * Astro.DEG2RAD; }
    public double lonRad() { return longitudeDeg * Astro.DEG2RAD; }
    public String describe() {
        String base = name == null || name.isBlank() ? "Ubicación personalizada" : name;
        return String.format("%s  |  %.4f°, %.4f°  |  %.0f m", base, latitudeDeg, longitudeDeg, altitudeM);
    }
}
