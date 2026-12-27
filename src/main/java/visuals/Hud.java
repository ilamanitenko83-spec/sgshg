package visuals;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

public class Hud {
    private static final int WHITE = 0xFFF3EFF5, MUTED = 0xFFA39BAA, TRACK = 0x66000000;
    private static float healthAnim = 1, healthTrail = 1, targetAnim, comboAnim, crossAnim;
    private static int lastCombo;
    private static LivingEntity shownTarget;
    private static Module dragging;
    private static double grabX, grabY;
    private static final ArrayDeque<Long> left = new ArrayDeque<>(), right = new ArrayDeque<>();
    private static boolean wasLeft, wasRight;
    private static final Map<Object, Integer> longest = new HashMap<>(); // полная длительность эффекта

    private static class Toast {
        final String name; final boolean on; final long born = System.currentTimeMillis(); float anim, y = -1;
        Toast(String name, boolean on) { this.name = name; this.on = on; }
    }
    private static final List<Toast> toasts = new ArrayList<>();

    static void notify(Module m) {
        if (!Visuals.on("Notifications")) return;
        toasts.removeIf(t -> t.name.equals(m.name));
        toasts.add(new Toast(m.name, m.enabled));
        if (toasts.size() > 4) toasts.remove(0);
    }

    static void register() {
        HudRenderCallback.EVENT.register((g, delta) -> render(g));
        ScreenEvents.AFTER_INIT.register((client, screen, w, h) -> {
            if (!(screen instanceof ChatScreen)) return;
            dragging = null;
            ScreenMouseEvents.allowMouseClick(screen).register((s, mx, my, button) -> {
                if (button != 0) return true;
                Module m = under(mx, my, s.width, s.height);
                if (m == null) return true;
                dragging = m; grabX = mx - (int) (m.x * s.width); grabY = my - (int) (m.y * s.height);
                return false;
            });
            ScreenMouseEvents.allowMouseScroll(screen).register((s, mx, my, horizontal, vertical) -> {
                Module m = under(mx, my, s.width, s.height);
                if (m == null) return true;
                m.scale = Math.max(0.5f, Math.min(2.5f, m.scale + (float) Math.signum(vertical) * 0.1f));
                Visuals.save();
                return false;
            });
            ScreenEvents.afterRender(screen).register((s, g, mx, my, d) -> {
                Module m = dragging != null ? dragging : under(mx, my, s.width, s.height);
                if (m != null) { // рамка вокруг элемента, который сейчас можно двигать
                    Draw.border(g, m.x * s.width - 3, m.y * s.height - 3, m.width * m.scale + 6, m.height * m.scale + 6, 7, 1,
                            0xFF000000 | Theme.at(0), 0xFF000000 | Theme.at(0.4));
                }
                if (dragging != null) {
                    long window = client.getWindow().getWindow();
                    if (GLFW.glfwGetMouseButton(window, 0) != GLFW.GLFW_PRESS) { dragging = null; Visuals.save(); }
                    else drag(g, dragging, mx - grabX, my - grabY, s.width, s.height);
                }
                g.flush();
            });
        });
    }

    private static Module under(double mx, double my, int w, int h) {
        for (Module m : Visuals.MODULES.values()) {
            if (!m.hud || !m.enabled) continue;
            int x = (int) (m.x * w), y = (int) (m.y * h);
            if (mx >= x && mx < x + m.width * m.scale && my >= y && my < y + m.height * m.scale) return m;
        }
        return null;
    }

    /** перетаскивание с прилипанием к краям, центру и соседям */
    private static void drag(GuiGraphics g, Module m, double x, double y, int w, int h) {
        float mw = m.width * m.scale, mh = m.height * m.scale;
        List<Float> xs = new ArrayList<>(List.of(4f, w - mw - 4, (w - mw) / 2)), ys = new ArrayList<>(List.of(4f, h - mh - 4, (h - mh) / 2));
        for (Module o : Visuals.MODULES.values()) {
            if (o == m || !o.hud || !o.enabled) continue;
            xs.add(o.x * w);
            xs.add(o.x * w + o.width * o.scale - mw);
            ys.add(o.y * h);
            ys.add(o.y * h + o.height * o.scale + 4);
        }
        int guide = 0x90000000 | Theme.at(0);
        for (float sx : xs) if (Math.abs(sx - x) < 4) { x = sx; Draw.rect(g, sx, 0, 0.5f, h, guide, guide, guide, guide); break; }
        for (float sy : ys) if (Math.abs(sy - y) < 4) { y = sy; Draw.rect(g, 0, sy, w, 0.5f, guide, guide, guide, guide); break; }
        m.x = (float) Math.max(0, Math.min(0.97, x / w));
        m.y = (float) Math.max(0, Math.min(0.97, y / h));
    }

