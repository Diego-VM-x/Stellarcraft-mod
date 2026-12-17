package com.norelys.cieloreal.client;

import com.norelys.cieloreal.SkyState;
import com.norelys.cieloreal.astronomy.Astro;
import com.norelys.cieloreal.astronomy.ConstellationCatalog;
import com.norelys.cieloreal.astronomy.DeepSkyCatalog;
import com.norelys.cieloreal.astronomy.SkyModel;
import com.norelys.cieloreal.astronomy.SkySnapshot;
import com.norelys.cieloreal.astronomy.SolarBody;
import com.norelys.cieloreal.astronomy.StarCatalog;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Aesthetic dark-sky Astronomical Catalog GUI browsing official compiled data:
 *  - NASA / JPL DE440s ephemerides (Sun, Moon, 8 planets + Pluto)
 *  - HYG v4.1 star catalog (118,452 stars from ESA Hipparcos, BSC, Gliese)
 *  - OpenNGC deep-sky catalog (678 galaxies, nebulae, clusters)
 *  - 88 IAU constellations (J2000.0)
 */
public class CatalogScreen extends Screen {
    public enum Tab { STARS, PLANETS, DSO, CONSTELLATIONS }

    private static final int BG = 0xF2060B17;
    private static final int PANEL = 0xFF0C1426;
    private static final int BORDER = 0xFF28436E;
    private static final int GOLD = 0xFFEAC870;
    private static final int HEAD = 0xFF7EC8FF;
    private static final int TEXT = 0xFFD2E0F5;
    private static final int DIM = 0xFF8396B5;
    private static final int GREEN = 0xFF78D6A4;
    private static final int RED = 0xFFFF8888;

    private Tab tab = Tab.STARS;
    private EditBox searchBox;
    private Button tStars, tPlanets, tDso, tConst, chartBtn, configBtn, closeBtn;
    private final List<Entry> shown = new ArrayList<>();
    private Entry selected = null;
    private int scroll = 0;
    private int mouseGuiX = 0, mouseGuiY = 0;
    private int listX, listY, listW, listH, detX, detY, detW, detH;
    private SkySnapshot snap;

    private static final class Entry {
        final Tab tab;
        final String title, subtitle, searchKey;
        final Object ref;
        Entry(Tab tab, String title, String subtitle, String searchKey, Object ref) {
            this.tab = tab; this.title = title; this.subtitle = subtitle;
            this.searchKey = searchKey.toLowerCase(Locale.ROOT); this.ref = ref;
        }
    }

    public CatalogScreen() {
        super(Component.literal("Catálogo Astronómico — Stellarcraft"));
    }

    @Override
    protected void init() {
        this.clearWidgets();
        int pad = 10;
        int topY = 30;
        int tabW = 92;
        tStars = addRenderableWidget(Button.builder(Component.literal("Estrellas"), b -> switchTab(Tab.STARS)).bounds(pad, topY, tabW, 18).build());
        tPlanets = addRenderableWidget(Button.builder(Component.literal("Sistema Solar"), b -> switchTab(Tab.PLANETS)).bounds(pad + tabW + 4, topY, tabW + 10, 18).build());
        tDso = addRenderableWidget(Button.builder(Component.literal("Cielo Profundo"), b -> switchTab(Tab.DSO)).bounds(pad + (tabW + 4) * 2 + 10, topY, tabW + 14, 18).build());
        tConst = addRenderableWidget(Button.builder(Component.literal("Constelaciones"), b -> switchTab(Tab.CONSTELLATIONS)).bounds(pad + (tabW + 4) * 3 + 24, topY, tabW + 14, 18).build());

        int searchW = Math.max(120, Math.min(220, width - (pad + (tabW + 4) * 4 + 46)));
        searchBox = addRenderableWidget(new EditBox(font, width - pad - searchW, topY, searchW, 18, Component.literal("Buscar")));
        searchBox.setHint(Component.literal("Buscar astro, M31, HIP..."));
        searchBox.setResponder(s -> refreshList());

        listX = pad; listY = 56; listH = Math.max(90, height - listY - 34);
        listW = Math.max(160, (int) ((width - pad * 3) * 0.46));
        detX = listX + listW + pad; detY = listY; detH = listH;
        detW = Math.max(160, width - detX - pad);

        int footY = height - 24;
        chartBtn = addRenderableWidget(Button.builder(Component.literal("Abrir Carta Celeste"), b -> minecraft.setScreen(new CelestialChartScreen())).bounds(pad, footY, 128, 18).build());
        configBtn = addRenderableWidget(Button.builder(Component.literal("Configuración HUD"), b -> minecraft.setScreen(new SkyConfigScreen(this))).bounds(pad + 134, footY, 120, 18).build());
        closeBtn = addRenderableWidget(Button.builder(Component.literal("Cerrar"), b -> onClose()).bounds(width - pad - 68, footY, 68, 18).build());

        snap = SkyModel.compute(SkyState.get().instant(), SkyState.get().site());
        refreshList();
    }

