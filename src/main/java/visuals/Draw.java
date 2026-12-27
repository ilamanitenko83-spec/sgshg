package visuals;

import java.util.HashMap;
import java.util.Map;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;

/**
 * Сглаженная 2D-графика: дробные координаты, градиенты и свечение.
 * Фигуры копятся в общий буфер. Текст и предметы сбрасывают его сами,
 * а перед blit и scissor нужно вызвать g.flush().
 */
public class Draw {
    static float dt = 0.016f; // секунды с прошлого кадра
    static int frame; // номер отрезка в 8 мс, по нему обновляются таблицы цветов
    private static long last = System.nanoTime();
    private static final Map<String, Float> keys = new HashMap<>();

    static void frame() {
        long now = System.nanoTime();
        dt = Math.min(0.1f, (now - last) / 1e9f);
        last = now;
        frame = (int) (now / 8_000_000L);
    }

    /** плавное приближение значения к цели, не зависит от FPS */
    static float ease(float current, float target, float speed) {
        return current + (target - current) * (1 - (float) Math.exp(-speed * dt));
    }

    static float clamp(float v) { return Math.max(0, Math.min(1, v)); }

    /** мягкий перелёт за цель и возврат */
    static float back(float t) {
        t = clamp(t) - 1;
        return 1 + 2.4f * t * t * t + 1.4f * t * t;
    }

    static float pressed(String key, boolean down) {
        float v = ease(keys.getOrDefault(key, 0f), down ? 1 : 0, 20);
        keys.put(key, v);
        return v;
    }

    static int mix(int a, int b, float t) {
        int out = 0;
        for (int shift = 0; shift <= 24; shift += 8) {
            int x = a >>> shift & 255, y = b >>> shift & 255;
            out |= (int) (x + (y - x) * t) << shift;
        }
        return out;
    }

    /** непрозрачный цвет с заданной альфой 0..1 */
    static int alpha(int rgb, float a) { return (int) (clamp(a) * 255) << 24 | rgb & 0xFFFFFF; }

    /** умножить имеющуюся альфу */
    static int fade(int argb, float a) { return (int) ((argb >>> 24) * clamp(a)) << 24 | argb & 0xFFFFFF; }

    // ---------- геометрия ----------

    private static VertexConsumer vc;
    private static Matrix4f mat;

    private static void begin(GuiGraphics g) {
        vc = g.bufferSource().getBuffer(RenderType.gui());
        mat = g.pose().last().pose();
    }

    private static void v(float x, float y, int c) { vc.addVertex(mat, x, y, 0).setColor(c); }

    /** один физический пиксель в координатах интерфейса */
    private static float pixel() { return 1f / (float) Math.max(1, Minecraft.getInstance().getWindow().getGuiScale()); }

    /** углы: левый верх, левый низ, правый низ, правый верх */
    static void rect(GuiGraphics g, float x, float y, float w, float h, int tl, int bl, int br, int tr) {
        if (w <= 0 || h <= 0) return;
        begin(g);
        v(x, y, tl); v(x, y + h, bl); v(x + w, y + h, br); v(x + w, y, tr);
    }

    /** произвольный четырёхугольник: левый верх, левый низ, правый низ, правый верх */
    static void quad(GuiGraphics g, float x1, float y1, int c1, float x2, float y2, int c2, float x3, float y3, int c3, float x4, float y4, int c4) {
        begin(g);
        v(x1, y1, c1); v(x2, y2, c2); v(x3, y3, c3); v(x4, y4, c4);
    }

    // контур скруглённой фигуры: точка = центр угла + нормаль * радиус
    private static final float[] ccx = new float[80], ccy = new float[80], nx = new float[80], ny = new float[80];
    private static int points;

    // синусы для скруглений посчитаны заранее: [число делений][точка][cos, sin]
    private static final float[][][] ARC = new float[17][][];

    private static float[][] arcTable(int n) {
        if (ARC[n] != null) return ARC[n];
        float[][] t = new float[4 * (n + 1)][2];
        for (int corner = 0, k = 0; corner < 4; corner++) for (int i = 0; i <= n; i++, k++) {
            double a = Math.toRadians(270 - corner * 90 - 90.0 * i / n);
            t[k][0] = (float) Math.cos(a);
            t[k][1] = (float) Math.sin(a);
        }
        return ARC[n] = t;
    }

