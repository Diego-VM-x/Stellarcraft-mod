package com.norelys.cieloreal.client;

import com.norelys.cieloreal.SkyState;
import com.norelys.cieloreal.astronomy.Astro;
import com.norelys.cieloreal.astronomy.DeepSkyCatalog;
import com.norelys.cieloreal.astronomy.SkyModel;
import com.norelys.cieloreal.astronomy.SkySnapshot;
import com.norelys.cieloreal.astronomy.SolarBody;
import com.norelys.cieloreal.astronomy.StarCatalog;
import com.norelys.cieloreal.block.TelescopeBlockEntity;
import com.norelys.cieloreal.block.TelescopePartBlock;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Celestron NexStar / SkyPortal inspired GoTo Tablet UI:
 *  - Select any star, planet, Moon, Sun, galaxy or nebula above the horizon and command GoTo Slew
 *  - Or enter exact Equatorial (RA/Dec J2000) or Horizontal (Alt/Az) coordinates
 *  - Watch live motorized slewing & tracking status and jump straight to the eyepiece.
 */
public class GotoTabletScreen extends Screen {
    private enum Tab { STARS, PLANETS, DSO }
    private final BlockPos telescopePos;
    private Tab tab = Tab.STARS;
    private EditBox searchBox, raBox, decBox, altBox, azBox;
    private final List<Target> shown = new ArrayList<>();
    private Target selected = null;
    private int scroll = 0;
    private int listX, listY, listW, listH, rightX, rightW;
    private int mouseGuiX = 0, mouseGuiY = 0;
    private String msg = "";

    private record Target(String name, String info, boolean isEq, double a, double b, double altDeg, double azDeg,
                          String bodyId, int naifId, boolean isSatellite) {}

    public GotoTabletScreen(BlockPos telescopePos) {
        super(Component.literal("Tableta GoTo Celestron — Stellarcraft"));
        this.telescopePos = telescopePos;
    }

    @Override
    protected void init() {
        this.clearWidgets();
        int pad = 12;
        int y = 30;
        addRenderableWidget(Button.builder(Component.literal("Estrellas"), b -> switchTab(Tab.STARS)).bounds(pad, y, 76, 18).build());
        addRenderableWidget(Button.builder(Component.literal("Planetas"), b -> switchTab(Tab.PLANETS)).bounds(pad + 80, y, 76, 18).build());
        addRenderableWidget(Button.builder(Component.literal("Cielo Profundo"), b -> switchTab(Tab.DSO)).bounds(pad + 160, y, 98, 18).build());

        listX = pad; listY = 54; listH = Math.max(90, height - listY - 34);
        listW = Math.max(170, (int) ((width - pad * 3) * 0.48));
        rightX = listX + listW + pad;
        rightW = Math.max(180, width - rightX - pad);

        searchBox = addRenderableWidget(new EditBox(font, width - pad - Math.min(180, rightW), y, Math.min(180, rightW), 18, Component.literal("Buscar")));
        searchBox.setHint(Component.literal("Buscar astro visible..."));
        searchBox.setResponder(s -> refresh());

        int ry = 66;
        raBox = addRenderableWidget(new EditBox(font, rightX, ry, Math.min(115, rightW / 2 - 4), 18, Component.literal("AR")));
        raBox.setHint(Component.literal("AR ej: 05 35 17"));
        decBox = addRenderableWidget(new EditBox(font, rightX + Math.min(115, rightW / 2 - 4) + 6, ry, Math.min(115, rightW / 2 - 4), 18, Component.literal("Dec")));
        decBox.setHint(Component.literal("Dec ej: -05 23 28"));
        addRenderableWidget(Button.builder(Component.literal("GoTo AR/Dec"), b -> slewEqInput()).bounds(rightX, ry + 22, 110, 18).build());

        ry += 56;
        altBox = addRenderableWidget(new EditBox(font, rightX, ry, 80, 18, Component.literal("Alt")));
        altBox.setHint(Component.literal("Alt °"));
        azBox = addRenderableWidget(new EditBox(font, rightX + 86, ry, 80, 18, Component.literal("Az")));
        azBox.setHint(Component.literal("Az °"));
        addRenderableWidget(Button.builder(Component.literal("GoTo Alt/Az"), b -> slewAltAzInput()).bounds(rightX + 172, ry, 92, 18).build());

        ry += 34;
        addRenderableWidget(Button.builder(Component.literal("GoTo al astro seleccionado"), b -> slewSelected()).bounds(rightX, ry, Math.min(220, rightW), 20).build());
        addRenderableWidget(Button.builder(Component.literal("Observar por el ocular"), b -> observeNow()).bounds(rightX, ry + 26, Math.min(220, rightW), 20).build());

        addRenderableWidget(Button.builder(Component.literal("Cerrar"), b -> onClose()).bounds(width - pad - 68, height - 24, 68, 18).build());
        refresh();
    }

