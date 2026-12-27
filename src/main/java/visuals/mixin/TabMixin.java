package visuals.mixin;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import visuals.HudMore;
import visuals.Visuals;

@Mixin(net.minecraft.client.gui.components.PlayerTabOverlay.class)
public class TabMixin {
    @Inject(method = "render", at = @At("HEAD"), cancellable = true, require = 0)
    private void swinoTab(GuiGraphics g, int width, net.minecraft.world.scores.Scoreboard board, net.minecraft.world.scores.Objective objective, CallbackInfo ci) {
        // если сервер выводит в таб очки или здоровье, оставляем обычный таб, чтобы их не потерять
        if (!Visuals.on("TabList") || objective != null) return;
        HudMore.tab(g);
        ci.cancel();
    }

    @Inject(method = "setHeader", at = @At("HEAD"), require = 0)
    private void swinoHeader(Component text, CallbackInfo ci) { HudMore.header = text; }

    @Inject(method = "setFooter", at = @At("HEAD"), require = 0)
    private void swinoFooter(Component text, CallbackInfo ci) { HudMore.footer = text; }

    @Inject(method = "reset", at = @At("HEAD"), require = 0)
    private void swinoReset(CallbackInfo ci) { HudMore.header = HudMore.footer = null; }
}
