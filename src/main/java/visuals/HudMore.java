package visuals;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;

/** хотбар, перезарядки, графики, музыка, таб и чат */
public class HudMore {
    private static final int WHITE = 0xFFF3EFF5, MUTED = 0xFFA39BAA;

    // ---------- хотбар ----------

    private static float slot = -1;
    private static final float[] grow = new float[9];

    /** ванильный хотбар прячем только тогда, когда вместо него точно рисуется наш */
    public static boolean ownHotbar() {
        return Visuals.on("Hotbar") && !Minecraft.getInstance().getDebugOverlay().showDebugScreen();
    }

    static void hotbar(GuiGraphics g, Minecraft mc) {
        var p = mc.player;
        if (p.isSpectator()) return;
        Module m = Visuals.m("Hotbar");
        int x = g.guiWidth() / 2 - 91, y = g.guiHeight() - 22, a = m.rgb(0), b = m.rgb(0.35);
        int picked = p.getInventory().selected;
        slot = slot < 0 ? picked : Draw.ease(slot, picked, 18);
        Draw.panel(g, x, y, 182, 21, a, b);
        // подсветка переезжает между ячейками и по пути вытягивается
        float stretch = Math.min(8, Math.abs(picked - slot) * 5), sx = x + 1 + slot * 20 - stretch / 2;
        Draw.glow(g, sx + 1, y + 1, 18 + stretch, 19, 5, 6, Draw.alpha(a, 0.4f), Draw.alpha(b, 0.4f));
        Draw.roundH(g, sx + 1, y + 1, 18 + stretch, 19, 5, Draw.alpha(a, 0.42f), Draw.alpha(b, 0.42f));
        Draw.border(g, sx + 1, y + 1, 18 + stretch, 19, 5, 0.8f, Draw.alpha(a, 1), Draw.alpha(b, 1));
        ItemStack off = p.getOffhandItem();
        boolean rightHanded = p.getMainArm() == net.minecraft.world.entity.HumanoidArm.RIGHT;
        int ox = rightHanded ? x - 27 : x + 188;
        if (!off.isEmpty()) Draw.panel(g, ox, y, 21, 21, a, b);
        for (int i = 0; i < 9; i++) {
            grow[i] = Draw.ease(grow[i], i == picked ? 1 : 0, 16);
            ItemStack s = p.getInventory().items.get(i);
            if (s.isEmpty()) {
                if (m.pick("Numbers").equals("On")) Draw.text(g, String.valueOf(i + 1), x + 9 + i * 20, y + 8, 0.7f, 0x50FFFFFF, false);
            } else item(g, mc, s, x + 3 + i * 20, y + 2.5f, 1 + 0.12f * grow[i]);
        }
        if (!off.isEmpty()) item(g, mc, off, ox + 2.5f, y + 2.5f, 1);
    }

    private static void item(GuiGraphics g, Minecraft mc, ItemStack s, float x, float y, float k) {
        k += s.getPopTime() * 0.05f; // подобранный предмет подпрыгивает
        g.pose().pushPose();
        g.pose().translate(x + 8, y + 8, 0);
        g.pose().scale(k, k, 1);
        g.renderItem(s, -8, -8);
        g.renderItemDecorations(mc.font, s, -8, -8);
        g.pose().popPose();
    }

    // ---------- перезарядки ----------

    private static class Wait { float first, part, show; long since, seen; ItemStack icon; }
    private static final Map<Item, Wait> waits = new LinkedHashMap<>();
    private static final Item[] KNOWN = {Items.ENDER_PEARL, Items.SHIELD, Items.GOLDEN_APPLE, Items.ENCHANTED_GOLDEN_APPLE, Items.CHORUS_FRUIT, Items.WIND_CHARGE, Items.GOAT_HORN};

