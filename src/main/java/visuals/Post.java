package visuals;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.fabricmc.fabric.api.client.rendering.v1.CoreShaderRegistrationCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;

/** эффекты поверх готового кадра: свечение рук и motion blur */
public class Post {
    private static ShaderInstance glow;
    private static TextureTarget depthCopy, history;
    private static boolean hasHistory;

    static void register() {
        CoreShaderRegistrationCallback.EVENT.register(ctx -> ctx.register(
                ResourceLocation.fromNamespaceAndPath("myvisuals", "hand_glow"), DefaultVertexFormat.POSITION_TEX, s -> glow = s));
    }

    private static TextureTarget fit(TextureTarget t, RenderTarget main, boolean depth) {
        if (t == null) return new TextureTarget(main.width, main.height, depth, Minecraft.ON_OSX);
        if (t.width != main.width || t.height != main.height) {
            t.resize(main.width, main.height, Minecraft.ON_OSX);
            hasHistory = false;
        }
        return t;
    }

    private static void blit(RenderTarget from, RenderTarget to, int mask) {
        GlStateManager._glBindFramebuffer(36008, from.frameBufferId);
        GlStateManager._glBindFramebuffer(36009, to.frameBufferId);
        GlStateManager._glBlitFrameBuffer(0, 0, from.width, from.height, 0, 0, to.width, to.height, mask, 9728);
    }

    private static VertexBuffer screen, grid;

    private static VertexBuffer upload(BufferBuilder b) {
        VertexBuffer v = new VertexBuffer(VertexBuffer.Usage.STATIC);
        v.bind();
        v.upload(b.buildOrThrow());
        return v;
    }

    /** прямоугольник на весь экран своим шейдером, без глубины */
    static void screenPass(ShaderInstance shader) {
        fullscreenMesh();
        begin2d();
        RenderSystem.setShaderColor(1, 1, 1, 1);
        draw(screen, shader);
        end2d();
    }

    /** сетка один раз загружается в видеокарту; координаты уже экранные, матрицы не нужны */
    private static void draw(VertexBuffer v, ShaderInstance shader) {
        v.bind();
        v.drawWithShader(new Matrix4f(), new Matrix4f(), shader);
        VertexBuffer.unbind();
    }

    private static void fullscreen() {
        fullscreenMesh();
        draw(screen, GameRenderer.getPositionTexShader());
    }

    private static void fullscreenMesh() {
        if (screen == null) {
            BufferBuilder b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
            b.addVertex(-1, -1, 0).setUv(0, 0);
            b.addVertex(1, -1, 0).setUv(1, 0);
            b.addVertex(1, 1, 0).setUv(1, 1);
            b.addVertex(-1, 1, 0).setUv(0, 1);
            screen = upload(b);
        }
    }

    private static TextureTarget layer;

    /** слой HUD: paint вызывается, только если пора обновить картинку, иначе это один прямоугольник на экран */
    static void layer(net.minecraft.client.gui.GuiGraphics g, boolean due, Runnable paint) {
        RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
        g.flush();
        boolean stale = layer == null || layer.width != main.width || layer.height != main.height;
        if (due || stale) {
            layer = fit(layer, main, true);
            RenderSystem.depthMask(true); // иначе глубина слоя не очистится
            layer.setClearColor(0, 0, 0, 0);
            layer.clear(Minecraft.ON_OSX);
            layer.bindWrite(true);
            try {
                paint.run();
                g.flush();
            } finally {
                main.bindWrite(true);
            }
        }
        begin2d();
        // цвета в слое уже умножены на прозрачность
        RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
        RenderSystem.setShaderTexture(0, layer.getColorTextureId());
        RenderSystem.setShaderColor(1, 1, 1, 1);
        fullscreen();
        RenderSystem.defaultBlendFunc();
        end2d();
    }

    private static void begin2d() {
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
    }

    private static void end2d() {
        RenderSystem.depthMask(true);
        RenderSystem.enableDepthTest();
        RenderSystem.disableBlend();
    }

    /** экран плитками: вершинный шейдер сразу выбрасывает те, рядом с которыми нет руки */
    private static void tiles() {
        if (grid != null) { draw(grid, glow); return; }
        int nx = 32, ny = 18;
        BufferBuilder b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
        for (int i = 0; i < nx; i++) for (int j = 0; j < ny; j++) {
            float x1 = 2f * i / nx - 1, x2 = 2f * (i + 1) / nx - 1, y1 = 2f * j / ny - 1, y2 = 2f * (j + 1) / ny - 1;
            float u = (i + 0.5f) / nx, v = (j + 0.5f) / ny; // UV хранит центр плитки
            b.addVertex(x1, y1, 0).setUv(u, v);
            b.addVertex(x2, y1, 0).setUv(u, v);
            b.addVertex(x2, y2, 0).setUv(u, v);
            b.addVertex(x1, y2, 0).setUv(u, v);
        }
        grid = upload(b);
        draw(grid, glow);
    }

    public static void afterWorld() {
        Minecraft mc = Minecraft.getInstance();
        boolean hands = Visuals.on("HandGlow") && glow != null && mc.options.getCameraType().isFirstPerson() && !mc.options.hideGui;
        boolean blur = Visuals.on("MotionBlur");
        if (!blur) hasHistory = false;
        if (!hands && !blur) return;
        RenderTarget main = mc.getMainRenderTarget();

        begin2d();

        if (hands) {
            // после мира глубина очищена, поэтому в ней осталась только рука
            depthCopy = fit(depthCopy, main, true);
            blit(main, depthCopy, 256);
            main.bindWrite(false);
            Module m = Visuals.m("HandGlow");
            int c = m.rgb(0), e = m.rgb(0.4);
            glow.setSampler("DepthSampler", depthCopy.getDepthTextureId());
            glow.safeGetUniform("GlowColor").set((c >> 16 & 255) / 255f, (c >> 8 & 255) / 255f, (c & 255) / 255f);
            glow.safeGetUniform("GlowColor2").set((e >> 16 & 255) / 255f, (e >> 8 & 255) / 255f, (e & 255) / 255f);
            glow.safeGetUniform("Time").set(System.currentTimeMillis() % 100_000 / 1000f);
            glow.safeGetUniform("Texel").set(1f / main.width, 1f / main.height);
            glow.safeGetUniform("Radius").set(m.get("Width") * main.height / 1080f);
            glow.safeGetUniform("Power").set(m.get("Power") * 1.6f);
            tiles();
        }
        if (blur) {
            history = fit(history, main, false);
            main.bindWrite(false);
            if (hasHistory) {
                // сила не зависит от FPS
                float alpha = (float) Math.pow(Visuals.m("MotionBlur").get("Strength"), Draw.dt * 60);
                    RenderSystem.setShaderTexture(0, history.getColorTextureId());
                RenderSystem.setShaderColor(1, 1, 1, Math.min(0.92f, alpha));
                fullscreen();
                RenderSystem.setShaderColor(1, 1, 1, 1);
            }
            blit(main, history, 16384);
            hasHistory = true;
        }

        main.bindWrite(false);
        end2d();
    }
}
