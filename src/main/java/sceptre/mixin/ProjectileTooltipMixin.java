package sceptre.mixin;

import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.TooltipDisplay;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import sceptre.MagicProjectileItem;

@Mixin(ItemStack.class)
abstract class ProjectileTooltipMixin {
    @ModifyVariable(method = "addDetailsToTooltip", at = @At("HEAD"), argsOnly = true)
    private TooltipDisplay sceptre$hideEmptyPotion(TooltipDisplay display) {
        var stack = (ItemStack) (Object) this;
        if (stack.getItem() instanceof MagicProjectileItem) {
            var potion = stack.get(DataComponents.POTION_CONTENTS);
            if (potion != null && !potion.hasEffects()) return display.withHidden(DataComponents.POTION_CONTENTS, true);
        }
        return display;
    }
}
