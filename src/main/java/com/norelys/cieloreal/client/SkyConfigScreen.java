package com.norelys.cieloreal.client;

import com.norelys.cieloreal.SkyState;
import com.norelys.cieloreal.astronomy.CatalogLang;
import com.norelys.cieloreal.astronomy.SkyCache;
import com.norelys.cieloreal.astronomy.SkyModel;
import com.norelys.cieloreal.astronomy.SkySnapshot;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** HUD & Sky Clock configuration panel: World time, Real UTC time (J2000.0), or Preset day/night hours. */
public class SkyConfigScreen extends Screen {
    private static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private final Screen parent;
    private Button modeWorldBtn, modeRealBtn, modePresetBtn;
    private Button rotBtn, hudBtn, hdMoonBtn, realSkyBtn, locBtn, applyBtn, closeBtn;
    private EditBox dateBox;
    private String msg = "";
    private boolean spanish = true;
    private static String L(boolean es, String esTxt, String enTxt) { return es ? esTxt : enTxt; }

    public SkyConfigScreen(Screen parent) {
        super(Component.literal("Configuración del HUD y Cielo — Stellarcraft"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        this.clearWidgets();
        spanish = CatalogLang.isSpanish();
        final boolean es = spanish;
        SkyState st = SkyState.get();
        int cx = width / 2;
        int y = 48;

        modeWorldBtn = addRenderableWidget(Button.builder(Component.literal(L(es, "Minecraft", "Minecraft")), b -> {
            st.setClockMode(SkyState.ClockMode.WORLD);
            if (minecraft != null && minecraft.level != null) st.syncFromWorld(minecraft.level.getDayTime());
            msg = L(es, "Modo: sincronizado con el día/noche de Minecraft", "Mode: synced with Minecraft day/night");
        }).bounds(cx - 156, y, 100, 20).build());
        modeRealBtn = addRenderableWidget(Button.builder(Component.literal(L(es, "Tiempo Real", "Real Time")), b -> {
            st.setClockMode(SkyState.ClockMode.REAL);
            msg = L(es, "Modo: hora real (efemérides J2000.0 / DE440s)", "Mode: real time (J2000.0 / DE440s ephemerides)");
        }).bounds(cx - 50, y, 100, 20).build());
        modePresetBtn = addRenderableWidget(Button.builder(Component.literal(L(es, "Preseleccionado", "Preset")), b -> {
            st.setClockMode(SkyState.ClockMode.PRESET);
            msg = L(es, "Modo: fecha/hora fija elegida por el jugador", "Mode: fixed date/time chosen by the player");
        }).bounds(cx + 56, y, 104, 20).build());

        y += 38;
        addRenderableWidget(Button.builder(Component.literal(L(es, "Amanecer 06:00", "Sunrise 06:00")), b -> preset(6.0, L(es, "Amanecer", "Sunrise"))).bounds(cx - 156, y, 76, 18).build());
        addRenderableWidget(Button.builder(Component.literal(L(es, "Mediodía", "Noon")), b -> preset(12.0, L(es, "Mediodía", "Noon"))).bounds(cx - 76, y, 74, 18).build());
        addRenderableWidget(Button.builder(Component.literal(L(es, "Atardecer", "Sunset")), b -> preset(18.0, L(es, "Atardecer", "Sunset"))).bounds(cx + 2, y, 74, 18).build());
        addRenderableWidget(Button.builder(Component.literal(L(es, "Noche 21:00", "Night 21:00")), b -> preset(21.0, L(es, "Noche", "Night"))).bounds(cx + 80, y, 80, 18).build());
        y += 22;
        addRenderableWidget(Button.builder(Component.literal(L(es, "Medianoche 00:00", "Midnight 00:00")), b -> preset(0.0, L(es, "Medianoche", "Midnight"))).bounds(cx - 156, y, 114, 18).build());

        dateBox = addRenderableWidget(new EditBox(font, cx - 34, y, 128, 18, Component.literal(L(es, "Fecha y hora", "Date & time"))));
        dateBox.setMaxLength(16);
        dateBox.setValue(FMT.format(st.instant().atZone(ZoneId.systemDefault())));
        applyBtn = addRenderableWidget(Button.builder(Component.literal(L(es, "Aplicar", "Apply")), b -> applyDate()).bounds(cx + 98, y, 62, 18).build());

        y += 34;
        rotBtn = addRenderableWidget(Button.builder(Component.literal(L(es, "Rotación", "Rotation")), b -> {
            double[] vals = {0.25, 0.5, 1.0, 2.0};
            int next = 0;
            for (int i = 0; i < vals.length; i++) if (Math.abs(st.skyRotationScale - vals[i]) < 0.05) { next = (i + 1) % vals.length; break; }
            st.skyRotationScale = vals[next];
            st.save();
        }).bounds(cx - 156, y, 154, 20).build());
        hudBtn = addRenderableWidget(Button.builder(Component.literal(L(es, "HUD Astro", "Astro HUD")), b -> {
            st.showTargetHud = !st.showTargetHud; st.save();
        }).bounds(cx + 6, y, 154, 20).build());

        y += 26;
        hdMoonBtn = addRenderableWidget(Button.builder(Component.literal(L(es, "Luna HD", "HD Moon")), b -> {
            st.hdMoon = !st.hdMoon; st.save();
        }).bounds(cx - 156, y, 154, 20).build());
        realSkyBtn = addRenderableWidget(Button.builder(Component.literal(L(es, "Cielo real", "Real sky")), b -> {
            st.replaceOverworldSky = !st.replaceOverworldSky; st.save();
        }).bounds(cx + 6, y, 154, 20).build());

        y += 28;
        locBtn = addRenderableWidget(Button.builder(Component.literal(L(es, "Cambiar ubicación geográfica", "Change geographic location")), b -> minecraft.setScreen(new LocationScreen(false))).bounds(cx - 156, y, 200, 20).build());
        closeBtn = addRenderableWidget(Button.builder(Component.literal(L(es, "Volver", "Back")), b -> onClose()).bounds(cx + 56, y, 104, 20).build());
    }

    private void preset(double hour, String name) {
        SkyState.get().applyLocalHourPreset(hour);
        dateBox.setValue(FMT.format(SkyState.get().instant().atZone(ZoneId.systemDefault())));
        msg = L(spanish, "Hora fijada: ", "Time set: ") + name;
    }

    private void applyDate() {
        try {
            LocalDateTime ldt = LocalDateTime.parse(dateBox.getValue().trim(), FMT);
            SkyState.get().setInstant(ldt.atZone(ZoneId.systemDefault()).toInstant());
            SkyState.get().setPaused(true);
            SkyState.get().save();
            msg = L(spanish, "Fecha/hora aplicada correctamente.", "Date/time applied.");
        } catch (Exception e) {
            msg = L(spanish, "Formato inválido. Usa AAAA-MM-DD HH:MM", "Invalid format. Use YYYY-MM-DD HH:MM");
        }
    }

    @Override public void onClose() { if (minecraft != null) minecraft.setScreen(parent); }
    @Override public boolean isPauseScreen() { return false; }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        this.renderBackground(g);
        super.render(g, mouseX, mouseY, partialTick);
    }

    @Override
    public void renderBackground(GuiGraphics g) {
        SkyState st = SkyState.get();
        boolean es = spanish;
        String yes = es ? "Sí" : "Yes", no = "No";
        SkySnapshot snap = SkyCache.snapshot(st.instant(), st.site());
        rotBtn.setMessage(Component.literal(String.format(Locale.ROOT, L(es, "Rotación cielo: %.2fx", "Sky rotation: %.2fx"), st.skyRotationScale)));
        hudBtn.setMessage(Component.literal(L(es, "HUD apuntar: ", "Target HUD: ") + (st.showTargetHud ? yes : no)));
        hdMoonBtn.setMessage(Component.literal(L(es, "Luna HD: ", "HD Moon: ") + (st.hdMoon ? yes : no)));
        realSkyBtn.setMessage(Component.literal(L(es, "Cielo real: ", "Real sky: ") + (st.replaceOverworldSky ? yes : no)));

        g.fill(0, 0, width, height, 0xEE060B17);
        int cx = width / 2;
        g.fill(cx - 170, 22, cx + 170, 250, 0xFF0C1426);
        g.renderOutline(cx - 170, 22, 340, 228, 0xFF28436E);
        g.drawCenteredString(font, L(es, "STELLARCRAFT · Configuración del HUD y Reloj", "STELLARCRAFT · HUD & Clock Settings"), cx, 30, 0xFFEAC870);
        g.drawString(font, L(es, "Modo actual: ", "Current mode: ") + st.clockMode.name(), cx - 156, 72, 0xFF7EC8FF, false);
        g.drawString(font, String.format(Locale.ROOT, L(es, "Fecha Juliana (UTC): %.5f  ·  Época J2000.0", "Julian Date (UTC): %.5f  ·  J2000.0 epoch"), snap.jdUtc), cx - 156, 224, 0xFF8396B5, false);
        g.drawString(font, L(es, "Sitio: ", "Site: ") + st.site().describe(), cx - 156, 236, 0xFF8396B5, false);
        if (!msg.isEmpty()) g.drawCenteredString(font, msg, cx, 256, 0xFF78D6A4);
    }
}
