package sceptre.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import sceptre.MagicProjectile;

@Mixin(LivingEntity.class)
abstract class ProjectileKnockbackMixin {
    @WrapOperation(method = "knockback(DDDLnet/minecraft/world/damagesource/DamageSource;FZ)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;setDeltaMovement(DDD)V"))
    private void sceptre$applyPunch(LivingEntity target, double x, double y, double z, Operation<Void> original,
                                    @Local(argsOnly = true) DamageSource source, @Local(ordinal = 1) Vec3 opposingImpulse) {
        if (source != null && source.getDirectEntity() instanceof MagicProjectile projectile) {
            Vec3 motion = projectile.adjustKnockback(target.getDeltaMovement(), new Vec3(x, y, z), opposingImpulse);
            original.call(target, motion.x, motion.y, motion.z);
        } else {
            original.call(target, x, y, z);
        }
    }
}
