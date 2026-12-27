package visuals.mixin;

import net.minecraft.client.gui.GuiGraphics;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import visuals.HudMore;
import visuals.Visuals;

@Mixin(net.minecraft.client.gui.screens.ChatScreen.class)
public class ChatScreenMixin {
    @Redirect(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphics;fill(IIIII)V", ordinal = 0), require = 0)
    private void swinoInput(GuiGraphics g, int x1, int y1, int x2, int y2, int color) {
        if (Visuals.on("ChatStyle")) HudMore.chatInput(g, x1, y1, x2, y2);
        else g.fill(x1, y1, x2, y2, color);
    }
}
