package com.norelys.cieloreal.client;

import com.norelys.cieloreal.SkyState;
import com.norelys.cieloreal.astronomy.CatalogLang;
import com.norelys.cieloreal.astronomy.LocationCatalog;
import com.norelys.cieloreal.astronomy.ObserverSite;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Country -> state/province chooser plus manual latitude/longitude/altitude entry. */
public class LocationScreen extends Screen {
    private final boolean firstRun;
    private final LocationCatalog catalog = LocationCatalog.get();
    private final List<LocationCatalog.Country> shownCountries = new ArrayList<>();
    private final List<LocationCatalog.State> shownStates = new ArrayList<>();
    private LocationCatalog.Country selectedCountry;
    private LocationCatalog.State selectedState;
    private int countryScroll = 0, stateScroll = 0;

    private EditBox countrySearch, stateSearch, latBox, lonBox, altBox, nameBox;
    private Button useCountryBtn, useStateBtn, saveManualBtn, defaultBtn, cancelBtn;
    private String error = "", info = "";
    private boolean spanish = true;
    private static String L(boolean es, String esTxt, String enTxt) { return es ? esTxt : enTxt; }

    // layout (GUI coordinates)
    private int colY, listH, cx, cw, sx, sw, rx, rw;

    public LocationScreen(boolean firstRun) {
        super(Component.literal("Ubicación del observador — Stellarcraft"));
        this.firstRun = firstRun;
    }

    @Override
    protected void init() {
        this.clearWidgets();
        spanish = CatalogLang.isSpanish();
        final boolean es = spanish;
        int margin = 10;
        colY = 54; listH = Math.max(80, height - colY - 32);
        cw = Math.min(200, Math.max(120, (int) ((width - 36) * 0.24)));
        sw = Math.min(220, Math.max(130, (int) ((width - 36) * 0.27)));
        cx = margin; sx = cx + cw + 6; rx = sx + sw + 12; rw = Math.max(150, width - rx - margin);

        ObserverSite cur = SkyState.get().site();
        countrySearch = addRenderableWidget(new EditBox(font, cx, 32, cw, 18, Component.literal(L(es, "Buscar país", "Search country"))));
        countrySearch.setHint(Component.literal(L(es, "Buscar país...", "Search country...")));
        countrySearch.setResponder(s -> refreshCountries());
        stateSearch = addRenderableWidget(new EditBox(font, sx, 32, sw, 18, Component.literal(L(es, "Buscar estado", "Search state"))));
        stateSearch.setHint(Component.literal(L(es, "Buscar estado/provincia...", "Search state/province...")));
        stateSearch.setResponder(s -> refreshStates());

        latBox = addRenderableWidget(new EditBox(font, rx, 62, Math.min(160, rw), 18, Component.literal("Latitude")));
        lonBox = addRenderableWidget(new EditBox(font, rx, 92, Math.min(160, rw), 18, Component.literal("Longitude")));
        altBox = addRenderableWidget(new EditBox(font, rx, 122, Math.min(160, rw), 18, Component.literal("Altitude")));
        nameBox = addRenderableWidget(new EditBox(font, rx, 152, Math.min(220, rw), 18, Component.literal(L(es, "Nombre", "Name"))));
        latBox.setValue(String.format(Locale.ROOT, "%.4f", cur.latitudeDeg()));
        lonBox.setValue(String.format(Locale.ROOT, "%.4f", cur.longitudeDeg()));
        altBox.setValue(String.format(Locale.ROOT, "%.0f", cur.altitudeM()));
        nameBox.setValue(cur.name());
        nameBox.setMaxLength(60);
        latBox.setMaxLength(12); lonBox.setMaxLength(12); altBox.setMaxLength(8);

        useCountryBtn = addRenderableWidget(Button.builder(Component.literal(L(es, "Usar país", "Use country")), b -> saveFromCountry())
                .bounds(rx, 206, Math.max(62, Math.min(100, rw / 2 - 4)), 18).build());
        useStateBtn = addRenderableWidget(Button.builder(Component.literal(L(es, "Usar estado", "Use state")), b -> saveFromState())
                .bounds(rx + Math.max(62, Math.min(100, rw / 2 - 4)) + 4, 206, Math.max(70, Math.min(120, rw / 2 - 2)), 18).build());
        saveManualBtn = addRenderableWidget(Button.builder(Component.literal(L(es, "Usar estas coordenadas", "Use these coordinates")), b -> saveManual())
                .bounds(rx, 178, Math.min(180, rw), 20).build());
        defaultBtn = addRenderableWidget(Button.builder(Component.literal(L(es, "Madrid (por defecto)", "Madrid (default)")), b -> saveDefault())
                .bounds(rx, 232, Math.min(160, rw), 18).build());
        if (!firstRun) {
            cancelBtn = addRenderableWidget(Button.builder(Component.literal(L(es, "Cancelar", "Cancel")), b -> onClose())
                    .bounds(rx + Math.min(160, rw) + 6, 232, 80, 18).build());
        }

        // preselect the country/state matching the stored site
        selectedCountry = null;
        for (LocationCatalog.Country c : catalog.countries()) {
            if (c.name.equalsIgnoreCase(cur.country())) { selectedCountry = c; break; }
        }
        refreshCountries();
        refreshStates();
        if (selectedCountry != null) {
            for (LocationCatalog.State st : selectedCountry.states) {
                if (st.name.equalsIgnoreCase(cur.state())) { selectedState = st; break; }
            }
        }
    }