    private void switchTab(Tab t) { tab = t; selected = null; scroll = 0; refresh(); }

    private void refresh() {
        shown.clear();
        String q = searchBox == null ? "" : searchBox.getValue().trim().toLowerCase(Locale.ROOT);
        SkySnapshot snap = SkyModel.compute(SkyState.get().instant(), SkyState.get().site());
        if (tab == Tab.STARS) {
            List<StarCatalog.Star> stars = StarCatalog.get().stars();
            int scan = Math.min(stars.size(), q.isEmpty() ? 1000 : 12000);
            for (int i = 0; i < scan; i++) {
                StarCatalog.Star s = stars.get(i);
                String nm = s.label();
                if (!q.isEmpty() && !(nm + " " + s.con + " hip " + s.hip).toLowerCase(Locale.ROOT).contains(q)) continue;
                double[] h = snap.eqJ2000ToHorizon.apply(s.base);
                double alt = Math.toDegrees(Math.asin(Astro.clamp(h[2], -1.0, 1.0)));
                if (alt < 1.0) continue;
                double az = Astro.norm360(Math.toDegrees(Math.atan2(h[0], h[1])));
                shown.add(new Target(nm, String.format(Locale.ROOT, "mag %.1f · Alt %.0f° Az %.0f°", s.mag, alt, az), true, s.raJ2000Rad, s.decJ2000Rad, alt, az, "", -1, false));
                if (shown.size() >= 300) break;
            }
        } else if (tab == Tab.PLANETS) {
            for (SolarBody b : snap.bodies) {
                if (b.isSatellite()) continue; // shown indented under its parent planet
                if (!q.isEmpty() && !b.name.toLowerCase(Locale.ROOT).contains(q)) continue;
                double alt = b.altRad * Astro.RAD2DEG;
                double az = Astro.norm360(b.azRad * Astro.RAD2DEG);
                if (alt < -5.0) continue;
                shown.add(new Target(b.name, String.format(Locale.ROOT, "mag %.1f · Alt %.0f° Az %.0f°", b.magnitude, alt, az), false, alt, az, alt, az, b.id, b.naifId, false));
                // Satélites del planeta: subfilas indentadas, buscables y seleccionables.
                for (SolarBody s : snap.bodies) {
                    if (!s.isSatellite() || !s.parentId().equals(b.id)) continue;
                    String nm = "  " + s.name;
                    if (!q.isEmpty() && !(nm + " " + b.name.toLowerCase(Locale.ROOT)).contains(q)) continue;
                    double sal = s.altRad * Astro.RAD2DEG;
                    double saz = Astro.norm360(s.azRad * Astro.RAD2DEG);
                    double sepDeg = Astro.norm180(Math.toDegrees(Math.acos(Astro.clamp(
                            Math.sin(b.altRad)*Math.sin(s.altRad) + Math.cos(b.altRad)*Math.cos(s.altRad)*Math.cos(b.azRad - s.azRad), -1, 1))));
                    shown.add(new Target(nm, String.format(Locale.ROOT, "mag %.1f · sep %.2f° · Alt %.0f°", s.magnitude, sepDeg, sal), false, sal, saz, sal, saz, s.id, s.naifId, true));
                }
            }
        } else {
            for (DeepSkyCatalog.Dso d : DeepSkyCatalog.get().all()) {
                String nm = d.displayName();
                if (!q.isEmpty() && !(nm + " " + d.typeNameEs() + " " + d.common).toLowerCase(Locale.ROOT).contains(q)) continue;
                double[] h = snap.eqJ2000ToHorizon.apply(d.vec);
                double alt = Math.toDegrees(Math.asin(Astro.clamp(h[2], -1.0, 1.0)));
                if (alt < 1.0) continue;
                double az = Astro.norm360(Math.toDegrees(Math.atan2(h[0], h[1])));
                shown.add(new Target(nm, String.format(Locale.ROOT, "mag %.1f · Alt %.0f° Az %.0f°", d.mag, alt, az), true, d.raRad, d.decRad, alt, az, "", -1, false));
            }
        }
        if (selected == null && !shown.isEmpty()) selected = shown.get(0);
    }

    private TelescopeBlockEntity be() {
        if (minecraft == null || minecraft.level == null) return null;
        return minecraft.level.getBlockEntity(telescopePos) instanceof TelescopeBlockEntity tb ? tb : null;
    }

