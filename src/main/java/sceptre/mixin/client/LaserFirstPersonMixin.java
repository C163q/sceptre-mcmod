package sceptre.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.FirstPersonHandsAndItemsRenderState;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import sceptre.SceptreItem;
import sceptre.client.CastingPose;

@Mixin(FirstPersonHandsAndItemsRenderer.class)
abstract class LaserFirstPersonMixin {
    @Inject(method = "submitArmWithItem", at = @At(value = "INVOKE", ordinal = 1,
            target = "Lnet/minecraft/client/renderer/item/ItemStackRenderState;submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;III)V"))
    private void sceptre$placeCastingStaff(PlayerRenderState player, FirstPersonHandsAndItemsRenderState hands,
            float partialTick, float pitch, InteractionHand hand, float swing, ItemStack stack,
            float equip, PoseStack pose, SubmitNodeCollector collector, int light, CallbackInfo ci) {
        if (!SceptreItem.usesCastingPose(stack) && SceptreItem.projectileCooldown(stack) == 0) return;
        var avatar = player.avatarRenderState;
        var item = hand == InteractionHand.MAIN_HAND ? hands.mainHandRenderState : hands.offHandRenderState;
        CastingPose.placeFirstPersonItem(avatar, hand.asArm(avatar.mainArm), item, pose, collector);
    }
}
