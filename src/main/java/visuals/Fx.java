package visuals;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.MaceItem;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** питомец, плащ, следы, взмах меча и ломание блока */
class Fx {
    private static final Random random = new Random();

    static void clear() { petPos = null; steps.clear(); lastStep = null; shards.clear(); breaking = null; petTail.clear(); }

    static void tick(Minecraft mc) {
        step(mc);
    }

    /** всё, что стоит в мире; вызывается при перестройке эффектов */
    static void world(Minecraft mc, float delta, boolean third) {
        if (Visuals.on("StepLights")) footprints();
        if (Visuals.on("Pet")) pet(mc, delta, third); else petPos = null;
        blockBreak(mc);
    }

    // ---------- питомец ----------

    private static Vec3 petPos;
    private static final ArrayDeque<Vec3> petTail = new ArrayDeque<>();
    private static double petYaw;

    private static void pet(Minecraft mc, float delta, boolean third) {
        Module m = Visuals.m("Pet");
        var p = mc.player;
        double yaw = Math.toRadians(p.getYRot()), t = System.currentTimeMillis() % 10_000_000 / 1000.0;
        Vec3 ahead = new Vec3(-Math.sin(yaw), 0, Math.cos(yaw)), side = new Vec3(-Math.cos(yaw), 0, -Math.sin(yaw));
        if (m.pick("Side").equals("Left")) side = side.scale(-1);
        // от первого лица держится сбоку впереди, чтобы его было видно, но он не мешал целиться
        Vec3 home = p.getPosition(delta).add(side.scale(third ? 0.95 : 1.5)).add(ahead.scale(third ? 0.15 : 2.1))
                .add(0, 1.65 + Math.sin(t * 1.9) * 0.12, 0).add(side.scale(Math.sin(t * 0.8) * 0.15));
        if (petPos == null || petPos.distanceTo(home) > 12) { petPos = home; petTail.clear(); }
        Vec3 before = petPos;
        petPos = petPos.lerp(home, 1 - Math.exp(-4.5 * Draw.dt));
        Vec3 moved = petPos.subtract(before);
        petTail.addFirst(petPos);
        while (petTail.size() > Theme.worldRate() / 4) petTail.removeLast();
        // смотрит туда, куда летит, а на месте туда же, куда игрок
        double want = moved.length() > 0.6 * Draw.dt ? Math.atan2(-moved.x, moved.z) : yaw;
        petYaw += Math.atan2(Math.sin(want - petYaw), Math.cos(want - petYaw)) * (1 - Math.exp(-6 * Draw.dt));
        if (World.behind(petPos, 0.6)) return;
        Vec3 face = new Vec3(-Math.sin(petYaw), 0, Math.cos(petYaw)), hand = new Vec3(Math.cos(petYaw), 0, Math.sin(petYaw));
        double s = 0.17 * m.get("Size");
        boolean blink = t % 3.7 < 0.12;
        int a = m.rgb(0), b = m.rgb(0.4);
        switch (m.pick("Type")) {
            case "Slime" -> {
                double hop = Math.abs(Math.sin(t * 3.2)), tall = s * (0.8 + 0.35 * hop), wide = s * (1.15 - 0.2 * hop);
                Vec3 c = petPos.add(0, hop * 0.16, 0);
                block(c, hand, face, wide, tall, Draw.alpha(a, 0.5f), Draw.alpha(b, 0.38f));
                block(c, hand, face, wide * 0.55, tall * 0.55, Draw.alpha(b, 0.9f), Draw.alpha(a, 0.9f));
                eyes(c.add(face.scale(wide * 1.03)), hand, wide * 0.45, wide * 0.17, blink);
                World.orb(c, s * 2.6, Draw.alpha(a, 0.28f));
            }
            case "Bat" -> {
                double flap = Math.sin(t * 14) * 0.75;
                block(petPos, hand, face, s * 0.62, s * 0.7, Draw.alpha(Draw.mix(a, 0x120F17, 0.55f), 0.97f), Draw.alpha(Draw.mix(b, 0x120F17, 0.7f), 0.97f));
                for (int i = -1; i <= 1; i += 2) {
                    Vec3 out = hand.scale(i * Math.cos(flap)).add(0, Math.sin(flap), 0), root = petPos.add(hand.scale(i * s * 0.6));
                    Vec3 elbow = root.add(out.scale(s * 1.7)).add(0, s * 0.55, 0), tip = root.add(out.scale(s * 3.1)), low = root.add(out.scale(s * 1.8)).add(0, -s * 0.75, 0);
                    int c1 = Draw.alpha(a, 0.8f), c2 = Draw.alpha(b, 0.3f);
                    World.solid.quad(root.add(0, s * 0.35, 0), elbow, low, root.add(0, -s * 0.45, 0), c1, c1, c2, c1);
                    World.solid.quad(elbow, tip, low, low, c1, c2, c2, c2);
                    World.point(root.add(0, s * 0.35, 0), 0.008, Draw.alpha(a, 1));
                    World.point(elbow, 0.008, Draw.alpha(b, 1));
                    World.point(tip, 0.005, Draw.alpha(b, 0.7f));
                    World.stroke(false);
                    Vec3 ear = petPos.add(hand.scale(i * s * 0.38)).add(0, s * 0.65, 0); // ушки
                    World.solid.quad(ear.add(hand.scale(-s * 0.2)), ear.add(hand.scale(s * 0.2)), ear.add(0, s * 0.55, 0), ear.add(0, s * 0.55, 0), c1, c1, c1, c1);
                }
                eyes(petPos.add(face.scale(s * 0.66)).add(0, s * 0.12, 0), hand, s * 0.28, s * 0.14, blink);
                World.orb(petPos, s * 2.2, Draw.alpha(a, 0.22f));
            }
            default -> {
                // дух: светлое тело и хвост, который тянется по пройденному пути
                int i = 0, n = petTail.size();
                for (Vec3 q : petTail) {
                    float f = 1 - (float) i / Math.max(1, n);
                    if (i % 2 == 0) World.point(q.add(Math.sin(t * 5 - i * 0.25) * 0.05 * (1 - f), -s * 0.4 - (1 - f) * 0.32, 0), s * 0.62 * f * f, Draw.alpha(m.rgb(i * 0.02), 0.75f * f));
                    i++;
                }
                World.stroke(false);
                World.disc(World.solid, petPos, s, 12, Draw.alpha(Draw.mix(a, 0xFFFFFF, 0.8f), 1), Draw.alpha(Draw.mix(a, 0xFFFFFF, 0.25f), 0.95f));
                World.disc(World.glow, petPos, s * 2.8, 12, Draw.alpha(a, 0.5f), a & 0xFFFFFF);
                Vec3 front = World.cam.subtract(petPos);
                front = petPos.add(front.scale(0.04 / Math.max(0.1, front.length())));
                double look = Math.max(-1, Math.min(1, World.right.x * face.x + World.right.z * face.z)) * s * 0.35;
                for (int e = -1; e <= 1; e += 2) World.disc(World.solid, World.flat(front, look + e * s * 0.36, s * 0.12), blink ? s * 0.06 : s * 0.17, 6, 0xFF17121C, 0xFF17121C);
                for (int k = 0; k < 3; k++) { // искры вокруг
                    double w = t * 2.2 + k * 2.1;
                    World.sparkle(petPos.add(Math.cos(w) * s * 2, Math.sin(w * 1.4) * s * 1.2, Math.sin(w) * s * 2), 0.06, w, Draw.alpha(b, 0.8f));
                }
            }
        }
    }

