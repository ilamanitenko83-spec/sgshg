package visuals;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

public class MenuScreen extends Screen {
    private static final String[] TABS = {"Visuals", "HUD", "Utility", "World", "Troll", "Theme"};
    private static final String[] DOCK = {"Waypoints", "Edit HUD"};
    // размеры в собственных координатах меню, целиком оно масштабируется под окно
    private static final int W = 470, H = 290, SIDE = 104, HEAD = 40, ROW = 42, CARD = 170, CX = SIDE + 10, SW = 250;
    private static final int TEXT = 0xFFF3EFF5, MUTED = 0xFF8D8594, DIM = 0xFF5E5766, TILE = 0xFF1B1621;

    private static String tab = "Visuals";
    private Module selected, shown;
    private Module.Setting dragging, dropdown;
    private boolean binding, searching;
    private String search = "";
    private float open, page = 1, settingsAnim, drop, markerY = -1, scroll, scrollTo, setScroll, setScrollTo, searchAnim;
    private int settingsHeight;
    private final float[] tabHover = new float[TABS.length], dockHover = new float[DOCK.length];

    MenuScreen() { super(Component.literal("Swino-Visuals")); }

    private float fit() { return Math.min(1.15f, Math.min((width - 16f) / W, (height - 16f) / H)); }
    private float scale() { return fit() * (0.92f + 0.08f * open); }
    private float ox() { return (width - W * scale()) / 2; }
    private float oy() { return (height - H * scale()) / 2 + (1 - open) * 14; }
    private double lx(double mx) { return (mx - ox()) / scale(); }
    private double ly(double my) { return (my - oy()) / scale(); }
    private static boolean in(double mx, double my, double x, double y, double w, double h) { return mx >= x && mx < x + w && my >= y && my < y + h; }

    private void clip(GuiGraphics g, float x, float y, float w, float h) {
        g.flush();
        float k = scale();
        g.enableScissor((int) (ox() + x * k), (int) (oy() + y * k), (int) Math.ceil(ox() + (x + w) * k), (int) Math.ceil(oy() + (y + h) * k));
    }

    private void unclip(GuiGraphics g) { g.flush(); g.disableScissor(); }

    private List<Module> modules() {
        List<Module> list = new ArrayList<>();
        String q = search.trim().toLowerCase(Locale.ROOT);
        for (Module m : Visuals.MODULES.values()) {
            if (m.category.equals("Theme")) continue;
            // поиск идёт сразу по всем вкладкам
            if (q.isEmpty() ? m.category.equals(tab) : (m.name + " " + m.description).toLowerCase(Locale.ROOT).contains(q)) list.add(m);
        }
        return list;
    }

