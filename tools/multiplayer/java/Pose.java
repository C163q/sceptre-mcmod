package multiplayer.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.world.entity.HumanoidArm;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import sceptre.client.CastingPose;
import sceptre.client.MultiplayerProbe;

@Mixin(value = CastingPose.class, remap = false)
abstract class Pose {
    @Inject(method = {"placeFirstPersonItem", "placeThirdPersonItem"}, at = @At("HEAD"))
    private static void held(AvatarRenderState avatar, HumanoidArm arm, ItemStackRenderState item,
                             PoseStack pose, SubmitNodeCollector collector, CallbackInfo ci) {
        MultiplayerProbe.held(avatar, arm);
    }
}
