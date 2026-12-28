package multiplayer.mixin;

import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import sceptre.client.MultiplayerProbe;

@Mixin(GameRenderer.class)
abstract class Frame {
    @Inject(method = "render", at = @At("TAIL"))
    private void capture(CallbackInfo ci) throws Exception {
        MultiplayerProbe.frame((GameRenderer) (Object) this);
    }
}
