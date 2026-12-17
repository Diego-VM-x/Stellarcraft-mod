package com.norelys.cieloreal.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.norelys.cieloreal.SkyState;
import com.norelys.cieloreal.astronomy.Astro;
import com.norelys.cieloreal.astronomy.ConstellationCatalog;
import com.norelys.cieloreal.astronomy.DeepSkyCatalog;
import com.norelys.cieloreal.astronomy.Meteors;
import com.norelys.cieloreal.astronomy.ObserverSite;
import com.norelys.cieloreal.astronomy.SkyModel;
import com.norelys.cieloreal.astronomy.SkySnapshot;
import com.norelys.cieloreal.astronomy.SolarBody;
import com.norelys.cieloreal.astronomy.StarCatalog;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;
import org.lwjgl.glfw.GLFW;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Interactive celestial chart: planisphere (azimuthal equidistant, whole visible sky) or cupola (drag-look, scroll-zoom
 * planetarium view). Includes picking, labels, object information, time machine and location editor.
 */
public class CelestialChartScreen extends Screen {
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final int COL_GOLD = 0xFFE8C36A, COL_TEXT = 0xFFC9D7EC, COL_DIM = 0xFF8899B8, COL_HEAD = 0xFF7FC8FF, COL_WARN = 0xFFFF8080;

    private boolean cupola = false;
    private double cupolaAlt = Math.toRadians(38.0), cupolaAz = 0.0, cupolaFov = 70.0;
    private ChartSelection selected = null;
    private String message = "";
    private SkySnapshot snap = null;
    private ChartMath.Proj lastProj = null;
    private ChartMath.Planis lastPlanis = null;

    private EditBox timeBox, searchBox;
    private Button modeBtn, clockBtn, catalogBtn, configBtn, locBtn, nowBtn, pauseBtn, speedBtn, dirBtn, backBtn, fwdBtn, applyBtn;
    private Button tLines, tLabels, tStars, tDso, tGrid, tMw, tHdMoon, tRealSky;
    private final List<Ctl> controls = new ArrayList<>();

    private int chartX = 6, chartY = 28, chartW = 400, chartH = 300, sideX = 410, sideW = 196;
    private int mouseGuiX = 0, mouseGuiY = 0;
    private boolean dragging = false, draggedFar = false;
    private double pressX, pressY, lastDragX, lastDragY;

    private static final class Ctl {
        final Object widget; final int width;
        Ctl(Object widget, int width) { this.widget = widget; this.width = width; }
    }

    public CelestialChartScreen() { super(Component.literal("Carta Celeste — Stellarcraft")); }

