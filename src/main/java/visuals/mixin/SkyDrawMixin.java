package visuals.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(net.minecraft.client.renderer.LevelRenderer.class)
public class SkyDrawMixin {
    @Inject(method = "renderSky", at = @At("TAIL"), require = 0)
    private void swinoSky(CallbackInfo ci) { visuals.Sky.world(); }
}
