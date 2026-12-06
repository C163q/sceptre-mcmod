package sceptre.mixin.client;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import sceptre.SceptreItem;

@Mixin(Minecraft.class)
abstract class LaserUseStartMixin {
    @WrapWithCondition(method = "startUseItem", at = @At(value = "INVOKE", ordinal = 1,
            target = "Lnet/minecraft/client/player/LocalPlayer;itemUsed(Lnet/minecraft/world/InteractionHand;)V"))
    private boolean sceptre$keepCastingHandRaised(LocalPlayer player, InteractionHand hand) {
        // Keep the current pose until the first casting pose arrives from the server.
        return !player.isUsingItem() || player.getUsedItemHand() != hand || !SceptreItem.hasLaser(player.getUseItem());
    }
}