    private void refreshCountries() {
        shownCountries.clear();
        String q = LocationCatalog.normalize(countrySearch == null ? "" : countrySearch.getValue());
        for (LocationCatalog.Country c : catalog.countries()) {
            if (q.isEmpty() || LocationCatalog.normalize(c.name).contains(q) || c.code.toLowerCase(Locale.ROOT).contains(q)) shownCountries.add(c);
        }
        countryScroll = 0;
        int n = shownCountries.size();
        info = spanish ? (n == 1 ? "1 país" : n + " países") : (n == 1 ? "1 country" : n + " countries");
    }
    private void refreshStates() {
        shownStates.clear();
        String q = LocationCatalog.normalize(stateSearch == null ? "" : stateSearch.getValue());
        if (selectedCountry != null) {
            for (LocationCatalog.State st : selectedCountry.states) {
                if (q.isEmpty() || LocationCatalog.normalize(st.name).contains(q)) shownStates.add(st);
            }
        }
        stateScroll = 0;
    }

    private void pickCountry(LocationCatalog.Country c) {
        selectedCountry = c; selectedState = null; error = "";
        refreshStates();
        latBox.setValue(String.format(Locale.ROOT, "%.4f", c.lat));
        lonBox.setValue(String.format(Locale.ROOT, "%.4f", c.lon));
        nameBox.setValue(c.name);
    }
    private void pickState(LocationCatalog.State s) {
        selectedState = s; error = "";
        latBox.setValue(String.format(Locale.ROOT, "%.4f", s.lat));
        lonBox.setValue(String.format(Locale.ROOT, "%.4f", s.lon));
        nameBox.setValue(s.name);
    }

    private Double parse(String s) {
        try { return Double.parseDouble(s.trim().replace(',', '.')); } catch (Exception e) { return null; }
    }
    private double parsedAlt() {
        Double a = parse(altBox.getValue());
        return a == null ? 0.0 : a;
    }
    private boolean validate(double lat, double lon, double alt) {
        if (lat < -90 || lat > 90) { error = L(spanish, "La latitud debe estar entre -90 y 90.", "Latitude must be between -90 and 90."); return false; }
        if (lon < -180 || lon > 180) { error = L(spanish, "La longitud debe estar entre -180 y 180.", "Longitude must be between -180 and 180."); return false; }
        if (alt < -500 || alt > 10000) { error = L(spanish, "La altitud debe estar entre -500 y 10000 m.", "Altitude must be between -500 and 10000 m."); return false; }
        return true;
    }
    private void finish(ObserverSite site, String code) {
        SkyState.get().setSite(site, code, true);
        minecraft.setScreen(null);
    }

