package sceptre.mixin;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import sceptre.SceptreItem;

@Mixin(Player.class)
abstract class HealingTouchMixin {
    // Vanilla has accepted the target but has not created a damage source or run attack effects.
    @Inject(method = "attack", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/player/Player;createAttackSource(Lnet/minecraft/world/item/ItemStack;)Lnet/minecraft/world/damagesource/DamageSource;"),
            cancellable = true)
    private void sceptre$healInsteadOfAttacking(Entity target, CallbackInfo ci) {
        if (SceptreItem.tryHealingTouch((Player) (Object) this, target)) ci.cancel();
    }
}
