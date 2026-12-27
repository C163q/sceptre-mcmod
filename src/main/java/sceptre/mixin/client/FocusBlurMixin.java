package sceptre.mixin.client;

import com.mojang.blaze3d.resource.CrossFrameResourcePool;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import sceptre.client.FocusBlur;

@Mixin(GameRenderer.class)
abstract class FocusBlurMixin {
    @Shadow @Final private CrossFrameResourcePool resourcePool;

    @Inject(method = "render3dHud", at = @At("HEAD"))
    private void sceptre$blurWorld(CallbackInfo ci) {
        var renderer = (GameRenderer) (Object) this;
        FocusBlur.render(renderer.gameRenderState().levelRenderState, renderer.mainRenderTarget(), resourcePool);
    }
}
