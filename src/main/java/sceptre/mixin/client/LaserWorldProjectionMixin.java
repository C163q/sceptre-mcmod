package sceptre.mixin.client;

import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.state.GameRenderState;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import sceptre.client.LaserCastingPose;

@Mixin(GameRenderer.class)
abstract class LaserWorldProjectionMixin {
    @Shadow @Final private GameRenderState gameRenderState;

    @ModifyArg(method = "renderLevel", index = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/ProjectionMatrixBuffer;getBuffer(Lorg/joml/Matrix4f;)Lcom/mojang/renderpearl/api/buffers/GpuBufferSlice;"))
    private Matrix4f sceptre$prepareHandProjection(Matrix4f projection) {
        LaserCastingPose.prepareFirstPerson(gameRenderState, projection);
        return projection;
    }
}
