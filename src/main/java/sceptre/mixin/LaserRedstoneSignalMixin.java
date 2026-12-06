package sceptre.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.SignalGetter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import sceptre.LaserRedstone;

@Mixin(SignalGetter.class)
interface LaserRedstoneSignalMixin {
    @Inject(method = {"getSignal", "getDirectSignal"}, at = @At("RETURN"), cancellable = true)
    private void sceptre$addLaserInput(BlockPos source, Direction face, CallbackInfoReturnable<Integer> result) {
        if ((Object) this instanceof ServerLevel level && result.getReturnValueI() < 15
                && LaserRedstone.powers(level, source, face)) {
            result.setReturnValue(15);
        }
    }
}
