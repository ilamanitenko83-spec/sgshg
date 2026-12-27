package visuals;

import java.util.ArrayList;
import java.util.List;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
import net.minecraft.client.gui.screens.GenericMessageScreen;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.ShareToLanScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.achievement.StatsScreen;
import net.minecraft.client.gui.screens.advancements.AdvancementsScreen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.gui.screens.multiplayer.SafetyScreen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import org.lwjgl.glfw.GLFW;

/** экран входа и меню паузы */
public class Screens {
    private static final int WHITE = 0xFFF3EFF5, MUTED = 0xFF9A92A2;
    /** игрок попросил обычный экран: один раз пропускаем подмену */
    private static boolean plain;

    /** сюда попадает каждый экран перед открытием */
    public static Screen swap(Screen screen) {
        if (!(screen instanceof TitleScreen) && !(screen instanceof PauseScreen)) return screen;
        if (plain) { plain = false; return screen; }
        if (screen instanceof TitleScreen) return Visuals.on("MainMenu") ? new Main() : screen;
        // F3 + Esc ставит паузу вообще без меню, это не трогаем
        return Visuals.on("PauseMenu") && !Visuals.keyDown(GLFW.GLFW_KEY_F3) ? new Pause() : screen;
    }

    /** из игры при выходе на экран входа он создаётся в обход подмены, поэтому проверяем ещё и здесь */
    static void tick(Minecraft mc) {
        if (mc.screen == null || mc.screen.getClass() != TitleScreen.class) { if (!(mc.screen instanceof TitleScreen)) keepPlain = false; return; }
        if (Visuals.on("MainMenu") && !keepPlain) mc.setScreen(new Main());
    }
    private static boolean keepPlain;

    private static class Item {
        final String text; final Runnable run; final boolean main; float hover;
        Item(String text, boolean main, Runnable run) { this.text = text; this.main = main; this.run = run; }
    }

    private abstract static class Base extends Screen {
        final List<Item> items = new ArrayList<>();
        float open;
        int focus = -1;
        Base(String title) { super(Component.literal(title)); }

        void add(String text, boolean main, Runnable run) { items.add(new Item(text, main, run)); }

        // окно может быть маленьким: всё меню ужимается целиком
        float k() { return Math.min(1, Math.min(height / 250f, width / 400f)); }
        abstract float left();
        abstract float top();
        static final int W = 156, H = 24, STEP = 28;

        boolean over(double mx, double my, int i) {
            double x = mx / k(), y = my / k();
            return x >= left() && x < left() + W && y >= top() + i * STEP && y < top() + i * STEP + H;
        }

        void buttons(GuiGraphics g, int mx, int my) {
            int a = Theme.at(0), b = Theme.at(0.35);
            for (int i = 0; i < items.size(); i++) {
                Item it = items.get(i);
                float in = Draw.back(Draw.clamp(open * 2.2f - i * 0.13f));
                it.hover = Draw.ease(it.hover, over(mx, my, i) || focus == i ? 1 : 0, 15);
                float x = left() + (1 - in) * -46 + it.hover * 4, y = top() + i * STEP, seen = Draw.clamp(in);
                float lit = it.main ? 1 : it.hover;
                Draw.glow(g, x, y, W, H, 8, 10, Draw.alpha(a, (it.main ? 0.22f + 0.25f * it.hover : 0.35f * it.hover) * seen), Draw.alpha(b, (it.main ? 0.22f + 0.25f * it.hover : 0.35f * it.hover) * seen));
                Draw.roundH(g, x, y, W, H, 8, Draw.fade(Draw.mix(0xB0120F17, 0xFF000000 | a, lit * (it.main ? 0.9f : 0.45f)), seen), Draw.fade(Draw.mix(0x80120F17, 0xFF000000 | b, lit * (it.main ? 0.9f : 0.3f)), seen));
                Draw.border(g, x, y, W, H, 8, 0.6f, Draw.alpha(a, (0.3f + 0.7f * lit) * seen), Draw.alpha(b, (0.12f + 0.6f * lit) * seen));
                Draw.text(g, it.text, x + 12, y + 8, Draw.fade(it.main ? ink(a) : Draw.mix(0xFFD6CFDC, WHITE, it.hover), seen));
                // стрелка выезжает при наведении
                float ax = x + W - 17 + it.hover * 3;
                int c = Draw.fade(it.main ? ink(a) : WHITE, it.hover * seen);
                Draw.line(g, ax, y + 8.5f, ax + 3.5f, y + 12, 1.3f, c, c);
                Draw.line(g, ax + 3.5f, y + 12, ax, y + 15.5f, 1.3f, c, c);
            }
        }

