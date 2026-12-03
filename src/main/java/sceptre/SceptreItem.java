package sceptre;

import static sceptre.SceptreMod.SOCKET;

import java.util.Map;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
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
    private record Shot(ProjectileTraits traits, int cooldownTicks) {}

    private static final ProjectileTraits STONE_TRAITS = new ProjectileTraits(Map.of(
            ProjectileTraits.Trait.PROPULSION, -2, ProjectileTraits.Trait.POWER, 2, ProjectileTraits.Trait.PUNCH, 2));
    private static final Map<Item, Shot> SHOTS = Map.of(Items.STONE, new Shot(STONE_TRAITS, 10));
    private final MagicProjectileItem projectileItem;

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

    public SceptreItem(Properties properties, MagicProjectileItem projectileItem) {
        super(properties.attributes(EMPTY_ATTRIBUTES));
        this.projectileItem = projectileItem;
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        if (player.isSpectator()) return InteractionResult.PASS;
        ItemStack sceptre = player.getItemInHand(hand);
        var stored = sceptre.get(SOCKET);
        if (stored != null) {
            Item block = stored.item().value();
            var shot = SHOTS.get(block);
            if (shot == null) return InteractionResult.CONSUME;

            var projectile = projectileItem.getDefaultInstance();
            projectile.set(SceptreMod.APPEARANCE, new ItemStackTemplate(block));
            projectile.set(SceptreMod.TRAITS, shot.traits());
            MagicProjectileItem.launch(level, player, projectile);
            player.getCooldowns().addCooldown(sceptre, shot.cooldownTicks());
            player.awardStat(Stats.ITEM_USED.get(this));
            return InteractionResult.SUCCESS;
        }
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;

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