    static void cooldowns(GuiGraphics g, Minecraft mc, Module m, boolean chat) {
        long now = System.currentTimeMillis();
        var cd = mc.player.getCooldowns();
        List<Item> items = new ArrayList<>(List.of(KNOWN));
        // сервер может повесить перезарядку на что угодно, поэтому смотрим и хотбар
        for (int i = 0; i < 9; i++) {
            ItemStack s = mc.player.getInventory().items.get(i);
            if (!s.isEmpty() && !items.contains(s.getItem())) items.add(s.getItem());
        }
        for (Item i : items) {
            float part = cd.getCooldownPercent(i, 0);
            if (part <= 0) continue;
            Wait w = waits.computeIfAbsent(i, k -> new Wait());
            if (w.icon == null) w.icon = new ItemStack(i);
            if (part > w.part || w.since == 0) { w.first = part; w.since = now; }
            w.part = part;
            w.seen = now;
        }
        waits.values().removeIf(w -> now - w.seen > 150 && w.show < 0.03f);
        float x = 0;
        m.height = 30;
        for (Wait w : waits.values()) {
            boolean active = now - w.seen <= 150;
            if (!active) w.part = 0;
            w.show = Draw.ease(w.show, active ? 1 : 0, 12);
            // длительность игра не сообщает, поэтому считаем её по скорости убывания
            float gone = w.first - w.part;
            float left = gone > 0.01f ? w.part * (now - w.since) / gone / 1000f : -1;
            ring(g, w.icon, x, w.part, w.show, left < 0 ? "" : String.format(Locale.ROOT, left < 10 ? "%.1f" : "%.0f", left), m);
            x += 30 * w.show;
        }
        if (waits.isEmpty() && chat) { ring(g, m.stack(), 0, 0.65f, 1, "9.8", m); x = 30; }
        m.width = (int) Math.max(30, x);
    }

    private static void ring(GuiGraphics g, ItemStack icon, float x, float part, float show, String text, Module m) {
        float k = Draw.back(show), bg = Visuals.m("Theme").get("Opacity");
        if (k < 0.03f) return;
        g.pose().pushPose();
        g.pose().translate(x + 13, 13, 0);
        g.pose().scale(k, k, 1);
        int a = m.rgb(0), b = m.rgb(0.4);
        Draw.glow(g, -12, -12, 24, 24, 12, 5, Draw.alpha(a, 0.3f), Draw.alpha(b, 0.3f));
        Draw.disc(g, 0, 0, 12, Draw.alpha(0x120F17, bg));
        Draw.arc(g, 0, 0, 11.5f, 1.8f, 0, 1, 0xFF2A2331, 0xFF2A2331);
        Draw.arc(g, 0, 0, 11.5f, 1.8f, 0, part, 0xFF000000 | a, 0xFF000000 | b);
        g.pose().pushPose();
        g.pose().scale(0.85f, 0.85f, 1);
        g.renderItem(icon, -8, -8);
        g.pose().popPose();
        Draw.text(g, text, -Draw.width(text) * 0.375f, 15, 0.75f, WHITE, true);
        g.pose().popPose();
    }

    // ---------- графики ----------

    private static final int N = 60;
    private static final float[] fps = new float[N], ping = new float[N];
    private static int filled, frames;
    private static long sampleAt = System.nanoTime();
    private static float fpsTop = 60, pingTop = 50;

    /** вызывается каждый кадр: считает настоящие кадры, а не среднее за секунду */
    static void sample(Minecraft mc) {
        frames++;
        long now = System.nanoTime();
        if (now - sampleAt < 250_000_000L) return;
        System.arraycopy(fps, 1, fps, 0, N - 1);
        System.arraycopy(ping, 1, ping, 0, N - 1);
        fps[N - 1] = frames / ((now - sampleAt) / 1e9f);
        var info = mc.getConnection() == null ? null : mc.getConnection().getPlayerInfo(mc.player.getUUID());
        ping[N - 1] = info == null ? 0 : info.getLatency();
        filled = Math.min(N, filled + 1);
        frames = 0;
        sampleAt = now;
    }

    static void graph(GuiGraphics g, Module m) {
        String show = m.pick("Show");
        float y = 0;
        m.width = 124;
        if (!show.equals("Ping")) {
            fpsTop = chart(g, "FPS", fps, fpsTop, 60, "min ", y, m.rgb(0), m.rgb(0.35));
            y += 42;
        }
        if (!show.equals("FPS")) {
            pingTop = chart(g, "Ping", ping, pingTop, 50, "max ", y, m.rgb(0.35), m.rgb(0.7));
            y += 42;
        }
        m.height = (int) y - 4;
    }