    @Override
    protected void init() {
        this.clearWidgets();
        controls.clear();
        final SkyState st = SkyState.get();
        int w;

        modeBtn = Button.builder(Component.literal("Modo: Carta"), b -> { cupola = !cupola; message = ""; }).bounds(0, 0, 90, 18).build();
        clockBtn = Button.builder(Component.literal("Reloj: Mundo"), b -> {
            st.setSyncWorldTime(!st.syncWorldTime);
            if (st.syncWorldTime && minecraft != null && minecraft.level != null) {
                st.syncFromWorld(minecraft.level.getDayTime());
            }
            message = "";
        }).bounds(0, 0, 92, 18).build();
        catalogBtn = Button.builder(Component.literal("Catálogo"), b -> minecraft.setScreen(new CatalogScreen())).bounds(0, 0, 62, 18).build();
        configBtn = Button.builder(Component.literal("Config"), b -> minecraft.setScreen(new SkyConfigScreen(this))).bounds(0, 0, 52, 18).build();
        locBtn = Button.builder(Component.literal("Ubicación"), b -> minecraft.setScreen(new LocationScreen(false))).bounds(0, 0, 74, 18).build();
        nowBtn = Button.builder(Component.literal("Ahora"), b -> { st.resetToNow(); message = ""; }).bounds(0, 0, 52, 18).build();
        pauseBtn = Button.builder(Component.literal("Pausa"), b -> st.togglePaused()).bounds(0, 0, 64, 18).build();
        speedBtn = Button.builder(Component.literal("Vel: x1"), b -> st.cycleSpeed()).bounds(0, 0, 76, 18).build();
        dirBtn = Button.builder(Component.literal("Sentido: +"), b -> st.toggleReverse()).bounds(0, 0, 76, 18).build();
        backBtn = Button.builder(Component.literal("-1h"), b -> st.stepHours(-1.0)).bounds(0, 0, 30, 18).build();
        fwdBtn = Button.builder(Component.literal("+1h"), b -> st.stepHours(1.0)).bounds(0, 0, 30, 18).build();
        timeBox = new EditBox(font, 0, 0, 124, 18, Component.literal("Fecha y hora"));
        timeBox.setMaxLength(16);
        timeBox.setHint(Component.literal("AAAA-MM-DD HH:MM"));
        applyBtn = Button.builder(Component.literal("Aplicar"), b -> applyTime()).bounds(0, 0, 52, 18).build();

        tLines = toggle("Líneas", () -> st.chartShowLines, v -> st.chartShowLines = v);
        tLabels = toggle("Nombres", () -> st.chartShowLabels, v -> st.chartShowLabels = v);
        tStars = toggle("Estrellas", () -> st.chartShowStars, v -> st.chartShowStars = v);
        tDso = toggle("Cielo profundo", () -> st.chartShowDso, v -> st.chartShowDso = v);
        tGrid = toggle("Rejilla", () -> st.chartShowGrid, v -> st.chartShowGrid = v);
        tMw = toggle("Vía Láctea", () -> st.chartShowMilkyWay, v -> st.chartShowMilkyWay = v);
        tHdMoon = toggle("Luna HD", () -> st.hdMoon, v -> st.hdMoon = v);
        tRealSky = toggle("Cielo real", () -> st.replaceOverworldSky, v -> st.replaceOverworldSky = v);

        searchBox = new EditBox(font, 0, 0, 174, 18, Component.literal("Buscar objeto"));
        searchBox.setMaxLength(32);
        searchBox.setHint(Component.literal("Buscar: Marte, Sirio, M31..."));

        for (Button b : new Button[]{modeBtn, clockBtn, catalogBtn, configBtn, locBtn, nowBtn, pauseBtn, speedBtn, dirBtn, backBtn, fwdBtn, applyBtn, tLines, tLabels, tStars, tDso, tGrid, tMw, tHdMoon, tRealSky}) addRenderableWidget(b);
        addRenderableWidget(timeBox);
        addRenderableWidget(searchBox);

        addCtl(modeBtn, 92); addCtl(clockBtn, 92); addCtl(catalogBtn, 62); addCtl(configBtn, 52); addCtl(locBtn, 74); addCtl(nowBtn, 52); addCtl(pauseBtn, 64); addCtl(speedBtn, 76); addCtl(dirBtn, 76); addCtl(backBtn, 30); addCtl(fwdBtn, 30);
        controls.add(new Ctl(timeBox, 124)); addCtl(applyBtn, 52);
        addCtl(tLines, 78); addCtl(tLabels, 92); addCtl(tStars, 82); addCtl(tDso, 106); addCtl(tGrid, 74); addCtl(tMw, 104); addCtl(tHdMoon, 86); addCtl(tRealSky, 102);

        // simulate wrapping to count rows, then compute chart rectangle
        int avail = Math.max(120, width - 12);
        int rows = 1, x = 0;
        for (Ctl c : controls) { if (x + c.width > avail && x > 0) { rows++; x = 0; } x += c.width + 3; }
        int controlsTop = height - 5 - rows * 19;
        sideW = width >= 820 ? 196 : Math.max(132, width / 5);
        chartX = 6; chartW = Math.max(120, width - 12 - sideW - 4); sideX = chartX + chartW + 4;
        chartW = Math.max(80, sideX - chartX - 4);
        chartY = 28; chartH = Math.max(80, controlsTop - 4 - chartY);

        x = 6; int y = controlsTop;
        for (Ctl c : controls) {
            if (x + c.width > 6 + avail && x > 6) { x = 6; y += 19; }
            if (c.widget instanceof Button b) { b.setX(x); b.setY(y); b.setWidth(c.width); }
            else if (c.widget instanceof EditBox e) { e.setX(x); e.setY(y); e.setWidth(c.width); }
            x += c.width + 3;
        }
        searchBox.setX(Math.max(6, width - 8 - 174)); searchBox.setY(5); searchBox.setWidth(Math.min(174, width / 4));
    }

    private void addCtl(Button b, int w) { controls.add(new Ctl(b, w)); }
    private Button toggle(String label, java.util.function.BooleanSupplier getter, java.util.function.Consumer<Boolean> setter) {
        final SkyState st = SkyState.get();
        return Button.builder(Component.literal(label + ": No"), b -> { setter.accept(!getter.getAsBoolean()); st.save(); }).bounds(0, 0, 80, 18).build();
    }

    private static boolean inside(int mx, int my, int x, int y, int w, int h) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    private boolean inChart(double mx, double my) { return inside((int) mx, (int) my, chartX, chartY, chartW, chartH); }

    // ------------------------------------------------------------------ actions
    private void applyTime() {
        String txt = timeBox.getValue().trim();
        try {
            LocalDateTime ldt = LocalDateTime.parse(txt, TIME_FMT);
            Instant inst = ldt.atZone(ZoneId.systemDefault()).toInstant();
            if (!SkyModel.inEphemerisRange(inst)) { message = "Fecha fuera del rango de las efemérides DE440s (1849-2149)."; return; }
            SkyState.get().setInstant(inst);
            message = "";
        } catch (Exception e) {
            message = "Formato de fecha: AAAA-MM-DD HH:MM";
        }
    }
    private void performSearch() {
        if (snap == null) return;
        String q = searchBox.getValue().trim();
        if (q.length() < 2) { message = "Escribe al menos 2 letras para buscar."; return; }
        ChartSelection s = SkyPicker.search(snap, q);
        if (s == null) { message = "No se encontró «" + q + "». Prueba con Marte, Sirio, M31, Orión..."; return; }
        selected = s;
        if (cupola) centerOn(s);
        message = "";
    }
    private void centerOn(ChartSelection s) {
        if (snap == null) return;
        double[] h = s.horizontal(snap);
        cupolaAlt = Math.asin(Astro.clamp(h[2], -1.0, 1.0));
        cupolaAz = Astro.norm2pi(Math.atan2(h[0], h[1]));
    }

    private static String speedLabel(double rate) {
        double a = Math.abs(rate);
        if (a < 0.5) return "x0";
        if (a < 59.5) return "x" + Math.round(a);
        if (a < 590) return "x1m";
        if (a < 3500) return "x10m";
        if (a < 21000) return "x1h";
        if (a < 85000) return "x6h";
        return "x1d";
    }