    private void switchTab(Tab newTab) {
        this.tab = newTab;
        this.selected = null;
        this.scroll = 0;
        refreshList();
    }

    private void refreshList() {
        shown.clear();
        String q = searchBox == null ? "" : normalize(searchBox.getValue());
        switch (tab) {
            case STARS -> {
                List<StarCatalog.Star> stars = StarCatalog.get().stars();
                int maxScan = q.isEmpty() ? Math.min(stars.size(), 900) : Math.min(stars.size(), 15000);
                for (int i = 0; i < maxScan; i++) {
                    StarCatalog.Star s = stars.get(i);
                    String nm = s.label();
                    String key = normalize(nm + " " + s.con + " hip " + s.hip + " " + s.spect);
                    if (q.isEmpty() || key.contains(q)) {
                        shown.add(new Entry(Tab.STARS, nm, String.format(Locale.ROOT, "mag %.2f · %s", s.mag, s.con == null ? "" : s.con), key, s));
                        if (shown.size() >= 600) break;
                    }
                }
            }
            case PLANETS -> {
                if (snap == null) snap = SkyModel.compute(SkyState.get().instant(), SkyState.get().site());
                for (SolarBody b : snap.bodies) {
                    String key = normalize(b.name + " " + b.id);
                    if (q.isEmpty() || key.contains(q)) {
                        shown.add(new Entry(Tab.PLANETS, b.name, String.format(Locale.ROOT, "mag %.2f · %.2f UA", b.magnitude, b.distanceAu), key, b));
                    }
                }
            }
            case DSO -> {
                for (DeepSkyCatalog.Dso d : DeepSkyCatalog.get().all()) {
                    String nm = d.displayName();
                    String key = normalize(nm + " " + d.messier + " " + d.type + " " + d.common + " " + d.con);
                    if (q.isEmpty() || key.contains(q)) {
                        shown.add(new Entry(Tab.DSO, nm, String.format(Locale.ROOT, "%s · mag %.1f", d.typeNameEs(), d.mag), key, d));
                    }
                }
            }
            case CONSTELLATIONS -> {
                for (ConstellationCatalog.Constellation c : ConstellationCatalog.get().all()) {
                    String key = normalize(c.name + " " + c.abbr + " " + c.en);
                    if (q.isEmpty() || key.contains(q)) {
                        shown.add(new Entry(Tab.CONSTELLATIONS, c.name, c.abbr + " · " + c.lineVecs.size() + " trazos", key, c));
                    }
                }
            }
        }
        if (selected == null && !shown.isEmpty()) selected = shown.get(0);
        scroll = 0;
    }