    private static float chart(GuiGraphics g, String name, float[] v, float top, float least, String edge, float y, int a, int b) {
        float max = least, min = Float.MAX_VALUE, high = 0;
        for (int i = N - filled; i < N; i++) { max = Math.max(max, v[i] * 1.15f); min = Math.min(min, v[i]); high = Math.max(high, v[i]); }
        top = Draw.ease(top, max, 6);
        Draw.panel(g, 0, y, 124, 38, a, b);
        String value = String.valueOf(Math.round(v[N - 1]));
        Draw.text(g, name, 7, y + 5, 0.85f, 0xFF000000 | a, false);
        Draw.text(g, value, 9 + Draw.width(name) * 0.85f, y + 5, 0.85f, WHITE, false);
        String side = filled == 0 ? "" : edge + Math.round(edge.startsWith("min") ? min : high);
        Draw.text(g, side, 117 - Draw.width(side) * 0.7f, y + 5.5f, 0.7f, MUTED, false);
        float base = y + 34, w = 110f / (N - 1), h = 19;
        for (int i = Math.max(1, N - filled + 1); i < N; i++) {
            float x1 = 7 + (i - 1) * w, x2 = 7 + i * w, y1 = base - Draw.clamp(v[i - 1] / top) * h, y2 = base - Draw.clamp(v[i] / top) * h;
            int c1 = Draw.mix(a, b, (i - 1f) / N) & 0xFFFFFF, c2 = Draw.mix(a, b, (float) i / N) & 0xFFFFFF;
            Draw.quad(g, x1, y1, Draw.alpha(c1, 0.38f), x1, base, Draw.alpha(c1, 0.02f), x2, base, Draw.alpha(c2, 0.02f), x2, y2, Draw.alpha(c2, 0.38f));
            Draw.line(g, x1, y1, x2, y2, 1.1f, 0xFF000000 | c1, 0xFF000000 | c2);
        }
        return top;
    }

    // ---------- рюкзак ----------

    static void inventory(GuiGraphics g, Minecraft mc, Module m, boolean chat) {
        var items = mc.player.getInventory().items;
        boolean any = chat || !m.pick("HideEmpty").equals("On");
        for (int i = 9; i < 36 && !any; i++) any = !items.get(i).isEmpty();
        m.width = 170; m.height = 62;
        if (!any) return;
        int a = m.rgb(0), b = m.rgb(0.35);
        Draw.panel(g, 0, 0, 170, 62, a, b);
        for (int i = 0; i < 27; i++) Draw.round(g, 5 + i % 9 * 18, 4.5f + i / 9 * 18, 17, 17, 3.5f, items.get(i + 9).isEmpty() ? 0x0CFFFFFF : 0x1CFFFFFF);
        for (int i = 0; i < 27; i++) {
            ItemStack s = items.get(i + 9);
            if (!s.isEmpty()) item(g, mc, s, 5.5f + i % 9 * 18, 5 + i / 9 * 18, 0.92f);
        }
    }

    // ---------- музыка ----------

    private static float musicAnim;
    private static final float[] bars = new float[4];