    private void saveManual() {
        Double lat = parse(latBox.getValue()), lon = parse(lonBox.getValue());
        if (lat == null || lon == null) { error = L(spanish, "Escribe latitud y longitud numéricas (por ejemplo 19.4326 y -99.1332).", "Enter numeric latitude and longitude (e.g. 19.4326 and -99.1332)."); return; }
        double alt = parsedAlt();
        if (!validate(lat, lon, alt)) return;
        String nm = nameBox.getValue().trim();
        if (nm.isEmpty()) nm = L(spanish, "Ubicación personalizada", "Custom location");
        String country = selectedCountry != null ? selectedCountry.name : "";
        String state = selectedState != null ? selectedState.name : "";
        String code = selectedCountry != null ? selectedCountry.code : "";
        finish(new ObserverSite(lat, lon, alt, nm, country, state), code);
    }
    private void saveFromCountry() {
        if (selectedCountry == null) { error = L(spanish, "Selecciona primero un país en la lista.", "First select a country from the list."); return; }
        double alt = parsedAlt(); if (!validate(selectedCountry.lat, selectedCountry.lon, alt)) return;
        finish(new ObserverSite(selectedCountry.lat, selectedCountry.lon, alt, selectedCountry.name, selectedCountry.name, ""), selectedCountry.code);
    }
    private void saveFromState() {
        if (selectedCountry == null || selectedState == null) { error = L(spanish, "Selecciona un país y luego un estado/provincia.", "Select a country and then a state/province."); return; }
        double alt = parsedAlt(); if (!validate(selectedState.lat, selectedState.lon, alt)) return;
        finish(new ObserverSite(selectedState.lat, selectedState.lon, alt, selectedState.name, selectedCountry.name, selectedState.name), selectedCountry.code);
    }
    private void saveDefault() {
        finish(ObserverSite.DEFAULT, "ES");
    }

    @Override
    public boolean shouldCloseOnEsc() { return !firstRun; }
    @Override
    public void onClose() { if (!firstRun) super.onClose(); }
    @Override
    public boolean isPauseScreen() { return false; }

    @Override
    public void renderBackground(GuiGraphics g) {
        g.fill(0, 0, width, height, 0xF0080D1A);
        int panel = 0xFF0E1628, border = 0xFF233758;
        g.fill(cx - 2, colY - 2, cx + cw + 2, colY + listH + 2, panel);
        g.renderOutline(cx - 2, colY - 2, cw + 4, listH + 4, border);
        g.fill(sx - 2, colY - 2, sx + sw + 2, colY + listH + 2, panel);
        g.renderOutline(sx - 2, colY - 2, sw + 4, listH + 4, border);
        drawCountryList(g);
        drawStateList(g);

        boolean es = spanish;
        g.drawString(font, L(es, "Ubicación manual", "Manual location"), rx, 34, 0xFFE8C36A, false);
        g.drawString(font, L(es, "Latitud (°)", "Latitude (°)"), rx, 52, 0xFFB8C6DD, false);
        g.drawString(font, L(es, "Longitud (°)", "Longitude (°)"), rx, 82, 0xFFB8C6DD, false);
        g.drawString(font, L(es, "Altitud (m)", "Altitude (m)"), rx, 112, 0xFFB8C6DD, false);
        g.drawString(font, L(es, "Nombre del lugar", "Place name"), rx, 142, 0xFFB8C6DD, false);
        g.drawString(font, L(es, "O usa la selección de las listas:", "Or use the list selection:"), rx, 194, 0xFF8FA4C4, false);

        String country = selectedCountry == null ? L(es, "(ninguno)", "(none)") : selectedCountry.name + " (" + selectedCountry.code + ")";
        String state = selectedCountry == null ? "" : (selectedState == null ? L(es, "(ninguno)", "(none)") : selectedState.name);
        g.drawString(font, L(es, "País: ", "Country: ") + country, rx, 262, 0xFFD5E2F6, false);
        if (selectedCountry != null) g.drawString(font, L(es, "Estado/provincia: ", "State/province: ") + state, rx, 274, 0xFFD5E2F6, false);
        g.drawString(font, L(es, "Haz clic en una fila para seleccionarla; la rueda del ratón desplaza las listas.", "Click a row to select it; mouse wheel scrolls the lists."), rx, 292, 0xFF7F93B3, false);
        g.drawString(font, L(es, "También puedes escribir las coordenadas a mano y pulsar «Usar estas coordenadas».", "You can also type coordinates manually and press \"Use these coordinates\"."), rx, 304, 0xFF7F93B3, false);
        if (!error.isEmpty()) g.drawString(font, error, rx, 322, 0xFFFF7A7A, false);
        else if (!info.isEmpty()) g.drawString(font, info, rx, 322, 0xFF6FC5A0, false);
    }

