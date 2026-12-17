package com.norelys.cieloreal;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.norelys.cieloreal.astronomy.ObserverSite;
import com.norelys.cieloreal.astronomy.SkyModel;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;

/**
 * Client-side sky clock, observer site and display preferences, persisted as config/cieloreal.json.
 * Supports three clock modes:
 *  - WORLD: synced to Minecraft day/night cycle (/time set, beds), scaled by skyRotationScale for smooth celestial motion.
 *  - REAL: real-world PC UTC clock anchored to J2000.0 / DE440s ephemerides (Stellarium-like).
 *  - PRESET: player-chosen fixed date/time (or quick day/night presets) with optional time rate.
 */
public final class SkyState {
    public enum ClockMode { WORLD, REAL, PRESET }

    private static final SkyState INSTANCE = new SkyState();
    public static final double[] SPEEDS = {1.0, 60.0, 600.0, 3600.0, 21600.0, 86400.0};

    private boolean loaded = false;
    private ObserverSite site = new ObserverSite(40.4168, -3.7038, 650.0, "Madrid", "España", "Comunidad de Madrid");
    private String countryCode = "";
    private boolean configured = false;

    private Instant simulated = Instant.now();
    private double rate = 1.0;
    private boolean paused = false;
    private long lastNanos = 0L;
    private long anchorEpochDay = LocalDate.now(ZoneOffset.UTC).toEpochDay();

    // persisted display preferences
    public ClockMode clockMode = ClockMode.WORLD;
    public boolean syncWorldTime = true; // kept in sync with clockMode == ClockMode.WORLD
    /** 1x so the celestial sphere moves linearly and smoothly with Minecraft time. */
    public double skyRotationScale = 1.0;
    public boolean showTargetHud = true;
    public boolean replaceOverworldSky = true;
    public boolean hdMoon = false;
    public boolean chartShowLines = true;
    public boolean chartShowLabels = true;
    public boolean chartShowStars = true;
    public boolean chartShowDso = true;
    public boolean chartShowGrid = true;
    public boolean chartShowMilkyWay = true;

    // Runtime-only + persisted optical state for the fixed 70 mm / 600 mm refractor telescope
    public boolean telescopeActive = false;
    public double telescopeApertureMm = 70.0;
    public double telescopeFocalMm = 600.0;
    public double eyepieceMm = 20.0;
    /** Apparent field of view of the eyepiece in degrees (Plössl ~50-52°, Super Plössl ~52°, UWA ~82°). */
    public double eyepieceAfovDeg = 52.0;
    public boolean hasDiagonal = true;
    /** Optical tube installed: "refractor" or "reflector". Drives transmission and central obstruction. */
    public String telescopeOpticalType = "refractor";
    public String telescopeMountName = "Altazimutal";
    public net.minecraft.core.BlockPos activeTelescopePos = null;
    public float liveTelescopeAzDeg = 0f;
    public float liveTelescopeAltDeg = 35f;
    public float telescopeAnchorPitch = 0f;
    public float telescopeAnchorYaw = 0f;
    public boolean telescopeLimitHit = false;
    public boolean telescopeTrackingLock = false;
    public double smoothTelescopeFov = 70.0;