    static void music(GuiGraphics g, Minecraft mc, Module m, boolean chat) {
        m.width = 150; m.height = 38;
        String title = Music.title, artist = Music.artist;
        boolean any = !title.isEmpty();
        musicAnim = Draw.ease(musicAnim, any || chat ? 1 : 0, 9);
        if (musicAnim < 0.03f) return;
        if (!any) { title = Music.WINDOWS ? "Ничего не играет" : "Только для Windows"; artist = Music.WINDOWS ? "Включи трек в плеере" : ""; }
        float k = Draw.back(musicAnim);
        int a = m.rgb(0), b = m.rgb(0.35);
        g.pose().pushPose();
        g.pose().translate(75 * (1 - k), 19 * (1 - k), 0);
        g.pose().scale(k, k, 1);
        Draw.panel(g, 0, 0, 150, 38, a, b);
        var cover = any ? Music.cover() : null;
        if (cover != null) {
            g.flush(); // blit рисует сразу
            g.blit(cover, 5, 5, 28, 28, 0f, 0f, 64, 64, 64, 64);
        } else {
            Draw.round(g, 5, 5, 28, 28, 5, Draw.alpha(a, 0.55f), Draw.alpha(a, 0.35f), Draw.alpha(b, 0.35f), Draw.alpha(b, 0.55f));
            Draw.disc(g, 16, 24, 3, WHITE);
            Draw.line(g, 18.5f, 24, 18.5f, 13, 1.2f, WHITE, WHITE);
            Draw.line(g, 18.5f, 13, 23.5f, 15.5f, 1.6f, WHITE, WHITE);
        }
        Draw.text(g, slide(mc, title, 88), 39, 6, WHITE);
        Draw.text(g, Draw.cut(artist, 115), 39, 16.5f, 0.8f, MUTED, false);
        for (int i = 0; i < 4; i++) { // столбики прыгают, пока трек играет
            double t = System.currentTimeMillis() % 1_000_000 / 1000.0;
            float want = Music.playing ? (float) (0.35 + 0.65 * Math.abs(Math.sin(t * (4 + i * 1.3) + i * 1.7))) : 0.15f;
            bars[i] = Draw.ease(bars[i], want, 14);
            float h = 8 * bars[i];
            Draw.round(g, 132 + i * 3.2f, 14 - h, 2, h, 1, 0xFF000000 | Draw.mix(a, b, i / 3f));
        }
        long all = Music.length, at = Math.max(0, Music.position());
        if (any && all > 0) {
            String time = clock(at) + " / " + clock(all);
            Draw.text(g, time, 144 - Draw.width(time) * 0.6f, 27, 0.6f, MUTED, false);
            float w = 99 - Draw.width(time) * 0.6f, part = Draw.clamp((float) at / all);
            Draw.round(g, 39, 28.5f, w, 2.5f, 1.2f, 0xFF2A2331);
            if (part > 0.01f) Draw.roundH(g, 39, 28.5f, Math.max(2.5f, w * part), 2.5f, 1.2f, 0xFF000000 | a, 0xFF000000 | b);
        }
        g.pose().popPose();
    }

    private static String clock(long ms) { return String.format("%d:%02d", ms / 60000, ms / 1000 % 60); }

    /** длинное название прокручивается по буквам, с паузой в начале */
    private static String slide(Minecraft mc, String s, int w) {
        if (Draw.width(s) <= w) return s;
        String loop = s + "   •   ";
        int at = (int) Math.max(0, System.currentTimeMillis() / 220 % (loop.length() + 12) - 12);
        return Draw.cut(loop.substring(at) + loop, w);
    }

    // ---------- таб ----------

    public static Component header, footer;
    private static long tabSeen;
    private static float tabAnim;

    static boolean tabOpen() { return System.currentTimeMillis() - tabSeen < 100; }

