package visuals.mixin;

import net.minecraft.client.gui.GuiGraphics;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import visuals.HudMore;
import visuals.Visuals;

@Mixin(net.minecraft.client.gui.components.ChatComponent.class)
public class ChatMixin {
    // require = 0: если другой мод уже изменил чат, игра запустится с обычным видом
    @Redirect(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphics;fill(IIIII)V", ordinal = 0), require = 0)
    private void swinoLine(GuiGraphics g, int x1, int y1, int x2, int y2, int color) {
        if (Visuals.on("ChatStyle")) HudMore.chatLine(g, x1, y1, x2, y2, color);
        else g.fill(x1, y1, x2, y2, color);
    }
}