    private static void eyes(Vec3 c, Vec3 hand, double gap, double r, boolean blink) {
        double h = blink ? r * 0.25 : r;
        for (int e = -1; e <= 1; e += 2) {
            Vec3 o = c.add(hand.scale(e * gap)), x = hand.scale(r);
            World.quad(o.subtract(x).add(0, -h, 0), o.add(x).add(0, -h, 0), o.add(x).add(0, h, 0), o.subtract(x).add(0, h, 0), 0xFFFFFFFF, 0xFFFFFFFF);
        }
    }

    private static void block(Vec3 c, Vec3 hand, Vec3 face, double w, double h, int top, int low) {
        Vec3 x = hand.scale(w), z = face.scale(w), y = new Vec3(0, h, 0);
        Vec3[] v = {c.subtract(x).subtract(z), c.add(x).subtract(z), c.add(x).add(z), c.subtract(x).add(z)};
        for (int i = 0; i < 4; i++) {
            Vec3 p = v[i], q = v[(i + 1) % 4];
            int u = i % 2 == 0 ? top : Draw.mix(top, top & 0xFF000000, 0.15f), l = i % 2 == 0 ? low : Draw.mix(low, low & 0xFF000000, 0.15f);
            World.solid.quad(p.subtract(y), q.subtract(y), q.add(y), p.add(y), l, l, u, u);
        }
        int light = Draw.mix(top, top & 0xFF000000 | 0xFFFFFF, 0.25f);
        World.quad(v[0].add(y), v[1].add(y), v[2].add(y), v[3].add(y), light, light);
        World.quad(v[0].subtract(y), v[1].subtract(y), v[2].subtract(y), v[3].subtract(y), low, low);
    }