    private void refreshButtonTexts(SkyState st) {
        modeBtn.setMessage(Component.literal(cupola ? "Modo: Cúpula" : "Modo: Carta"));
        clockBtn.setMessage(Component.literal(st.syncWorldTime ? "Reloj: Mundo" : "Reloj: Real"));
        pauseBtn.setMessage(Component.literal(st.paused() ? "Reanudar" : "Pausa"));
        speedBtn.setMessage(Component.literal("Vel: " + speedLabel(st.rate())));
        dirBtn.setMessage(Component.literal(st.rate() < 0.0 ? "Sentido: -" : "Sentido: +"));
        tLines.setMessage(Component.literal("Líneas: " + (st.chartShowLines ? "Sí" : "No")));
        tLabels.setMessage(Component.literal("Nombres: " + (st.chartShowLabels ? "Sí" : "No")));
        tStars.setMessage(Component.literal("Estrellas: " + (st.chartShowStars ? "Sí" : "No")));
        tDso.setMessage(Component.literal("Cielo profundo: " + (st.chartShowDso ? "Sí" : "No")));
        tGrid.setMessage(Component.literal("Rejilla: " + (st.chartShowGrid ? "Sí" : "No")));
        tMw.setMessage(Component.literal("Vía Láctea: " + (st.chartShowMilkyWay ? "Sí" : "No")));
        tHdMoon.setMessage(Component.literal("Luna HD: " + (st.hdMoon ? "Sí" : "No")));
        tRealSky.setMessage(Component.literal("Cielo real: " + (st.replaceOverworldSky ? "Sí" : "No")));
    }

    private SkyGL.Options buildOptions(SkyState st, boolean cupolaView) {
        SkyGL.Options o = new SkyGL.Options();
        o.stars = st.chartShowStars; o.dso = st.chartShowDso; o.lines = st.chartShowLines; o.milkyway = st.chartShowMilkyWay;
        o.bodies = true; o.meteors = false; o.hdMoon = st.hdMoon; o.planisphere = !cupolaView; o.grid = st.chartShowGrid;
        return o;
    }

    private ChartMath.Planis planis() { return new ChartMath.Planis(chartX, chartY, chartW, chartH); }