    /** Real optical magnification M = focalLength / eyepiece. */
    public double telescopeMagnification() {
        return Math.max(1.0, telescopeFocalMm / Math.max(1.0, eyepieceMm));
    }
    /** Real telescope limiting magnitude: m_lim ≈ 2.0 + 5 * log10(aperture_mm). */
    public double telescopeLimitingMag() {
        return 2.0 + 5.0 * Math.log10(Math.max(10.0, telescopeApertureMm));
    }
    /** Extra magnitude gain over the naked-eye dark-sky limit (~6.0 mag). */
    public double telescopeMagBoost() {
        return Math.max(0.0, telescopeLimitingMag() - 6.0);
    }
    /** True field of view in degrees: TFOV = eyepiece AFOV / magnification, clamped to sane eyepiece limits. */
    public double telescopeFovDeg() {
        return Math.max(0.28, Math.min(8.0, eyepieceAfovDeg / Math.max(1.0, telescopeMagnification())));
    }
    /** Exit pupil diameter in mm (D / M). */
    public double telescopeExitPupilMm() {
        return telescopeApertureMm / telescopeMagnification();
    }
    /** Transmission of the optical train (objective surfaces + diagonal/mirrors), 0..1. */
    public double telescopeTransmission() {
        return "reflector".equalsIgnoreCase(telescopeOpticalType) ? 0.78 : 0.90;
    }
    /** Central obstruction fraction of the area (reflector secondary ~20 %, refractor 0). */
    public double telescopeObstructionPct() {
        return "reflector".equalsIgnoreCase(telescopeOpticalType) ? 0.20 : 0.0;
    }
    /**
     * Real limiting magnitude of the installed tube: ideal aperture limit corrected by transmission
     * and central obstruction.
     * m_lim ≈ 2 + 5*log10(D) + 2.5*log10(transmission) + 2.5*log10(1 - obstruction)
     */
    public double telescopeRealTelescopeLimitingMag() {
        double base = telescopeLimitingMag();
        double trans = Math.max(1e-3, telescopeTransmission());
        double obs = Math.max(0.0, Math.min(0.9, telescopeObstructionPct()));
        return base + 2.5 * Math.log10(trans) + 2.5 * Math.log10(1.0 - obs);
    }

    private SkyState() {}

    public static SkyState get() { INSTANCE.ensureLoaded(); return INSTANCE; }

    private Path configPath() { return FabricLoader.getInstance().getConfigDir().resolve("cieloreal.json"); }

    public synchronized void ensureLoaded() {
        if (loaded) return;
        loaded = true;
        Path p = configPath();
        if (!Files.exists(p)) {
            lastNanos = System.nanoTime();
            simulated = Instant.now();
            return;
        }
        try (Reader r = Files.newBufferedReader(p, StandardCharsets.UTF_8)) {
            Persisted d = new Gson().fromJson(r, Persisted.class);
            if (d != null) apply(d);
        } catch (Exception e) {
            CieloRealMod.LOGGER.warn("No se pudo leer {}: {}", p, e.toString());
        }
        lastNanos = System.nanoTime();
    }

    private void apply(Persisted d) {
        if (d.siteName == null) d.siteName = "";
        this.site = new ObserverSite(d.siteLat, d.siteLon, d.siteAlt, d.siteName, d.countryName == null ? "" : d.countryName, d.stateName == null ? "" : d.stateName);
        this.countryCode = d.countryCode == null ? "" : d.countryCode;
        this.configured = d.configured;
        if (d.clockMode != null) {
            try { this.clockMode = ClockMode.valueOf(d.clockMode); } catch (IllegalArgumentException ignored) { this.clockMode = d.syncWorldTime ? ClockMode.WORLD : ClockMode.REAL; }
        } else {
            this.clockMode = d.syncWorldTime ? ClockMode.WORLD : ClockMode.REAL;
        }
        this.syncWorldTime = (this.clockMode == ClockMode.WORLD);
        double sc = d.skyRotationScale <= 0.0 ? 1.0 : Math.max(0.1, Math.min(4.0, d.skyRotationScale));
        // WORLD mode must run at 1x so the sky Sun/Moon stay aligned with the world clock and terrain light.
        this.skyRotationScale = (this.clockMode == ClockMode.WORLD) ? 1.0 : sc;
        this.telescopeApertureMm = d.telescopeApertureMm <= 0.0 ? 70.0 : Math.max(20.0, Math.min(500.0, d.telescopeApertureMm));
        this.telescopeFocalMm = d.telescopeFocalMm <= 0.0 ? 600.0 : Math.max(100.0, Math.min(5000.0, d.telescopeFocalMm));
        this.eyepieceMm = d.eyepieceMm <= 0.0 ? 20.0 : Math.max(2.0, Math.min(40.0, d.eyepieceMm));
        double afov = d.eyepieceAfovDeg;
        this.eyepieceAfovDeg = Double.isFinite(afov) && afov >= 40.0 && afov <= 110.0 ? afov : 52.0;
        String ot = d.telescopeOpticalType;
        this.telescopeOpticalType = ("refractor".equalsIgnoreCase(ot) || "reflector".equalsIgnoreCase(ot)) ? ot.toLowerCase() : "refractor";
        this.hasDiagonal = d.hasDiagonal;
        this.showTargetHud = d.showTargetHud;
        this.hdMoon = d.hdMoon;
        this.replaceOverworldSky = d.replaceOverworldSky;
        this.chartShowLines = d.chartShowLines;
        this.chartShowLabels = d.chartShowLabels;
        this.chartShowStars = d.chartShowStars;
        this.chartShowDso = d.chartShowDso;
        this.chartShowGrid = d.chartShowGrid;
        this.chartShowMilkyWay = d.chartShowMilkyWay;
    }