    private boolean themePage() { return tab.equals("Theme") && search.isEmpty(); }

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float delta) {
        int a = (int) (0x70 * open) << 24, b = (int) (0xA8 * open) << 24;
        Draw.rect(g, 0, 0, width, height, a, b, b, a);
    }

    @Override
    public void render(GuiGraphics g, int rawX, int rawY, float delta) {
        open = Draw.ease(open, 1, 13);
        page = Draw.ease(page, 1, 8);
        settingsAnim = Draw.ease(settingsAnim, selected == null ? 0 : 1, 13);
        drop = Draw.ease(drop, 1, 16);
        scroll = Draw.ease(scroll, scrollTo, 16);
        setScroll = Draw.ease(setScroll, setScrollTo, 16);
        searchAnim = Draw.ease(searchAnim, searching || !search.isEmpty() ? 1 : 0, 14);
        super.render(g, rawX, rawY, delta);
        double mx = lx(rawX), my = ly(rawY);
        int a = Theme.a(), b = Theme.b();

        g.pose().pushPose();
        g.pose().translate(ox(), oy(), 0);
        g.pose().scale(scale(), scale(), 1);

        Draw.glow(g, 0, 0, W, H, 14, 30, 0x80000000, 0x70000000);
        Draw.glow(g, 0, 0, W, H, 14, 16, Draw.alpha(a, 0.22f * open), Draw.alpha(b, 0.22f * open));
        Draw.round(g, 0, 0, W, H, 14, 0xF6151119, 0xF60E0B11, 0xF60E0B11, 0xF6151119);
        Draw.border(g, 0, 0, W, H, 14, 0.6f, Draw.alpha(a, 0.55f), Draw.alpha(b, 0.35f));

        sidebar(g, mx, my, a, b);
        header(g, mx, my, a, b);

        clip(g, SIDE, HEAD, W - SIDE - 2, H - HEAD - 3);
        float slide = settingsAnim * (W - SIDE);
        if (settingsAnim < 0.99f) {
            g.pose().pushPose();
            g.pose().translate(-slide * 0.35f, 0, 0);
            float seen = 1 - settingsAnim;
            if (themePage()) themes(g, mx, my, seen); else cards(g, mx, my, a, b, seen);
            g.pose().popPose();
        }
        if (shown != null && settingsAnim > 0.01f) {
            g.pose().pushPose();
            g.pose().translate(W - SIDE - slide, 0, 200); // выше иконок предметов
            Draw.rect(g, SIDE, HEAD, W - SIDE - 2, H - HEAD - 12, 0xFF120E16, 0xFF0F0C13, 0xFF0F0C13, 0xFF120E16);
            settings(g, mx, my, a, b);
            g.pose().popPose();
        }
        unclip(g);
        g.pose().popPose();
        g.flush();
    }

    private void sidebar(GuiGraphics g, double mx, double my, int a, int b) {
        Draw.text(g, "§lSWINO", 16, 14, 1.25f, 0xFF000000 | a, false);
        Draw.text(g, "visuals 5.5", 16, 28, 0.75f, MUTED, false);

        int index = java.util.Arrays.asList(TABS).indexOf(tab);
        float want = 50 + index * 24;
        markerY = markerY < 0 ? want : Draw.ease(markerY, want, 16);
        float dim = search.isEmpty() ? 1 : 0.35f;
        Draw.glow(g, 10, markerY, SIDE - 18, 20, 7, 6, Draw.alpha(a, 0.3f * dim), Draw.alpha(b, 0.3f * dim));
        Draw.roundH(g, 10, markerY, SIDE - 18, 20, 7, Draw.alpha(a, 0.95f * dim), Draw.alpha(Draw.mix(a, b, 0.7f), 0.95f * dim));
        for (int i = 0; i < TABS.length; i++) {
            float y = 50 + i * 24;
            tabHover[i] = Draw.ease(tabHover[i], in(mx, my, 10, y, SIDE - 18, 20) ? 1 : 0, 14);
            float near = Draw.clamp(1 - Math.abs(markerY - y) / 24) * dim;
            Draw.text(g, TABS[i], 19 + tabHover[i] * 2, y + 6, Draw.mix(Draw.mix(MUTED, TEXT, tabHover[i]), ink(a), near));
        }
        for (int i = 0; i < DOCK.length; i++) {
            float y = H - 54 + i * 22;
            dockHover[i] = Draw.ease(dockHover[i], in(mx, my, 10, y, SIDE - 18, 18) ? 1 : 0, 14);
            Draw.round(g, 10, y, SIDE - 18, 18, 6, Draw.mix(TILE, 0xFF332A3C, dockHover[i]));
            Draw.text(g, DOCK[i], 10 + (SIDE - 18 - Draw.width(DOCK[i]) * 0.9f) / 2, y + 5.5f, 0.9f, Draw.mix(0xFFB9B1C0, TEXT, dockHover[i]), false);
        }
        Draw.rect(g, SIDE - 0.5f, 12, 0.5f, H - 24, 0x18FFFFFF, 0x18FFFFFF, 0x18FFFFFF, 0x18FFFFFF);
    }

    /** на светлой теме белый текст не виден, поэтому цвет подбирается по яркости */
    static int ink(int rgb) {
        return (rgb >> 16 & 255) * 0.3f + (rgb >> 8 & 255) * 0.59f + (rgb & 255) * 0.11f > 165 ? 0xFF17121C : 0xFFFFFFFF;
    }

    private void header(GuiGraphics g, double mx, double my, int a, int b) {
        String title = selected != null ? selected.name : search.isEmpty() ? tab : "Поиск";
        if (selected != null) {
            boolean hover = in(mx, my, CX, 11, 18, 18);
            Draw.round(g, CX, 11, 18, 18, 6, hover ? 0xFF332A3C : TILE);
            Draw.line(g, CX + 10.5f, 16.5f, CX + 7, 20, 1.2f, TEXT, TEXT);
            Draw.line(g, CX + 7, 20, CX + 10.5f, 23.5f, 1.2f, TEXT, TEXT);
        }
        float tx = selected != null ? CX + 26 : CX + 2;
        Draw.text(g, title, tx, 15, 1.2f, TEXT, false);
        if (selected == null && !themePage()) {
            int on = 0;
            List<Module> list = modules();
            for (Module m : list) if (m.enabled) on++;
            Draw.text(g, on + " / " + list.size(), tx + Draw.width(title) * 1.2f + 8, 17.5f, 0.85f, MUTED, false);
        }
        float sw = 86 + searchAnim * 34, sx = W - 12 - sw;
        Draw.round(g, sx, 11, sw, 18, 7, TILE);
        Draw.border(g, sx, 11, sw, 18, 7, 0.6f, Draw.mix(0x18FFFFFF, Draw.alpha(a, 0.9f), searchAnim), Draw.mix(0x18FFFFFF, Draw.alpha(b, 0.9f), searchAnim));
        Draw.arc(g, sx + 10, 19.5f, 3, 1, 0, 1, MUTED, MUTED);
        Draw.line(g, sx + 12.2f, 21.7f, sx + 14.5f, 24, 1.1f, MUTED, MUTED);
        boolean blink = searching && System.currentTimeMillis() / 500 % 2 == 0;
        String visible = search;
        while (Draw.width(visible) * 0.9f > sw - 30) visible = visible.substring(1);
        if (search.isEmpty() && !searching) Draw.text(g, "Поиск", sx + 19, 16.5f, 0.9f, DIM, false);
        else Draw.text(g, visible + (blink ? "|" : ""), sx + 19, 16.5f, 0.9f, TEXT, false);
    }

    private void cards(GuiGraphics g, double mx, double my, int a, int b, float seen) {
        List<Module> list = modules();
        if (list.isEmpty()) {
            Draw.text(g, "Ничего не нашлось", CX + 2, HEAD + 14, Draw.fade(MUTED, seen));
            return;
        }
        for (int i = 0; i < list.size(); i++) {
            Module m = list.get(i);
            float appear = Draw.clamp(page * 2.4f - Math.min(i, 14) * 0.09f);
            float x = CX + i % 2 * (CARD + 6), y = HEAD + 4 + i / 2 * ROW - scroll + (1 - appear) * 16, h = ROW - 6;
            if (y > H || y + h < HEAD) continue;
            boolean hover = selected == null && my > HEAD && in(mx, my, x, y, CARD, h);
            m.hoverAnim = Draw.ease(m.hoverAnim, hover ? 1 : 0, 13);
            m.toggleAnim = Draw.ease(m.toggleAnim, m.enabled ? 1 : 0, 13);
            float t = m.toggleAnim, vis = appear * seen;
            int base = Draw.mix(0xFF19141E, 0xFF231C2A, m.hoverAnim);
            // включённая карточка подсвечена темой со стороны иконки
            Draw.roundH(g, x, y, CARD, h, 9, Draw.fade(Draw.mix(base, 0xFF000000 | a, 0.24f * t), vis), Draw.fade(Draw.mix(base, 0xFF000000 | b, 0.06f * t), vis));
            Draw.border(g, x, y, CARD, h, 9, 0.6f, Draw.fade(Draw.mix(0x12FFFFFF, Draw.alpha(a, 0.75f), t), vis), Draw.fade(Draw.mix(0x12FFFFFF, Draw.alpha(b, 0.3f), t), vis));
            Draw.round(g, x + 6, y + 6, 24, 24, 7, Draw.fade(Draw.mix(0xFF0F0C13, Draw.mix(0xFF0F0C13, 0xFF000000 | a, 0.35f), t), vis));
            if (vis > 0.5f && y > HEAD - ROW) {
                g.pose().pushPose();
                g.pose().translate(x + 18, y + 18, 0);
                float k = 0.95f + 0.12f * m.hoverAnim;
                g.pose().scale(k, k, 1);
                g.renderItem(m.stack(), -8, -8);
                g.pose().popPose();
            }
            Draw.text(g, m.name, x + 37, y + 8, Draw.fade(Draw.mix(0xFFA9A1B0, TEXT, t), vis));
            String about = trim(m.description, (int) ((CARD - 37 - 36) / 0.7f));
            Draw.text(g, about, x + 37, y + 21, 0.7f, Draw.fade(MUTED, vis), false);
            toggle(g, x + CARD - 29, y + 7, t, a, b, vis);
            boolean dots = hover && in(mx, my, x + CARD - 31, y + 20, 26, 14);
            for (int d = 0; d < 3; d++) Draw.disc(g, x + CARD - 23 + d * 5, y + 27, 1.1f, Draw.fade(dots ? TEXT : DIM, vis));
        }
        int rows = (list.size() + 1) / 2 * ROW, view = H - HEAD - 8;
        if (rows > view) bar(g, scroll / (rows - view), (float) view / rows, seen);
    }

    private void bar(GuiGraphics g, float at, float size, float seen) {
        float h = (H - HEAD - 18) * size, y = HEAD + 5 + (H - HEAD - 18 - h) * Draw.clamp(at);
        Draw.round(g, W - 6.5f, y, 2.5f, h, 1.2f, Draw.fade(0x40FFFFFF, seen));
    }

    private String trim(String s, int w) {
        if (Draw.width(s) <= w) return s;
        return Draw.cut(s, w - Draw.width("...")).trim() + "...";
    }

    private void toggle(GuiGraphics g, float x, float y, float t, int a, int b, float vis) {
        Draw.glow(g, x, y, 22, 11, 5.5f, 4, Draw.alpha(a, 0.35f * t * vis), Draw.alpha(b, 0.35f * t * vis));
        Draw.roundH(g, x, y, 22, 11, 5.5f, Draw.fade(Draw.mix(0xFF2E2736, 0xFF000000 | a, t), vis), Draw.fade(Draw.mix(0xFF2E2736, 0xFF000000 | b, t), vis));
        // при движении кружок слегка вытягивается
        float stretch = (float) Math.sin(t * Math.PI) * 2.5f;
        Draw.round(g, x + 1.5f + t * 11 - stretch / 2, y + 1.5f, 8 + stretch, 8, 4, Draw.fade(Draw.mix(0xFF8D8594, 0xFFFFFFFF, t), vis));
    }

    // ---------- вкладка Theme ----------

    private static float presetX(int i) { return CX + i % 5 * 69.5f; }
    private static float presetY(int i) { return HEAD + 6 + i / 5 * 46; }

    private void themes(GuiGraphics g, double mx, double my, float seen) {
        Module m = Visuals.m("Theme");
        for (int i = 0; i < Theme.NAMES.length; i++) {
            float x = presetX(i), y = presetY(i);
            boolean active = (int) m.get("Preset") == i, hover = in(mx, my, x, y, 65, 41);
            int l = Theme.color(i, 0), r = Theme.color(i, 1);
            if (active) Draw.glow(g, x, y, 65, 41, 9, 8, Draw.alpha(l, 0.45f * seen), Draw.alpha(r, 0.45f * seen));
            Draw.round(g, x, y, 65, 41, 9, Draw.fade(hover ? 0xFF2A2232 : TILE, seen));
            Draw.roundH(g, x + 5, y + 5, 55, 18, 5, Draw.alpha(l, seen), Draw.alpha(r, seen));
            Draw.text(g, Theme.NAMES[i], x + (65 - Draw.width(Theme.NAMES[i]) * 0.8f) / 2, y + 28.5f, 0.8f, Draw.fade(active ? TEXT : MUTED, seen), false);
            if (active) Draw.border(g, x, y, 65, 41, 9, 1, Draw.alpha(l, seen), Draw.alpha(r, seen));
        }
        float row = HEAD + 104;
        for (int i = 1; i < 7; i++, row += 23) slider(g, m.settings.get(i), CX, row, SW, seen);
        // живой пример плашки
        g.pose().pushPose();
        g.pose().translate(CX + SW + 16, HEAD + 112, 0);
        Draw.panel(g, 0, 0, 78, 40, Theme.at(0), Theme.at(0.35));
        Draw.text(g, "HUD", 9, 8, Draw.alpha(Theme.at(0.1), seen));
        Draw.text(g, "preview", 9, 21, Draw.fade(TEXT, seen));
        g.pose().popPose();
        // выбор шрифта
        Draw.text(g, "Шрифт", CX + SW + 16, HEAD + 166, Draw.fade(0xFFD9D2DF, seen));
        for (int i = 0; i < 2; i++) {
            float fx = CX + SW + 16, fy = HEAD + 178 + i * 22;
            boolean active = (int) m.get("Font") == i, hover = in(mx, my, fx, fy, 78, 19);
            if (active) Draw.roundH(g, fx, fy, 78, 19, 6, Draw.alpha(Theme.a(), seen), Draw.alpha(Theme.b(), seen));
            else Draw.round(g, fx, fy, 78, 19, 6, Draw.fade(hover ? 0xFF2A2232 : TILE, seen));
            String name = m.settings.get(7).options[i];
            Draw.text(g, name, fx + (78 - Draw.width(name)) / 2f, fy + 6, Draw.fade(active ? ink(Theme.a()) : 0xFFC9C1CF, seen));
        }
    }

    // ---------- настройки функции ----------

    private void slider(GuiGraphics g, Module.Setting s, float x, float y, float w, float vis) {
        int a = Theme.a(), b = Theme.b();
        s.slide = Draw.ease(s.slide, s.part(), 20);
        String value = s.text();
        Draw.text(g, s.name, x, y, Draw.fade(0xFFD9D2DF, vis));
        Draw.text(g, value, x + w - Draw.width(value), y, Draw.fade(0xFF000000 | Draw.mix(a, 0xFFFFFF, 0.25f), vis));
        Draw.round(g, x, y + 13, w, 4, 2, Draw.fade(0xFF2A2331, vis));
        float filled = Math.max(4, s.slide * w);
        Draw.roundH(g, x, y + 13, filled, 4, 2, Draw.alpha(a, vis), Draw.alpha(Draw.mix(a, b, s.slide), vis));
        float r = s == dragging ? 5.5f : 4.5f;
        Draw.glow(g, x + s.slide * w - r, y + 15 - r, r * 2, r * 2, r, 5, Draw.alpha(b, 0.4f * vis), Draw.alpha(b, 0.4f * vis));
        Draw.disc(g, x + s.slide * w, y + 15, r, Draw.fade(0xFFFFFFFF, vis));
    }

    private void settings(GuiGraphics g, double mx, double my, int a, int b) {
        float x = CX + 2, row = HEAD + 6 - setScroll, w = W - CX - 18;
        boolean live = selected != null;
        Draw.text(g, shown.description, x, row, 0.9f, MUTED, false);
        row += 16;
        for (Module.Setting s : shown.settings) {
            if (s.options == null) {
                slider(g, s, x, row, w, 1);
                row += 27;
            } else if (s.isColor()) {
                Draw.text(g, s.name, x, row, 0xFFD9D2DF);
                Draw.text(g, s.text(), x + w - Draw.width(s.text()), row, 0xFF000000 | Draw.mix(a, 0xFFFFFF, 0.25f));
                for (int i = 0; i < s.options.length; i++) {
                    float cx = x + 9 + i * 25, cy = row + 21;
                    boolean active = i == (int) s.value, hover = live && in(mx, my, cx - 11, cy - 10, 22, 20);
                    float r = active ? 7 : hover ? 7.5f : 6.5f;
                    if (s.options[i].equals("Vanilla")) {
                        Draw.disc(g, cx, cy, r, 0xFF2A2331);
                        Draw.line(g, cx - 3, cy + 3, cx + 3, cy - 3, 1.2f, MUTED, MUTED);
                    } else {
                        int l = Visuals.gradient(s.options[i], 0), e = Visuals.gradient(s.options[i], 0.5);
                        Draw.roundH(g, cx - r, cy - r, r * 2, r * 2, r, 0xFF000000 | l, 0xFF000000 | e);
                    }
                    if (active) Draw.arc(g, cx, cy, 10, 1.2f, 0, 1, 0xFFFFFFFF, 0xFFFFFFFF);
                }
                row += 38;
            } else {
                boolean hover = live && in(mx, my, x, row, w, 20);
                Draw.round(g, x, row, w, 20, 7, hover || s == dropdown ? 0xFF2A2232 : TILE);
                Draw.text(g, s.name, x + 9, row + 6, 0xFFD9D2DF);
                Draw.text(g, s.text(), x + w - Draw.width(s.text()) - 20, row + 6, 0xFF000000 | Draw.mix(a, 0xFFFFFF, 0.25f));
                float turn = s == dropdown ? drop : 0, ay = row + 9 + turn * 3, d = 3 - turn * 6;
                Draw.line(g, x + w - 14, ay, x + w - 11, ay + d, 1.1f, MUTED, MUTED);
                Draw.line(g, x + w - 11, ay + d, x + w - 8, ay, 1.1f, MUTED, MUTED);
                row += 24;
                if (s == dropdown) for (int i = 0; i < s.options.length; i++) {
                    // варианты лежат плитками по три в ряд
                    float ow = (w - 8) / 3, bx = x + i % 3 * (ow + 4), by = row + i / 3 * 20, vis = Draw.clamp(drop * 1.6f - i * 0.05f);
                    boolean active = i == (int) s.value;
                    if (active) Draw.roundH(g, bx, by, ow, 17, 6, Draw.alpha(a, vis), Draw.alpha(Draw.mix(a, b, 0.7f), vis));
                    else Draw.round(g, bx, by, ow, 17, 6, Draw.fade(in(mx, my, bx, by, ow, 17) ? 0xFF332A3C : 0xFF17121C, vis));
                    Draw.text(g, s.options[i], bx + (ow - Draw.width(s.options[i])) / 2f, by + 5, Draw.fade(active ? ink(a) : 0xFFC9C1CF, vis));
                }
                if (s == dropdown) row += (s.options.length + 2) / 3 * 20 + 4;
            }
        }
        float half = (w - 6) / 2;
        Draw.round(g, x, row, half, 20, 7, binding ? Draw.mix(TILE, 0xFF000000 | a, 0.4f) : live && in(mx, my, x, row, half, 20) ? 0xFF2A2232 : TILE);
        Draw.text(g, binding ? "Нажми клавишу..." : "Кнопка: " + (shown.key < 0 ? "нет" : keyName(shown.key)), x + 9, row + 6, TEXT);
        Draw.round(g, x + half + 6, row, half, 20, 7, live && in(mx, my, x + half + 6, row, half, 20) ? 0xFF2A2232 : TILE);
        Draw.text(g, "Сбросить настройки", x + half + 15, row + 6, MUTED);
        row += 28;
        settingsHeight = (int) (row + setScroll - HEAD);
        int view = H - HEAD - 6;
        if (settingsHeight > view) bar(g, setScroll / (settingsHeight - view), (float) view / settingsHeight, 1);
    }

    private static String keyName(int key) {
        return InputConstants.Type.KEYSYM.getOrCreate(key).getDisplayName().getString();
    }

    private void toggle(Module m) {
        m.enabled = !m.enabled;
        if (m.name.equals("ToggleSprint") && !m.enabled) minecraft.options.keySprint.setDown(false);
        Hud.notify(m);
    }

    private void back() { selected = null; dropdown = null; binding = false; }

    // ---------- ввод ----------

    @Override
    public boolean mouseClicked(double rawX, double rawY, int button) {
        double mx = lx(rawX), my = ly(rawY);
        searching = in(mx, my, W - 132, 11, 120, 18);
        if (searching) { if (selected != null) back(); return true; }
        if (in(mx, my, 10, H - 54, SIDE - 18, 18)) { minecraft.setScreen(new Waypoints.ListScreen()); return true; }
        if (in(mx, my, 10, H - 32, SIDE - 18, 18)) { minecraft.setScreen(new ChatScreen("")); return true; }
        for (int i = 0; i < TABS.length; i++)
            if (in(mx, my, 10, 50 + i * 24, SIDE - 18, 20)) {
                tab = TABS[i]; search = ""; page = 0; scroll = scrollTo = 0; back();
                return true;
            }
        if (selected != null && (button == 1 || in(mx, my, CX, 11, 18, 18))) { back(); return true; }
        if (!in(mx, my, SIDE, HEAD, W - SIDE, H - HEAD)) return false;
        if (selected != null) return settingsClick(mx, my);
        if (themePage()) {
            Module m = Visuals.m("Theme");
            for (int i = 0; i < Theme.NAMES.length; i++)
                if (in(mx, my, presetX(i), presetY(i), 65, 41)) { m.settings.get(0).value = i; return true; }
            for (int i = 0; i < 2; i++)
                if (in(mx, my, CX + SW + 16, HEAD + 178 + i * 22, 78, 19)) { m.settings.get(7).value = i; Draw.fontChanged(); return true; }
            for (int i = 1; i < 7; i++)
                if (in(mx, my, CX - 5, HEAD + 104 + (i - 1) * 23 + 5, SW + 10, 17)) return grab(m.settings.get(i), mx);
            return false;
        }
        List<Module> list = modules();
        for (int i = 0; i < list.size(); i++) {
            Module m = list.get(i);
            float x = CX + i % 2 * (CARD + 6), y = HEAD + 4 + i / 2 * ROW - scroll;
            if (!in(mx, my, x, y, CARD, ROW - 6)) continue;
            if (button == 1 || in(mx, my, x + CARD - 31, y + 20, 31, 16)) {
                selected = shown = m; dropdown = null; binding = false; setScroll = setScrollTo = 0;
                for (Module.Setting s : m.settings) s.slide = 0; // ползунки заполняются при открытии
            } else toggle(m);
            return true;
        }
        return false;
    }

    private float sliderX = CX, sliderW = SW;

    private boolean grab(Module.Setting s, double mx) {
        dragging = s;
        sliderX = selected == null ? CX : CX + 2;
        sliderW = selected == null ? SW : W - CX - 18;
        s.drag((float) (mx - sliderX) / sliderW);
        return true;
    }

    private boolean settingsClick(double mx, double my) {
        float x = CX + 2, row = HEAD + 22 - setScroll, w = W - CX - 18;
        for (Module.Setting s : selected.settings) {
            if (s.options == null) {
                if (in(mx, my, x - 5, row + 7, w + 10, 17)) return grab(s, mx);
                row += 27;
            } else if (s.isColor()) {
                for (int i = 0; i < s.options.length; i++)
                    if (in(mx, my, x + 9 + i * 25 - 12, row + 11, 25, 20)) { s.value = i; return true; }
                row += 38;
            } else {
                if (in(mx, my, x, row, w, 20)) { dropdown = dropdown == s ? null : s; drop = 0; return true; }
                row += 24;
                if (s != dropdown) continue;
                float ow = (w - 8) / 3;
                for (int i = 0; i < s.options.length; i++)
                    if (in(mx, my, x + i % 3 * (ow + 4), row + i / 3 * 20, ow, 17)) { s.value = i; return true; }
                row += (s.options.length + 2) / 3 * 20 + 4;
            }
        }
        float half = (w - 6) / 2;
        if (in(mx, my, x, row, half, 20)) { binding = true; return true; }
        if (in(mx, my, x + half + 6, row, half, 20)) { for (Module.Setting s : selected.settings) s.value = s.initial; return true; }
        return false;
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (dragging == null) return false;
        dragging.drag((float) (lx(mx) - sliderX) / sliderW);
        return true;
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        dragging = null;
        return true;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double h, double v) {
        if (selected != null) setScrollTo = Math.max(0, Math.min(Math.max(0, settingsHeight - (H - HEAD - 6)), setScrollTo - (float) v * 30));
        else if (!themePage()) scrollTo = Math.max(0, Math.min(Math.max(0, (modules().size() + 1) / 2 * ROW - (H - HEAD - 8)), scrollTo - (float) v * ROW));
        return true;
    }

    @Override
    public boolean charTyped(char c, int mods) {
        if (!searching || binding || c < 32 || search.length() >= 24) return false;
        search += c;
        page = scroll = scrollTo = 0;
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (binding && selected != null) {
            selected.key = key == GLFW.GLFW_KEY_ESCAPE || key == GLFW.GLFW_KEY_DELETE ? -1 : key;
            selected.keyWasDown = true;
            binding = false;
            return true;
        }
        if (searching && key == GLFW.GLFW_KEY_BACKSPACE) {
            if (!search.isEmpty()) search = search.substring(0, search.length() - 1);
            scrollTo = 0;
            return true;
        }
        if (key == GLFW.GLFW_KEY_ESCAPE) {
            if (selected != null) { back(); return true; }
            if (searching || !search.isEmpty()) { search = ""; searching = false; scrollTo = 0; return true; }
        }
        if (key == GLFW.GLFW_KEY_F && (mods & GLFW.GLFW_MOD_CONTROL) != 0) { back(); searching = true; return true; }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public void removed() { Visuals.save(); }

    @Override
    public boolean isPauseScreen() { return false; }
}