    private static void outline(float x, float y, float w, float h, float r) {
        int n = Math.max(2, Math.min(16, (int) (r * (Theme.quality() == 2 ? 1.2f : 0.7f)) + 2));
        float[][] table = arcTable(n);
        points = 0;
        for (int corner = 0; corner < 4; corner++) {
            float cx = corner < 2 ? x + r : x + w - r, cy = corner == 0 || corner == 3 ? y + r : y + h - r;
            for (int i = 0; i <= n; i++) {
                ccx[points] = cx; ccy[points] = cy;
                nx[points] = table[points][0]; ny[points] = table[points][1];
                points++;
            }
        }
    }

    private static int corner(float x, float y, float w, float h, float px, float py, int tl, int bl, int br, int tr) {
        float u = clamp((px - x) / w), t = clamp((py - y) / h);
        if (tl == tr && bl == br) return tl == bl ? tl : mix(tl, bl, t);
        if (tl == bl && tr == br) return mix(tl, tr, u);
        return mix(mix(tl, tr, u), mix(bl, br, u), t);
    }

    /** кольцо вдоль контура между двумя отступами */
    private static void band(float x, float y, float w, float h, float r, float in, float out, float ain, float aout, int tl, int bl, int br, int tr) {
        for (int i = 0; i < points; i++) {
            int j = (i + 1) % points;
            float ri = Math.max(0, r + in), ro = Math.max(0, r + out);
            float ax = ccx[i] + nx[i] * r, ay = ccy[i] + ny[i] * r, bx = ccx[j] + nx[j] * r, by = ccy[j] + ny[j] * r;
            int ca = corner(x, y, w, h, ax, ay, tl, bl, br, tr), cb = corner(x, y, w, h, bx, by, tl, bl, br, tr);
            v(ccx[i] + nx[i] * ri, ccy[i] + ny[i] * ri, fade(ca, ain));
            v(ccx[i] + nx[i] * ro, ccy[i] + ny[i] * ro, fade(ca, aout));
            v(ccx[j] + nx[j] * ro, ccy[j] + ny[j] * ro, fade(cb, aout));
            v(ccx[j] + nx[j] * ri, ccy[j] + ny[j] * ri, fade(cb, ain));
        }
    }

    static void round(GuiGraphics g, float x, float y, float w, float h, float r, int tl, int bl, int br, int tr) {
        if (w <= 0 || h <= 0) return;
        r = Math.max(0.5f, Math.min(r, Math.min(w, h) / 2));
        begin(g);
        outline(x, y, w, h, r);
        float aa = pixel() / 2, inner = Math.max(0, r - aa);
        float mx = x + w / 2, my = y + h / 2;
        int cc = corner(x, y, w, h, mx, my, tl, bl, br, tr);
        for (int i = 0; i < points; i++) {
            int j = (i + 1) % points;
            float ax = ccx[i] + nx[i] * inner, ay = ccy[i] + ny[i] * inner, bx = ccx[j] + nx[j] * inner, by = ccy[j] + ny[j] * inner;
            int cb = corner(x, y, w, h, bx, by, tl, bl, br, tr);
            v(mx, my, cc);
            v(ax, ay, corner(x, y, w, h, ax, ay, tl, bl, br, tr));
            v(bx, by, cb);
            v(bx, by, cb);
        }
        band(x, y, w, h, r, -aa, aa, 1, 0, tl, bl, br, tr);
    }

    static void round(GuiGraphics g, float x, float y, float w, float h, float r, int color) { round(g, x, y, w, h, r, color, color, color, color); }

    /** градиент слева направо */
    static void roundH(GuiGraphics g, float x, float y, float w, float h, float r, int left, int right) { round(g, x, y, w, h, r, left, left, right, right); }

    /** мягкое свечение наружу от фигуры */
    static void glow(GuiGraphics g, float x, float y, float w, float h, float r, float size, int left, int right) {
        if (w <= 0 || h <= 0 || size <= 0) return;
        r = Math.max(0.5f, Math.min(r, Math.min(w, h) / 2));
        begin(g);
        outline(x, y, w, h, r);
        int steps = 2 + Theme.quality();
        for (int i = 0; i < steps; i++) {
            float a = (float) i / steps, b = (float) (i + 1) / steps;
            band(x, y, w, h, r, a * size, b * size, (1 - a) * (1 - a), (1 - b) * (1 - b), left, left, right, right);
        }
    }

    /** сглаженная рамка внутри фигуры */
    static void border(GuiGraphics g, float x, float y, float w, float h, float r, float t, int left, int right) {
        if (w <= 0 || h <= 0) return;
        r = Math.max(0.5f, Math.min(r, Math.min(w, h) / 2));
        begin(g);
        outline(x, y, w, h, r);
        float aa = pixel() / 2;
        band(x, y, w, h, r, -aa, aa, 1, 0, left, left, right, right);
        band(x, y, w, h, r, -t, -aa, 1, 1, left, left, right, right);
        band(x, y, w, h, r, -t - aa * 2, -t, 0, 1, left, left, right, right);
    }

