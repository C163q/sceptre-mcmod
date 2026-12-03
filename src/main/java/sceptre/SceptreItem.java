package sceptre;

import net.minecraft.core.component.DataComponentType;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.level.Level;

public final class SceptreItem extends Item {
    static final DataComponentType<ItemStackTemplate> SOCKET = DataComponentType.<ItemStackTemplate>builder()
            .persistent(ItemStackTemplate.CODEC)
            .networkSynchronized(ItemStackTemplate.STREAM_CODEC)
            .build();

    // The player's base damage is 1 and base attack speed is 4.
    private static final ItemAttributeModifiers EMPTY_ATTRIBUTES = combatAttributes(2);
    private static final ItemAttributeModifiers STONE_ATTRIBUTES = combatAttributes(5);

    private static ItemAttributeModifiers combatAttributes(double damageBonus) {
        return ItemAttributeModifiers.builder()
                .add(Attributes.ATTACK_DAMAGE, new AttributeModifier(BASE_ATTACK_DAMAGE_ID, damageBonus,
                        AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
                .add(Attributes.ATTACK_SPEED, new AttributeModifier(BASE_ATTACK_SPEED_ID, -2.8,
                        AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
                .build();
    }

    public static ItemAttributeModifiers modifiersFor(ItemStack stack, ItemAttributeModifiers original) {
        var stored = stack.get(SOCKET);
        if (stored != null && stored.item().value() == Items.STONE && original.equals(EMPTY_ATTRIBUTES)) {
            return STONE_ATTRIBUTES;
        }
        return original;
    }

    public SceptreItem(Properties properties) {
        super(properties.attributes(EMPTY_ATTRIBUTES));
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND || player.isSpectator()) return InteractionResult.PASS;
        ItemStack sceptre = player.getMainHandItem();
        if (sceptre.has(SOCKET)) return InteractionResult.CONSUME;

        ItemStack source = player.getOffhandItem();
        if (source.getItem() != Items.STONE) {
            // Finish this use silently so the offhand block isn't placed as a fallback.
            return source.getItem() instanceof BlockItem ? InteractionResult.CONSUME : InteractionResult.PASS;
        }
        if (!level.isClientSide()) {
            sceptre.set(SOCKET, ItemStackTemplate.fromNonEmptyStack(source, 1));
            source.shrink(1);
        }
        return InteractionResult.SUCCESS;
    }

    public static boolean unloadIntoEmptyHand(ServerPlayer player) {
        InteractionHand emptyHand;
        if (player.getOffhandItem().isEmpty()) emptyHand = InteractionHand.OFF_HAND;
        else if (player.getMainHandItem().isEmpty()) emptyHand = InteractionHand.MAIN_HAND;
        else return false;

        ItemStack sceptre = emptyHand == InteractionHand.OFF_HAND ? player.getMainHandItem() : player.getOffhandItem();
        if (!(sceptre.getItem() instanceof SceptreItem)) return false;
        var stored = sceptre.remove(SOCKET);
        if (stored == null) return false;

        player.setItemInHand(emptyHand, stored.create());
        player.stopUsingItem();
        return true;
    }
}
