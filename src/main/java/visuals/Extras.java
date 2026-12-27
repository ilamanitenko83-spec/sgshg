package visuals;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

public class Extras {
    public static int face; // 0 = обычный тотем, 1..5 = картинки

    private static class Particle {
        Vec3 pos, prev, vel; String type; long born; double turn; boolean landed;
    }
    private record Number(Vec3 pos, float amount, long time) { }
    private record Ghost(Vec3 pos, float yaw, float height, String type, long born) { }
    private static final List<Ghost> ghosts = new ArrayList<>();
    private static final List<Particle> particles = new ArrayList<>();
    private static final List<Number> numbers = new ArrayList<>();
    private static final Map<Integer, Float> health = new HashMap<>();
    private static final Random random = new Random();
    private static long lastHit, hurtAt;
    private static int combo, restoreSlot = -1;
    private static float lastOwnHealth;

    private static final Map<String, String[]> SHAPES = Map.of(
            "Hearts", new String[]{".##.##.", "#######", "#######", ".#####.", "..###..", "...#..."},
            "Snow", new String[]{"#..#..#", ".#.#.#.", "..###..", "#######", "..###..", ".#.#.#.", "#..#..#"},
            "Dollars", new String[]{"...#...", ".#####.", "#..#...", ".#####.", "...#..#", ".#####.", "...#..."},
            "Lightning", new String[]{"...###.", "..###..", ".###...", "######.", "..###..", ".##....", ".#....."},
            "Stars", new String[]{"...#...", "...#...", ".#####.", "..###..", "..#.#..", ".#...#."},
            "Orbs", new String[]{"#"});

    static int combo() { return System.currentTimeMillis() - lastHit < 3000 ? combo : 0; }

    static float sinceHit() { return (System.currentTimeMillis() - lastHit) / 1000f; }

    static void hit(LivingEntity target) {
        long now = System.currentTimeMillis();
        combo = now - lastHit < 3000 ? combo + 1 : 1;
        lastHit = now;
        if (Visuals.on("HitParticles")) {
            Module m = Visuals.m("HitParticles");
            burst(target.position().add(0, target.getBbHeight() * 0.7, 0), m.pick("Type"), (int) m.get("Count"));
        }
    }

    private static void burst(Vec3 at, String type, int count) {
        for (int i = 0; i < count && particles.size() < 200; i++) {
            Particle p = new Particle();
            p.pos = p.prev = at;
            p.vel = new Vec3((random.nextDouble() - 0.5) * 0.25, random.nextDouble() * 0.22 + 0.08, (random.nextDouble() - 0.5) * 0.25);
            p.type = type;
            p.turn = (random.nextDouble() - 0.5) * 10;
            p.born = System.currentTimeMillis();
            particles.add(p);
        }
    }

    static void kill(LivingEntity dead) {
        Minecraft mc = Minecraft.getInstance();
        if (!Visuals.on("KillEffects") || mc.level == null) return;
        String effect = Visuals.option("KillEffects", 0);
        if (effect.equals("Lightning")) {
            LightningBolt bolt = EntityType.LIGHTNING_BOLT.create(mc.level); // только на твоей стороне
            if (bolt == null) return;
            bolt.moveTo(dead.getX(), dead.getY(), dead.getZ());
            bolt.setVisualOnly(true);
            mc.level.addEntity(bolt);
        } else if (effect.equals("Soul") || effect.equals("Sink") || effect.equals("Tornado") || effect.equals("Nova")) {
            if (effect.equals("Nova")) burst(dead.position().add(0, dead.getBbHeight() / 2, 0), "Orbs", 30);
            ghosts.add(new Ghost(dead.position(), dead.yBodyRot, dead.getBbHeight(), effect, System.currentTimeMillis()));
        } else if (effect.equals("Explosion")) {
            mc.level.addParticle(net.minecraft.core.particles.ParticleTypes.EXPLOSION_EMITTER, dead.getX(), dead.getY() + 1, dead.getZ(), 0, 0, 0);
        } else burst(dead.position().add(0, 1, 0), effect, 40);
    }