        static int ink(int rgb) { return MenuScreen.ink(rgb); }

        @Override
        public boolean mouseClicked(double mx, double my, int button) {
            if (button == 0) for (int i = 0; i < items.size(); i++) if (over(mx, my, i)) { press(i); return true; }
            return super.mouseClicked(mx, my, button);
        }

        private void press(int i) {
            minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), 1f, 0.25f));
            items.get(i).run.run();
        }

        @Override
        public boolean keyPressed(int key, int scan, int mods) {
            // стрелки, Tab и Enter работают, как в обычном меню
            if (key == GLFW.GLFW_KEY_DOWN || key == GLFW.GLFW_KEY_TAB) { focus = (focus + 1) % items.size(); return true; }
            if (key == GLFW.GLFW_KEY_UP) { focus = focus <= 0 ? items.size() - 1 : focus - 1; return true; }
            if (key == GLFW.GLFW_KEY_ENTER && focus >= 0) { press(focus); return true; }
            return super.keyPressed(key, scan, mods);
        }

        @Override
        public void renderBackground(GuiGraphics g, int mx, int my, float delta) { }
    }

    // ---------- экран входа ----------

    static class Main extends Base {
        Main() { super("Swino-Visuals"); }

        @Override
        protected void init() {
            items.clear();
            add("Одиночная игра", true, () -> minecraft.setScreen(new SelectWorldScreen(this)));
            if (minecraft.allowsMultiplayer())
                add("Сетевая игра", false, () -> minecraft.setScreen(minecraft.options.skipMultiplayerWarning ? new JoinMultiplayerScreen(this) : new SafetyScreen(this)));
            add("Настройки", false, () -> minecraft.setScreen(new OptionsScreen(this, minecraft.options)));
            add("Обычное меню", false, () -> { plain = keepPlain = true; minecraft.setScreen(new TitleScreen()); });
            add("Выйти", false, () -> minecraft.stop());
        }

        @Override float left() { return Math.max(24, width / k() * 0.075f); }
        @Override float top() { return height / k() / 2 - 32; }

        @Override
        public void render(GuiGraphics g, int mx, int my, float delta) {
            if (minecraft.level == null) Draw.frame(); // без мира время кадра больше никто не считает
            open = Math.min(1, open + Draw.dt * 1.1f);
            float px = (float) mx / width * 2 - 1, py = (float) my / height * 2 - 1;
            g.flush();
            Draw.rect(g, 0, 0, width, height, 0xFF0B0A14, 0xFF241A33, 0xFF241A33, 0xFF0B0A14);
            g.flush();
            Sky.backdrop(width, height, px, py);
            hills(g, px);
            Draw.vignette(g, width, height, 0.55f, 0);
            Draw.rect(g, 0, 0, width * 0.5f, height, 0x8007060C, 0x8007060C, 0x0007060C, 0x0007060C);

            g.pose().pushPose();
            g.pose().scale(k(), k(), 1);
            float x = left(), y = top(), in = Draw.clamp(open * 2);
            int a = Theme.at(0), b = Theme.at(0.35);
            logo(g, "SWINO", x - 1, y - 58 - (1 - in) * 12, 4.4f, in);
            Draw.text(g, "visuals 5.5", x + 1, y - 17, 1, Draw.fade(MUTED, in), false);
            Draw.roundH(g, x + 58, y - 12.5f, 98 * in, 1.2f, 0.6f, Draw.alpha(a, 0.9f * in), Draw.alpha(b, 0));
            buttons(g, mx, my);
            float right = width / k() - 12, low = height / k() - 16;
            String hello = "Привет, " + minecraft.getUser().getName();
            Draw.text(g, hello, right - Draw.width(hello), low - 12, Draw.fade(WHITE, in));
            String version = "Minecraft 1.21.1  Fabric";
            Draw.text(g, version, right - Draw.width(version) * 0.8f, low, 0.8f, Draw.fade(MUTED, in), false);
            g.pose().popPose();
            g.flush();
        }

        private static void logo(GuiGraphics g, String s, float x, float y, float size, float in) {
            // буквы по одной, чтобы градиент темы шёл по слову
            for (int i = 0; i < s.length(); i++) {
                String c = s.substring(i, i + 1);
                float w = Draw.width(c) * size, lift = (1 - Draw.back(Draw.clamp(in * 1.8f - i * 0.18f))) * 14;
                int rgb = Theme.at(i * 0.14);
                Draw.glow(g, x + w * 0.35f, y + size * 4 + lift, w * 0.3f, 1, 0.5f, 24, Draw.alpha(rgb, 0.22f * in), Draw.alpha(rgb, 0.22f * in));
                Draw.text(g, c, x, y + lift, size, Draw.alpha(Draw.mix(rgb, 0xFFFFFF, 0.18f), in), false);
                x += w;
            }
        }

        /** три ряда кубических холмов, дальние сдвигаются за мышью слабее */
        private void hills(GuiGraphics g, float mouse) {
            int tint = Theme.at(0.2);
            for (int layer = 0; layer < 3; layer++) {
                int cell = 10 + layer * 6;
                float shift = -mouse * (3 + layer * 6) - 40;
                int top = Draw.alpha(Draw.mix(0x0A0912, tint, 0.2f - layer * 0.07f), 1), low = Draw.alpha(0x060509, 1);
                for (int i = 0; i * cell + shift < width + cell; i++) {
                    double n = Math.sin(i * 0.21 + layer * 5) * 0.5 + Math.sin(i * 0.067 + layer * 2.3) * 0.9 + Math.sin(i * 0.53 + layer) * 0.18;
                    float h = Math.round((height * (0.2f - layer * 0.045f) + n * height * 0.055f) / cell * 2) * cell / 2f;
                    float x = i * cell + shift;
                    Draw.rect(g, x, height - h, cell + 0.3f, h, top, low, low, top);
                    Draw.rect(g, x, height - h, cell + 0.3f, 1, Draw.alpha(tint, 0.22f - layer * 0.05f), Draw.alpha(tint, 0), Draw.alpha(tint, 0), Draw.alpha(tint, 0.22f - layer * 0.05f));
                    // кое-где кубическая ёлка
                    if (layer > 0 && (i * 7919 + layer * 31) % 11 == 0) {
                        float s = cell / 4f, cx = x + cell / 2f, base = height - h;
                        for (int r = 0; r < 4; r++) Draw.rect(g, cx - s * (2.2f - r * 0.55f), base - s * (2 + r * 1.5f), s * (4.4f - r * 1.1f), s * 1.5f, top, top, top, top);
                        Draw.rect(g, cx - s / 3, base - s, s * 0.66f, s, low, low, low, low);
                    }
                }
            }
        }

        @Override public boolean shouldCloseOnEsc() { return false; }
        @Override public boolean isPauseScreen() { return false; }
    }

    // ---------- пауза ----------

    static class Pause extends Base {
        Pause() { super("Пауза"); }

        @Override
        protected void init() {
            items.clear();
            add("Продолжить", true, this::onClose);
            add("Swino-Visuals", false, () -> minecraft.setScreen(new MenuScreen()));
            add("Достижения", false, () -> minecraft.setScreen(new AdvancementsScreen(minecraft.player.connection.getAdvancements(), this)));
            add("Статистика", false, () -> minecraft.setScreen(new StatsScreen(this, minecraft.player.getStats())));
            add("Настройки", false, () -> minecraft.setScreen(new OptionsScreen(this, minecraft.options)));
            if (minecraft.hasSingleplayerServer() && !minecraft.getSingleplayerServer().isPublished())
                add("Открыть для сети", false, () -> minecraft.setScreen(new ShareToLanScreen(this)));
            // жалобы, ссылки сервера и кнопки других модов остаются там
            add("Обычное меню", false, () -> { plain = true; minecraft.setScreen(new PauseScreen(true)); });
            add(minecraft.isLocalServer() ? "Сохранить и выйти" : "Отключиться", false, this::leave);
        }

        private void leave() {
            boolean local = minecraft.isLocalServer();
            minecraft.level.disconnect();
            if (local) minecraft.disconnect(new GenericMessageScreen(Component.translatable("menu.savingLevel")));
            else minecraft.disconnect();
            minecraft.setScreen(local ? new TitleScreen() : new JoinMultiplayerScreen(new TitleScreen()));
        }

        @Override float k() { return Math.min(1, Math.min(height / 300f, width / 400f)); }
        @Override float left() { return 22; }
        @Override float top() { return Math.max(56, (height / k() - items.size() * STEP) / 2 + 14); }

        @Override
        public void render(GuiGraphics g, int mx, int my, float delta) {
            open = Math.min(1, open + Draw.dt * 2.4f);
            float in = 1 - (1 - open) * (1 - open) * (1 - open);
            int a = Theme.at(0), b = Theme.at(0.35);
            Draw.rect(g, 0, 0, width, height, Draw.alpha(0x07060C, 0.45f * in), Draw.alpha(0x07060C, 0.6f * in), Draw.alpha(0x07060C, 0.6f * in), Draw.alpha(0x07060C, 0.45f * in));
            Draw.vignette(g, width, height, 0.6f * in, Draw.mix(0, a, 0.12f));

            g.pose().pushPose();
            g.pose().scale(k(), k(), 1);
            float w = width / k(), h = height / k(), slide = (1 - in) * -210;
            // тёмная панель слева со светящимся краем
            Draw.rect(g, slide, 0, 200, h, 0xE80F0C13, 0xE80F0C13, 0xC0120F17, 0xC0120F17);
            Draw.rect(g, slide + 200, 0, 1, h, 0xFF000000 | a, 0xFF000000 | b, 0xFF000000 | b, 0xFF000000 | a);
            Draw.rect(g, slide + 201, 0, 26, h, Draw.alpha(a, 0.22f), Draw.alpha(b, 0.22f), Draw.alpha(b, 0), Draw.alpha(a, 0));
            Draw.text(g, "Пауза", slide + 22, top() - 34, 2.2f, Draw.alpha(Draw.mix(a, 0xFFFFFF, 0.2f), in), false);
            buttons(g, mx, my);
            card(g, w, h, in, a, b);
            g.pose().popPose();
            g.flush();
        }

        /** карточка игрока справа внизу */
        private void card(GuiGraphics g, float w, float h, float in, int a, int b) {
            var p = minecraft.player;
            if (p == null || minecraft.level == null || w < 380) return;
            float x = w - 178 + (1 - in) * 200, y = h - 74;
            Draw.panel(g, x, y, 164, 60, a, b);
            g.flush();
            PlayerFaceRenderer.draw(g, p.getSkin(), (int) x + 9, (int) y + 9, 42);
            Draw.text(g, Draw.cut(p.getGameProfile().getName(), 98), x + 60, y + 9, WHITE);
            String where = minecraft.isLocalServer() ? "Одиночный мир" : minecraft.getCurrentServer() != null ? minecraft.getCurrentServer().ip : "Сервер";
            Draw.text(g, Draw.cut(where, 122), x + 60, y + 21, 0.8f, MUTED, false);
            long t = Math.floorMod(minecraft.level.getDayTime() + 6000, 24000L);
            Draw.text(g, "День " + (minecraft.level.getDayTime() / 24000 + 1) + "  " + String.format("%02d:%02d", t / 1000, t % 1000 * 60 / 1000), x + 60, y + 32, 0.8f, MUTED, false);
            Draw.text(g, "В игре " + Hud.session(), x + 60, y + 43, 0.8f, 0xFF000000 | a, false);
        }

        @Override public boolean isPauseScreen() { return true; }
    }
}