    // ---------- плащ ----------

    private static float lift, billow;

    static void cape(Minecraft mc, Vec3 me, float delta) {
        Module m = Visuals.m("Cape");
        var p = mc.player;
        double yaw = Math.toRadians(p.yBodyRotO + World.wrap(p.yBodyRot - p.yBodyRotO) * delta), t = System.currentTimeMillis() % 10_000_000 / 1000.0;
        Vec3 back = new Vec3(Math.sin(yaw), 0, -Math.cos(yaw)), side = new Vec3(Math.cos(yaw), 0, Math.sin(yaw));
        double dx = p.getX() - p.xOld, dy = p.getY() - p.yOld, dz = p.getZ() - p.zOld;
        double forward = -(dx * back.x + dz * back.z);
        lift = Draw.ease(lift, (float) Math.max(-0.05, Math.min(1.15, forward * 3.6 - dy * 1.1)), 7);
        billow = Draw.ease(billow, (float) Math.min(1, Math.hypot(dx, dz) * 4), 5);
        int rows = 12, cols = 6;
        double long1 = 1.02 * m.get("Length"), seg = long1 / rows;
        Vec3[][] v = new Vec3[rows + 1][cols + 1];
        Vec3 spine = me.add(back.scale(0.15)).add(0, p.getBbHeight() * 0.775, 0);
        for (int r = 0; r <= rows; r++) {
            double f = (double) r / rows, half = 0.24 + 0.09 * f;
            for (int c = 0; c <= cols; c++) {
                double u = 2.0 * c / cols - 1;
                // складки бегут сверху вниз и растут к краю
                double fold = Math.sin(u * 5 + t * 2.2 - f * 4) * 0.022 * f + Math.sin(t * (3 + 5 * billow) - f * 6) * (0.012 + 0.05 * billow) * f;
                v[r][c] = spine.add(side.scale(u * half)).add(back.scale(fold - u * u * 0.035));
            }
            double a = 0.09 + lift * (0.75 + 0.5 * f) + 0.03 * Math.sin(t * 1.7);
            spine = spine.add(back.scale(Math.sin(a) * seg)).add(0, -Math.cos(a) * seg, 0);
        }
        String style = m.pick("Style");
        boolean silk = style.equals("Silk");
        for (int r = 0; r < rows; r++) for (int c = 0; c < cols; c++)
            World.solid.quad(v[r][c], v[r][c + 1], v[r + 1][c + 1], v[r + 1][c], cloth(m, silk, r, c, rows, cols, t), cloth(m, silk, r, c + 1, rows, cols, t),
                    cloth(m, silk, r + 1, c + 1, rows, cols, t), cloth(m, silk, r + 1, c, rows, cols, t));
        if (style.equals("Stars")) for (int i = 0; i < 12; i++) {
            Vec3 q = v[1 + i * 5 % (rows - 1)][1 + i * 3 % (cols - 1)].add(back.scale(0.02));
            World.sparkle(q, 0.05 + 0.03 * Math.sin(t * 3 + i * 2), i, Draw.alpha(m.rgb(i * 0.13), (float) (0.6 + 0.4 * Math.sin(t * 2.4 + i * 1.7))));
        }
        if (style.equals("Rune")) { // светящийся ромб посередине
            Vec3 c = v[5][3].add(back.scale(0.02)), h = v[5][5].subtract(v[5][1]).scale(0.42), k = v[2][3].subtract(v[8][3]).scale(0.42);
            Vec3[] d = {c.add(k), c.add(h), c.subtract(k), c.subtract(h)};
            for (int ring = 0; ring < 2; ring++) {
                for (int i = 0; i < 4; i++) World.point(ring == 0 ? d[i] : d[i].lerp(c, 0.45), 0.009, Draw.alpha(m.rgb(i * 0.25 + t * 0.2), 1));
                World.stroke(true);
            }
        }
        // светящаяся кромка
        for (int r = 0; r <= rows; r++) World.point(v[r][0], 0.008, Draw.alpha(m.rgb(r * 0.04), 0.95f));
        for (int c = 1; c <= cols; c++) World.point(v[rows][c], 0.008, Draw.alpha(m.rgb(0.48 + c * 0.04), 0.95f));
        for (int r = rows - 1; r >= 0; r--) World.point(v[r][cols], 0.008, Draw.alpha(m.rgb(0.72 + (rows - r) * 0.04), 0.95f));
        World.stroke(false);
    }

