package visuals;

import java.util.Arrays;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/** копилка четырёхугольников; координаты хранятся относительно камеры */
class Batch {
    private float[] pos = new float[3 * 4096];
    private int[] col = new int[4096];
    private int n;

    /** точка в координатах мира; вычитание камеры в double, чтобы вдали от центра мира ничего не дрожало */
    void vertex(Vec3 p, int argb) { near(p.x - World.cam.x, p.y - World.cam.y, p.z - World.cam.z, argb); }

    /** точка, уже посчитанная относительно камеры */
    void near(double x, double y, double z, int argb) {
        if (n == col.length) { pos = Arrays.copyOf(pos, pos.length * 2); col = Arrays.copyOf(col, n * 2); }
        int i = n * 3;
        pos[i] = (float) x;
        pos[i + 1] = (float) y;
        pos[i + 2] = (float) z;
        col[n++] = argb;
    }

    void quad(Vec3 a, Vec3 b, Vec3 c, Vec3 d, int ca, int cb, int cc, int cd) {
        if ((ca | cb | cc | cd) >>> 24 == 0) return;
        vertex(a, ca); vertex(b, cb); vertex(c, cc); vertex(d, cd);
    }

    int size() { return n; }

    /** в буфер уходят цвета, уже умноженные на прозрачность; у свечения альфа почти ноль, и оно прибавляется к картинке */
    void pour(BufferBuilder b, boolean light) {
        for (int i = 0; i < n; i++) {
            int c = col[i], a = c >>> 24;
            int r = (c >> 16 & 255) * a / 255, g = (c >> 8 & 255) * a / 255, l = (c & 255) * a / 255;
            // ноль нельзя: шейдер игры такие пиксели выбрасывает
            b.addVertex(pos[i * 3], pos[i * 3 + 1], pos[i * 3 + 2]).setColor((light ? 1 : a) << 24 | r << 16 | g << 8 | l);
        }
        n = 0;
    }
}

/** эффекты с общей точкой привязки: лежат в памяти видеокарты и рисуются одним вызовом */
class Group {
    final Batch solid = new Batch(), glow = new Batch();
    private VertexBuffer buffer;
    private boolean empty = true;
    private Vec3 cam = Vec3.ZERO, anchor = Vec3.ZERO;

    /** начать заполнение: всё, что рисует World, попадёт сюда */
    void open(Vec3 anchor) {
        this.anchor = anchor;
        cam = World.cam;
        World.solid = solid;
        World.glow = glow;
    }

    void close() {
        empty = solid.size() + glow.size() == 0;
        if (empty) return;
        BufferBuilder b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        solid.pour(b, false);
        glow.pour(b, true);
        if (buffer == null) buffer = new VertexBuffer(VertexBuffer.Usage.DYNAMIC);
        buffer.bind();
        buffer.upload(b.buildOrThrow());
        VertexBuffer.unbind();
    }

    boolean visible() { return !empty; }

    /** готовая сетка сдвигается вслед за камерой и за своим хозяином, поэтому не отстаёт от него */
    void draw(Matrix4f view, Vec3 now) {
        if (empty) return;
        float x = (float) (cam.x - World.cam.x + now.x - anchor.x), y = (float) (cam.y - World.cam.y + now.y - anchor.y), z = (float) (cam.z - World.cam.z + now.z - anchor.z);
        buffer.bind();
        buffer.drawWithShader(new Matrix4f(view).translate(x, y, z), RenderSystem.getProjectionMatrix(), GameRenderer.getPositionColorShader());
    }

    static void begin() {
        RenderSystem.enableBlend();
        RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
        RenderSystem.disableCull();
        RenderSystem.enableDepthTest(); // сквозь стены ничего не видно
        RenderSystem.depthMask(false);
        RenderSystem.setShaderColor(1, 1, 1, 1);
    }

    static void end() {
        VertexBuffer.unbind();
        RenderSystem.depthMask(true);
        RenderSystem.enableCull();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableBlend();
    }
}
