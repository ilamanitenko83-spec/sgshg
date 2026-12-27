package visuals;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

public class World {
    private record Stamp(Vec3 pos, long time) { }
    private static final ArrayDeque<Stamp> jumps = new ArrayDeque<>(), trail = new ArrayDeque<>();
    private static boolean wasGround = true;

    static Vec3 cam = Vec3.ZERO, right = new Vec3(1, 0, 0), up = new Vec3(0, 1, 0), look = new Vec3(0, 0, 1);
    /** плотные цвета и прибавляющееся к картинке свечение */
    static Batch solid, glow;
    // мир, то что надето на игрока, метка на цели и то, что обязано обновляться каждый кадр
    private static final Group ground = new Group(), wearing = new Group(), marked = new Group(), live = new Group();
    private static long built;
    private static Vec3 builtCam = Vec3.ZERO, builtLook = Vec3.ZERO;
    private static boolean builtThird, builtAny;

    static void register() {
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            var p = mc.player;
            if (p == null) { jumps.clear(); trail.clear(); motes.clear(); Projectiles.clear(); Fx.clear(); espTarget = null; smooth = null; return; }
            if (mc.level != null) { Projectiles.tick(mc); Fx.tick(mc); }
            long now = System.currentTimeMillis();
            if (wasGround && !p.onGround() && p.getY() > p.yOld) jumps.add(new Stamp(new Vec3(p.xOld, p.yOld, p.zOld), now));
            wasGround = p.onGround();
            trail.add(new Stamp(p.position(), now));
            long life = (long) (Visuals.m("Trails").get("Length") * 1000);
            while (!trail.isEmpty() && now - trail.peek().time > life) trail.poll();
            while (!jumps.isEmpty() && now - jumps.peek().time > 3000) jumps.poll();
        });
        WorldRenderEvents.BLOCK_OUTLINE.register((ctx, outline) -> !Visuals.on("BlockOverlay"));
        WorldRenderEvents.AFTER_TRANSLUCENT.register(World::render);
    }

    // ---------- кирпичики ----------

    static void quad(Vec3 a, Vec3 b, Vec3 c, Vec3 d, int argb1, int argb2) { solid.quad(a, b, c, d, argb1, argb1, argb2, argb2); }

    static Vec3 ring(Vec3 c, double r, double angle) { return c.add(Math.cos(angle) * r, 0, Math.sin(angle) * r); }

    /** точка в плоскости экрана */
    static Vec3 flat(Vec3 c, double x, double y) {
        return new Vec3(c.x + right.x * x + up.x * y, c.y + right.y * x + up.y * y, c.z + right.z * x + up.z * y);
    }

    // точки ломаной относительно камеры и поперечный вектор каждой; массивы общие, без мусора в памяти
    private static double[] px = new double[256], py = new double[256], pz = new double[256], wid = new double[256];
    private static double[] sx = new double[256], sy = new double[256], sz = new double[256];
    private static int[] cols = new int[256];
    private static int count;

    /** ломаная копится точками, а затем рисуется одной лентой без швов на стыках */
    static void point(Vec3 p, double width, int argb) {
        if (count == cols.length) {
            int n = count * 2;
            px = java.util.Arrays.copyOf(px, n); py = java.util.Arrays.copyOf(py, n); pz = java.util.Arrays.copyOf(pz, n);
            sx = java.util.Arrays.copyOf(sx, n); sy = java.util.Arrays.copyOf(sy, n); sz = java.util.Arrays.copyOf(sz, n);
            wid = java.util.Arrays.copyOf(wid, n);
            cols = java.util.Arrays.copyOf(cols, n);
        }
        px[count] = p.x - cam.x; py[count] = p.y - cam.y; pz[count] = p.z - cam.z;
        wid[count] = width; cols[count++] = argb;
    }

    /** неон: светлая сердцевина и мягкий ореол, лента всегда лицом к камере */
    static void stroke(boolean closed) {
        int n = count;
        count = 0;
        if (n < 2) return;
        double lx = right.x, ly = right.y, lz = right.z;
        for (int i = 0; i < n; i++) {
            int a = i > 0 ? i - 1 : closed ? n - 1 : 0, b = i < n - 1 ? i + 1 : closed ? 0 : n - 1;
            double dx = px[b] - px[a], dy = py[b] - py[a], dz = pz[b] - pz[a];
            // камера стоит в нуле, поэтому направление на неё это минус сама точка
            double cx = dz * py[i] - dy * pz[i], cy = dx * pz[i] - dz * px[i], cz = dy * px[i] - dx * py[i];
            double len = Math.sqrt(cx * cx + cy * cy + cz * cz);
            if (len > 1e-6) { lx = cx / len; ly = cy / len; lz = cz / len; }
            sx[i] = lx * wid[i]; sy[i] = ly * wid[i]; sz[i] = lz * wid[i];
        }
        float halo = halo(), power = 0.45f * halo;
        double spread = 4.5 * (0.6 + halo);
        boolean soft = Theme.quality() > 0 && halo > 0.01f;
        for (int i = 0; i < (closed ? n : n - 1); i++) {
            int j = i + 1 == n ? 0 : i + 1, ca = cols[i], cb = cols[j];
            if ((ca | cb) >>> 24 == 0) continue;
            int ha = Draw.fade(ca, power), hb = Draw.fade(cb, power);
            if (soft) { // ореол в две ступени: ярче у линии, дальше быстро тает
                int qa = Draw.fade(ha, 0.3f), qb = Draw.fade(hb, 0.3f);
                for (int s = -1; s <= 1; s += 2) {
                    strip(glow, i, j, 0, s * spread * 0.45, ha, hb, qb, qa);
                    strip(glow, i, j, s * spread * 0.45, s * spread, qa, qb, cb & 0xFFFFFF, ca & 0xFFFFFF);
                }
            } else if (halo > 0.01f) for (int s = -1; s <= 1; s += 2)
                strip(glow, i, j, 0, s * spread * 0.7, ha, hb, cb & 0xFFFFFF, ca & 0xFFFFFF);
            int wa = Draw.mix(ca, ca & 0xFF000000 | 0xFFFFFF, 0.18f), wb = Draw.mix(cb, cb & 0xFF000000 | 0xFFFFFF, 0.18f);
            strip(solid, i, j, -1, 1, wa, wb, wb, wa);
        }
    }

    /** полоса вдоль отрезка i-j между двумя отступами от его оси */
    private static void strip(Batch to, int i, int j, double from, double till, int c1, int c2, int c3, int c4) {
        to.near(px[i] + sx[i] * from, py[i] + sy[i] * from, pz[i] + sz[i] * from, c1);
        to.near(px[j] + sx[j] * from, py[j] + sy[j] * from, pz[j] + sz[j] * from, c2);
        to.near(px[j] + sx[j] * till, py[j] + sy[j] * till, pz[j] + sz[j] * till, c3);
        to.near(px[i] + sx[i] * till, py[i] + sy[i] * till, pz[i] + sz[i] * till, c4);
    }

    /** отдельный прямой отрезок */
    static void neon(Vec3 a, Vec3 b, double w, int ca, int cb) {
        point(a, w, ca);
        point(b, w, cb);
        stroke(false);
    }

    private static float halo() { return Visuals.m("Theme").get("Glow"); }

    private static final double[][] COS = new double[13][], SIN = new double[13][];
    static {
        for (int n = 3; n <= 12; n++) {
            COS[n] = new double[n + 1]; SIN[n] = new double[n + 1];
            for (int i = 0; i <= n; i++) { COS[n][i] = Math.cos(i * Math.PI * 2 / n); SIN[n][i] = Math.sin(i * Math.PI * 2 / n); }
        }
    }

    /** круг лицом к камере, от цвета в центре к цвету на краю */
    static void disc(Batch to, Vec3 c, double r, int n, int inner, int outer) {
        double x = c.x - cam.x, y = c.y - cam.y, z = c.z - cam.z;
        double[] cos = COS[n], sin = SIN[n];
        for (int i = 0; i < n; i += 2) { // один четырёхугольник закрывает сразу два сектора
            to.near(x, y, z, inner);
            for (int k = i; k <= i + 2; k++) {
                double u = cos[k] * r, v = sin[k] * r;
                to.near(x + right.x * u + up.x * v, y + right.y * u + up.y * v, z + right.z * u + up.z * v, outer);
            }
        }
    }

    /** то, что за спиной, не строим вовсе */
    static boolean behind(Vec3 p, double margin) {
        return (p.x - cam.x) * look.x + (p.y - cam.y) * look.y + (p.z - cam.z) * look.z < -margin;
    }

    /** светящийся шарик */
    static void orb(Vec3 c, double r, int argb) {
        if (argb >>> 24 == 0 || behind(c, r)) return;
        // мелкому на экране шарику хватает шести граней
        double dx = c.x - cam.x, dy = c.y - cam.y, dz = c.z - cam.z, far = Math.sqrt(dx * dx + dy * dy + dz * dz) / Math.max(0.01, r);
        int n = far > 70 || Theme.quality() == 0 ? 6 : 10;
        disc(glow, c, r, n, Draw.fade(argb, 0.6f), argb & 0xFFFFFF);
        disc(solid, c, r * 0.45, n, Draw.mix(argb, argb & 0xFF000000 | 0xFFFFFF, 0.5f), argb & 0xFFFFFF);
    }

    /** четырёхлучевая звезда-блик */
    static void sparkle(Vec3 c, double r, double turn, int argb) {
        if (argb >>> 24 == 0 || behind(c, r)) return;
        int core = Draw.mix(argb, argb & 0xFF000000 | 0xFFFFFF, 0.55f), edge = argb & 0xFFFFFF;
        for (int i = 0; i < 4; i++) {
            double a = turn + i * Math.PI / 2, s = r * 0.16;
            Vec3 tip = flat(c, Math.cos(a) * r, Math.sin(a) * r);
            Vec3 l = flat(c, Math.cos(a + Math.PI / 4) * s, Math.sin(a + Math.PI / 4) * s), q = flat(c, Math.cos(a - Math.PI / 4) * s, Math.sin(a - Math.PI / 4) * s);
            solid.quad(c, l, tip, q, core, core, Draw.fade(argb, 0.3f), core);
        }
        glowDisc(c, r * 0.9, Draw.fade(argb, 0.35f), edge);
    }

    private static void glowDisc(Vec3 c, double r, int inner, int outer) { disc(glow, c, r, 12, inner, outer); }

    /** плоское кольцо на земле с ореолом в обе стороны */
    private static void circle(Vec3 c, double r, double width, float alpha, Module m, double shift) {
        int n = 32 + 16 * Theme.quality();
        for (int i = 0; i < n; i++) {
            double a = i * Math.PI * 2 / n, b = (i + 1) * Math.PI * 2 / n;
            int ca = Draw.alpha(m.rgb(shift + (double) i / n), alpha), cb = Draw.alpha(m.rgb(shift + (double) (i + 1) / n), alpha);
            Vec3 ma = ring(c, r, a), mb = ring(c, r, b);
            Vec3 oa = ring(c, r + width, a), ob = ring(c, r + width, b), ia = ring(c, Math.max(0, r - width * 1.6), a), ib = ring(c, Math.max(0, r - width * 1.6), b);
            solid.quad(ma, mb, ob, oa, Draw.fade(ca, 0.8f), Draw.fade(cb, 0.8f), cb & 0xFFFFFF, ca & 0xFFFFFF);
            solid.quad(ma, mb, ib, ia, Draw.fade(ca, 0.8f), Draw.fade(cb, 0.8f), cb & 0xFFFFFF, ca & 0xFFFFFF);
            glow.quad(ma, mb, ib, ia, Draw.fade(ca, 0.45f), Draw.fade(cb, 0.45f), cb & 0xFFFFFF, ca & 0xFFFFFF);
            glow.quad(ma, mb, ob, oa, Draw.fade(ca, 0.45f), Draw.fade(cb, 0.45f), cb & 0xFFFFFF, ca & 0xFFFFFF);
        }
    }

    /** магический круг: два кольца, две фигуры и бегущие засечки */
    static void rune(Vec3 c, double r, double turn, float alpha, Module m) {
        for (int k = 0; k < 2; k++) {
            double rr = k == 0 ? r : r * 0.8;
            for (int i = 0; i < 56; i++) point(ring(c, rr, i * Math.PI / 28), 0.011, Draw.alpha(m.rgb(i / 56.0), alpha));
            stroke(true);
            for (int i = 0; i < 3; i++) {
                double a = turn + k * Math.PI / 3 + i * Math.PI * 2 / 3, b = a + Math.PI * 2 / 3;
                neon(ring(c, r * 0.8, a), ring(c, r * 0.8, b), 0.011, Draw.alpha(m.rgb(i / 3.0), alpha), Draw.alpha(m.rgb((i + 1) / 3.0), alpha));
            }
        }
        for (int i = 0; i < 12; i++) {
            double a = -turn * 0.6 + i * Math.PI / 6;
            int col = Draw.alpha(m.rgb(i / 12.0), alpha);
            neon(ring(c, r * 0.84, a), ring(c, r * (i % 3 == 0 ? 0.97 : 0.91), a), 0.014, col, col);
        }
    }

    /** рёбра коробки; part меньше половины оставляет только уголки */
    static void box(AABB b, double w, double part, Module m, float alpha) {
        Vec3[] v = new Vec3[8];
        for (int i = 0; i < 8; i++) v[i] = new Vec3((i & 1) == 0 ? b.minX : b.maxX, (i & 2) == 0 ? b.minY : b.maxY, (i & 4) == 0 ? b.minZ : b.maxZ);
        for (int i = 0; i < 8; i++) for (int bit = 1; bit < 8; bit <<= 1) {
            if ((i & bit) != 0) continue;
            int j = i | bit;
            int ci = tone(m, i, alpha), cj = tone(m, j, alpha);
            if (part >= 0.5) neon(v[i], v[j], w, ci, cj);
            else {
                neon(v[i], v[i].lerp(v[j], part), w, ci, ci);
                neon(v[j], v[j].lerp(v[i], part), w, cj, cj);
            }
        }
    }

    /** цвет вершины: переливается снизу вверх и вокруг */
    private static int tone(Module m, int corner, float alpha) {
        return Draw.alpha(m.rgb(((corner & 2) != 0 ? 0.35 : 0) + ((corner & 1) + (corner >> 2)) * 0.12), alpha);
    }

    static void fill(AABB b, float alpha, Module m) {
        if (alpha <= 0.004f) return;
        Vec3[] v = new Vec3[8];
        int[] c = new int[8];
        for (int i = 0; i < 8; i++) {
            v[i] = new Vec3((i & 1) == 0 ? b.minX : b.maxX, (i & 2) == 0 ? b.minY : b.maxY, (i & 4) == 0 ? b.minZ : b.maxZ);
            c[i] = tone(m, i, alpha);
        }
        int[][] faces = {{0, 1, 5, 4}, {2, 3, 7, 6}, {0, 1, 3, 2}, {4, 5, 7, 6}, {0, 4, 6, 2}, {1, 5, 7, 3}};
        for (int[] f : faces) solid.quad(v[f[0]], v[f[1]], v[f[2]], v[f[3]], c[f[0]], c[f[1]], c[f[2]], c[f[3]]);
    }

    private static AABB smooth;

    private static AABB lerp(AABB a, AABB b, double t) {
        return new AABB(a.minX + (b.minX - a.minX) * t, a.minY + (b.minY - a.minY) * t, a.minZ + (b.minZ - a.minZ) * t,
                a.maxX + (b.maxX - a.maxX) * t, a.maxY + (b.maxY - a.maxY) * t, a.maxZ + (b.maxZ - a.maxZ) * t);
    }

    /** видимость проверяется лучом по блокам, это дорого; ответ живёт 50-65 мс, у разных существ обновляется в разные кадры */
    private static final java.util.HashMap<Integer, long[]> seen = new java.util.HashMap<>();

    static boolean sees(Minecraft mc, net.minecraft.world.entity.Entity e) {
        long now = System.currentTimeMillis();
        long[] s = seen.get(e.getId());
        if (s == null) {
            if (seen.size() > 512) seen.clear();
            seen.put(e.getId(), s = new long[2]);
        }
        if (now >= s[0]) {
            s[0] = now + 50 + (e.getId() & 15);
            s[1] = mc.player.hasLineOfSight(e) ? 1 : 0;
        }
        return s[1] == 1;
    }

    // ---------- кадр ----------

    private static void render(WorldRenderContext ctx) {
        Draw.frame();
        Minecraft mc = Minecraft.getInstance();
        PoseStack pose = ctx.matrixStack();
        if (mc.player == null || pose == null || !(ctx.consumers() instanceof MultiBufferSource.BufferSource buffers)) return;
        float delta = ctx.tickCounter().getGameTimeDeltaPartialTick(false);
        long now = System.currentTimeMillis();
        cam = ctx.camera().getPosition();
        var rv = ctx.camera().rotation().transform(new org.joml.Vector3f(1, 0, 0));
        var uv = ctx.camera().rotation().transform(new org.joml.Vector3f(0, 1, 0));
        right = new Vec3(rv.x, rv.y, rv.z);
        up = new Vec3(uv.x, uv.y, uv.z);
        var lv = ctx.camera().getLookVector();
        look = new Vec3(lv.x, lv.y, lv.z);
        boolean third = !mc.options.getCameraType().isFirstPerson();
        Vec3 me = mc.player.getPosition(delta);

        // формы эффектов меняются плавно, 60-240 раз в секунду достаточно; резкий поворот или телепорт перестраивает сразу
        long time = System.nanoTime();
        if (time - built >= 1_000_000_000L / Theme.worldRate() || third != builtThird || cam.distanceTo(builtCam) > 1
                || look.x * builtLook.x + look.y * builtLook.y + look.z * builtLook.z < 0.98) {
            float frameDt = Draw.dt;
            Draw.dt = Math.min(0.1f, (time - built) / 1e9f);
            built = time; builtCam = cam; builtLook = look; builtThird = third;
            build(mc, me, delta, now, third);
            Draw.dt = frameDt;
        }
        live.open(Vec3.ZERO);
        if (Visuals.on("Hitboxes")) hitboxes(mc, delta); // хитбоксы должны точно сидеть на мобах
        if (Visuals.on("SwordTrail")) Fx.swing(mc, me, delta, third);
        live.close();

        if (builtAny || live.visible()) {
            Matrix4f view = new Matrix4f(RenderSystem.getModelViewMatrix()).mul(pose.last().pose());
            Group.begin();
            ground.draw(view, Vec3.ZERO);
            wearing.draw(view, me);
            if (espTarget != null) marked.draw(view, espTarget.getPosition(delta));
            live.draw(view, Vec3.ZERO);
            Group.end();
        }
        // текст идёт последним, чтобы свечение его не закрывало
        boolean text = Extras.labels(mc, ctx, pose, buffers, delta);
        if (Visuals.on("Waypoints")) text |= Waypoints.labels(mc, ctx, pose, buffers);
        if (text) buffers.endBatch();
    }

    private static void build(Minecraft mc, Vec3 me, float delta, long now, boolean third) {
        ground.open(Vec3.ZERO);
        if (Visuals.on("JumpCircles")) jumpCircles(now);
        if (Visuals.on("Trails") && third) trail(me, now);
        if (Visuals.on("Ambience")) ambience(me, now); else motes.clear();
        if (Visuals.on("BlockOverlay") && mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK) {
            var pos = hit.getBlockPos();
            var shape = mc.level.getBlockState(pos).getShape(mc.level, pos);
            Module m = Visuals.m("BlockOverlay");
            if (!shape.isEmpty()) {
                AABB target = shape.bounds().move(pos).inflate(0.004);
                // плавный переезд обводки между блоками
                smooth = smooth == null || smooth.getCenter().distanceTo(target.getCenter()) > 6 ? target : lerp(smooth, target, 1 - Math.exp(-20 * Draw.dt));
                box(smooth, 0.006 * m.get("Width"), 1, m, 1);
                fill(smooth, m.get("Fill"), m);
            }
        }
        Fx.world(mc, delta, third);
        if (Visuals.on("PearlTrail")) Projectiles.world(delta);
        Extras.world(mc, delta);
        if (Visuals.on("Waypoints")) Waypoints.beams();
        ground.close();

        wearing.open(me);
        if (third) {
            if (Visuals.on("ChinaHat")) hat(me.add(0, mc.player.getBbHeight() + 0.05, 0));
            if (Visuals.on("Wings")) wings(mc, delta);
            if (Visuals.on("Cape")) Fx.cape(mc, me, delta);
            if (Visuals.on("Aura")) Extras.aura(me);
        }
        wearing.close();

        marked.open(Vec3.ZERO);
        esp(mc, delta, now);
        marked.open(espTarget == null ? Vec3.ZERO : espTarget.getPosition(delta));
        marked.close();
        builtAny = ground.visible() || wearing.visible() || marked.visible();
    }

    private static void hitboxes(Minecraft mc, float delta) {
        Module m = Visuals.m("Hitboxes");
        double part = m.pick("Style").equals("Corners") ? 0.22 : 1;
        for (var e : mc.level.getEntities(mc.player, mc.player.getBoundingBox().inflate(16))) {
            if (!(e instanceof LivingEntity living) || e.isInvisible() || behind(e.position(), 3) || !sees(mc, living)) continue;
            AABB b = e.getBoundingBox().move(e.getPosition(delta).subtract(e.position()));
            box(b, 0.006 * m.get("Width"), part, m, 1);
            fill(b, m.get("Fill"), m);
        }
    }

    private static void jumpCircles(long now) {
        Module m = Visuals.m("JumpCircles");
        for (Stamp s : jumps) {
            float age = (now - s.time) / (1000f * m.get("Time"));
            if (age >= 1) continue;
            float out = 1 - (1 - age) * (1 - age) * (1 - age), left = (1 - age) * (1 - age * 0.3f);
            double r = out * m.get("Radius"), w = m.get("Width");
            Vec3 c = s.pos.add(0, 0.03, 0);
            switch (m.pick("Style")) {
                case "Wave" -> {
                    for (int k = 0; k < 3; k++) {
                        float t = Draw.clamp(age * 1.4f - k * 0.18f);
                        if (t > 0 && t < 1) circle(c, (1 - (1 - t) * (1 - t)) * m.get("Radius"), w * 0.7, (1 - t) * 0.9f, m, k * 0.2);
                    }
                }
                case "Rune" -> rune(c, r, age * 2.5, Math.min(1, left * 1.6f), m);
                default -> {
                    circle(c, r, w, left, m, age);
                    // лёгкая стенка света по краю
                    for (int i = 0; i < 48; i++) {
                        double a = i * Math.PI / 24, b = (i + 1) * Math.PI / 24;
                        int col = Draw.alpha(m.rgb(age + i / 48.0), left * 0.3f);
                        Vec3 p = ring(c, r, a), q = ring(c, r, b);
                        glow.quad(p, q, q.add(0, 0.35 * left, 0), p.add(0, 0.35 * left, 0), col, col, col & 0xFFFFFF, col & 0xFFFFFF);
                    }
                }
            }
        }
    }

    private static void trail(Vec3 head, long now) {
        Module m = Visuals.m("Trails");
        double life = m.get("Length") * 1000, tall = m.get("Height");
        Vec3 prev = null;
        int before = 0;
        List<Stamp> list = new ArrayList<>(trail);
        list.add(new Stamp(head, now)); // конец следа приклеен к игроку и не отстаёт на тик
        for (Stamp s : list) {
            float fresh = Draw.clamp((float) (1 - (now - s.time) / life));
            // гасим возле тела, чтобы лента не проходила сквозь модель
            float near = Draw.clamp((float) (s.pos.distanceTo(head) - 0.25) / 0.6f);
            int col = Draw.alpha(m.rgb(s.time / 1500.0 % 1), fresh * near);
            if (prev != null && prev.distanceTo(s.pos) < 3 && prev.distanceTo(s.pos) > 1e-3) {
                Vec3 p = prev.add(0, 0.05, 0), q = s.pos.add(0, 0.05, 0), top = new Vec3(0, tall, 0), mid = new Vec3(0, tall / 2, 0);
                int a = Draw.fade(before, 0.5f), b = Draw.fade(col, 0.5f), a2 = Draw.fade(before, 0.12f), b2 = Draw.fade(col, 0.12f);
                solid.quad(p, q, q.add(mid), p.add(mid), a, b, b2, a2);
                solid.quad(p.add(mid), q.add(mid), q.add(top), p.add(top), a2, b2, b, a);
            }
            prev = s.pos;
            before = col;
        }
        for (double y : new double[]{0.05, 0.05 + tall}) { // светящиеся кромки ленты
            prev = null;
            for (Stamp s : list) {
                if (prev != null && prev.distanceTo(s.pos) < 1e-3) continue;
                if (prev != null && prev.distanceTo(s.pos) > 3) stroke(false);
                float fresh = Draw.clamp((float) (1 - (now - s.time) / life)), near = Draw.clamp((float) (s.pos.distanceTo(head) - 0.25) / 0.6f);
                point(s.pos.add(0, y, 0), 0.016, Draw.alpha(m.rgb(s.time / 1500.0 % 1), fresh * near));
                prev = s.pos;
            }
            stroke(false);
        }
    }

    private static void hat(Vec3 base) {
        Module m = Visuals.m("ChinaHat");
        double r = m.get("Size"), tall = m.get("Tall");
        Vec3 tip = base.add(0, tall, 0);
        int n = 48;
        for (int i = 0; i < n; i++) {
            double a = i * Math.PI * 2 / n, b = (i + 1) * Math.PI * 2 / n;
            int ca = m.rgb((double) i / n), cb = m.rgb((double) (i + 1) / n);
            Vec3 p = ring(base, r, a), q = ring(base, r, b);
            solid.quad(tip, tip, q, p, Draw.alpha(ca, 0.75f), Draw.alpha(ca, 0.75f), Draw.alpha(cb, 0.35f), Draw.alpha(ca, 0.35f));
            if (i % 6 == 0) glow.quad(tip, tip, ring(base, r, a + 0.03), ring(base, r, a - 0.03), Draw.alpha(ca, 0.7f), Draw.alpha(ca, 0.7f), Draw.alpha(ca, 0.2f), Draw.alpha(ca, 0.2f));
        }
        for (int i = 0; i < n; i++) point(ring(base, r, i * Math.PI * 2 / n), 0.013, Draw.alpha(m.rgb((double) i / n), 1));
        stroke(true);
    }

    private static void wings(Minecraft mc, float delta) {
        Module m = Visuals.m("Wings");
        var p = mc.player;
        double yaw = Math.toRadians(p.yBodyRotO + wrap(p.yBodyRot - p.yBodyRotO) * delta), size = m.get("Size");
        double time = System.currentTimeMillis() % 1_000_000 / 1000.0 * m.get("Speed");
        // в воздухе крылья раскрыты и машут чаще
        double open = 0.72 + 0.22 * Math.sin(time * (p.onGround() ? 2 : 6)) + (p.onGround() ? 0 : 0.2);
        Vec3 back = new Vec3(Math.sin(yaw), 0, -Math.cos(yaw)), side = new Vec3(Math.cos(yaw), 0, Math.sin(yaw));
        Vec3 root = p.getPosition(delta).add(back.scale(0.17)).add(0, p.getBbHeight() * 0.72, 0);
        double[] len = {1.15, 1.25, 1.15, 0.98, 0.78, 0.56}, lift = {0.85, 0.5, 0.18, -0.14, -0.46, -0.8};
        for (int s = -1; s <= 1; s += 2) {
            Vec3 dir = side.scale(s * Math.sin(open * 1.5)).add(back.scale(Math.cos(open * 1.5)));
            Vec3 from = root.add(side.scale(s * 0.08)), last = null, lastMid = null;
            Vec3[] edge = new Vec3[len.length];
            for (int i = 0; i < len.length; i++) {
                double l = len[i] * size, a = lift[i] + 0.12 * Math.sin(time * 2 - i * 0.5);
                Vec3 mid = from.add(dir.scale(Math.cos(a) * l * 0.55)).add(0, Math.sin(a) * l * 0.55 + 0.1 * size, 0);
                Vec3 tip = from.add(dir.scale(Math.cos(a) * l)).add(0, Math.sin(a) * l, 0);
                int root0 = Draw.alpha(m.rgb(0), 0.25f), c1 = Draw.alpha(m.rgb(0.2 + i * 0.06), 0.9f), c2 = Draw.alpha(m.rgb(0.45 + i * 0.06), 0.75f);
                point(from, 0.004, root0);
                point(from.lerp(mid, 0.5), 0.008, Draw.fade(c1, 0.6f));
                point(mid, 0.011, c1);
                point(tip, 0.006, c2);
                stroke(false);
                edge[i] = tip;
                if (last != null) { // перепонка между перьями
                    int f0 = Draw.fade(c1, 0.5f), f1 = Draw.fade(c1, 0.36f), f2 = Draw.fade(c2, 0.16f);
                    solid.quad(from, from, mid, lastMid, f0, f0, f1, f1);
                    solid.quad(lastMid, mid, tip, last, f1, f1, f2, f2);
                }
                last = tip; lastMid = mid;
            }
            // край крыла провисает между кончиками перьев
            for (int i = 0; i < edge.length; i++) {
                int c = Draw.alpha(m.rgb(0.45 + i * 0.06), 0.9f);
                point(edge[i], 0.01, c);
                if (i < edge.length - 1) for (int k = 1; k < 4; k++) {
                    double t = k / 4.0;
                    point(edge[i].lerp(edge[i + 1], t).lerp(from, 0.1 * Math.sin(t * Math.PI)), 0.01, c);
                }
            }
            stroke(false);
        }
    }

    static float wrap(float a) {
        a %= 360;
        return a > 180 ? a - 360 : a < -180 ? a + 360 : a;
    }

    // ---------- частицы вокруг игрока ----------

    private static class Mote { Vec3 pos; double seed; float age, life; }
    private static final List<Mote> motes = new ArrayList<>();
    private static final Random random = new Random();

    private static void ambience(Vec3 center, long now) {
        Module m = Visuals.m("Ambience");
        String type = m.pick("Type");
        int count = (int) m.get("Count") / (Theme.quality() == 0 ? 2 : 1);
        boolean falls = type.equals("Snow") || type.equals("Petals");
        while (motes.size() < count) {
            Mote q = new Mote();
            q.pos = center.add((random.nextDouble() - 0.5) * 22, random.nextDouble() * 9 - (falls ? 0 : 1.5), (random.nextDouble() - 0.5) * 22);
            q.seed = random.nextDouble() * 100;
            q.life = 4 + random.nextFloat() * 5;
            motes.add(q);
        }
        while (motes.size() > count) motes.remove(motes.size() - 1);
        motes.removeIf(q -> q.age > q.life || q.pos.distanceTo(center) > 20);
        double t = now % 10_000_000 / 1000.0, size = m.get("Size");
        for (Mote q : motes) {
            q.age += Draw.dt;
            double s = q.seed;
            q.pos = q.pos.add(Math.sin(t * 0.7 + s) * 0.35 * Draw.dt, (falls ? -0.7 : Math.sin(t * 0.5 + s * 2) * 0.25) * Draw.dt, Math.cos(t * 0.6 + s * 1.3) * 0.35 * Draw.dt);
            float show = Math.min(1, Math.min(q.age, q.life - q.age) / 0.8f);
            if (show <= 0 || behind(q.pos, 0.3)) continue;
            int rgb = m.rgb(s * 0.37);
            switch (type) {
                case "Snow" -> orb(q.pos, 0.05 * size, Draw.alpha(Draw.mix(rgb, 0xFFFFFF, 0.75f), show * 0.9f));
                case "Stars" -> sparkle(q.pos, (0.11 + 0.05 * Math.sin(t * 3 + s)) * size, s, Draw.alpha(rgb, show * (float) (0.6 + 0.4 * Math.sin(t * 2.3 + s * 5))));
                case "Petals" -> {
                    double a = t * 1.6 + s, tilt = Math.sin(t * 2 + s) * 0.8;
                    Vec3 u = new Vec3(Math.cos(a), tilt, Math.sin(a)).scale(0.075 * size), v = new Vec3(-Math.sin(a), Math.cos(t + s) * 0.6, Math.cos(a)).scale(0.045 * size);
                    int c = Draw.alpha(rgb, show * 0.95f), d = Draw.alpha(Draw.mix(rgb, 0xFFFFFF, 0.5f), show * 0.95f);
                    solid.quad(q.pos.subtract(u), q.pos.subtract(v), q.pos.add(u), q.pos.add(v), c, d, d, d);
                }
                default -> orb(q.pos, 0.09 * size, Draw.alpha(rgb, show * (float) (0.55 + 0.45 * Math.sin(t * 2 + s * 7))));
            }
        }
    }

    // ---------- метка на цели ----------

    private static LivingEntity espTarget;
    private static float espAnim;
    private static Vec3 espPos, espShift = Vec3.ZERO;

    private static void esp(Minecraft mc, float delta, long now) {
        Module m = Visuals.m("TargetESP");
        LivingEntity t = Combat.target;
        if (t != null && (!m.enabled || !t.isAlive() || t.getBoundingBox().distanceToSqr(mc.player.getEyePosition()) > Math.pow(m.get("Range"), 2))) t = null;
        if (t != null && t != espTarget) {
            // метка перелетает с прошлой цели на новую
            espShift = espTarget != null && espPos != null && espAnim > 0.1f ? espPos.subtract(t.getPosition(delta)) : Vec3.ZERO;
            if (espShift.length() > 10) espShift = Vec3.ZERO;
            espTarget = t;
        }
        espAnim = Draw.ease(espAnim, t != null ? 1 : 0, t != null ? 9 : 12);
        if (espTarget == null) return;
        if (espAnim < 0.02f && t == null) { espTarget = null; return; }
        // за препятствием метку прячет тест глубины, а невидимых не отмечаем вовсе
        if (espTarget.isInvisible()) { espTarget = null; espAnim = 0; return; }
        espShift = espShift.scale(Math.exp(-12 * Draw.dt));
        espPos = espTarget.getPosition(delta).add(espShift);
        draw(m, espTarget, espPos, now / 1000.0 % 100_000 * m.get("Speed"), Draw.back(espAnim), Draw.clamp(espAnim * 1.3f));
    }

    private static int espColor(Module m, double phase, float alpha, float hurt) {
        return Draw.alpha(Draw.mix(m.rgb(phase), 0xFF2020, hurt), alpha);
    }

    private static void draw(Module m, LivingEntity t, Vec3 pos, double time, float grow, float alpha) {
        float hurt = m.pick("HurtFlash").equals("On") ? Draw.clamp(t.hurtTime / 10f) : 0;
        double size = m.get("Size") * grow, r = t.getBbWidth() * 0.9 * size, h = t.getBbHeight();
        switch (m.pick(0)) {
            case "Square" -> {
                // уголки прицела лицом к камере, качаются и сжимаются при ударе
                Vec3 c = pos.add(0, h * 0.5, 0);
                Vec3 to = cam.subtract(c);
                c = c.add(to.scale(Math.min(0.8, t.getBbWidth() * 0.95 / Math.max(0.01, to.length()))));
                double turn = Math.sin(time * 1.6) * 1.3, s = 0.52 * size * (1 + 0.06 * Math.sin(time * 4)) * (1 - 0.18 * hurt), arm = s * 0.62;
                for (int i = 0; i < 4; i++) {
                    double a = turn + i * Math.PI / 2, cos = Math.cos(a), sin = Math.sin(a);
                    int c0 = espColor(m, i * 0.25, alpha, hurt), c1 = espColor(m, i * 0.25 + 0.12, alpha * 0.25f, hurt);
                    Vec3 k = flat(c, cos * s - sin * s, sin * s + cos * s);
                    Vec3 u = flat(c, cos * (s - arm) - sin * s, sin * (s - arm) + cos * s), v = flat(c, cos * s - sin * (s - arm), sin * s + cos * (s - arm));
                    point(u, 0.022 * size, c1);
                    point(k, 0.031 * size, c0); // шире, чтобы угол остался острым
                    point(v, 0.022 * size, c1);
                    stroke(false);
                }
            }
            case "Circle" -> {
                double y = h * (0.5 + 0.5 * Math.sin(time * 2.4)), tail = -Math.cos(time * 2.4) * 0.55;
                Vec3 c = pos.add(0, y, 0);
                for (int i = 0; i < 56; i++) {
                    Vec3 a = ring(c, r, i * Math.PI / 28), b = ring(c, r, (i + 1) * Math.PI / 28);
                    int ca = espColor(m, i / 56.0, alpha, hurt), cb = espColor(m, (i + 1) / 56.0, alpha, hurt);
                    point(a, 0.016, ca);
                    solid.quad(a, b, b.add(0, tail, 0), a.add(0, tail, 0), Draw.fade(ca, 0.45f), Draw.fade(cb, 0.45f), cb & 0xFFFFFF, ca & 0xFFFFFF);
                }
                stroke(true);
            }
            case "Diamonds" -> {
                for (int i = 0; i < 4; i++) {
                    double a = time * 1.8 + i * Math.PI / 2;
                    Vec3 c = ring(pos.add(0, h * (0.5 + 0.28 * Math.sin(time * 2 + i * 1.6)), 0), r + 0.15, a);
                    gem(c, 0.075 * size, 0.15 * size, time * 3 + i, espColor(m, i * 0.25, alpha, hurt), espColor(m, i * 0.25 + 0.3, alpha, hurt));
                }
            }
            case "Stars" -> {
                for (int i = 0; i < 7; i++) {
                    double a = time * 1.7 + i * Math.PI * 2 / 7;
                    Vec3 c = ring(pos.add(0, h * (0.5 + 0.38 * Math.sin(time * 1.4 + i * 1.9)), 0), r + 0.12, a);
                    sparkle(c, (0.17 + 0.04 * Math.sin(time * 5 + i * 2)) * size, time + i, espColor(m, i / 7.0, alpha, hurt));
                }
            }
            case "Crown" -> {
                Vec3 c = pos.add(0, h + 0.22 + 0.05 * Math.sin(time * 2), 0);
                double rr = Math.max(0.2, r * 0.6);
                int n = 40;
                for (int i = 0; i < n; i++) {
                    double a = time + i * Math.PI * 2 / n, b = a + Math.PI * 2 / n;
                    // верхний край короны идёт зубцами
                    double t1 = 0.09 + 0.17 * Math.abs(((i / 4.0) % 2) - 1), t2 = 0.09 + 0.17 * Math.abs((((i + 1) / 4.0) % 2) - 1);
                    int ca = espColor(m, (double) i / n, alpha, hurt), cb = espColor(m, (double) (i + 1) / n, alpha, hurt);
                    Vec3 p = ring(c, rr, a), q = ring(c, rr, b), pt = ring(c.add(0, t1 * size, 0), rr * 1.12, a), qt = ring(c.add(0, t2 * size, 0), rr * 1.12, b);
                    neon(pt, qt, 0.009, ca, cb);
                    solid.quad(p, q, qt, pt, Draw.fade(ca, 0.6f), Draw.fade(cb, 0.6f), Draw.fade(cb, 0.2f), Draw.fade(ca, 0.2f));
                    if (i % 8 == 0) orb(pt, 0.07 * size, ca);
                }
                for (int i = 0; i < n; i++) point(ring(c, rr, time + i * Math.PI * 2 / n), 0.013, espColor(m, (double) i / n, alpha, hurt));
                stroke(true);
            }
            case "Helix" -> {
                for (int k = 0; k < 2; k++) {
                    int n = 48;
                    for (int i = 0; i <= n; i++) {
                        double f = (double) i / n;
                        int col = espColor(m, f + k * 0.5, alpha * (float) Math.sin(f * Math.PI), hurt);
                        Vec3 p = ring(pos.add(0, h * f, 0), r, time * 2.4 + k * Math.PI + f * Math.PI * 3);
                        point(p, 0.018, col);
                        if (i % 12 == 6) orb(p, 0.09 * size, col);
                    }
                    stroke(false);
                }
            }
            case "Comets" -> {
                // три кометы по наклонным орбитам с тающими хвостами
                Vec3 c = pos.add(0, h * 0.52, 0);
                double orbit = Math.max(r + 0.18, h * 0.36);
                for (int k = 0; k < 3; k++) {
                    double tilt = 0.75, spin = k * Math.PI * 2 / 3 + time * 0.3;
                    Vec3 u = new Vec3(Math.cos(spin), 0, Math.sin(spin)), v = new Vec3(-Math.sin(spin) * Math.cos(tilt), Math.sin(tilt), Math.cos(spin) * Math.cos(tilt));
                    for (int i = 0; i < 26; i++) {
                        double a = time * 3.6 + k * 2.1 - i * 0.075;
                        Vec3 p = c.add(u.scale(Math.cos(a) * orbit)).add(v.scale(Math.sin(a) * orbit));
                        float f = 1 - i / 26f;
                        int col = espColor(m, k / 3.0 + i * 0.012, alpha * f * f, hurt);
                        point(p, 0.026 * f * size, col);
                        if (i == 0) orb(p, 0.13 * size, col);
                    }
                    stroke(false);
                }
            }
            case "Rune" -> {
                rune(pos.add(0, 0.04, 0), Math.max(0.7, r * 1.5), time * 0.8, alpha * (1 - hurt * 0.4f), m);
                for (int i = 0; i < 40; i++) { // столб света от круга
                    double rr = Math.max(0.7, r * 1.5), a = i * Math.PI / 20, b = (i + 1) * Math.PI / 20;
                    int col = espColor(m, i / 40.0, alpha * 0.28f, hurt);
                    Vec3 p = ring(pos.add(0, 0.04, 0), rr, a), q = ring(pos.add(0, 0.04, 0), rr, b), top = new Vec3(0, h * 0.55, 0);
                    glow.quad(p, q, q.add(top), p.add(top), col, col, col & 0xFFFFFF, col & 0xFFFFFF);
                }
            }
            default -> {
                // Ghosts: три духа вьются вокруг цели
                for (int k = 0; k < 3; k++) {
                    for (int i = 0; i < 22; i++) {
                        double a = time * 3.2 + k * Math.PI * 2 / 3 - i * 0.1;
                        Vec3 p = ring(pos.add(0, h * (0.5 + 0.36 * Math.sin(a * 0.9 + k * 2)), 0), r + 0.1, a);
                        float f = 1 - i / 22f;
                        int col = espColor(m, k / 3.0 + i * 0.015, alpha * f, hurt);
                        point(p, 0.032 * f * size, col);
                        if (i % 3 == 0) orb(p, (0.05 + 0.1 * f) * size, Draw.fade(col, 0.8f));
                    }
                    stroke(false);
                }
            }
        }
    }

    /** гранёный кристалл с разной яркостью сторон */
    private static void gem(Vec3 c, double w, double h, double turn, int a, int b) {
        Vec3 top = c.add(0, h, 0), bottom = c.add(0, -h, 0);
        for (int i = 0; i < 4; i++) {
            Vec3 p = ring(c, w, turn + i * Math.PI / 2), q = ring(c, w, turn + (i + 1) * Math.PI / 2);
            float light = 0.15f + 0.3f * (i % 2);
            int hi = Draw.mix(a, a & 0xFF000000 | 0xFFFFFF, light), lo = Draw.mix(b, b & 0xFF000000, 0.25f - light * 0.4f);
            solid.quad(top, top, q, p, hi, hi, a, a);
            solid.quad(bottom, bottom, q, p, lo, lo, b, b);
        }
        glowDisc(c, h * 2, Draw.fade(a, 0.5f), a & 0xFFFFFF);
    }

    /** столб метки: яркий у земли и тающий кверху */
    static void beam(Vec3 base, Module m) {
        for (int i = 0; i < 8; i++) {
            float a = 0.9f * (1 - i / 8f), b = 0.9f * (1 - (i + 1) / 8f);
            neon(base.add(0, i * 8, 0), base.add(0, i * 8 + 8, 0), 0.05, Draw.alpha(m.rgb(i * 0.1), a), Draw.alpha(m.rgb(i * 0.1 + 0.1), b));
        }
        double time = System.currentTimeMillis() % 1_000_000 / 1000.0;
        rune(base.add(0, 0.04, 0), 0.8, time * 0.6, 0.8f, m);
    }
}