    private static int cloth(Module m, boolean silk, int r, int c, int rows, int cols, double t) {
        double f = (double) r / rows, u = 2.0 * c / cols - 1;
        float shade = (float) (0.5 + 0.5 * Math.sin(u * 5 + t * 2.2 - f * 4 + 1.2)); // свет на складках
        int base = silk ? Draw.mix(m.rgb(f * 0.6), 0x120F17, 0.12f + 0.4f * shade) : Draw.mix(0x1B1621, m.rgb(f * 0.6), 0.1f + 0.22f * (1 - shade));
        return Draw.alpha(base, 0.97f);
    }

    // ---------- светящиеся следы ----------

    private record Step(Vec3 pos, double yaw, boolean left, long time) { }
    private static final ArrayDeque<Step> steps = new ArrayDeque<>();
    private static Vec3 lastStep;
    private static boolean leftFoot;

    private static void step(Minecraft mc) {
        Module m = Visuals.m("StepLights");
        long now = System.currentTimeMillis();
        while (!steps.isEmpty() && now - steps.peek().time > m.get("Time") * 1000) steps.poll();
        var p = mc.player;
        if (!m.enabled || !p.onGround() || p.isInvisible()) return;
        Vec3 at = p.position();
        if (lastStep != null && lastStep.distanceTo(at) < 0.72) return;
        Vec3 way = lastStep == null || lastStep.distanceTo(at) > 3 ? null : at.subtract(lastStep);
        lastStep = at;
        if (way == null) return;
        leftFoot = !leftFoot;
        double yaw = Math.atan2(-way.x, way.z);
        steps.add(new Step(at.add(Math.cos(yaw) * (leftFoot ? 0.14 : -0.14), 0.022, Math.sin(yaw) * (leftFoot ? 0.14 : -0.14)), yaw, leftFoot, now));
        if (steps.size() > 120) steps.poll();
    }