    static void disc(GuiGraphics g, float cx, float cy, float r, int c) { round(g, cx - r, cy - r, r * 2, r * 2, r, c); }

    /** толстая сглаженная линия */
    static void line(GuiGraphics g, float x1, float y1, float x2, float y2, float t, int c1, int c2) {
        float dx = x2 - x1, dy = y2 - y1, len = (float) Math.sqrt(dx * dx + dy * dy);
        if (len < 1e-4f) return;
        begin(g);
        float px = dy / len, py = -dx / len, aa = pixel() / 2, in = Math.max(0, t / 2 - aa), out = t / 2 + aa;
        float[] o = {out, in, -in, -out};
        float[] al = {0, 1, 1, 0};
        for (int i = 0; i < 3; i++) {
            v(x1 + px * o[i], y1 + py * o[i], fade(c1, al[i]));
            v(x1 + px * o[i + 1], y1 + py * o[i + 1], fade(c1, al[i + 1]));
            v(x2 + px * o[i + 1], y2 + py * o[i + 1], fade(c2, al[i + 1]));
            v(x2 + px * o[i], y2 + py * o[i], fade(c2, al[i]));
        }
    }

    /** дуга; углы в долях круга, 0 = верх, по часовой */
    static void arc(GuiGraphics g, float cx, float cy, float r, float t, float from, float to, int c1, int c2) {
        if (to <= from) return;
        begin(g);
        int n = Math.max(3, (int) ((to - from) * Math.max(24, r * 1.5f)));
        float aa = pixel() / 2;
        float[] o = {r - t / 2 - aa, r - t / 2 + aa, r + t / 2 - aa, r + t / 2 + aa};
        float[] al = {0, 1, 1, 0};
        for (int i = n; i > 0; i--) {
            float ta = (float) i / n, tb = (float) (i - 1) / n;
            double a = (from + (to - from) * ta) * Math.PI * 2 - Math.PI / 2, b = (from + (to - from) * tb) * Math.PI * 2 - Math.PI / 2;
            float ax = (float) Math.cos(a), ay = (float) Math.sin(a), bx = (float) Math.cos(b), by = (float) Math.sin(b);
            int ca = mix(c1, c2, ta), cb = mix(c1, c2, tb);
            for (int k = 0; k < 3; k++) {
                v(cx + ax * o[k], cy + ay * o[k], fade(ca, al[k]));
                v(cx + ax * o[k + 1], cy + ay * o[k + 1], fade(ca, al[k + 1]));
                v(cx + bx * o[k + 1], cy + by * o[k + 1], fade(cb, al[k + 1]));
                v(cx + bx * o[k], cy + by * o[k], fade(cb, al[k]));
            }
        }
    }

    /** настоящая виньетка: темнее к углам, центр чистый */
    static void vignette(GuiGraphics g, int w, int h, float power, int rgb) {
        if (power <= 0.004f) return;
        begin(g);
        int nxs = 24, nys = 14;
        for (int i = 0; i < nxs; i++) for (int j = 0; j < nys; j++) {
            float x1 = (float) i / nxs, x2 = (float) (i + 1) / nxs, y1 = (float) j / nys, y2 = (float) (j + 1) / nys;
            int a = shade(x1, y1, power, rgb), b = shade(x1, y2, power, rgb), c = shade(x2, y2, power, rgb), d = shade(x2, y1, power, rgb);
            if ((a | b | c | d) >>> 24 == 0) continue;
            v(x1 * w, y1 * h, a); v(x1 * w, y2 * h, b); v(x2 * w, y2 * h, c); v(x2 * w, y1 * h, d);
        }
    }

    private static int shade(float x, float y, float power, int rgb) {
        float dx = x * 2 - 1, dy = y * 2 - 1, d = clamp(((float) Math.sqrt(dx * dx + dy * dy) - 0.55f) / 0.86f);
        return alpha(rgb, d * d * (3 - 2 * d) * power * 0.85f);
    }

    // ---------- текст ----------

    private record Line(String s, Matrix4f mat, int color, boolean shadow) { }
    private static final java.util.List<Line> lines = new java.util.ArrayList<>();
    private static boolean defer;

    /** пока включено, текст копится: сначала одним куском уходят все фигуры, потом весь текст */
    static void hold() { lines.clear(); defer = true; }

