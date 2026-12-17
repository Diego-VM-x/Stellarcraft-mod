package com.norelys.cieloreal.astronomy;

import java.time.Instant;

/**
 * One-entry per-frame cache of the sky snapshot. SkyHooks, TargetHud, GoTo tracking and block entities all request
 * the same instant/site, so the expensive ephemeris + precession computation runs once per frame instead of 3-4 times.
 * Pure Java (no Minecraft classes), safe for the client render/tick threads.
 */
public final class SkyCache {
    private static Instant cachedInstant;
    private static ObserverSite cachedSite;
    private static SkySnapshot cachedSnapshot;
    private SkyCache() {}

    public static synchronized SkySnapshot snapshot(Instant instant, ObserverSite site) {
        SkySnapshot snap = cachedSnapshot;
        if (snap != null && instant.equals(cachedInstant) && site == cachedSite) return snap;
        snap = SkyModel.compute(instant, site);
        cachedInstant = instant;
        cachedSite = site;
        cachedSnapshot = snap;
        return snap;
    }
    public static synchronized SkySnapshot latest() { return cachedSnapshot; }
    public static synchronized void invalidate() { cachedInstant = null; cachedSite = null; cachedSnapshot = null; }
}