    public synchronized void save() {
        Persisted d = new Persisted();
        d.siteLat = site.latitudeDeg(); d.siteLon = site.longitudeDeg(); d.siteAlt = site.altitudeM();
        d.siteName = site.name(); d.countryCode = countryCode; d.countryName = site.country(); d.stateName = site.state();
        d.configured = configured;
        d.clockMode = clockMode.name();
        d.syncWorldTime = (clockMode == ClockMode.WORLD);
        d.skyRotationScale = skyRotationScale;
        d.telescopeApertureMm = telescopeApertureMm;
        d.telescopeFocalMm = telescopeFocalMm;
        d.eyepieceMm = eyepieceMm;
        d.eyepieceAfovDeg = eyepieceAfovDeg;
        d.telescopeOpticalType = telescopeOpticalType;
        d.hasDiagonal = hasDiagonal;
        d.showTargetHud = showTargetHud;
        d.hdMoon = hdMoon; d.replaceOverworldSky = replaceOverworldSky;
        d.chartShowLines = chartShowLines; d.chartShowLabels = chartShowLabels; d.chartShowStars = chartShowStars;
        d.chartShowDso = chartShowDso; d.chartShowGrid = chartShowGrid; d.chartShowMilkyWay = chartShowMilkyWay;
        try {
            Path p = configPath();
            Files.createDirectories(p.getParent());
            try (Writer w = Files.newBufferedWriter(p, StandardCharsets.UTF_8)) {
                new GsonBuilder().setPrettyPrinting().create().toJson(d, w);
            }
        } catch (IOException e) {
            CieloRealMod.LOGGER.warn("No se pudo guardar cieloreal.json: {}", e.toString());
        }
    }

    private static final class Persisted {
        double siteLat = 40.4168, siteLon = -3.7038, siteAlt = 650.0;
        String siteName = "Madrid", countryCode = "", countryName = "España", stateName = "Comunidad de Madrid";
        boolean configured = false;
        String clockMode = "WORLD";
        boolean syncWorldTime = true;
        double skyRotationScale = 1.0;
        double telescopeApertureMm = 70.0;
        double telescopeFocalMm = 600.0;
        double eyepieceMm = 20.0;
        double eyepieceAfovDeg = 52.0;
        String telescopeOpticalType = "refractor";
        boolean hasDiagonal = true;
        boolean showTargetHud = true;
        boolean hdMoon = false, replaceOverworldSky = true;
        boolean chartShowLines = true, chartShowLabels = true, chartShowStars = true, chartShowDso = true, chartShowGrid = true, chartShowMilkyWay = true;
    }

    // ---------------- site ----------------
    public ObserverSite site() { return site; }
    public String countryCode() { return countryCode; }
    public boolean isConfigured() { return configured; }
    public void setSite(ObserverSite newSite, String countryCode, boolean configured) {
        this.site = newSite;
        this.countryCode = countryCode == null ? "" : countryCode;
        this.configured = configured;
        save();
    }

    // ---------------- clock modes ----------------
    public ClockMode clockMode() { return clockMode; }
    public void setClockMode(ClockMode mode) {
        this.clockMode = mode;
        this.syncWorldTime = (mode == ClockMode.WORLD);
        if (mode == ClockMode.WORLD) this.skyRotationScale = 1.0;
        if (mode == ClockMode.REAL) {
            this.simulated = clampEpoch(Instant.now().toEpochMilli());
            this.paused = false;
            this.rate = 1.0;
        }
        this.lastNanos = System.nanoTime();
        save();
    }

    /** Quick preset for local solar time of day on the current anchor date (0..24 h). */
    public synchronized void applyLocalHourPreset(double localHour) {
        double utcDays = (localHour / 24.0) - (site.longitudeDeg() / 360.0);
        long anchorMidnightMs = anchorEpochDay * 86_400_000L;
        simulated = clampEpoch(anchorMidnightMs + Math.round(utcDays * 86_400_000.0));
        clockMode = ClockMode.PRESET;
        syncWorldTime = false;
        paused = true;
        lastNanos = System.nanoTime();
        save();
    }