    private void slewSelected() {
        TelescopeBlockEntity tb = be();
        if (tb == null || selected == null) return;
        if (selected.isEq) tb.slewToEquatorial(selected.a, selected.b, selected.name);
        else if (selected.bodyId != null && !selected.bodyId.isEmpty()) tb.slewToBody(selected.bodyId, selected.naifId, selected.name);
        else tb.slewToAltAz(selected.a, selected.b, selected.name);
        msg = "GoTo Slew iniciado hacia " + selected.name;
    }

    private void slewEqInput() {
        TelescopeBlockEntity tb = be();
        if (tb == null) return;
        try {
            double raDeg = parseHms(raBox.getValue()) * 15.0;
            double decDeg = parseDms(decBox.getValue());
            tb.slewToEquatorial(Math.toRadians(raDeg), Math.toRadians(decDeg), "Coord. AR/Dec");
            msg = String.format(Locale.ROOT, "GoTo AR %.2f° Dec %.2f°", raDeg, decDeg);
        } catch (Exception e) {
            msg = "Formato AR: '05 35 17'  Dec: '-05 23 28'";
        }
    }

    private void slewAltAzInput() {
        TelescopeBlockEntity tb = be();
        if (tb == null) return;
        try {
            double alt = Double.parseDouble(altBox.getValue().trim().replace(',', '.'));
            double az = Double.parseDouble(azBox.getValue().trim().replace(',', '.'));
            tb.slewToAltAz(alt, az, String.format(Locale.ROOT, "Alt %.1f° Az %.1f°", alt, az));
            msg = "GoTo Alt/Az iniciado.";
        } catch (Exception e) {
            msg = "Escribe Alt (-10..88) y Az (0..360) numéricos.";
        }
    }

    private void observeNow() {
        TelescopeBlockEntity tb = be();
        if (tb == null || minecraft == null || minecraft.player == null || minecraft.level == null) return;
        BlockState bs = minecraft.level.getBlockState(telescopePos);
        if (!(bs.getBlock() instanceof TelescopePartBlock) || !bs.getValue(TelescopePartBlock.HAS_TUBE)) {
            msg = "Asegúrate de tener montado el tubo 70/600 mm.";
            return;
        }
        // Align the player camera with the physical tube direction derived from the real RA/Dec axes.
        SkyState st = SkyState.get();
        double[] aa = TelescopeControl.mountAzAltRad(tb, st.site().latRad());
        double tubeAltDeg = Math.toDegrees(aa[0]);
        double tubeAzDeg = Astro.norm360(Math.toDegrees(aa[1]));
        tb.syncDerivedAngles(st.site().latRad());
        float yawMc = TelescopeBlockEntity.wrapDeg180((float) tubeAzDeg - 180.0f);
        float pitchMc = -(float) Astro.clamp(tubeAltDeg, -89.0, 89.0);
        minecraft.player.setYRot(yawMc);
        minecraft.player.setXRot(pitchMc);

        st.telescopeApertureMm = 70.0;
        st.telescopeFocalMm = 600.0;
        TelescopePartBlock.EyepieceType eye = bs.getValue(TelescopePartBlock.EYEPIECE);
        st.eyepieceMm = eye == TelescopePartBlock.EyepieceType.MM8 ? 8.0 : 20.0;
        st.hasDiagonal = bs.getValue(TelescopePartBlock.HAS_DIAGONAL);
        st.telescopeMountName = "Ecuatorial GoTo";
        st.telescopeOpticalType = "refractor"; // tubo 70/600 mm instalado
        st.activeTelescopePos = telescopePos;
        st.liveTelescopeAzDeg = (float) tubeAzDeg;
        st.liveTelescopeAltDeg = (float) tubeAltDeg;
        st.telescopeActive = true;
        minecraft.setScreen(null);
    }

    private static double parseHms(String s) {
        String[] p = s.trim().replace(',', '.').split("[:\\s]+");
        double h = Double.parseDouble(p[0]);
        double m = p.length > 1 ? Double.parseDouble(p[1]) : 0.0;
        double sec = p.length > 2 ? Double.parseDouble(p[2]) : 0.0;
        return h + m / 60.0 + sec / 3600.0;
    }

    private static double parseDms(String s) {
        String t = s.trim().replace(',', '.');
        double sign = t.startsWith("-") ? -1.0 : 1.0;
        if (t.startsWith("-") || t.startsWith("+")) t = t.substring(1).trim();
        String[] p = t.split("[:\\s]+");
        double d = Double.parseDouble(p[0]);
        double m = p.length > 1 ? Double.parseDouble(p[1]) : 0.0;
        double sec = p.length > 2 ? Double.parseDouble(p[2]) : 0.0;
        return sign * (d + m / 60.0 + sec / 3600.0);
    }