    private static void footprints() {
        Module m = Visuals.m("StepLights");
        long now = System.currentTimeMillis();
        double size = m.get("Size");
        int i = 0;
        for (Step s : steps) {
            i++;
            if (World.behind(s.pos, 0.5)) continue;
            float age = (now - s.time) / (m.get("Time") * 1000), show = Draw.clamp((1 - age) * 1.6f) * Draw.clamp(age * 14);
            if (show <= 0.01f) continue;
            int c = m.rgb(s.time / 3000.0 % 1);
            switch (m.pick("Style")) {
                case "Paws" -> {
                    oval(s, 0, -0.03, 0.075 * size, 0.065 * size, c, show);
                    for (int k = -1; k <= 1; k++) oval(s, k * 0.072 * size, (0.095 - Math.abs(k) * 0.025) * size, 0.03 * size, 0.04 * size, c, show);
                }
                case "Rings" -> {
                    double r = (0.1 + 0.32 * (1 - Math.pow(1 - age, 3))) * size;
                    for (int k = 0; k < 24; k++) World.point(World.ring(s.pos, r, k * Math.PI / 12), 0.012, Draw.alpha(m.rgb(k / 24.0), show * 0.9f));
                    World.stroke(true);
                }
                default -> {
                    oval(s, 0, 0.055 * size, 0.062 * size, 0.1 * size, c, show);
                    oval(s, 0, -0.115 * size, 0.05 * size, 0.055 * size, c, show);
                }
            }
        }
    }

    /** овал на земле: x вбок, z вперёд по ходу */
    private static void oval(Step s, double x, double z, double rx, double rz, int rgb, float show) {
        double cos = Math.cos(s.yaw), sin = Math.sin(s.yaw);
        for (int layer = 0; layer < 2; layer++) {
            double k = layer == 0 ? 2.1 : 1;
            Batch to = layer == 0 ? World.glow : World.solid;
            int in = Draw.alpha(layer == 0 ? rgb : Draw.mix(rgb, 0xFFFFFF, 0.35f), show * (layer == 0 ? 0.4f : 0.9f)), out = layer == 0 ? rgb & 0xFFFFFF : Draw.alpha(rgb, show * 0.55f);
            Vec3 c = s.pos.add(cos * x - sin * z, 0, sin * x + cos * z), last = null;
            for (int i = 0; i <= 10; i++) {
                double a = i * Math.PI / 5, px = Math.cos(a) * rx * k, pz = Math.sin(a) * rz * k;
                Vec3 p = c.add(cos * px - sin * pz, 0, sin * px + cos * pz);
                if (last != null) to.quad(c, c, p, last, in, in, out, out);
                last = p;
            }
        }
    }

    // ---------- след меча ----------

    private static float lastSwing;
    private static long swungAt;
    private static boolean mirror;