    public static void tab(GuiGraphics g) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.getConnection() == null) return;
        long now = System.currentTimeMillis();
        if (now - tabSeen > 150) tabAnim = 0;
        tabSeen = now;
        tabAnim = Draw.ease(tabAnim, 1, 14);
        List<PlayerInfo> players = new ArrayList<>(mc.getConnection().getListedOnlinePlayers());
        // порядок как в обычном табе: наблюдатели внизу, потом команды сервера, потом имена
        players.sort(Comparator.<PlayerInfo>comparingInt(i -> i.getGameMode() == GameType.SPECTATOR ? 1 : 0)
                .thenComparing(i -> i.getTeam() == null ? "" : i.getTeam().getName())
                .thenComparing(i -> i.getProfile().getName(), String::compareToIgnoreCase));
        int total = players.size();
        if (total > 80) players = players.subList(0, 80);
        int columns = Math.max(1, (players.size() + 19) / 20), rows = Math.max(1, (players.size() + columns - 1) / columns);
        List<Component> names = new ArrayList<>();
        int longest = 60;
        for (PlayerInfo i : players) {
            Component name = Draw.wrap(mc.gui.getTabList().getNameForDisplay(i));
            names.add(name);
            longest = Math.max(longest, mc.font.width(name));
        }
        int screen = g.guiWidth(), cell = Math.min(longest + 50, (screen - 40) / columns - 4);
        int width = Math.max(150, columns * (cell + 4) - 4);
        var top = header == null ? null : mc.font.split(Draw.wrap(header), Math.max(width, screen / 2));
        var bottom = footer == null ? null : mc.font.split(Draw.wrap(footer), Math.max(width, screen / 2));
        if (top != null) for (var l : top) width = Math.max(width, mc.font.width(l));
        if (bottom != null) for (var l : bottom) width = Math.max(width, mc.font.width(l));
        int topH = top == null ? 0 : top.size() * 9 + 5, bottomH = bottom == null ? 0 : bottom.size() * 9 + 5;
        int height = 23 + topH + rows * 12 + bottomH, a = Theme.at(0), b = Theme.at(0.35);
        float x = (screen - width) / 2f, y = 10 - (1 - tabAnim) * 16, bx = (screen - columns * (cell + 4) + 4) / 2f, by = y + 14 + topH;

        Draw.panel(g, x - 8, y - 4, width + 16, height, a, b);
        for (int i = 0; i < players.size(); i++) {
            float px = bx + i / rows * (cell + 4), py = by + i % rows * 12;
            boolean me = players.get(i).getProfile().getId().equals(mc.player.getUUID());
            if (me) Draw.roundH(g, px, py, cell, 11, 3, Draw.alpha(a, 0.45f), Draw.alpha(b, 0.25f));
            else Draw.round(g, px, py, cell, 11, 3, 0x14FFFFFF);
        }
        Draw.text(g, "Игроки", x, y + 1, 0xFF000000 | a);
        String count = String.valueOf(total);
        Draw.text(g, count, x + width - Draw.width(count), y + 1, WHITE);
        g.flush();
        for (int i = 0; i < players.size(); i++)
            PlayerFaceRenderer.draw(g, players.get(i).getSkin(), (int) (bx + i / rows * (cell + 4)) + 2, (int) (by + i % rows * 12) + 1, 9);
        var mat = g.pose().last().pose();
        for (int i = 0; i < players.size(); i++) {
            float px = bx + i / rows * (cell + 4), py = by + i % rows * 12 + 2;
            boolean ghost = players.get(i).getGameMode() == GameType.SPECTATOR;
            mc.font.drawInBatch(names.get(i), px + 14, py, ghost ? 0x90FFFFFF : 0xFFFFFFFF, false, mat, g.bufferSource(), Font.DisplayMode.NORMAL, 0, 15728880);
            int ms = players.get(i).getLatency();
            String text = ms + " ms";
            mc.font.drawInBatch(Draw.styled(text), px + cell - 3 - Draw.width(text), py, 0xFF000000 | Hud.health(Draw.clamp(1 - (ms - 40) / 260f)), false, mat, g.bufferSource(), Font.DisplayMode.NORMAL, 0, 15728880);
        }
        g.flush();
        if (top != null) for (int i = 0; i < top.size(); i++) g.drawCenteredString(mc.font, top.get(i), screen / 2, (int) y + 12 + i * 9, 0xFFFFFFFF);
        if (bottom != null) for (int i = 0; i < bottom.size(); i++) g.drawCenteredString(mc.font, bottom.get(i), screen / 2, (int) by + rows * 12 + 3 + i * 9, 0xFFFFFFFF);
    }

    // ---------- чат ----------

    /** фон одной строки чата; прозрачность и затухание остаются за игрой */
    public static void chatLine(GuiGraphics g, int x1, int y1, int x2, int y2, int color) {
        float a = (color >>> 24) / 255f;
        if (a <= 0) return;
        int dark = Draw.alpha(0x120F17, Math.min(1, a * 1.5f)), none = Draw.alpha(0x120F17, a * 0.25f);
        Draw.rect(g, x1, y1, x2 - x1, y2 - y1, dark, dark, none, none);
        // цвет зависит от высоты, полоски строк складываются в один градиент
        int up = Draw.alpha(Theme.at(y1 / 160.0), Math.min(1, a * 2)), down = Draw.alpha(Theme.at(y2 / 160.0), Math.min(1, a * 2));
        Draw.rect(g, x1, y1, 1.5f, y2 - y1, up, down, down, up);
        g.flush();
    }

    /** поле ввода */
    public static void chatInput(GuiGraphics g, int x1, int y1, int x2, int y2) {
        Draw.panel(g, x1, y1, x2 - x1, y2 - y1, Theme.at(0), Theme.at(0.35));
        g.flush();
    }
}