    @Override public boolean isPauseScreen() { return false; }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        this.mouseGuiX = mouseX; this.mouseGuiY = mouseY;
        this.renderBackground(g);
        super.render(g, mouseX, mouseY, partialTick);
    }

    @Override
    public void renderBackground(GuiGraphics g) {
        g.fill(0, 0, width, height, 0xF0050A15);
        g.fill(0, 0, width, 24, 0xFF0B1428);
        g.fill(0, 24, width, 25, 0xFF28436E);
        g.drawString(font, "CELESTRON GoTo · Tableta Ecuatorial", 12, 8, 0xFFEAC870, true);

        g.fill(listX, listY, listX + listW, listY + listH, 0xFF0B1324);
        g.renderOutline(listX, listY, listW, listH, 0xFF28436E);
        int rowH = 19;
        int visible = Math.max(1, (listH - 4) / rowH);
        scroll = Math.min(scroll, Math.max(0, shown.size() - visible));
        for (int i = 0; i < visible && i + scroll < shown.size(); i++) {
            Target t = shown.get(i + scroll);
            int y = listY + 2 + i * rowH;
            boolean sel = t == selected;
            if (sel) g.fill(listX + 2, y, listX + listW - 4, y + rowH - 1, 0xFF1F3E6B);
            g.drawString(font, font.plainSubstrByWidth(t.name, listW - 120), listX + 6, y + 5, sel ? 0xFFFFFFFF : 0xFFD2E0F5, false);
            int iw = font.width(t.info);
            g.drawString(font, t.info, listX + listW - 8 - iw, y + 5, 0xFF8396B5, false);
        }

        g.drawString(font, "Coordenadas Ecuatoriales (J2000.0)", rightX, 55, 0xFF7EC8FF, false);
        g.drawString(font, "Coordenadas Horizontales (Alt / Az)", rightX, 111, 0xFF7EC8FF, false);

        TelescopeBlockEntity tb = be();
        int sy = 208;
        g.fill(rightX, sy, rightX + rightW, sy + 76, 0xFF0B1324);
        g.renderOutline(rightX, sy, rightW, 76, 0xFF28436E);
        if (tb != null) {
            String status = tb.slewing ? "ESTADO: MOVIENDO MOTORES (SLEWING)..." : (tb.tracking ? "ESTADO: SEGUIMIENTO SIDÉREO ACTIVO" : "ESTADO: EN ESPERA");
            int col = tb.slewing ? 0xFFFFB040 : (tb.tracking ? 0xFF78D6A4 : 0xFF8396B5);
            g.drawString(font, status, rightX + 8, sy + 8, col, false);
            g.drawString(font, String.format(Locale.ROOT, "Tubo: Alt %.1f° · Az %.1f°", tb.pitchDeg, tb.yawDeg), rightX + 8, sy + 22, 0xFFD2E0F5, false);
            g.drawString(font, String.format(Locale.ROOT, "Ejes: H(RA) %.2f° · Dec %.2f°", tb.raAxisDeg, tb.decAxisDeg), rightX + 8, sy + 34, 0xFF9ED6FF, false);
            if (!tb.targetName.isEmpty()) g.drawString(font, "Objetivo: " + tb.targetName, rightX + 8, sy + 46, 0xFFEAC870, false);
            if (tb.slewing) g.drawString(font, String.format(Locale.ROOT, "Vel. slew: %.1f°/s máx", com.norelys.cieloreal.astronomy.MountKinematics.SLEW_RATE_DEG_PER_SEC), rightX + 8, sy + 58, 0xFF8396B5, false);
        }
        if (!msg.isEmpty()) g.drawString(font, msg, rightX, sy + 84, 0xFF78D6A4, false);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (super.mouseClicked(mx, my, button)) return true;
        if (button == 0 && mx >= listX && mx < listX + listW && my >= listY && my < listY + listH) {
            int row = (int) ((my - listY - 2) / 19) + scroll;
            if (row >= 0 && row < shown.size()) selected = shown.get(row);
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double delta) {
        if (mx >= listX && mx < listX + listW && my >= listY && my < listY + listH) {
            int visible = Math.max(1, (listH - 4) / 19);
            scroll = (int) Math.max(0, Math.min(Math.max(0, shown.size() - visible), scroll - Math.signum(delta) * 4));
            return true;
        }
        return super.mouseScrolled(mx, my, delta);
    }
}
