package sceptre;

import static sceptre.SceptreMod.SOCKET;

import java.util.Map;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.tags.BlockTags;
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
    private record Loadout(ItemAttributeModifiers attributes, ProjectileTraits traits, int cooldownTicks) {}

    // The player's base damage is 1 and base attack speed is 4.
    private static final ItemAttributeModifiers EMPTY_ATTRIBUTES = combatAttributes(2);
    private static final Loadout STONE = new Loadout(combatAttributes(5), new ProjectileTraits(Map.of(
            ProjectileTraits.Trait.PROPULSION, -2, ProjectileTraits.Trait.POWER, 2, ProjectileTraits.Trait.PUNCH, 2)), 10);
    private static final Loadout LOG = new Loadout(combatAttributes(3), new ProjectileTraits(Map.of(
            ProjectileTraits.Trait.PROPULSION, -1, ProjectileTraits.Trait.POWER, 1, ProjectileTraits.Trait.PUNCH, 1)), 10);
    private final MagicProjectileItem projectileItem;

    private static Loadout loadoutFor(Item item) {
        if (item == Items.STONE) return STONE;
        if (item instanceof BlockItem block && block.getBlock().defaultBlockState().is(BlockTags.LOGS)) return LOG;
        return null;
    }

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
        if (stored != null && original.equals(EMPTY_ATTRIBUTES)) {
            var loadout = loadoutFor(stored.item().value());
            if (loadout != null) return loadout.attributes();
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
            var loadout = loadoutFor(block);
            if (loadout == null) return InteractionResult.CONSUME;

            var projectile = projectileItem.getDefaultInstance();
            projectile.set(SceptreMod.APPEARANCE, new ItemStackTemplate(block));
            projectile.set(SceptreMod.TRAITS, loadout.traits());
            MagicProjectileItem.launch(level, player, projectile);
            player.getCooldowns().addCooldown(sceptre, loadout.cooldownTicks());
            player.awardStat(Stats.ITEM_USED.get(this));
            return InteractionResult.SUCCESS;
        }
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;

        ItemStack source = player.getOffhandItem();
        if (loadoutFor(source.getItem()) == null) {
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