    static void swing(Minecraft mc, Vec3 me, float delta, boolean third) {
        Module m = Visuals.m("SwordTrail");
        var p = mc.player;
        float now = p.getAttackAnim(delta);
        boolean started = now > 0 && (lastSwing == 0 || now < lastSwing - 0.25f);
        lastSwing = now;
        var item = p.getMainHandItem().getItem();
        boolean blade = item instanceof SwordItem || item instanceof AxeItem || item instanceof TridentItem || item instanceof MaceItem;
        if (started && (blade || m.pick("Items").equals("Any"))) { swungAt = System.currentTimeMillis(); mirror = !mirror; }
        float t = (System.currentTimeMillis() - swungAt) / (m.get("Time") * 1000);
        if (t >= 1) return;
        float head = 1 - (1 - Math.min(1, t * 1.9f)) * (1 - Math.min(1, t * 1.9f)), tail = Draw.clamp(t * 1.5f - 0.45f), power = 1 - t * t;
        double size = m.get("Size");
        int n = 26;
        Vec3 lastOut = null, lastIn = null;
        int before = 0;
        double yaw = Math.toRadians(p.yBodyRot);
        for (int i = 0; i <= n; i++) {
            float f = (float) i / n, s = tail + (head - tail) * f;
            Vec3 out, in;
            if (third) {
                // дуга вокруг игрока, наклон меняется от взмаха к взмаху
                double a = yaw + Math.PI / 2 + (s - 0.5) * 3.2 * (mirror ? -1 : 1), y = 1.15 + (s - 0.5) * (mirror ? 0.7 : -0.7);
                out = World.ring(me.add(0, y, 0), 1.45 * size, a);
                in = World.ring(me.add(0, y - 0.03, 0), (1.45 - 0.62 * Math.sin(f * Math.PI * 0.55)) * size, a);
            } else {
                double a = 1.15 - s * 3.1, r = 0.62 * size, thick = 0.4 * Math.sin(f * Math.PI * 0.55), k = mirror ? -1 : 1;
                double cx = 0.05 * k, cy = -0.08, z = 1.05 + 0.18 * Math.cos(a);
                out = World.cam.add(World.look.scale(z)).add(World.right.scale(cx + k * Math.cos(a) * r * 1.25)).add(World.up.scale(cy + Math.sin(a) * r * 0.72));
                in = World.cam.add(World.look.scale(z)).add(World.right.scale(cx + k * Math.cos(a) * r * (1 - thick) * 1.25)).add(World.up.scale(cy + Math.sin(a) * r * (1 - thick) * 0.72));
            }
            int c = Draw.alpha(m.rgb(s * 0.6), power * f * f);
            if (lastOut != null) {
                World.solid.quad(lastOut, out, in, lastIn, Draw.fade(before, 0.55f), Draw.fade(c, 0.55f), c & 0xFFFFFF, before & 0xFFFFFF);
                World.glow.quad(lastOut, out, in, lastIn, Draw.fade(before, 0.5f), Draw.fade(c, 0.5f), c & 0xFFFFFF, before & 0xFFFFFF);
            }
            World.point(out, (third ? 0.02 : 0.007) * (0.3 + 0.7 * f), c);
            lastOut = out; lastIn = in; before = c;
        }
        World.stroke(false);
        if (t < 0.55f) World.sparkle(lastOut, (third ? 0.3 : 0.12) * size, t * 6, Draw.alpha(m.rgb(head * 0.6), 1 - t / 0.55f));
    }

    // ---------- ломание блока ----------

    private record Shard(Vec3 pos, Vec3 vel, double size, double seed, long time) { }
    private static final List<Shard> shards = new ArrayList<>();
    private static BlockPos breaking;
    private static float progress;
    static AABB breakBox;
    static float breakShown;

    private static void blockBreak(Minecraft mc) {
        Module m = Visuals.m("BlockBreak");
        long now = System.currentTimeMillis();
        boolean active = m.enabled && mc.gameMode != null && mc.gameMode.isDestroying() && mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK;
        if (active) {
            BlockPos pos = ((BlockHitResult) mc.hitResult).getBlockPos();
            if (!pos.equals(breaking)) { finish(mc, m, now); breaking = pos.immutable(); progress = 0; }
            var shape = mc.level.getBlockState(pos).getShape(mc.level, pos);
            if (!shape.isEmpty()) breakBox = shape.bounds().move(pos);
            // игра отдаёт только десятые доли, между ними едем плавно
            progress = Draw.ease(progress, Draw.clamp((mc.gameMode.getDestroyStage() + 1) / 10f), 12);
        } else if (breaking != null) { finish(mc, m, now); breaking = null; }
        breakShown = Draw.ease(breakShown, active ? 1 : 0, active ? 14 : 9);
        if (m.enabled && breakShown > 0.03f && breakBox != null) cracks(m, breakBox);

        shards.removeIf(s -> now - s.time > 800);
        for (Shard s : shards) {
            double t = (now - s.time) / 1000.0, f = 1 - t / 0.8, half = s.size * f;
            Vec3 c = s.pos.add(s.vel.scale(t)).add(0, -3.2 * t * t, 0);
            if (World.behind(c, 0.3)) continue;
            double a = s.seed + t * 6;
            Vec3 hand = new Vec3(Math.cos(a), 0, Math.sin(a)), face = new Vec3(-Math.sin(a), 0, Math.cos(a));
            int rgb = m.rgb(s.seed);
            block(c, hand, face, half, half, Draw.alpha(Draw.mix(rgb, 0xFFFFFF, 0.3f), 0.95f), Draw.alpha(rgb, 0.95f));
            World.orb(c, half * 3.5, Draw.alpha(rgb, (float) f * 0.35f));
        }
    }