    private void drawCountryList(GuiGraphics g) {
        int visible = listH / 18;
        int maxScroll = Math.max(0, shownCountries.size() - visible);
        if (countryScroll > maxScroll) countryScroll = maxScroll;
        String nm = selectedCountry == null ? "" : selectedCountry.name;
        for (int row = 0; row < visible && row + countryScroll < shownCountries.size(); row++) {
            LocationCatalog.Country c = shownCountries.get(row + countryScroll);
            int y = colY + row * 18;
            boolean sel = c.name.equals(nm);
            boolean hover = inRect(mouseX(), mouseY(), cx, colY, cw, listH) && mouseY() >= y && mouseY() < y + 18;
            if (sel) g.fill(cx, y, cx + cw, y + 18, 0xFF21406B);
            else if (hover) g.fill(cx, y, cx + cw, y + 18, 0xFF172844);
            String label = c.name + "  (" + c.code + ")";
            g.drawString(font, font.plainSubstrByWidth(label, cw - 8), cx + 4, y + 5, sel ? 0xFFFFFFFF : 0xFFCAD8EE, false);
        }
        if (shownCountries.isEmpty()) g.drawString(font, L(spanish, "Sin resultados", "No results"), cx + 6, colY + 6, 0xFF8FA4C4, false);
        drawScrollbar(g, cx + cw - 4, colY, listH, shownCountries.size(), visible, countryScroll);
    }
    private void drawStateList(GuiGraphics g) {
        if (selectedCountry == null) {
            g.drawString(font, L(spanish, "Elige un país", "Choose a country"), sx + 6, colY + 6, 0xFF8FA4C4, false);
            return;
        }
        int visible = listH / 18;
        int maxScroll = Math.max(0, shownStates.size() - visible);
        if (stateScroll > maxScroll) stateScroll = maxScroll;
        String nm = selectedState == null ? "" : selectedState.name;
        for (int row = 0; row < visible && row + stateScroll < shownStates.size(); row++) {
            LocationCatalog.State st = shownStates.get(row + stateScroll);
            int y = colY + row * 18;
            boolean sel = st.name.equals(nm);
            boolean hover = inRect(mouseX(), mouseY(), sx, colY, sw, listH) && mouseY() >= y && mouseY() < y + 18;
            if (sel) g.fill(sx, y, sx + sw, y + 18, 0xFF21406B);
            else if (hover) g.fill(sx, y, sx + sw, y + 18, 0xFF172844);
            g.drawString(font, font.plainSubstrByWidth(st.name, sw - 8), sx + 4, y + 5, sel ? 0xFFFFFFFF : 0xFFCAD8EE, false);
        }
        if (shownStates.isEmpty()) g.drawString(font, L(spanish, "Sin resultados", "No results"), sx + 6, colY + 6, 0xFF8FA4C4, false);
        drawScrollbar(g, sx + sw - 4, colY, listH, shownStates.size(), visible, stateScroll);
    }
    private void drawScrollbar(GuiGraphics g, int x, int y, int h, int total, int visible, int scroll) {
        if (total <= visible) return;
        int barH = Math.max(14, h * visible / total);
        int pos = (int) ((long) (h - barH) * scroll / Math.max(1, total - visible));
        g.fill(x, y, x + 2, y + h, 0xFF15243E);
        g.fill(x, y + pos, x + 2, y + pos + barH, 0xFF4A6A9C);
    }

    private int mouseGuiX = 0, mouseGuiY = 0;
    @Override public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        this.mouseGuiX = mouseX; this.mouseGuiY = mouseY;
        this.renderBackground(g);
        super.render(g, mouseX, mouseY, partialTick);
    }
    private double mouseX() { return mouseGuiX; }
    private double mouseY() { return mouseGuiY; }
    private static boolean inRect(double mx, double my, int x, int y, int w, int h) { return mx >= x && mx < x + w && my >= y && my < y + h; }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (super.mouseClicked(mx, my, button)) return true;
        if (button == 0 && inRect(mx, my, cx, colY, cw, listH)) {
            int row = (int) ((my - colY) / 18) + countryScroll;
            if (row >= 0 && row < shownCountries.size()) pickCountry(shownCountries.get(row));
            return true;
        }
        if (button == 0 && inRect(mx, my, sx, colY, sw, listH)) {
            int row = (int) ((my - colY) / 18) + stateScroll;
            if (row >= 0 && row < shownStates.size()) pickState(shownStates.get(row));
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double delta) {
        int visible = Math.max(1, listH / 18);
        if (inRect(mx, my, cx, colY, cw, listH)) {
            countryScroll = (int) Math.max(0, Math.min(Math.max(0, shownCountries.size() - visible), countryScroll - Math.signum(delta) * 3));
            return true;
        }
        if (inRect(mx, my, sx, colY, sw, listH) && selectedCountry != null) {
            stateScroll = (int) Math.max(0, Math.min(Math.max(0, shownStates.size() - visible), stateScroll - Math.signum(delta) * 3));
            return true;
        }
        return super.mouseScrolled(mx, my, delta);
    }
}
