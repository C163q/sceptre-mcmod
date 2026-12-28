package multiplayer.mixin;

import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import sceptre.client.MultiplayerProbe;

@Mixin(Minecraft.class)
abstract class Controls {
    @Shadow private void startUseItem() { throw new AssertionError(); }

    @Inject(method = "tick", at = @At("TAIL"))
    private void control(CallbackInfo ci) throws Exception {
        MultiplayerProbe.tick((Minecraft) (Object) this, this::startUseItem);
    }
}