    /** блок исчез: разлетаются осколки */
    private static void finish(Minecraft mc, Module m, long now) {
        if (breaking == null || breakBox == null || !m.enabled || !mc.level.getBlockState(breaking).isAir()) return;
        Vec3 c = breakBox.getCenter();
        for (int i = 0; i < 22 && shards.size() < 120; i++) {
            Vec3 d = new Vec3(random.nextDouble() - 0.5, random.nextDouble() - 0.5, random.nextDouble() - 0.5);
            shards.add(new Shard(c.add(d.scale(0.8)), d.scale(3.4).add(0, 1.3, 0), 0.035 + random.nextDouble() * 0.045, random.nextDouble() * 6, now));
        }
    }

    /** квадраты растут из центра каждой грани, к концу блок накрыт целиком */
    private static void cracks(Module m, AABB box) {
        AABB b = box.inflate(0.006);
        Vec3 c = b.getCenter(), h = new Vec3((b.maxX - b.minX) / 2, (b.maxY - b.minY) / 2, (b.maxZ - b.minZ) / 2);
        Vec3[] axis = {new Vec3(h.x, 0, 0), new Vec3(0, h.y, 0), new Vec3(0, 0, h.z)};
        double t = System.currentTimeMillis() % 1_000_000 / 1000.0;
        for (int i = 0; i < 6; i++) {
            Vec3 n = axis[i / 2].scale(i % 2 == 0 ? 1 : -1), u = axis[(i / 2 + 1) % 3], v = axis[(i / 2 + 2) % 3], o = c.add(n);
            // задние грани всё равно закрыты самим блоком
            if ((World.cam.x - o.x) * n.x + (World.cam.y - o.y) * n.y + (World.cam.z - o.z) * n.z <= 0) continue;
            for (int k = 0; k < 3; k++) {
                double f = Math.max(0.02, progress - k * 0.16 * (1 - progress * 0.4));
                if (f <= 0.02) continue;
                float power = breakShown * (1 - k * 0.28f);
                int in = Draw.alpha(m.rgb(k * 0.12), 0.1f * power), out = Draw.alpha(m.rgb(0.3 + k * 0.12), 0.3f * power);
                Vec3[] q = {o.subtract(u.scale(f)).subtract(v.scale(f)), o.add(u.scale(f)).subtract(v.scale(f)), o.add(u.scale(f)).add(v.scale(f)), o.subtract(u.scale(f)).add(v.scale(f))};
                for (int e = 0; e < 4; e++) {
                    World.solid.quad(o, o, q[(e + 1) % 4], q[e], in, in, out, out);
                    World.point(q[e], 0.009, Draw.alpha(m.rgb(e * 0.25 + t * 0.3), 0.95f * power));
                }
                World.stroke(true);
            }
        }
    }

    /** процент над блоком; рисуется вместе с остальным текстом в мире */
    static String breakText() { return Math.round(Math.min(1, progress) * 100) + "%"; }
}
