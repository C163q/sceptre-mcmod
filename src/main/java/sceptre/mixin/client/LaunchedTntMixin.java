package sceptre.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.TntRenderer;
import net.minecraft.client.renderer.entity.state.TntRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.entity.item.PrimedTnt;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import sceptre.client.ProjectileCasting;

@Mixin(TntRenderer.class)
abstract class LaunchedTntMixin {
    @Unique private static final RenderStateDataKey<Float> LAUNCH_SCALE = RenderStateDataKey.create();

    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/item/PrimedTnt;Lnet/minecraft/client/renderer/entity/state/TntRenderState;F)V",
            at = @At("TAIL"))
    private void sceptre$extractLaunch(PrimedTnt tnt, TntRenderState state, float partial, CallbackInfo ci) {
        if (tnt.tickCount > 3 || !ProjectileCasting.isLocalProjectile(tnt.getId())) return;
        float age = Math.max(0, tnt.tickCount - 1 + partial);
        state.setData(LAUNCH_SCALE, 0.25F + age * 0.25F);
    }

    // Scale around the rendered block center, after vanilla translates up by half a block.
    @Inject(method = "submit(Lnet/minecraft/client/renderer/entity/state/TntRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
            at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;translate(FFF)V",
                    ordinal = 0, shift = At.Shift.AFTER))
    private void sceptre$scaleLaunch(TntRenderState state, PoseStack pose, SubmitNodeCollector collector,
                                     CameraRenderState camera, CallbackInfo ci) {
        var scale = state.getData(LAUNCH_SCALE);
        if (camera.isFirstPerson && scale != null) pose.scale(scale, scale, scale);
    }
}