    private static String normalize(String s) {
        if (s == null) return "";
        return java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD).replaceAll("\\p{M}+", "").toLowerCase(Locale.ROOT).trim();
    }

    @Override
    public boolean isPauseScreen() { return false; }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        this.mouseGuiX = mouseX; this.mouseGuiY = mouseY;
        this.renderBackground(g);
        super.render(g, mouseX, mouseY, partialTick);
    }

    @Override
    public void renderBackground(GuiGraphics g) {
        snap = SkyModel.compute(SkyState.get().instant(), SkyState.get().site());
        g.fill(0, 0, width, height, BG);
        g.fill(0, 0, width, 24, 0xFF0A1224);
        g.fill(0, 24, width, 25, BORDER);
        g.drawString(font, "STELLARCRAFT · Catálogo Astronómico Oficial (J2000.0)", 10, 8, GOLD, true);
        String jdStr = String.format(Locale.ROOT, "JD %.4f · %d estrellas", snap.jdUtc, StarCatalog.get().size());
        g.drawString(font, jdStr, width - 10 - font.width(jdStr), 8, DIM, false);

        // List panel
        g.fill(listX, listY, listX + listW, listY + listH, PANEL);
        g.renderOutline(listX, listY, listW, listH, BORDER);
        int rowH = 20;
        int visible = Math.max(1, (listH - 4) / rowH);
        int maxScroll = Math.max(0, shown.size() - visible);
        if (scroll > maxScroll) scroll = maxScroll;
        for (int i = 0; i < visible && i + scroll < shown.size(); i++) {
            Entry e = shown.get(i + scroll);
            int y = listY + 2 + i * rowH;
            boolean sel = (e == selected);
            boolean hov = inRect(mouseGuiX, mouseGuiY, listX, listY, listW, listH) && mouseGuiY >= y && mouseGuiY < y + rowH;
            if (sel) g.fill(listX + 2, y, listX + listW - 6, y + rowH - 1, 0xFF1F3E6B);
            else if (hov) g.fill(listX + 2, y, listX + listW - 6, y + rowH - 1, 0xFF142540);
            g.drawString(font, font.plainSubstrByWidth(e.title, listW - 96), listX + 6, y + 6, sel ? 0xFFFFFFFF : TEXT, false);
            String sub = e.subtitle;
            int sw = font.width(sub);
            if (sw < listW - 40) g.drawString(font, sub, listX + listW - 10 - sw, y + 6, DIM, false);
        }
        if (shown.isEmpty()) g.drawString(font, "Sin resultados.", listX + 10, listY + 12, DIM, false);
        if (shown.size() > visible) {
            int barH = Math.max(14, listH * visible / shown.size());
            int barY = listY + (int) ((long) (listH - barH) * scroll / Math.max(1, shown.size() - visible));
            g.fill(listX + listW - 4, listY + 2, listX + listW - 2, listY + listH - 2, 0xFF122038);
            g.fill(listX + listW - 4, barY, listX + listW - 2, barY + barH, 0xFF4B73AD);
        }

        // Detail panel
        g.fill(detX, detY, detX + detW, detY + detH, PANEL);
        g.renderOutline(detX, detY, detW, detH, BORDER);
        drawDetails(g);
    }

    private void drawDetails(GuiGraphics g) {
        int x = detX + 10, y = detY + 10;
        if (selected == null) {
            g.drawString(font, "Selecciona un objeto del catálogo.", x, y, DIM, false);
            return;
        }
        List<String> lines = new ArrayList<>();
        if (selected.ref instanceof StarCatalog.Star s) {
            double dt = snap.yearsSinceJ2000;
            double[] h = snap.eqJ2000ToHorizon.apply(new double[]{
                s.base[0] + s.pmVec[0] * dt, s.base[1] + s.pmVec[1] * dt, s.base[2] + s.pmVec[2] * dt
            });
            double altDeg = Math.toDegrees(Math.asin(Astro.clamp(h[2], -1.0, 1.0)));
            double azDeg = Astro.norm360(Math.toDegrees(Math.atan2(h[0], h[1])));
            lines.add("#" + s.label());
            lines.add("Tipo: Estrella" + (s.spect != null && !s.spect.isBlank() ? " (espectro " + s.spect + ")" : ""));
            lines.add(String.format(Locale.ROOT, "Magnitud visual (V): %.2f", s.mag));
            lines.add(String.format(Locale.ROOT, "AR J2000.0: %s", fmtRa(s.raJ2000Rad)));
            lines.add(String.format(Locale.ROOT, "Dec J2000.0: %s", fmtDec(s.decJ2000Rad)));
            if (s.distPc > 0 && s.distPc < 1e5) lines.add(String.format(Locale.ROOT, "Distancia: %.1f al (%.1f pc)", s.distPc * 3.26156, s.distPc));
            lines.add(String.format(Locale.ROOT, "Índice color B-V: %.2f", s.ci));
            lines.add(String.format(Locale.ROOT, "Mov. propio: %.1f, %.1f mas/año", s.pmraMasYr, s.pmdecMasYr));
            if (s.hip > 0) lines.add("Hipparcos: HIP " + s.hip);
            if (s.con != null && !s.con.isBlank()) lines.add("Constelación IAU: " + s.con);
            lines.add("");
            lines.add("#POSICIÓN ACTUAL");
            lines.add(String.format(Locale.ROOT, "Altitud: %.2f°  |  Azimut: %.2f°", altDeg, azDeg));
            lines.add(altDeg > 0 ? "~VISIBLE SOBRE EL HORIZONTE" : "!Bajo el horizonte ahora");
            lines.add("");
            lines.add("#FUENTE OFICIAL");
            lines.add("HYG v4.1 (ESA Hipparcos / Yale BSC / Gliese)");
        } else if (selected.ref instanceof SolarBody b) {
            double altDeg = b.altRad * Astro.RAD2DEG;
            double azDeg = Astro.norm360(b.azRad * Astro.RAD2DEG);
            lines.add("#" + b.name);
            lines.add("Tipo: Cuerpo del Sistema Solar");
            lines.add(String.format(Locale.ROOT, "Magnitud aparente: %.2f", b.magnitude));
            lines.add(String.format(Locale.ROOT, "AR de fecha: %s", fmtRa(b.raRad)));
            lines.add(String.format(Locale.ROOT, "Dec de fecha: %s", fmtDec(b.decRad)));
            lines.add(String.format(Locale.ROOT, "Distancia: %.4f UA (%.0f km)", b.distanceAu, b.distanceAu * 149597870.7));
            lines.add(String.format(Locale.ROOT, "Diámetro angular: %.2f\"", b.angularRadiusDeg * 7200.0));
            lines.add(String.format(Locale.ROOT, "Fase: %.1f° (iluminación %.1f%%)", b.phaseAngleDeg, b.illumination * 100.0));
            if ("saturn".equals(b.id)) lines.add(String.format(Locale.ROOT, "Inclinación anillos: %.1f°", b.ringTiltDeg));
            lines.add("");
            lines.add("#POSICIÓN ACTUAL");
            lines.add(String.format(Locale.ROOT, "Altitud: %.2f°  |  Azimut: %.2f°", altDeg, azDeg));
            lines.add(altDeg > 0 ? "~VISIBLE SOBRE EL HORIZONTE" : "!Bajo el horizonte ahora");
            lines.add("");
            lines.add("#FUENTE OFICIAL");
            lines.add("NASA / JPL DE440s (efemérides topocéntricas WGS84)");
        } else if (selected.ref instanceof DeepSkyCatalog.Dso d) {
            double[] h = snap.eqJ2000ToHorizon.apply(d.vec);
            double altDeg = Math.toDegrees(Math.asin(Astro.clamp(h[2], -1.0, 1.0)));
            double azDeg = Astro.norm360(Math.toDegrees(Math.atan2(h[0], h[1])));
            lines.add("#" + d.displayName());
            lines.add("Tipo: " + d.typeNameEs());
            if (d.messier != null && !d.messier.isBlank()) lines.add("Messier: " + d.messier);
            lines.add(String.format(Locale.ROOT, "Magnitud: %.2f", d.mag));
            lines.add(String.format(Locale.ROOT, "Tamaño aparente: %.1f' × %.1f'", d.majorArcMin, d.minorArcMin));
            lines.add(String.format(Locale.ROOT, "AR J2000.0: %s", fmtRa(d.raRad)));
            lines.add(String.format(Locale.ROOT, "Dec J2000.0: %s", fmtDec(d.decRad)));
            if (d.con != null && !d.con.isBlank()) lines.add("Constelación IAU: " + d.con);
            if (d.common != null && !d.common.isBlank()) lines.add("Nombres: " + d.common);
            lines.add("");
            lines.add("#POSICIÓN ACTUAL");
            lines.add(String.format(Locale.ROOT, "Altitud: %.2f°  |  Azimut: %.2f°", altDeg, azDeg));
            lines.add(altDeg > 0 ? "~VISIBLE SOBRE EL HORIZONTE" : "!Bajo el horizonte ahora");
            lines.add("");
            lines.add("#FUENTE OFICIAL");
            lines.add("OpenNGC (catálogo NGC / IC / Messier)");
        } else if (selected.ref instanceof ConstellationCatalog.Constellation c) {
            double[] h = snap.eqJ2000ToHorizon.apply(c.labelVec);
            double altDeg = Math.toDegrees(Math.asin(Astro.clamp(h[2], -1.0, 1.0)));
            double azDeg = Astro.norm360(Math.toDegrees(Math.atan2(h[0], h[1])));
            lines.add("#" + c.name + " (" + c.abbr + ")");
            lines.add("Tipo: Constelación oficial IAU");
            lines.add("Trazos de unión: " + c.lineVecs.size());
            lines.add("");
            lines.add("#POSICIÓN CENTRAL ACTUAL");
            lines.add(String.format(Locale.ROOT, "Altitud: %.2f°  |  Azimut: %.2f°", altDeg, azDeg));
            lines.add(altDeg > 0 ? "~VISIBLE SOBRE EL HORIZONTE" : "!Bajo el horizonte ahora");
            lines.add("");
            lines.add("#FUENTE OFICIAL");
            lines.add("IAU 88 Constelaciones · líneas d3-celestial");
        }

        int maxW = detW - 20;
        for (String raw : lines) {
            if (raw.isEmpty()) { y += 6; continue; }
            int col = TEXT;
            String txt = raw;
            if (raw.startsWith("#")) { txt = raw.substring(1); col = y == detY + 10 ? GOLD : HEAD; }
            else if (raw.startsWith("~")) { txt = raw.substring(1); col = GREEN; }
            else if (raw.startsWith("!")) { txt = raw.substring(1); col = RED; }
            for (String p : wrap(txt, maxW)) {
                if (y > detY + detH - 12) return;
                g.drawString(font, p, x, y, col, false);
                y += 11;
            }
        }
    }

    private List<String> wrap(String text, int maxW) {
        List<String> out = new ArrayList<>();
        if (text.isEmpty()) return out;
        StringBuilder line = new StringBuilder();
        for (String w : text.split(" ")) {
            String cand = line.length() == 0 ? w : line + " " + w;
            if (font.width(cand) <= maxW) { line.setLength(0); line.append(cand); }
            else {
                if (line.length() > 0) { out.add(line.toString()); line.setLength(0); }
                line.append(w);
            }
        }
        if (line.length() > 0) out.add(line.toString());
        return out;
    }

    private static String fmtRa(double raRad) {
        double hrs = Astro.norm360(raRad * Astro.RAD2DEG) / 15.0;
        int h = (int) hrs, m = (int) ((hrs - h) * 60.0); double s = ((hrs - h) * 60.0 - m) * 60.0;
        return String.format(Locale.ROOT, "%02dh %02dm %04.1fs", h, m, s);
    }

    private static String fmtDec(double decRad) {
        double d = decRad * Astro.RAD2DEG; String sg = d < 0 ? "-" : "+"; d = Math.abs(d);
        int dg = (int) d, m = (int) ((d - dg) * 60.0); double s = ((d - dg) * 60.0 - m) * 60.0;
        return String.format(Locale.ROOT, "%s%02d° %02d' %04.1f\"", sg, dg, m, s);
    }

    private static boolean inRect(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (super.mouseClicked(mx, my, button)) return true;
        if (button == 0 && inRect(mx, my, listX, listY, listW, listH)) {
            int row = (int) ((my - listY - 2) / 20) + scroll;
            if (row >= 0 && row < shown.size()) selected = shown.get(row);
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double delta) {
        if (inRect(mx, my, listX, listY, listW, listH)) {
            int visible = Math.max(1, (listH - 4) / 20);
            scroll = (int) Math.max(0, Math.min(Math.max(0, shown.size() - visible), scroll - Math.signum(delta) * 4));
            return true;
        }
        return super.mouseScrolled(mx, my, delta);
    }
}