    static void release(GuiGraphics g) {
        defer = false;
        g.flush();
        var font = Minecraft.getInstance().font;
        for (Line l : lines) font.drawInBatch(styled(l.s), 0f, 0f, l.color, l.shadow, l.mat, g.bufferSource(),
                net.minecraft.client.gui.Font.DisplayMode.NORMAL, 0, 15728880);
        lines.clear();
        g.flush();
    }

    static void text(GuiGraphics g, String s, float x, float y, float scale, int color, boolean shadow) {
        if (color >>> 24 < 8) return; // шрифт игры рисует почти прозрачное как непрозрачное
        if (defer) {
            g.pose().pushPose();
            g.pose().translate(x, y, 0);
            g.pose().scale(scale, scale, 1);
            lines.add(new Line(s, new Matrix4f(g.pose().last().pose()), color, shadow));
            g.pose().popPose();
            return;
        }
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(scale, scale, 1);
        g.drawString(Minecraft.getInstance().font, styled(s), 0, 0, color, shadow);
        g.pose().popPose();
    }

    static void text(GuiGraphics g, String s, float x, float y, int color) { text(g, s, x, y, 1, color, false); }

    private static final Map<String, Integer> widths = new HashMap<>();
    private static final Map<String, Component> ready = new HashMap<>();
    private static final Map<Integer, ResourceLocation> SERIF = new HashMap<>();
    private static long widthsAt;
    private static int fontScale;

    static void fontChanged() { widths.clear(); ready.clear(); }

    private static boolean serif() { return Visuals.m("Theme").get("Font") < 0.5f; }

    /** шрифт сглажен под масштаб интерфейса: на каждый масштаб своя заготовка */
    private static ResourceLocation serifFont() {
        int scale = (int) Math.round(Minecraft.getInstance().getWindow().getGuiScale()), k = scale <= 1 ? 1 : scale <= 4 ? scale : 6;
        if (k != fontScale) { fontScale = k; fontChanged(); }
        return SERIF.computeIfAbsent(k, n -> ResourceLocation.fromNamespaceAndPath("myvisuals", "serif" + n));
    }

    /** строка нашим шрифтом */
    static Component styled(String s) {
        if (!serif()) return ready.computeIfAbsent(s, Component::literal);
        ResourceLocation font = serifFont();
        Component c = ready.get(s);
        // шрифт и так жирный, код жирности только раздвоил бы буквы
        if (c == null) ready.put(s, c = Component.literal(s.replace("§l", "")).withStyle(st -> st.withFont(font)));
        return c;
    }

    /** готовый текст игры нашим шрифтом, цвета и стили внутри сохраняются */
    static MutableComponent wrap(Component c) {
        if (!serif()) return c.copy();
        ResourceLocation font = serifFont();
        return Component.empty().withStyle(st -> st.withFont(font)).append(c);
    }

    /** ширина строк запоминается; раз в пару секунд кэш сбрасывается */
    static int width(String s) {
        long now = System.currentTimeMillis();
        if (now - widthsAt > 2000) { fontChanged(); widthsAt = now; }
        Component c = styled(s); // может сбросить кэш при смене масштаба
        Integer w = widths.get(s);
        if (w == null) widths.put(s, w = Minecraft.getInstance().font.width(c));
        return w;
    }

    /** начало строки, которое помещается в ширину */
    static String cut(String s, int w) {
        if (width(s) <= w) return s;
        int low = 0, high = s.length();
        while (low < high) {
            int mid = (low + high + 1) / 2;
            if (width(s.substring(0, mid)) <= w) low = mid; else high = mid - 1;
        }
        return s.substring(0, low);
    }

    /** стеклянная плашка HUD: тень, тёмный фон, тонкая градиентная рамка */
    static void panel(GuiGraphics g, float x, float y, float w, float h, int left, int right) {
        Module t = Visuals.m("Theme");
        float r = Math.min(t.get("Rounding"), h / 2), glow = t.get("Glow");
        glow(g, x, y, w, h, r, 3 + 4 * glow, alpha(left, 0.38f * glow), alpha(right, 0.38f * glow));
        float bg = t.get("Opacity");
        round(g, x, y, w, h, r, alpha(0x17131C, bg), alpha(0x0C0A10, bg), alpha(0x0C0A10, bg), alpha(0x17131C, bg));
        border(g, x, y, w, h, r, 0.5f, alpha(left, 0.75f), alpha(right, 0.75f));
    }

    static int hsv(float h, float s, float v) { return Mth.hsvToRgb(h - (float) Math.floor(h), s, v) & 0xFFFFFF; }
}