    private static int cps(ArrayDeque<Long> q) {
        long now = System.currentTimeMillis();
        while (!q.isEmpty() && now - q.peek() > 1000) q.poll();
        return q.size();
    }

    static String session() {
        long s = (System.currentTimeMillis() - started) / 1000;
        return String.format("%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60);
    }

    private static final long started = System.currentTimeMillis();

    private static void render(GuiGraphics g) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.options.hideGui || mc.getDebugOverlay().showDebugScreen()) return;
        boolean l = mc.screen == null && mc.options.keyAttack.isDown(), r = mc.screen == null && mc.options.keyUse.isDown();
        if (l && !wasLeft) left.add(System.currentTimeMillis());
        if (r && !wasRight) right.add(System.currentTimeMillis());
        wasLeft = l; wasRight = r;

        HudMore.sample(mc);

        // HUD рисуется в отдельную картинку с частотой HUD FPS, а в остальные кадры показывается готовым
        long now = System.nanoTime();
        boolean due = now - painted >= 1e9 / Visuals.m("Theme").get("HUD FPS") || mc.screen != wasScreen;
        Post.layer(g, due, () -> {
            float frameDt = Draw.dt;
            Draw.dt = Math.min(0.1f, (now - painted) / 1e9f); // анимациям нужно время между перерисовками
            painted = now;
            wasScreen = mc.screen;
            Draw.hold();
            try { paint(g, mc); } finally {
                Draw.release(g);
                Draw.dt = frameDt;
            }
        });
    }

    private static long painted;
    private static net.minecraft.client.gui.screens.Screen wasScreen;

    private static void paint(GuiGraphics g, Minecraft mc) {
        Extras.screen(g, mc);
        if (Visuals.on("Crosshair") && mc.options.getCameraType().isFirstPerson()) crosshair(g, mc);

        if (Visuals.on("Hotbar")) HudMore.hotbar(g, mc);

        for (Module m : Visuals.MODULES.values()) {
            if (!m.hud) continue;
            m.showAnim = Draw.ease(m.showAnim, m.enabled ? 1 : 0, 10);
            if (m.showAnim < 0.02f) continue;
            // пока открыт таб, элементы под ним не рисуем
            if (HudMore.tabOpen() && m.x > 0.2f && m.x < 0.75f && m.y < 0.75f) continue;
            g.pose().pushPose();
            // плавный выезд и уезд за край
            float slide = (1 - m.showAnim) * (m.x < 0.5f ? -1 : 1) * (m.x < 0.5f ? m.x * g.guiWidth() + m.width * m.scale : (1 - m.x) * g.guiWidth());
            g.pose().translate(m.x * g.guiWidth() + slide, m.y * g.guiHeight(), 0);
            g.pose().scale(m.scale, m.scale, 1);
            element(g, mc, m);
            g.pose().popPose();
        }
        if (Visuals.on("Waypoints")) Waypoints.list(g, mc);
        g.flush();
    }

    /** плашка: цветная подпись и белое значение */
    private static void line(GuiGraphics g, Module m, String label, String value, int a, int b) {
        float lw = label.isEmpty() ? 0 : Draw.width(label) + 5, want = lw + Draw.width(value) + 14;
        // ширина меняется плавно, поэтому плашка не дёргается вместе с цифрами
        m.widthAnim = m.widthAnim < 1 ? want : Draw.ease(m.widthAnim, want, 16);
        m.width = (int) Math.ceil(m.widthAnim);
        m.height = 17;
        Draw.panel(g, 0, 0, m.widthAnim, 17, a, b);
        if (!label.isEmpty()) Draw.text(g, label, 7, 5, 0xFF000000 | a);
        Draw.text(g, value, 7 + lw, 5, WHITE);
    }

    private static void line(GuiGraphics g, Module m, String label, String value) {
        // оттенок зависит от места на экране: соседние плашки складываются в общий градиент
        line(g, m, label, value, Theme.at(m.y), Theme.at(m.y + 0.3));
    }

    private static void key(GuiGraphics g, String id, String text, String small, float x, float y, float w, float h, boolean down, Module m) {
        float t = Draw.pressed(id, down), grow = -t * 0.8f;
        double phase = (x + y) / 160;
        int a = m.rgb(phase), b = m.rgb(phase + 0.2);
        float bg = Visuals.m("Theme").get("Opacity"), r = Math.min(5, Visuals.m("Theme").get("Rounding"));
        x -= grow; y -= grow; w += grow * 2; h += grow * 2;
        if (t > 0.02f) Draw.glow(g, x, y, w, h, r, 6, Draw.alpha(a, 0.5f * t), Draw.alpha(b, 0.5f * t));
        Draw.roundH(g, x, y, w, h, r, Draw.mix(Draw.alpha(0x120F17, bg), 0xF0000000 | a, t), Draw.mix(Draw.alpha(0x120F17, bg), 0xF0000000 | b, t));
        Draw.border(g, x, y, w, h, r, 0.5f, Draw.alpha(a, 0.6f), Draw.alpha(b, 0.6f));
        if (small == null) Draw.text(g, text, x + (w - Draw.width(text)) / 2 + 0.5f, y + (h - 7) / 2, WHITE);
        else {
            Draw.text(g, text, x + (w - Draw.width(text) * 0.85f) / 2, y + 3, 0.85f, WHITE, false);
            Draw.text(g, small, x + (w - Draw.width(small) * 0.6f) / 2, y + 11.5f, 0.6f, Draw.mix(MUTED, WHITE, t), false);
        }
    }

    private static void element(GuiGraphics g, Minecraft mc, Module m) {
        var p = mc.player;
        boolean chat = mc.screen instanceof ChatScreen;
        switch (m.name) {
            case "Watermark" -> line(g, m, "§lSwino", p.getGameProfile().getName() + "  " + mc.getFps() + " fps", m.rgb(0), m.rgb(0.35));
            case "FPS" -> line(g, m, "FPS", String.valueOf(mc.getFps()));
            case "Coords" -> {
                var pos = p.blockPosition();
                line(g, m, "XYZ", pos.getX() + "  " + pos.getY() + "  " + pos.getZ());
            }
            case "Keystrokes" -> {
                var o = mc.options;
                m.width = 64; m.height = 80;
                key(g, "W", "W", null, 22, 0, 20, 20, o.keyUp.isDown(), m);
                key(g, "A", "A", null, 0, 22, 20, 20, o.keyLeft.isDown(), m);
                key(g, "S", "S", null, 22, 22, 20, 20, o.keyDown.isDown(), m);
                key(g, "D", "D", null, 44, 22, 20, 20, o.keyRight.isDown(), m);
                key(g, "LMB", "LMB", cps(left) + " cps", 0, 44, 31, 19, o.keyAttack.isDown(), m);
                key(g, "RMB", "RMB", cps(right) + " cps", 33, 44, 31, 19, o.keyUse.isDown(), m);
                key(g, "SPACE", "SPACE", null, 0, 65, 64, 14, o.keyJump.isDown(), m);
            }
            case "PotionHUD" -> potions(g, mc, m);
            case "ArmorHUD" -> {
                float x = 0;
                m.width = 86; m.height = 27;
                EquipmentSlot[] slots = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
                Draw.panel(g, 0, 0, 86, 27, Theme.at(0), Theme.at(0.3));
                for (EquipmentSlot slot : slots) {
                    ItemStack s = p.getItemBySlot(slot);
                    if (!s.isEmpty()) {
                        g.renderItem(s, (int) x + 4, 3);
                        if (s.isDamageableItem()) {
                            float part = 1 - (float) s.getDamageValue() / s.getMaxDamage();
                            Draw.round(g, x + 5, 21.5f, 14, 2, 1, 0xFF2A2331);
                            Draw.round(g, x + 5, 21.5f, Math.max(2, 14 * part), 2, 1, 0xFF000000 | health(part));
                        }
                    }
                    x += 20.5f;
                }
            }
            case "TargetHUD" -> target(g, mc, m, chat);
            case "Ping" -> {
                var info = mc.getConnection().getPlayerInfo(p.getUUID());
                line(g, m, "Ping", (info == null ? 0 : info.getLatency()) + " ms");
            }
            case "Speed" -> line(g, m, "Speed", String.format(Locale.ROOT, "%.1f b/s", Math.hypot(p.getX() - p.xOld, p.getZ() - p.zOld) * 20));
            case "Clock" -> line(g, m, "", java.time.LocalTime.now().format(java.time.format.DateTimeFormatter.ofPattern("HH:mm:ss")));
            case "Session" -> {
                long s = (System.currentTimeMillis() - started) / 1000;
                line(g, m, "Session", String.format("%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60));
            }
            case "TotemCounter" -> counter(g, m, p.getInventory().countItem(net.minecraft.world.item.Items.TOTEM_OF_UNDYING));
            case "ArrowCounter" -> counter(g, m, p.getInventory().countItem(net.minecraft.world.item.Items.ARROW));
            case "Combo" -> {
                int combo = chat ? Math.max(2, Extras.combo()) : Extras.combo();
                if (combo > lastCombo) comboAnim = 1;
                lastCombo = combo;
                comboAnim = Draw.ease(comboAnim, 0, 9);
                if (combo < 2) return;
                String text = combo + "x";
                float k = 2 + comboAnim * 0.7f;
                m.width = (int) (Draw.width(text) * 2 + 34); m.height = 18;
                int a = m.rgb(0), b = m.rgb(0.3);
                Draw.glow(g, 4, 6, Draw.width(text) * 2 - 6, 5, 2.5f, 12, Draw.alpha(a, 0.3f + comboAnim * 0.4f), Draw.alpha(b, 0.3f + comboAnim * 0.4f));
                Draw.text(g, text, (2 - k) * Draw.width(text) / 2, 1 + (2 - k) * 4, k, 0xFF000000 | Draw.mix(a, 0xFFFFFF, comboAnim * 0.7f), true);
                Draw.text(g, "combo", Draw.width(text) * 2 + 4, 9, 0.9f, WHITE, true);
            }
            case "ArmorWarning" -> {
                boolean low = chat;
                for (ItemStack s : p.getArmorSlots()) low |= s.isDamageableItem() && s.getMaxDamage() - s.getDamageValue() < s.getMaxDamage() / 10;
                if (low) warning(g, m, "Броня ломается", 0xFFB020);
            }
            case "LowHP" -> { if (p.getHealth() <= 6 || chat) warning(g, m, "Мало здоровья", 0xFF2838); }
            case "Cooldowns" -> HudMore.cooldowns(g, mc, m, chat);
            case "Inventory" -> HudMore.inventory(g, mc, m, chat);
            case "Graph" -> HudMore.graph(g, m);
            case "Music" -> HudMore.music(g, mc, m, chat);
            case "ModuleList" -> list(g, m);
            case "Notifications" -> toasts(g, m, chat);
            default -> { }
        }
    }

    /** зелёный - жёлтый - красный */
    static int health(float part) {
        return part > 0.5f ? Draw.mix(0xFFC93C, 0x4BE07A, part * 2 - 1) & 0xFFFFFF : Draw.mix(0xFF3040, 0xFFC93C, part * 2) & 0xFFFFFF;
    }

    private static void counter(GuiGraphics g, Module m, int count) {
        String text = String.valueOf(count);
        m.width = 27 + Draw.width(text); m.height = 20;
        Draw.panel(g, 0, 0, m.width, 20, Theme.at(m.x), Theme.at(m.x + 0.3));
        g.renderItem(m.stack(), 3, 2);
        Draw.text(g, text, 21, 6, count == 0 ? 0xFFFF5060 : WHITE);
    }

    private static void warning(GuiGraphics g, Module m, String text, int rgb) {
        float beat = (float) (0.5 + 0.5 * Math.sin(System.currentTimeMillis() / 160.0));
        m.width = Draw.width(text) + 28; m.height = 18;
        Draw.glow(g, 0, 0, m.width, 18, 8, 6 + beat * 6, Draw.alpha(rgb, 0.25f + 0.3f * beat), Draw.alpha(rgb, 0.25f + 0.3f * beat));
        Draw.panel(g, 0, 0, m.width, 18, rgb, rgb);
        Draw.disc(g, 11, 9, 5, 0xFF000000 | rgb);
        Draw.text(g, "!", 10.2f, 5.5f, 0xFF17121C);
        Draw.text(g, text, 21, 5.5f, WHITE);
    }

    private static void potions(GuiGraphics g, Minecraft mc, Module m) {
        float y = 0;
        var active = mc.player.getActiveEffects();
        longest.keySet().removeIf(k -> active.stream().noneMatch(e -> e.getEffect().equals(k)));
        int i = 0;
        for (var e : active) {
            int left = e.getDuration(), full = Math.max(left, longest.getOrDefault(e.getEffect(), left));
            longest.put(e.getEffect(), full);
            boolean endless = e.isInfiniteDuration();
            float part = endless ? 1 : (float) left / Math.max(1, full);
            String time = endless ? "∞" : String.format("%d:%02d", left / 1200, left / 20 % 60);
            String name = e.getEffect().value().getDisplayName().getString() + (e.getAmplifier() > 0 ? " " + (e.getAmplifier() + 1) : "");
            int a = Theme.at(i * 0.12), b = Theme.at(i * 0.12 + 0.3);
            Draw.panel(g, 0, y, 124, 26, a, b);
            // кольцо вокруг значка показывает остаток времени
            Draw.arc(g, 14, y + 13, 10, 1.4f, 0, 1, 0xFF2A2331, 0xFF2A2331);
            Draw.arc(g, 14, y + 13, 10, 1.4f, 0, part, 0xFF000000 | a, 0xFF000000 | b);
            g.flush();
            g.blit(8, (int) y + 7, 0, 12, 12, mc.getMobEffectTextures().get(e.getEffect()));
            Draw.text(g, Draw.cut(name, 90), 29, y + 4.5f, WHITE);
            // последние 10 секунд время мигает
            boolean soon = !endless && left < 200;
            float blink = soon ? (float) (0.6 + 0.4 * Math.sin(System.currentTimeMillis() / 120.0)) : 1;
            Draw.text(g, time, 29, y + 15, 0.85f, Draw.alpha(soon ? 0xFF5060 : 0xA39BAA, blink), false);
            y += 30;
            i++;
        }
        m.width = 124; m.height = (int) Math.max(26, y - 4);
    }

    private static void target(GuiGraphics g, Minecraft mc, Module m, boolean chat) {
        LivingEntity t = Combat.target;
        var p = mc.player;
        if (t != null && t.getBoundingBox().distanceToSqr(p.getEyePosition()) > Math.pow(m.get("Range"), 2)) t = null;
        if (t == null && chat) t = p; // пример для перетаскивания
        if (t != null && t != shownTarget) { shownTarget = t; healthAnim = healthTrail = part(t); }
        targetAnim = Draw.ease(targetAnim, t != null ? 1 : 0, 12);
        m.width = 150; m.height = 44;
        if (targetAnim < 0.03f) { shownTarget = null; return; }
        t = shownTarget;
        if (t == null) return;
        float hurt = Draw.clamp(t.hurtTime / 10f), k = Draw.back(targetAnim);
        int a = m.rgb(0), b = m.rgb(0.35);

        g.pose().pushPose();
        g.pose().translate(75 * (1 - k), 22 * (1 - k), 0);
        g.pose().scale(k, k, 1);
        Draw.panel(g, 0, 0, 150, 44, a, b);

        // лицо игрока, для мобов первая буква имени
        String name = t.getName().getString();
        float shrink = hurt * 2;
        Draw.glow(g, 7, 7, 30, 30, 4, 5, Draw.alpha(0xFF3040, hurt * 0.7f), Draw.alpha(0xFF3040, hurt * 0.7f));
        if (t instanceof AbstractClientPlayer player) {
            g.pose().pushPose();
            g.pose().translate(7 + shrink / 2, 7 + shrink / 2, 0);
            g.pose().scale((30 - shrink) / 30, (30 - shrink) / 30, 1);
            g.flush();
            PlayerFaceRenderer.draw(g, player.getSkin(), 0, 0, 30);
            g.pose().popPose();
        } else {
            Draw.round(g, 7, 7, 30, 30, 6, Draw.alpha(a, 0.5f), Draw.alpha(a, 0.3f), Draw.alpha(b, 0.3f), Draw.alpha(b, 0.5f));
            String letter = name.isEmpty() ? "?" : name.substring(0, 1).toUpperCase(Locale.ROOT);
            Draw.text(g, letter, 22 - Draw.width(letter) * 0.9f, 14.5f, 1.8f, WHITE, false);
        }
        if (hurt > 0.01f) Draw.round(g, 7, 7, 30, 30, 4, Draw.alpha(0xFF2030, hurt * 0.4f));

        ItemStack s = t.getMainHandItem();
        Draw.text(g, Draw.cut(name, s.isEmpty() ? 100 : 82), 44, 8, WHITE);
        if (!s.isEmpty()) g.renderItem(s, 128, 4);

        float now = part(t);
        healthAnim = Draw.ease(healthAnim, now, 14);
        healthTrail = healthTrail < healthAnim ? healthAnim : Draw.ease(healthTrail, healthAnim, 3.5f);
        String hp = String.format(Locale.ROOT, "%.1f", t.getHealth());
        Draw.text(g, hp, 44, 20, 0.85f, 0xFF000000 | health(now), false);
        Draw.text(g, "HP" + (t.getAbsorptionAmount() > 0 ? String.format(Locale.ROOT, "  +%.0f", t.getAbsorptionAmount()) : ""), 46 + Draw.width(hp) * 0.85f, 20, 0.85f, MUTED, false);
        Draw.round(g, 44, 31, 99, 5, 2.5f, TRACK);
        // светлый хвост догоняет полосу и показывает полученный урон
        if (healthTrail > 0.02f) Draw.round(g, 44, 31, Math.max(5, 99 * healthTrail), 5, 2.5f, 0x90FFFFFF);
        if (healthAnim > 0.01f) {
            float w = Math.max(5, 99 * healthAnim);
            Draw.glow(g, 44, 31, w, 5, 2.5f, 4, Draw.alpha(a, 0.35f), Draw.alpha(b, 0.35f));
            Draw.roundH(g, 44, 31, w, 5, 2.5f, 0xFF000000 | a, 0xFF000000 | b);
        }
        g.pose().popPose();
    }

    private static float part(LivingEntity t) { return Draw.clamp(t.getHealth() / Math.max(1, t.getMaxHealth())); }

    private static void list(GuiGraphics g, Module m) {
        List<Module> rows = new ArrayList<>();
        for (Module o : Visuals.MODULES.values()) {
            if (o.hud || o.category.equals("HUD") || o.category.equals("Theme")) continue;
            o.listAnim = Draw.ease(o.listAnim, o.enabled ? 1 : 0, 11);
            if (o.listAnim > 0.02f) rows.add(o);
        }
        rows.sort((p, q) -> Draw.width(q.name) - Draw.width(p.name));
        if (rows.isEmpty()) { m.width = 60; m.height = 12; return; }
        float full = Draw.width(rows.get(0).name) + 12, y = 0;
        boolean onRight = m.x > 0.5f;
        float bg = Visuals.m("Theme").get("Opacity");
        for (int i = 0; i < rows.size(); i++) {
            Module o = rows.get(i);
            float w = Draw.width(o.name) + 12, h = 12 * o.listAnim, x = (onRight ? full - w : 0) + (onRight ? 1 : -1) * (1 - o.listAnim) * (w + 20);
            int c = m.rgb(i * 0.07), next = m.rgb((i + 1) * 0.07);
            Draw.rect(g, x, y, w, h, Draw.alpha(0x120F17, bg * (onRight ? 0.5f : 1)), Draw.alpha(0x120F17, bg * (onRight ? 0.5f : 1)),
                    Draw.alpha(0x120F17, bg * (onRight ? 1 : 0.5f)), Draw.alpha(0x120F17, bg * (onRight ? 1 : 0.5f)));
            Draw.rect(g, onRight ? x + w - 1.5f : x, y, 1.5f, h, 0xFF000000 | c, 0xFF000000 | next, 0xFF000000 | next, 0xFF000000 | c);
            Draw.text(g, o.name, x + (onRight ? 5 : 6), y + 2 + (h - 12) / 2, 1, Draw.alpha(c, o.listAnim), true);
            y += h;
        }
        m.width = (int) full; m.height = (int) Math.max(12, y);
    }

    private static void toasts(GuiGraphics g, Module m, boolean chat) {
        m.width = 130; m.height = 26;
        long now = System.currentTimeMillis();
        toasts.removeIf(t -> now - t.born > 1500 && t.anim < 0.02f);
        if (toasts.isEmpty() && chat) { toast(g, m, "Notifications", true, 1, 0, 0.6f); return; }
        for (int i = 0; i < toasts.size(); i++) {
            Toast t = toasts.get(i);
            float want = (toasts.size() - 1 - i) * -30; // новые снизу, старые поднимаются
            t.y = t.y == -1 ? want : Draw.ease(t.y, want, 14);
            t.anim = Draw.ease(t.anim, now - t.born < 1500 ? 1 : 0, 12);
            toast(g, m, t.name, t.on, t.anim, t.y, Draw.clamp(1 - (now - t.born) / 1500f));
        }
    }

    private static void toast(GuiGraphics g, Module m, String name, boolean on, float anim, float y, float left) {
        float x = (m.x < 0.5f ? -1 : 1) * (1 - anim) * 180;
        int a = on ? Theme.at(0) : 0x7A7282, b = on ? Theme.at(0.3) : 0x5E5766;
        Draw.panel(g, x, y, 130, 26, a, b);
        Draw.disc(g, x + 14, y + 13, 7, Draw.alpha(a, 0.3f));
        if (on) {
            Draw.line(g, x + 11, y + 13, x + 13.3f, y + 15.5f, 1.4f, 0xFF000000 | a, 0xFF000000 | a);
            Draw.line(g, x + 13.3f, y + 15.5f, x + 17.3f, y + 10.8f, 1.4f, 0xFF000000 | a, 0xFF000000 | b);
        } else {
            Draw.line(g, x + 11.5f, y + 10.5f, x + 16.5f, y + 15.5f, 1.4f, MUTED, MUTED);
            Draw.line(g, x + 16.5f, y + 10.5f, x + 11.5f, y + 15.5f, 1.4f, MUTED, MUTED);
        }
        Draw.text(g, name, x + 27, y + 5, WHITE);
        Draw.text(g, on ? "включено" : "выключено", x + 27, y + 15, 0.75f, MUTED, false);
        if (left > 0.03f) Draw.roundH(g, x + 27, y + 23, 95 * left, 1, 0.5f, Draw.alpha(a, 0.9f), Draw.alpha(b, 0.9f));
    }

    private static void crosshair(GuiGraphics g, Minecraft mc) {
        Module m = Visuals.m("Crosshair");
        var p = mc.player;
        // расходится при движении и сразу после удара
        float move = (float) Math.min(1, Math.hypot(p.getX() - p.xOld, p.getZ() - p.zOld) * 4);
        crossAnim = Draw.ease(crossAnim, m.pick("Dynamic").equals("On") ? move * 2.5f + (Extras.sinceHit() < 0.12f ? 2.5f : 0) : 0, 14);
        float size = m.get("Size"), gap = m.get("Gap") + crossAnim, t = m.get("Thickness"), cx = g.guiWidth() / 2f, cy = g.guiHeight() / 2f;
        boolean outline = m.pick("Outline").equals("On"), dot = m.pick("Dot").equals("On");
        int a = 0xFF000000 | m.rgb(0), b = 0xFF000000 | m.rgb(0.3);
        for (int pass = outline ? 0 : 1; pass < 2; pass++) {
            float e = pass == 0 ? 0.5f : 0;
            int c = pass == 0 ? 0xB0000000 : a, d = pass == 0 ? 0xB0000000 : b;
            Draw.rect(g, cx - gap - size - e, cy - t / 2 - e, size + e * 2, t + e * 2, d, d, c, c);
            Draw.rect(g, cx + gap - e, cy - t / 2 - e, size + e * 2, t + e * 2, c, c, d, d);
            Draw.rect(g, cx - t / 2 - e, cy - gap - size - e, t + e * 2, size + e * 2, d, c, c, d);
            Draw.rect(g, cx - t / 2 - e, cy + gap - e, t + e * 2, size + e * 2, c, d, d, c);
            if (dot) Draw.disc(g, cx, cy, Math.max(1, t * 0.8f) + e, c);
        }
    }
}