    // ------------------------------------------------------------------ rendering
    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        this.mouseGuiX = mouseX; this.mouseGuiY = mouseY;
        this.renderBackground(g);
        super.render(g, mouseX, mouseY, partialTick);
    }
    @Override public boolean isPauseScreen() { return false; }

    @Override
    public void renderBackground(GuiGraphics g) {
        SkyState st = SkyState.get();
        snap = SkyModel.compute(st.instant(), st.site());
        refreshButtonTexts(st);
        if (!timeBox.isFocused()) {
            String cur = TIME_FMT.format(st.instant().atZone(ZoneId.systemDefault()));
            if (!cur.equals(timeBox.getValue())) timeBox.setValue(cur);
        }

        g.fill(0, 0, width, height, 0xFF060A13);
        g.fill(0, 0, width, 26, 0xFF0B1222);
        g.fill(0, 0, width, 1, 0xFF233758);
        // Flush queued GUI quads before issuing raw OpenGL calls so the backdrop does not paint over the sky!
        g.flush();

        // GL sky pass for the chart area
        ChartMath.Proj proj = null;
        try {
            if (cupola) {
                com.mojang.blaze3d.platform.Window win = minecraft.getWindow();
                int fbW = Math.max(1, win.getWidth()), fbH = Math.max(1, win.getHeight());
                double scale = win.getGuiScale();
                int vw = Math.max(1, (int) Math.round(chartW * scale)), vh = Math.max(1, (int) Math.round(chartH * scale));
                int vx = (int) Math.round(chartX * scale), vy = Math.max(0, fbH - (int) Math.round((chartY + chartH) * scale));
                RenderSystem.viewport(vx, vy, vw, vh);
                proj = ChartMath.Proj.cupola(cupolaAlt, cupolaAz, cupolaFov, vw, vh);
                SkyGL.get().render(snap, proj, buildOptions(st, true));
                RenderSystem.viewport(0, 0, fbW, fbH);
            } else {
                lastPlanis = planis();
                proj = ChartMath.Proj.planisphere(lastPlanis, width, height);
                SkyGL.get().render(snap, proj, buildOptions(st, false));
            }
        } catch (Throwable t) {
            proj = null;
        }
        lastProj = proj;
        if (SkyGL.get().failed()) {
            g.fill(chartX, chartY, chartX + chartW, chartY + chartH, 0xFF08101E);
            g.drawString(font, "No se pudo inicializar OpenGL para dibujar el cielo (ver latest.log).", chartX + 8, chartY + 8, COL_WARN, false);
        }
        g.renderOutline(chartX - 1, chartY - 1, chartW + 2, chartH + 2, 0xFF33507F);

        if (proj != null) {
            if (cupola) drawCupolaOverlay(g, st, proj);
            else drawPlanisphereOverlay(g, st, proj);
        }

        // sidebar
        g.fill(sideX - 1, chartY - 1, sideX + sideW + 1, chartY + chartH + 1, 0xF00A1220);
        g.renderOutline(sideX - 1, chartY - 1, sideW + 2, chartH + 2, 0xFF233758);
        drawSidebar(g, snap, st);

        // header
        g.drawString(font, "STELLARCRAFT · Carta celeste", 8, 6, COL_GOLD, true);
        String hint = cupola ? "Arrastra para mirar · Rueda: zoom · Clic: seleccionar objeto" : "Clic: seleccionar objeto · Teclas: Espacio pausa, ←/→ ±1 h";
        if (width > 760) g.drawString(font, hint, 8 + font.width("STELLARCRAFT · Carta celeste") + 14, 8, COL_DIM, false);
        if (!message.isEmpty()) {
            int mw = font.width(message) + 12;
            int mx = Math.max(8, (width - mw) / 2);
            g.fill(mx, 28, mx + mw, 44, 0xE0301418);
            g.renderOutline(mx, 28, mw, 16, 0xFF804040);
            g.drawString(font, message, mx + 6, 32, COL_WARN, false);
        }
    }

    private double[] projectGui(ChartMath.Proj proj, boolean cupolaView, double e, double n, double u) {
        double[] tmp = new double[3];
        if (!proj.project(e, n, u, tmp)) return null;
        double[] gui = cupolaView ? proj.ndcToGui(tmp[0], tmp[1], chartX, chartY, chartW, chartH) : proj.ndcToGui(tmp[0], tmp[1], 0, 0, width, height);
        if (gui[0] < chartX - 2 || gui[0] > chartX + chartW + 2 || gui[1] < chartY - 2 || gui[1] > chartY + chartH + 2) return null;
        return gui;
    }
    private double[] projectBody(ChartMath.Proj proj, boolean cupolaView, SolarBody b) {
        double ca = Math.cos(b.altRad);
        return projectGui(proj, cupolaView, ca * Math.sin(b.azRad), ca * Math.cos(b.azRad), Math.sin(b.altRad));
    }
    private void projectStar(ChartMath.Proj proj, boolean cupolaView, StarCatalog.Star s, SkySnapshot sn, double[] out) {
        double dt = sn.yearsSinceJ2000;
        double x = s.base[0] + s.pmVec[0]*dt, y = s.base[1] + s.pmVec[1]*dt, z = s.base[2] + s.pmVec[2]*dt;
        double e = sn.eqJ2000ToHorizon.get(0,0)*x + sn.eqJ2000ToHorizon.get(0,1)*y + sn.eqJ2000ToHorizon.get(0,2)*z;
        double n = sn.eqJ2000ToHorizon.get(1,0)*x + sn.eqJ2000ToHorizon.get(1,1)*y + sn.eqJ2000ToHorizon.get(1,2)*z;
        double u = sn.eqJ2000ToHorizon.get(2,0)*x + sn.eqJ2000ToHorizon.get(2,1)*y + sn.eqJ2000ToHorizon.get(2,2)*z;
        if (u < 0.0) return;
        double[] tmp = new double[3];
        if (!proj.project(e, n, u, tmp)) return;
        double[] gui = cupolaView ? proj.ndcToGui(tmp[0], tmp[1], chartX, chartY, chartW, chartH) : proj.ndcToGui(tmp[0], tmp[1], 0, 0, width, height);
        out[0] = gui[0]; out[1] = gui[1];
    }

    private void drawPlanisphereOverlay(GuiGraphics g, SkyState st, ChartMath.Proj proj) {
        ChartMath.Planis pl = lastPlanis != null ? lastPlanis : planis();
        // cardinal letters
        g.drawCenteredString(font, "N", (int) Math.round(pl.cx), (int) Math.round(pl.cy - pl.R - 18), 0xFFB8CCF0);
        g.drawCenteredString(font, "S", (int) Math.round(pl.cx), (int) Math.round(pl.cy + pl.R + 6), 0xFFB8CCF0);
        g.drawCenteredString(font, "E", (int) Math.round(pl.cx - pl.R - 15), (int) Math.round(pl.cy - 4), 0xFFB8CCF0);
        g.drawCenteredString(font, "O", (int) Math.round(pl.cx + pl.R + 10), (int) Math.round(pl.cy - 4), 0xFFB8CCF0);
        if (st.chartShowLabels) {
            for (ConstellationCatalog.Constellation con : ConstellationCatalog.get().all()) {
                double[] h = snap.eqJ2000ToHorizon.apply(con.labelVec);
                if (h[2] < 0.04) continue;
                double[] pos = projectGui(proj, false, h[0], h[1], h[2]);
                if (pos == null) continue;
                g.drawCenteredString(font, con.name, (int) Math.round(pos[0]), (int) Math.round(pos[1]) - 3, 0x807E9FD0);
            }
            List<StarCatalog.Star> stars = StarCatalog.get().stars();
            int limit = StarCatalog.get().countBrighterThan(1.9);
            double[] pos = new double[2];
            for (int i = 0; i < limit; i++) {
                StarCatalog.Star s = stars.get(i);
                if (!s.isNamed()) continue;
                projectStar(proj, false, s, snap, pos);
                if (pos[0] < chartX || pos[0] > chartX + chartW || pos[1] < chartY || pos[1] > chartY + chartH) continue;
                g.drawString(font, s.label(), (int) Math.round(pos[0] + 5), (int) Math.round(pos[1] - 8), 0xFFDCE8FA, true);
            }
        }
        drawBodyLabels(g, st, proj, false);
        drawSelectionMarker(g, proj, false, cupola ? "Cúpula" : "Carta");
    }

    private void drawCupolaOverlay(GuiGraphics g, SkyState st, ChartMath.Proj proj) {
        if (st.chartShowLabels) {
            // Dynamic star label magnitude threshold based on cupola FOV (zooming in reveals exact names of fainter stars)
            double magLabelLimit = cupolaFov < 5 ? 7.2 : (cupolaFov < 12 ? 5.6 : (cupolaFov < 25 ? 4.2 : (cupolaFov < 48 ? 2.8 : 1.7)));
            List<int[]> placed = new ArrayList<>();
            List<StarCatalog.Star> stars = StarCatalog.get().stars();
            int limit = StarCatalog.get().countBrighterThan(magLabelLimit);
            double[] pos = new double[2];
            int drawn = 0;
            for (int i = 0; i < limit && drawn < 110; i++) {
                StarCatalog.Star s = stars.get(i);
                if (cupolaFov > 18 && !s.isNamed()) continue;
                pos[0] = -1000;
                projectStar(proj, true, s, snap, pos);
                int px = (int) Math.round(pos[0] + 5), py = (int) Math.round(pos[1] - 8);
                if (px < chartX + 4 || px > chartX + chartW - 40 || py < chartY + 4 || py > chartY + chartH - 12) continue;
                if (overlaps(placed, px, py, font.width(s.label()), 10)) continue;
                placed.add(new int[]{px, py, font.width(s.label()), 10});
                g.drawString(font, s.label(), px, py, s.isNamed() ? 0xFFDCE8FA : 0xFFAABCE0, true);
                drawn++;
            }
            // Deep-sky object (nebula/galaxy) names shown progressively with zoom, matching star labels
            if (st.chartShowDso) {
                double dsoMagLimit = cupolaFov < 12 ? 11.5 : (cupolaFov < 30 ? 8.5 : (cupolaFov < 55 ? 6.5 : 4.8));
                for (DeepSkyCatalog.Dso d : DeepSkyCatalog.get().all()) {
                    if (d.mag > dsoMagLimit) continue;
                    double[] h = snap.eqJ2000ToHorizon.apply(d.vec);
                    if (h[2] < 0.02) continue;
                    double[] q = projectGui(proj, true, h[0], h[1], h[2]);
                    if (q == null) continue;
                    String nm = d.displayName();
                    int px = (int) Math.round(q[0] + 5), py = (int) Math.round(q[1] - 6);
                    if (px < chartX + 4 || px > chartX + chartW - 40 || py < chartY + 4 || py > chartY + chartH - 12) continue;
                    if (overlaps(placed, px, py, font.width(nm), 10)) continue;
                    placed.add(new int[]{px, py, font.width(nm), 10});
                    g.drawString(font, nm, px, py, 0xFFB89CFF, true);
                }
            }
            if (cupolaFov >= 30) {
                for (ConstellationCatalog.Constellation con : ConstellationCatalog.get().all()) {
                    double[] h = snap.eqJ2000ToHorizon.apply(con.labelVec);
                    if (h[2] < 0.04) continue;
                    double[] q = projectGui(proj, true, h[0], h[1], h[2]);
                    if (q == null) continue;
                    g.drawCenteredString(font, con.name, (int) Math.round(q[0]), (int) Math.round(q[1]) - 3, 0x667E9FD0);
                }
            }
        }
        drawBodyLabels(g, st, proj, true);
        // centre reticle and FOV/altaz readout
        int cx = chartX + chartW / 2, cy = chartY + chartH / 2;
        g.fill(cx - 5, cy, cx + 6, cy + 1, 0x55A8C4F0);
        g.fill(cx, cy - 5, cx + 1, cy + 6, 0x55A8C4F0);
        String hud = String.format(Locale.ROOT, "Alt %.1f°  Az %.1f°  FOV %.1f°", cupolaAlt * Astro.RAD2DEG, Astro.norm360(cupolaAz * Astro.RAD2DEG), cupolaFov);
        g.fill(chartX + 2, chartY + 2, chartX + font.width(hud) + 12, chartY + 15, 0x99081020);
        g.drawString(font, hud, chartX + 6, chartY + 5, 0xFF9FC4F0, false);
        drawSelectionMarker(g, proj, true, "Cúpula");
    }

    private static boolean overlaps(List<int[]> boxes, int x, int y, int w, int h) {
        for (int[] b : boxes) {
            if (x < b[0] + b[2] + 4 && x + w + 4 > b[0] && y < b[1] + b[3] + 2 && y + h + 2 > b[1]) return true;
        }
        return false;
    }

    private void drawBodyLabels(GuiGraphics g, SkyState st, ChartMath.Proj proj, boolean cupolaView) {
        for (SolarBody b : snap.bodies) {
            if (!b.isSun() && !b.isMoon() && b.magnitude > 6.2 && !st.chartShowLabels) continue;
            boolean isSel = selected != null && selected.kind == ChartSelection.Kind.BODY && selected.body.naifId == b.naifId;
            if (!st.chartShowLabels && !isSel) continue;
            double[] pos = projectBody(proj, cupolaView, b);
            if (pos == null) continue;
            int col = b.isSun() ? 0xFFFFD87A : (b.isMoon() ? 0xFFE6EEFF : 0xFFFFC890);
            if (cupolaView) {
                if (pos[0] + font.width(b.name) + 8 > chartX + chartW || pos[1] - 8 < chartY) continue;
            }
            g.drawString(font, b.name, (int) Math.round(pos[0] + 6), (int) Math.round(pos[1] - 9), col, true);
        }
    }

    private void drawSelectionMarker(GuiGraphics g, ChartMath.Proj proj, boolean cupolaView, String mode) {
        if (selected == null) return;
        double[] h = selected.horizontal(snap);
        if (h[2] < 0.0) return;
        double[] pos = projectGui(proj, cupolaView, h[0], h[1], h[2]);
        if (pos == null) return;
        int x = (int) Math.round(pos[0]), y = (int) Math.round(pos[1]);
        g.renderOutline(x - 7, y - 7, 14, 14, 0xFFFFD060);
        String label = selected.name;
        int lx = x + 9, ly = y - 16;
        int lw = font.width(label);
        if (lx + lw + 4 > chartX + chartW) lx = Math.max(chartX + 2, x - lw - 10);
        if (ly < chartY + 2) ly = y + 10;
        g.fill(lx - 2, ly - 1, lx + lw + 2, ly + 9, 0xA0081020);
        g.drawString(font, label, lx, ly, 0xFFFFE08A, false);
    }

    // ------------------------------------------------------------------ sidebar
    private void drawSidebar(GuiGraphics g, SkySnapshot sn, SkyState st) {
        int x = sideX + 3, maxW = sideW - 8;
        int y = chartY + 5;
        List<String> lines = new ArrayList<>();
        if (selected == null) {
            lines.add("#OBJETO SELECCIONADO");
            lines.add("Ninguno");
            lines.add("Haz clic sobre una estrella, un planeta, la Luna, el Sol o un objeto del cielo profundo. También puedes usar la búsqueda (arriba a la derecha) y pulsar Enter.");
            lines.add("");
            lines.add("#AHORA");
            lines.add(String.format(Locale.ROOT, "Sol: alt %.1f°  az %.1f°", sn.sun.altRad * Astro.RAD2DEG, Astro.norm360(sn.sun.azRad * Astro.RAD2DEG)));
            lines.add(String.format(Locale.ROOT, "Luna: alt %.1f°  az %.1f°", sn.moon.altRad * Astro.RAD2DEG, Astro.norm360(sn.moon.azRad * Astro.RAD2DEG)));
            lines.add(String.format(Locale.ROOT, "Fase lunar: %.1f%% iluminada", sn.moon.illumination * 100.0));
            lines.add("");
            lines.add("#LLUVIAS DE METEOROS");
            List<Meteors.Shower> act = Meteors.activeShowers(sn, 0.15);
            if (act.isEmpty()) lines.add("Ninguna lluvia importante activa hoy.");
            for (Meteors.Shower s : act) {
                lines.add(String.format(Locale.ROOT, "%s — actividad %.0f%% (ZHR %d)", s.name, Meteors.activityOn(sn, s) * 100.0, (int) s.zhr));
            }
            lines.add("Los meteoros se dibujan en el cielo del mundo; en la carta son solo informativos.");
        } else {
            lines.addAll(infoLines(selected, sn));
        }
        lines.add("");
        lines.add("#TIEMPO Y LUGAR");
        ZoneId zone = ZoneId.systemDefault();
        lines.add("Local: " + TIME_FMT.format(sn.instant.atZone(zone)));
        lines.add("UTC: " + TIME_FMT.format(sn.instant.atZone(ZoneOffset.UTC)));
        lines.add(String.format(Locale.ROOT, "JD UTC: %.5f", sn.jdUtc));
        lines.add("Tiempo sidéreo local: " + SkyModel.formatSidereal(sn.lstRad));
        ObserverSite site = st.site();
        lines.add(String.format(Locale.ROOT, "%s%s", site.name(), site.country().isBlank() ? "" : " (" + site.country() + ")"));
        lines.add(String.format(Locale.ROOT, "Lat %.4f°  Lon %.4f°  Alt %.0f m", site.latitudeDeg(), site.longitudeDeg(), site.altitudeM()));
        lines.add("Modo reloj: " + (st.syncWorldTime ? "Sincronizado con Minecraft (/time)" : "Astronómico libre/real"));
        if (snap != null) {
            double sunAlt = snap.sunAltDeg();
            double moonAlt = snap.moon == null ? -90.0 : snap.moon.altRad * Astro.RAD2DEG;
            double moonIllum = snap.moon == null ? 0.0 : snap.moon.illumination;
            double weather = (minecraft != null && minecraft.level != null) ? Math.max(minecraft.level.getRainLevel(1f), minecraft.level.getThunderLevel(1f)) : 0.0;
            com.norelys.cieloreal.astronomy.SkyPhotometry.State ph = com.norelys.cieloreal.astronomy.SkyPhotometry.compute(sunAlt, moonAlt, moonIllum, weather);
            lines.add(String.format(Locale.ROOT, "Mag. límite ojo desnudo: %.2f", Math.max(-6.0, ph.limit)));
        }
        lines.add("");
        lines.add("#CONTROLES");
        if (cupola) lines.add("Cúpula: arrastra para cambiar de dirección, rueda para zoom, clic para seleccionar. Negativo = bajo el horizonte (no se dibuja).");
        else lines.add("Carta: vista de todo el cielo visible con el cenit en el centro, Norte arriba y Este a la izquierda. El borde es el horizonte.");
        lines.add("Teclas: K abre/cierra la carta; Esc cierra; Espacio pausa; ←/→ ±1 hora.");

        for (String raw : lines) {
            boolean heading = raw.startsWith("#");
            String text = heading ? raw.substring(1) : raw;
            int color = heading ? COL_HEAD : COL_TEXT;
            if (text.isEmpty()) { y += 4; continue; }
            for (String part : wrap(text, maxW)) {
                if (y > chartY + chartH - 9) return;
                g.drawString(font, part, x, y, color, false);
                y += 9;
            }
            if (heading) y += 1;
        }
    }

    private List<String> wrap(String text, int maxW) {
        List<String> out = new ArrayList<>();
        if (text.isEmpty()) return out;
        StringBuilder line = new StringBuilder();
        for (String word : text.split(" ")) {
            String candidate = line.length() == 0 ? word : line + " " + word;
            if (font.width(candidate) <= maxW) { line.setLength(0); line.append(candidate); }
            else {
                if (line.length() > 0) { out.add(line.toString()); line.setLength(0); }
                if (font.width(word) <= maxW) line.append(word);
                else {
                    String rest = word;
                    while (font.width(rest) > maxW) { String cut = font.plainSubstrByWidth(rest, maxW); out.add(cut); rest = rest.substring(cut.length()); }
                    line.append(rest);
                }
            }
        }
        if (line.length() > 0) out.add(line.toString());
        return out;
    }

    private static String fmtRa(double raRad) {
        double hours = Astro.norm360(raRad * Astro.RAD2DEG) / 15.0;
        int h = (int) hours, m = (int) ((hours - h) * 60.0);
        double s = ((hours - h) * 60.0 - m) * 60.0;
        if (s >= 59.95) { s = 0; m++; if (m >= 60) { m = 0; h = (h + 1) % 24; } }
        return String.format(Locale.ROOT, "%02dh %02dm %04.1fs", h, m, s);
    }
    private static String fmtDec(double decRad) {
        double deg = decRad * Astro.RAD2DEG;
        String sign = deg < 0 ? "-" : "+";
        double a = Math.abs(deg);
        int d = (int) a, m = (int) ((a - d) * 60.0 + 0.5);
        if (m >= 60) { m -= 60; d++; }
        return String.format(Locale.ROOT, "%s%02d° %02d'", sign, d, m);
    }
    private static String fmtAltAz(ChartSelection s, SkySnapshot sn) {
        double alt = s.altRad(sn) * Astro.RAD2DEG, az = Astro.norm360(s.azRad(sn) * Astro.RAD2DEG);
        return String.format(Locale.ROOT, "Alt %.1f°  Az %.1f°%s", alt, az, alt < 0 ? "  (bajo el horizonte)" : "");
    }

    private List<String> infoLines(ChartSelection s, SkySnapshot sn) {
        List<String> L = new ArrayList<>();
        L.add("#OBJETO SELECCIONADO");
        L.add(s.name);
        L.add(s.typeLine + (s.constellation.isBlank() ? "" : " · " + s.constellation));
        if (s.kind == ChartSelection.Kind.STAR) {
            StarCatalog.Star st = s.star;
            if (st.mag < 90) L.add(String.format(Locale.ROOT, "Magnitud aparente: %.2f", st.mag));
            L.add("AR (J2000): " + fmtRa(st.raJ2000Rad));
            L.add("Dec (J2000): " + fmtDec(st.decJ2000Rad));
            if (st.distPc > 0.05) {
                double ly = st.distPc * Astro.LY_PER_PC;
                L.add("Distancia: " + (ly < 1000 ? String.format(Locale.ROOT, "%.1f años luz", ly) : String.format(Locale.ROOT, "%.0f años luz", ly)) + String.format(Locale.ROOT, " (%.1f pc)", st.distPc));
            } else L.add("Distancia: —");
            L.add(String.format(Locale.ROOT, "Índice de color B-V: %.2f", st.ci));
            if (st.spect != null && !st.spect.isBlank()) L.add("Tipo espectral: " + st.spect);
            if (st.hip > 0) L.add("Catálogo Hipparcos: HIP " + st.hip);
            L.add(fmtAltAz(s, sn));
            if (st.con != null && !st.con.isBlank()) L.add("Constelación IAU: " + ConstellationCatalog.get().nameForAbbr(st.con) + " (" + st.con + ")");
        } else if (s.kind == ChartSelection.Kind.DSO) {
            DeepSkyCatalog.Dso d = s.dso;
            L.add("Tipo: " + d.typeNameEs());
            if (d.messier != null && !d.messier.isBlank()) L.add("Catálogo Messier: " + d.messier.trim());
            if (d.mag > 0 && d.mag < 90) L.add(String.format(Locale.ROOT, "Magnitud: %.2f", d.mag));
            L.add("AR (J2000): " + fmtRa(d.raRad));
            L.add("Dec (J2000): " + fmtDec(d.decRad));
            L.add(String.format(Locale.ROOT, "Tamaño aparente: %.1f' × %.1f'", d.majorArcMin, d.minorArcMin > 0 ? d.minorArcMin : d.majorArcMin));
            if (d.common != null && !d.common.isBlank()) L.add("Nombres comunes: " + d.common);
            if (d.name != null && !d.name.isBlank()) L.add("Designación: " + d.name);
            L.add(fmtAltAz(s, sn));
            if (d.con != null && !d.con.isBlank()) L.add("Constelación IAU: " + ConstellationCatalog.get().nameForAbbr(d.con) + " (" + d.con + ")");
        } else {
            SolarBody b = s.body;
            L.add("AR (fecha): " + fmtRa(b.raRad));
            L.add("Dec (fecha): " + fmtDec(b.decRad));
            L.add(String.format(Locale.ROOT, "Magnitud: %.2f", b.magnitude));
            if (b.isMoon()) L.add(String.format(Locale.getDefault(), "Distancia geocéntrica: %,.0f km", b.distanceKm));
            else if (b.isSun()) L.add(String.format(Locale.ROOT, "Distancia: %.5f UA", b.distanceAu));
            else L.add(String.format(Locale.ROOT, "Distancia: %.4f UA (%.3f mil millones de km)", b.distanceAu, b.distanceKm / 1.0e9));
            L.add(String.format(Locale.ROOT, "Diámetro angular: %.2f'", b.angularRadiusDeg * 120.0));
            if (!b.isSun()) {
                L.add(String.format(Locale.ROOT, "Fase: %.1f%% iluminada (ángulo %.1f°)", b.illumination * 100.0, b.phaseAngleDeg));
            }
            if ("saturn".equals(b.id)) L.add(String.format(Locale.ROOT, "Inclinación de anillos: %.1f°", b.ringTiltDeg));
            L.add(fmtAltAz(s, sn));
        }
        return L;
    }

    // ------------------------------------------------------------------ input
    private void handlePick(double mx, double my) {
        if (snap == null) return;
        double[] hdir; double maxAng;
        if (cupola) {
            double nx = (mx - (chartX + chartW / 2.0)) / (chartW / 2.0);
            double ny = (chartY + chartH / 2.0 - my) / (chartH / 2.0);
            ChartMath.Proj p = ChartMath.Proj.cupola(cupolaAlt, cupolaAz, cupolaFov, Math.max(1, chartW), Math.max(1, chartH));
            double[] d = {
                p.fwd[0] + p.right[0] * nx * p.tanX + p.up[0] * ny * p.tanY,
                p.fwd[1] + p.right[1] * nx * p.tanX + p.up[1] * ny * p.tanY,
                p.fwd[2] + p.right[2] * nx * p.tanX + p.up[2] * ny * p.tanY };
            hdir = Astro.normalize(d);
            maxAng = Math.toRadians(cupolaFov) / Math.max(80.0, chartH) * 9.0;
        } else {
            ChartMath.Planis pl = planis();
            double[] aa = pl.fromGui(mx, my);
            if (aa == null) return;
            double ca = Math.cos(aa[0]);
            hdir = new double[]{ ca * Math.sin(aa[1]), ca * Math.cos(aa[1]), Math.sin(aa[0]) };
            maxAng = 9.0 / pl.R * Astro.HALF_PI;
        }
        ChartSelection got = SkyPicker.pick(snap, hdir, maxAng, SkyState.get().chartShowDso);
        if (got != null) selected = got;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (super.mouseClicked(mx, my, button)) return true;
        if (button == 0 && inChart(mx, my)) {
            dragging = true; draggedFar = false; pressX = mx; pressY = my; lastDragX = mx; lastDragY = my;
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dragX, double dragY) {
        if (dragging && button == 0) {
            if (Math.hypot(mx - pressX, my - pressY) > 4.0) draggedFar = true;
            if (cupola && draggedFar) {
                double degPerPx = cupolaFov / Math.max(60.0, chartH);
                cupolaAz = Astro.norm2pi(cupolaAz - (mx - lastDragX) * degPerPx * Astro.DEG2RAD);
                cupolaAlt = Astro.clamp(cupolaAlt + (my - lastDragY) * degPerPx * Astro.DEG2RAD, -89.0 * Astro.DEG2RAD, 90.0 * Astro.DEG2RAD);
            }
            lastDragX = mx; lastDragY = my;
            return true;
        }
        return super.mouseDragged(mx, my, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (dragging && button == 0) {
            dragging = false;
            if (!draggedFar && inChart(mx, my)) { handlePick(mx, my); return true; }
            if (draggedFar) return true;
        }
        return super.mouseReleased(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double delta) {
        if (inChart(mx, my) && cupola) {
            cupolaFov = Astro.clamp(cupolaFov * (delta < 0 ? 1.15 : 1.0 / 1.15), 0.8, 120.0);
            return true;
        }
        return super.mouseScrolled(mx, my, delta);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (searchBox.isFocused() && (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER)) { performSearch(); return true; }
        if (timeBox.isFocused() && (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER)) { applyTime(); return true; }
        if (!timeBox.isFocused() && !searchBox.isFocused()) {
            SkyState st = SkyState.get();
            if (keyCode == GLFW.GLFW_KEY_SPACE) { st.togglePaused(); return true; }
            if (keyCode == GLFW.GLFW_KEY_LEFT) { st.stepHours(-1.0); return true; }
            if (keyCode == GLFW.GLFW_KEY_RIGHT) { st.stepHours(1.0); return true; }
            if (keyCode == GLFW.GLFW_KEY_R) { st.resetToNow(); message = ""; return true; }
            if (keyCode == GLFW.GLFW_KEY_K) { onClose(); return true; }
            if (cupola && keyCode == GLFW.GLFW_KEY_EQUAL) { cupolaFov = Astro.clamp(cupolaFov / 1.2, 0.8, 120.0); return true; }
            if (cupola && keyCode == GLFW.GLFW_KEY_MINUS) { cupolaFov = Astro.clamp(cupolaFov * 1.2, 0.8, 120.0); return true; }
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }
}
