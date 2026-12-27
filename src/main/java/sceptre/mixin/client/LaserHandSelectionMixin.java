package sceptre.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.client.player.FirstPersonHandsAndItems;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.state.level.FirstPersonHandsAndItemsRenderState.HandRenderSelection;
import net.minecraft.world.InteractionHand;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import sceptre.SceptreItem;

@Mixin(FirstPersonHandsAndItems.class)
abstract class LaserHandSelectionMixin {
    @ModifyReturnValue(method = "evaluateWhichHandsToRender", at = @At("RETURN"))
    private static HandRenderSelection sceptre$selectCastingHand(HandRenderSelection selection, LocalPlayer player) {
        if (player.isUsingItem() && player.getUsedItemHand() == InteractionHand.OFF_HAND
                && SceptreItem.usesCastingPose(player.getUseItem())) {
            return HandRenderSelection.onlyForHand(InteractionHand.OFF_HAND);
        }
        return selection;
    }
}
