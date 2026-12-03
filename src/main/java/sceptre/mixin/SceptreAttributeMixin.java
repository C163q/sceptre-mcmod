package sceptre.mixin;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import sceptre.SceptreItem;

@Mixin(ItemStack.class)
abstract class SceptreAttributeMixin {
    // Both vanilla overloads read the component before applying enchantments.
    // The slot overload equips attributes; the slot-group overload builds tooltips.
    @ModifyVariable(method = {
            "forEachModifier(Lnet/minecraft/world/entity/EquipmentSlot;Ljava/util/function/BiConsumer;)V",
            "forEachModifier(Lnet/minecraft/world/entity/EquipmentSlotGroup;Lorg/apache/commons/lang3/function/TriConsumer;)V"
    }, at = @At("STORE"), ordinal = 0, require = 2)
    private ItemAttributeModifiers sceptre$applySocketAttributes(ItemAttributeModifiers original) {
        var stack = (ItemStack) (Object) this;
        return stack.getItem() instanceof SceptreItem ? SceptreItem.modifiersFor(stack, original) : original;
    }
}