    static void register() {
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            var p = mc.player;
            if (p == null || mc.level == null) { particles.clear(); numbers.clear(); ghosts.clear(); health.clear(); drops.clear(); lastOwnHealth = 0; return; }
            long now = System.currentTimeMillis();
            if (restoreSlot >= 0) { p.getInventory().selected = restoreSlot; restoreSlot = -1; }

            if (p.getHealth() < lastOwnHealth) hurtAt = now;
            if (lastOwnHealth > 0 && p.getHealth() <= 0) {
                var waypoints = Visuals.m("Waypoints");
                if (waypoints.enabled && waypoints.pick("DeathPoint").equals("On")) {
                    var pos = p.blockPosition();
                    Waypoints.LIST.removeIf(w -> w.name().equals("Death"));
                    Waypoints.add("Death", pos.getX(), pos.getY(), pos.getZ());
                }
            }
            lastOwnHealth = p.getHealth();

            float life = Visuals.m("HitParticles").get("Life") * 1000, gravity = Visuals.m("HitParticles").get("Gravity");
            particles.removeIf(q -> now - q.born > life);
            for (Particle q : particles) {
                q.prev = q.pos;
                Vec3 next = q.pos.add(q.vel);
                BlockPos block = BlockPos.containing(next);
                var shape = mc.level.getBlockState(block).getCollisionShape(mc.level, block);
                if (!shape.isEmpty() && next.y - block.getY() <= shape.max(net.minecraft.core.Direction.Axis.Y)) {
                    // приземлилась и лежит
                    q.pos = new Vec3(next.x, block.getY() + shape.max(net.minecraft.core.Direction.Axis.Y) + 0.02, next.z);
                    q.vel = Vec3.ZERO;
                    q.landed = true;
                } else {
                    q.pos = next;
                    q.vel = q.vel.scale(0.96).add(0, -0.025 * gravity, 0);
                }
            }

            numbers.removeIf(n -> now - n.time > Visuals.m("DamageIndicator").get("Time") * 1000);
            if (now % 5000 < 50) health.keySet().removeIf(id -> mc.level.getEntity(id) == null);
            if (Visuals.on("DamageIndicator")) {
                for (var e : mc.level.getEntities(p, p.getBoundingBox().inflate(8))) {
                    if (!(e instanceof LivingEntity living) || e.isInvisible() || !World.sees(mc, living)) continue;
                    Float before = health.put(e.getId(), living.getHealth());
                    if (before != null && before > living.getHealth())
                        numbers.add(new Number(e.position().add((random.nextDouble() - 0.5) * 0.6, e.getBbHeight(), (random.nextDouble() - 0.5) * 0.6), before - living.getHealth(), now));
                }
            }
        });
    }

    static void throwPotion(Minecraft mc) {
        var inv = mc.player.getInventory();
        for (int i = 0; i < 9; i++) {
            if (!inv.items.get(i).is(Items.SPLASH_POTION)) continue;
            int previous = inv.selected;
            inv.selected = i;
            mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND);
            restoreSlot = previous; // вернём слот на следующем тике
            return;
        }
    }

    /** эффекты поверх экрана */
    static void screen(GuiGraphics g, Minecraft mc) {
        int w = g.guiWidth(), h = g.guiHeight();
        float cx = w / 2f, cy = h / 2f;
        long now = System.currentTimeMillis();
        if (Visuals.on("ScreenFilter")) {
            Module m = Visuals.m("ScreenFilter");
            int a = Draw.alpha(m.rgb(0), m.get("Tint")), b = Draw.alpha(m.rgb(0.4), m.get("Tint"));
            Draw.rect(g, 0, 0, w, h, a, a, b, b);
            Draw.vignette(g, w, h, m.get("Vignette"), 0);
        }
        float since = (now - hurtAt) / 1000f;
        if (Visuals.on("DamageTint")) {
            Module m = Visuals.m("DamageTint");
            float a = 1 - since / m.get("Time");
            if (a > 0) Draw.vignette(g, w, h, m.get("Power") * a * a * 1.4f, m.rgb());
        }
        if (Visuals.on("DamageRipple")) {
            Module m = Visuals.m("DamageRipple");
            for (int ring = 0; ring < 3; ring++) {
                float age = since * m.get("Speed") * 1.4f - ring * 0.15f;
                if (age <= 0 || age >= 1) continue;
                float out = 1 - (1 - age) * (1 - age), radius = out * w * 0.6f, t = m.get("Width");
                int a = Draw.alpha(m.rgb(ring * 0.2), 0.75f * (1 - age)), b = Draw.alpha(m.rgb(ring * 0.2 + 0.5), 0.75f * (1 - age));
                Draw.arc(g, cx, cy, radius, t, 0, 0.5f, a, b);
                Draw.arc(g, cx, cy, radius, t, 0.5f, 1, b, a);
                Draw.arc(g, cx, cy, radius, t * 6, 0, 1, Draw.fade(a, 0.18f), Draw.fade(a, 0.18f));
            }
        }
        float marker = 1 - (now - lastHit) / 280f;
        if (Visuals.on("HitMarker") && marker > 0) {
            Module m = Visuals.m("HitMarker");
            // разлетается от центра и тает
            float from = 3 + (1 - marker) * 4, to = from + m.get("Size") * (0.5f + 0.5f * marker);
            for (int i = 0; i < 4; i++) {
                float dx = (i & 1) == 0 ? 0.75f : -0.75f, dy = (i & 2) == 0 ? 0.75f : -0.75f;
                int c = Draw.alpha(m.rgb(i * 0.12), marker), dark = Draw.alpha(0, marker * 0.5f);
                Draw.line(g, cx + dx * from, cy + dy * from, cx + dx * to, cy + dy * to, 2.4f, dark, dark);
                Draw.line(g, cx + dx * from, cy + dy * from, cx + dx * to, cy + dy * to, 1.4f, Draw.mix(c, c | 0xFFFFFF, 0.4f), c);
            }
        }
    }

    static void aura(Vec3 base) {
        Module m = Visuals.m("Aura");
        int count = (int) m.get("Count");
        for (int k = 0; k < count; k++) {
            for (int i = 0; i < 28; i++) {
                double a = System.currentTimeMillis() % 10_000_000 / 500.0 + k * Math.PI * 2 / count - i * 0.09;
                Vec3 p = World.ring(base.add(0, 0.9 + Math.sin(a * 0.7 + k) * 0.7, 0), m.get("Radius"), a);
                float f = 1 - i / 28f;
                int col = Draw.alpha(m.rgb((double) k / count + i * 0.01), f * 0.9f);
                World.point(p, 0.03 * f, col);
                if (i == 0) World.orb(p, 0.14, col);
            }
            World.stroke(false);
        }
    }

    static void world(Minecraft mc, float delta) {
        long now = System.currentTimeMillis();
        Vec3 right = World.right, up = World.up;
        Module settings = Visuals.m("HitParticles");
        for (Particle p : particles) {
            String[] shape = SHAPES.get(p.type);
            float age = (now - p.born) / 1000f, fade = Draw.clamp((settings.get("Life") - age) / 0.5f), pop = Draw.back(age * 6);
            int rgb = p.type.equals("Snow") ? 0xE0F4FF : p.type.equals("Dollars") ? 0x40E060 : p.type.equals("Lightning") ? 0xFFE030 : settings.rgb(p.turn * 0.1);
            int argb = Draw.alpha(rgb, 0.95f * fade);
            double px = 0.025 * settings.get("Size") * pop;
            Vec3 center = p.prev.lerp(p.pos, delta).add(0, shape.length * px / 2, 0);
            if (p.type.equals("Orbs")) { World.orb(center.add(0, 0.05, 0), 0.13 * settings.get("Size") * pop, argb); continue; }
            // в полёте покачивается, на земле стоит ровно
            double turn = p.landed ? 0 : Math.sin(age * 5 + p.turn) * 0.5, cos = Math.cos(turn), sin = Math.sin(turn);
            Vec3 x = right.scale(cos * px).add(up.scale(sin * px)), y = up.scale(cos * px).add(right.scale(-sin * px));
            for (int row = 0; row < shape.length; row++) for (int col = 0; col < 7; col++) {
                if (shape[row].charAt(col) != '#') continue;
                Vec3 a = center.add(x.scale(col - 3.5)).add(y.scale(shape.length / 2.0 - row));
                Vec3 b = a.add(x);
                int c = Draw.mix(argb, argb | 0xFFFFFF, 0.35f * (1 - (float) row / shape.length)); // светлее сверху
                World.quad(a, b, b.subtract(y), a.subtract(y), c, c);
            }
            World.orb(center, 7 * px, Draw.fade(argb, 0.28f));
        }
        ghosts.removeIf(gh -> now - gh.born > 2500);
        for (Ghost gh : ghosts) ghost(gh, (now - gh.born) / 2500f);
        if (Visuals.on("ItemGlow")) {
            Module m = Visuals.m("ItemGlow");
            for (Drop drop : dropped(mc)) {
                var item = drop.item;
                Vec3 c = item.getPosition(delta).add(0, 0.18, 0);
                float beat = (float) (0.85 + 0.15 * Math.sin(now % 1_000_000 / 400.0 + item.getId()));
                World.orb(c, m.get("Radius") * beat, Draw.alpha(m.rgb(item.getId() * 0.13), 0.55f * m.get("Power")));
            }
        }
    }

    /** предмет на земле вместе с готовой подписью */
    private record Drop(net.minecraft.world.entity.item.ItemEntity item, net.minecraft.network.chat.Component text, float half) { }
    private static List<Drop> drops = new ArrayList<>();
    private static long dropsAt;

    /** список видимых предметов и подписи обновляются 20 раз в секунду, а не каждый кадр */
    private static List<Drop> dropped(Minecraft mc) {
        long now = System.currentTimeMillis();
        if (now - dropsAt >= 50) {
            dropsAt = now;
            drops.clear();
            boolean tags = Visuals.on("ItemNameTags"), bold = Visuals.m("ItemNameTags").pick("Font").equals("Bold");
            for (var item : mc.level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                    mc.player.getBoundingBox().inflate(32), e -> World.sees(mc, e))) {
                if (drops.size() >= 40) break;
                net.minecraft.network.chat.MutableComponent text = null;
                if (tags) {
                    text = item.getItem().getHoverName().copy();
                    if (item.getItem().getCount() > 1) text.append(" x" + item.getItem().getCount());
                    if (bold) text.withStyle(net.minecraft.ChatFormatting.BOLD);
                }
                if (text != null) text = Draw.wrap(text);
                drops.add(new Drop(item, text, text == null ? 0 : mc.font.width(text) / 2f));
            }
        }
        drops.removeIf(d -> !d.item.isAlive());
        return drops;
    }

    /** весь текст в мире: названия предметов и цифры урона */
    static boolean labels(Minecraft mc, WorldRenderContext ctx, PoseStack pose, MultiBufferSource.BufferSource buffers, float delta) {
        long now = System.currentTimeMillis();
        boolean drawn = !numbers.isEmpty();
        var rotation = ctx.camera().rotation();
        Vec3 cam = World.cam;
        if (Visuals.on("ItemNameTags")) {
            Module t = Visuals.m("ItemNameTags");
            for (Drop drop : dropped(mc)) {
                var item = drop.item;
                if (drop.text == null) continue;
                float dist = mc.player.distanceTo(item), show = Draw.clamp((t.get("Range") - dist) / 2);
                if (show < 0.05f || World.behind(item.position(), 1)) continue;
                Vec3 at = item.getPosition(delta).add(0, 0.65, 0).subtract(cam);
                float k = 0.022f * t.get("Size");
                pose.pushPose();
                pose.translate(at.x, at.y, at.z);
                pose.mulPose(rotation);
                pose.scale(k, -k, k);
                drawn = true;
                mc.font.drawInBatch(drop.text, -drop.half, 0, Draw.alpha(t.rgb(item.getId() * 0.13), show), t.pick("Font").equals("Shadow"), pose.last().pose(), buffers,
                        Font.DisplayMode.NORMAL, (int) (t.get("Background") * show * 255) << 24, 15728880);
                pose.popPose();
            }
        }
        if (Visuals.on("BlockBreak") && Fx.breakShown > 0.1f && Fx.breakBox != null) {
            Vec3 c = Fx.breakBox.getCenter(), to = cam.subtract(c);
            Vec3 at = c.add(to.scale(0.95 / Math.max(1, to.length()))).subtract(cam);
            String text = Fx.breakText();
            pose.pushPose();
            pose.translate(at.x, at.y, at.z);
            pose.mulPose(rotation);
            pose.scale(0.022f, -0.022f, 0.022f);
            mc.font.drawInBatch(Draw.styled(text), -Draw.width(text) / 2f, -4, Draw.alpha(0xFFFFFF, Fx.breakShown), true, pose.last().pose(), buffers,
                    Font.DisplayMode.NORMAL, 0, 15728880);
            pose.popPose();
            drawn = true;
        }
        Module damage = Visuals.m("DamageIndicator");
        for (Number n : numbers) {
            float age = (now - n.time) / (damage.get("Time") * 1000);
            boolean heavy = n.amount >= 8;
            String text = String.format(java.util.Locale.ROOT, heavy ? "-%.1f!" : "-%.1f", n.amount);
            // выскакивает с перелётом, замедляется и тает
            float scale = 0.025f * damage.get("Size") * (heavy ? 1.5f : 1) * Math.max(0.05f, Draw.back(age * 5));
            float rise = 1 - (1 - age) * (1 - age), alpha = Math.max(0.05f, 1 - age * age * age);
            Vec3 at = n.pos.subtract(cam);
            pose.pushPose();
            pose.translate(at.x, at.y + rise * 0.8, at.z);
            pose.mulPose(rotation);
            pose.scale(scale, -scale, scale);
            int rgb = Draw.mix(damage.rgb(n.pos.x), 0xFFFFFF, Draw.clamp(1 - age * 5));
            mc.font.drawInBatch(Draw.styled(text), -Draw.width(text) / 2f, 0, Draw.alpha(rgb, alpha), true, pose.last().pose(), buffers,
                    Font.DisplayMode.NORMAL, 0, 15728880);
            pose.popPose();
        }
        return drawn;
    }

    /** силуэт из блоков: душа взлетает, тело проваливается, вихрь */
    private static void ghost(Ghost gh, float age) {
        int rgb = Visuals.m("KillEffects").rgb();
        float scale = gh.height / 1.8f;
        Module m = Visuals.m("KillEffects");
        if (gh.type.equals("Tornado")) {
            float show = Math.min(1, age * 6) * (1 - age);
            for (int k = 0; k < 3; k++) {
                for (int i = 0; i < 46; i++) {
                    double f = i / 46.0, a = age * 22 + k * Math.PI * 2 / 3 + f * 9;
                    Vec3 p = World.ring(gh.pos.add(0, f * 3.2 * Math.min(1, age * 2.5), 0), 0.2 + f * f * 1.1, a);
                    int col = Draw.alpha(m.rgb(f + k * 0.2), show * (float) (1 - f * 0.6));
                    World.point(p, 0.025, col);
                }
                World.stroke(false);
            }
            return;
        }
        if (gh.type.equals("Nova")) {
            // вспышка, расходящаяся сфера колец и магический круг под ней
            float t = Draw.clamp(age * 2.2f), out = 1 - (1 - t) * (1 - t) * (1 - t);
            Vec3 c = gh.pos.add(0, gh.height / 2, 0);
            if (t < 1) {
                World.orb(c, 0.4 + out * 1.6, Draw.alpha(m.rgb(0), (1 - t) * 0.9f));
                for (int k = 0; k < 3; k++) {
                    double tilt = k * Math.PI / 3 + 0.3, r = out * 2.3;
                    Vec3 v = new Vec3(Math.sin(k * 2.1) * Math.cos(tilt), Math.sin(tilt), Math.cos(k * 2.1) * Math.cos(tilt)), u = new Vec3(Math.cos(k * 2.1), 0, -Math.sin(k * 2.1));
                    for (int i = 0; i < 40; i++) {
                        double a = i * Math.PI / 20;
                        int col = Draw.alpha(m.rgb(i / 40.0), (1 - t) * 0.95f);
                        World.point(c.add(u.scale(Math.cos(a) * r)).add(v.scale(Math.sin(a) * r)), 0.02, col);
                    }
                    World.stroke(true);
                }
            }
            World.rune(gh.pos.add(0, 0.04, 0), 1.5 * out, age * 5, 1 - age, m);
            return;
        }
        boolean soul = gh.type.equals("Soul");
        double lift = soul ? age * age * 4 + age : -age * 2.3 * scale;
        int alpha = (int) ((soul ? 170 * (1 - age) : 230 * Math.min(1, (1 - age) * 3)));
        int argb = alpha << 24 | (soul ? rgb : 0x301014);
        Vec3 base = gh.pos.add(0, lift, 0);
        double yaw = Math.toRadians(gh.yaw);
        Vec3 side = new Vec3(Math.cos(yaw), 0, Math.sin(yaw));
        if (soul) for (int i = 0; i < 12; i++) { // искры, летящие следом
            double a = i * 2.4 + age * 6, y = (i / 12.0) * 1.6 - 0.8 * age;
            World.orb(World.ring(base.add(0, y, 0), 0.45 + 0.15 * Math.sin(a), a), 0.09, Draw.alpha(m.rgb(i / 12.0), 0.8f * (1 - age)));
        }
        cube(base, side, 0, 1.55, 0.25, 0.25, argb, scale);   // голова
        cube(base, side, 0, 1.0, 0.25, 0.3, argb, scale);     // тело
        cube(base, side, -0.37, 1.0, 0.11, 0.3, argb, scale); // руки
        cube(base, side, 0.37, 1.0, 0.11, 0.3, argb, scale);
        cube(base, side, -0.13, 0.33, 0.11, 0.33, argb, scale); // ноги
        cube(base, side, 0.13, 0.33, 0.11, 0.33, argb, scale);
        if (soul) for (int i = 0; i < 24; i++) { // нимб
            double a = i * Math.PI / 12, b = (i + 1) * Math.PI / 12;
            Vec3 c = base.add(0, 2.05 * scale, 0);
            World.quad(World.ring(c, 0.25, a), World.ring(c, 0.25, b), World.ring(c, 0.32, b), World.ring(c, 0.32, a), alpha << 24 | 0xFFE860, alpha << 24 | 0xFFE860);
        }
    }

    private static void cube(Vec3 base, Vec3 side, double offset, double y, double hw, double hh, int argb, float k) {
        Vec3 c = base.add(side.scale(offset * k)).add(0, y * k, 0);
        Vec3 x = side.scale(hw * k), z = new Vec3(-side.z, 0, side.x).scale(Math.min(hw, 0.14) * k), h = new Vec3(0, hh * k, 0);
        Vec3[] v = {c.subtract(x).subtract(z), c.add(x).subtract(z), c.add(x).add(z), c.subtract(x).add(z)};
        for (int i = 0; i < 4; i++) {
            Vec3 a = v[i], b = v[(i + 1) % 4];
            World.quad(a.subtract(h), b.subtract(h), b.add(h), a.add(h), argb, argb);
        }
        World.quad(v[0].add(h), v[1].add(h), v[2].add(h), v[3].add(h), argb, argb);
    }
}
