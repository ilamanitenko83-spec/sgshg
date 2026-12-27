package visuals;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.ThrowableProjectile;
import net.minecraft.world.entity.projectile.ThrownEnderpearl;
import net.minecraft.world.phys.Vec3;

/** след за жемчугом, стрелами и другими снарядами; за стенами не виден */
class Projectiles {
    private record Spot(Vec3 pos, long time) { }
    private static class Trail { final ArrayDeque<Spot> spots = new ArrayDeque<>(); Entity entity; boolean pearl, flying; double seed; }
    private record Landing(Vec3 pos, long time) { }
    private static final Map<Integer, Trail> trails = new HashMap<>();
    private static final List<Landing> landings = new ArrayList<>();

    static void clear() { trails.clear(); landings.clear(); }

    private static boolean wanted(Entity e, String what) {
        if (e instanceof ThrownEnderpearl) return true;
        if (what.equals("Pearls")) return false;
        return e instanceof AbstractArrow || what.equals("All") && e instanceof ThrowableProjectile;
    }

    static void tick(Minecraft mc) {
        Module m = Visuals.m("PearlTrail");
        if (!m.enabled) { clear(); return; }
        long now = System.currentTimeMillis(), life = (long) (m.get("Length") * 1000);
        for (Trail t : trails.values()) t.flying = false;
        for (Entity e : mc.level.entitiesForRendering()) {
            if (!wanted(e, m.pick("Targets")) || e.isInvisible()) continue;
            Trail t = trails.get(e.getId());
            if (t == null) {
                if (trails.size() >= 48) continue;
                trails.put(e.getId(), t = new Trail());
                t.entity = e;
                t.pearl = e instanceof ThrownEnderpearl;
                t.seed = e.getId() * 0.37;
            }
            // воткнувшаяся стрела стоит на месте, и след за ней просто тает
            if (!t.spots.isEmpty() && t.spots.peekLast().pos.distanceTo(e.position().add(0, 0.12, 0)) < 0.02) continue;
            t.flying = true;
            t.spots.add(new Spot(e.position().add(0, 0.12, 0), now));
        }
        trails.values().removeIf(t -> {
            if (t.pearl && !t.entity.isAlive()) { // жемчуг долетел
                if (!t.spots.isEmpty()) landings.add(new Landing(t.spots.peekLast().pos, now));
                t.pearl = false;
            }
            while (!t.spots.isEmpty() && now - t.spots.peek().time > life) t.spots.poll();
            return t.spots.isEmpty() && !t.entity.isAlive();
        });
        landings.removeIf(l -> now - l.time > 900);
    }

    static void world(float delta) {
        Module m = Visuals.m("PearlTrail");
        long now = System.currentTimeMillis();
        double life = m.get("Length") * 1000, width = 0.03 * m.get("Width");
        String style = m.pick("Style");
        for (Trail t : trails.values()) {
            if (t.spots.isEmpty()) continue;
            List<Spot> spots = new ArrayList<>(t.spots);
            if (t.flying && t.entity.isAlive()) {
                // последняя точка тика ещё впереди картинки: заменяем её на видимое положение
                spots.remove(spots.size() - 1);
                spots.add(new Spot(t.entity.getPosition(delta).add(0, 0.12, 0), now));
            }
            int strands = style.equals("Spiral") ? 2 : 1;
            for (int k = 0; k < strands; k++) {
                double way = 0;
                Vec3 last = null;
                for (Spot s : spots) {
                    float fresh = Draw.clamp((float) (1 - (now - s.time) / life));
                    if (last == null || strands == 1) {
                        if (last != null) way += s.pos.distanceTo(last);
                        World.point(spiral(s.pos, last, way, k, strands, t.seed), width * (0.25 + 0.75 * fresh), Draw.alpha(m.rgb(way * 0.06 + t.seed + k * 0.5), fresh));
                    } else {
                        // между тиками снаряд пролетает больше блока, для спирали нужны промежуточные точки
                        double step = s.pos.distanceTo(last);
                        int n = (int) Math.max(1, Math.min(12, step * 6));
                        for (int i = 1; i <= n; i++) {
                            Vec3 p = last.lerp(s.pos, (double) i / n);
                            World.point(spiral(p, last, way + step * i / n, k, strands, t.seed), width * 0.7 * (0.25 + 0.75 * fresh), Draw.alpha(m.rgb((way + step * i / n) * 0.06 + t.seed + k * 0.5), fresh));
                        }
                        way += step;
                    }
                    last = s.pos;
                }
                World.stroke(false);
            }
            if (style.equals("Stars")) for (int i = 0; i < spots.size(); i++) {
                Spot s = spots.get(i);
                float fresh = Draw.clamp((float) (1 - (now - s.time) / life));
                double a = i * 2.4 + t.seed, fall = (1 - fresh) * 0.5;
                World.sparkle(s.pos.add(Math.cos(a) * 0.18, Math.sin(a * 1.7) * 0.15 - fall, Math.sin(a) * 0.18), 0.17 * fresh, a + now % 100_000 / 400.0, Draw.alpha(m.rgb(i * 0.05 + t.seed), fresh));
            }
            if (t.flying && t.entity.isAlive()) World.orb(spots.get(spots.size() - 1).pos, 0.24 * m.get("Width"), Draw.alpha(m.rgb(t.seed), 0.75f));
        }
        for (Landing l : landings) {
            float age = (now - l.time) / 900f, out = 1 - (1 - age) * (1 - age) * (1 - age);
            if (age >= 1) continue;
            World.rune(l.pos.add(0, 0.05, 0), 0.2 + out * 1.1, age * 3, 1 - age, m);
            for (int i = 0; i < 10; i++) {
                double a = i * Math.PI / 5;
                World.orb(World.ring(l.pos.add(0, 0.1 + out * 1.1 - age * age * 0.9, 0), out * 0.9, a), 0.11 * (1 - age), Draw.alpha(m.rgb(i / 10.0), 1 - age));
            }
        }
    }

    private static Vec3 spiral(Vec3 p, Vec3 from, double way, int k, int strands, double seed) {
        if (strands == 1 || from == null) return p;
        Vec3 dir = p.subtract(from), side = dir.cross(new Vec3(0, 1, 0));
        double len = side.length();
        if (len < 1e-4) return p;
        side = side.scale(1 / len);
        Vec3 over = side.cross(dir).scale(1 / Math.max(1e-4, dir.length()));
        double a = way * 3 + k * Math.PI + seed;
        return p.add(side.scale(Math.cos(a) * 0.17)).add(over.scale(Math.sin(a) * 0.17));
    }
}
