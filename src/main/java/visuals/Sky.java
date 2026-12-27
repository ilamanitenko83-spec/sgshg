package visuals;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import net.fabricmc.fabric.api.client.rendering.v1.CoreShaderRegistrationCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import org.joml.Vector3f;

/** небо из шейдера: в мире и на экране входа */
public class Sky {
    private static ShaderInstance shader;
    private static float shown;

    static void register() {
        CoreShaderRegistrationCallback.EVENT.register(ctx -> ctx.register(
                ResourceLocation.fromNamespaceAndPath("myvisuals", "sky"), DefaultVertexFormat.POSITION_TEX, s -> shader = s));
    }

    /** сразу после обычного неба и до блоков, поэтому мир его закрывает */
    public static void world() {
        Minecraft mc = Minecraft.getInstance();
        if (shader == null || mc.level == null || mc.level.dimension() == Level.NETHER) return;
        Module m = Visuals.m("CustomSky");
        float want = m.enabled ? m.get("Power") : 0;
        if (m.pick("When").equals("Night") && mc.level.dimension() == Level.OVERWORLD) {
            long t = Math.floorMod(mc.level.getDayTime(), 24000L);
            want *= t < 12500 ? 0 : t < 14000 ? (t - 12500) / 1500f : t < 22000 ? 1 : t < 23500 ? (23500 - t) / 1500f : 0;
        }
        shown = Draw.ease(shown, want, 4);
        if (shown < 0.01f) return;
        var camera = mc.gameRenderer.getMainCamera();
        var rotation = camera.rotation();
        var projection = RenderSystem.getProjectionMatrix();
        // размеры экрана в лучах берутся из самой матрицы, поэтому зум и угол обзора учтены
        draw(rotation.transform(new Vector3f(1f / projection.m00(), 0, 0)), rotation.transform(new Vector3f(0, 1f / projection.m11(), 0)),
                camera.getLookVector(), m.rgb(0), m.rgb(0.5), m.get("Style"), Theme.quality(), shown);
    }

    /** фон экрана входа: камера смотрит чуть вверх и медленно поворачивается; false, если шейдера нет */
    static boolean backdrop(int w, int h, float mouseX, float mouseY) {
        if (shader == null) return false;
        double yaw = System.currentTimeMillis() % 100_000_000 / 90_000.0 + mouseX * 0.05, pitch = 0.46 - mouseY * 0.03, tan = 0.72, wide = tan * w / h;
        float cy = (float) Math.cos(yaw), sy = (float) Math.sin(yaw), cp = (float) Math.cos(pitch), sp = (float) Math.sin(pitch);
        draw(new Vector3f((float) (cy * wide), 0, (float) (sy * wide)), new Vector3f((float) (-sy * sp * tan), (float) (cp * tan), (float) (cy * sp * tan)),
                new Vector3f(sy * cp, sp, -cy * cp), Theme.at(0), Theme.at(0.5), Visuals.m("CustomSky").get("Style"), Theme.quality(), 1);
        return true;
    }

    private static void draw(Vector3f right, Vector3f up, Vector3f look, int a, int b, float mode, int detail, float alpha) {
        shader.safeGetUniform("SkyRight").set(right.x, right.y, right.z);
        shader.safeGetUniform("SkyUp").set(up.x, up.y, up.z);
        shader.safeGetUniform("SkyLook").set(look.x, look.y, look.z);
        color("ColorA", a);
        color("ColorB", b);
        shader.safeGetUniform("Time").set(System.currentTimeMillis() % 3_600_000 / 1000f);
        shader.safeGetUniform("Mode").set(mode);
        shader.safeGetUniform("Detail").set((float) detail);
        shader.safeGetUniform("Alpha").set(alpha);
        Post.screenPass(shader);
    }

    private static void color(String name, int c) { shader.safeGetUniform(name).set((c >> 16 & 255) / 255f, (c >> 8 & 255) / 255f, (c & 255) / 255f); }
}