    /**
     * Converts Minecraft's continuous dayTime (24000 ticks/day, 0=06:00 sunrise, 6000=12:00 noon, 12000=18:00 sunset,
     * 18000=00:00 midnight) to an astronomical UTC Instant using the observer's longitude.
     * Applies skyRotationScale smoothly around the current day so night rotation can be slowed for comfortable viewing.
     */
    public synchronized void syncFromWorld(double worldDayTime) {
        if (clockMode != ClockMode.WORLD) return;
        double mcDays = (worldDayTime * skyRotationScale) / 24000.0;
        double localDaysSinceAnchor = mcDays + 0.25;
        double utcDaysSinceAnchor = localDaysSinceAnchor - (site.longitudeDeg() / 360.0);
        long anchorMidnightMs = anchorEpochDay * 86_400_000L;
        long ms = anchorMidnightMs + Math.round(utcDaysSinceAnchor * 86_400_000.0);
        simulated = clampEpoch(ms);
        lastNanos = System.nanoTime();
    }

    public void setSyncWorldTime(boolean sync) {
        setClockMode(sync ? ClockMode.WORLD : ClockMode.REAL);
    }

    // ---------------- clock ----------------
    public synchronized void tick() {
        long now = System.nanoTime();
        long dt = now - lastNanos; lastNanos = now;
        if (clockMode == ClockMode.WORLD) return;
        if (clockMode == ClockMode.REAL && !paused && Math.abs(rate - 1.0) < 1e-6) {
            simulated = clampEpoch(Instant.now().toEpochMilli());
            return;
        }
        if (dt < 0 || dt > 5_000_000_000L) return;
        if (paused) return;
        double newMs = simulated.toEpochMilli() + (dt / 1_000_000_000.0) * rate * 1000.0;
        simulated = clampEpoch(Math.round(newMs));
    }

    private Instant clampEpoch(long ms) {
        try {
            Instant min = SkyModel.minInstant().plusSeconds(3600), max = SkyModel.maxInstant().minusSeconds(3600), t = Instant.ofEpochMilli(ms);
            if (t.isBefore(min)) { paused = true; return min; }
            if (t.isAfter(max)) { paused = true; return max; }
            return t;
        } catch (Throwable t) { return Instant.ofEpochMilli(ms); }
    }

    public synchronized Instant instant() { return simulated; }
    public synchronized void setInstant(Instant i) { clockMode = ClockMode.PRESET; syncWorldTime = false; simulated = clampEpoch(i.toEpochMilli()); lastNanos = System.nanoTime(); }
    public synchronized void resetToNow() { setClockMode(ClockMode.REAL); }
    public synchronized void stepHours(double hours) { clockMode = ClockMode.PRESET; syncWorldTime = false; setInstant(simulated.plusMillis(Math.round(hours * 3_600_000.0))); }
    public boolean paused() { return paused; }
    public void setPaused(boolean p) { if (clockMode == ClockMode.WORLD && p) { clockMode = ClockMode.PRESET; syncWorldTime = false; } paused = p; lastNanos = System.nanoTime(); }
    public void togglePaused() { setPaused(!paused); }
    public double rate() { return rate; }
    public void setRate(double r) { if (clockMode == ClockMode.WORLD) { clockMode = ClockMode.PRESET; syncWorldTime = false; } rate = r; lastNanos = System.nanoTime(); }
    public void setSpeedIndex(int i) { setRate(SPEEDS[Math.floorMod(i, SPEEDS.length)]); }
    public void toggleReverse() { setRate(-rate); }
    public int speedIndex() {
        double a = Math.abs(rate); int best = 0; double bd = Double.MAX_VALUE;
        for (int i = 0; i < SPEEDS.length; i++) { double d = Math.abs(SPEEDS[i] - a); if (d < bd) { bd = d; best = i; } }
        return best;
    }
    public void cycleSpeed() { setRate(Math.signum(rate) == 0 ? 1.0 : Math.signum(rate) * SPEEDS[(speedIndex() + 1) % SPEEDS.length]); }
}
