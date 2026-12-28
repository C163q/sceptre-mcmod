package multiplayer.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import sceptre.LaserBeamPayload;
import sceptre.client.MultiplayerProbe;

@Mixin(targets = "sceptre.client.LaserRenderer", remap = false)
abstract class Beam {
    @Inject(method = "render", at = @At("HEAD"))
    private static void drawn(PoseStack.Pose pose, VertexConsumer vertices, Vec3 start, Vec3 end,
                              LaserBeamPayload beam, float width, double time, boolean blocked, CallbackInfo ci) {
        MultiplayerProbe.beam = beam;
    }
}
