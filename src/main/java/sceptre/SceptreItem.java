package sceptre;

import static sceptre.SceptreMod.SOCKET;

import java.util.Map;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.level.Level;

public final class SceptreItem extends Item {
    private static final int CAST_DURATION = 72_000;
    private record Loadout(ItemAttributeModifiers attributes, ProjectileTraits traits, int cooldownTicks,
                           PotionContents meleeEffects, PotionContents projectileEffects, SceptreLaser.Profile laser, FocusedCast focused) {
        Loadout(ItemAttributeModifiers attributes, ProjectileTraits traits, int cooldownTicks,
                PotionContents meleeEffects, PotionContents projectileEffects) {
            this(attributes, traits, cooldownTicks, meleeEffects, projectileEffects, null, null);
        }
        Loadout(ItemAttributeModifiers attributes, ProjectileTraits traits, int cooldownTicks) {
            this(attributes, traits, cooldownTicks, PotionContents.EMPTY, PotionContents.EMPTY);
        }

        Loadout(ItemAttributeModifiers attributes, SceptreLaser.Profile laser) {
            this(attributes, ProjectileTraits.EMPTY, 0, PotionContents.EMPTY, PotionContents.EMPTY, laser, null);
        }

        Loadout(ItemAttributeModifiers attributes, FocusedCast focused) {
            this(attributes, ProjectileTraits.EMPTY, 0, PotionContents.EMPTY, PotionContents.EMPTY, null, focused);
        }

        boolean held() {
            return laser != null || focused != null;
        }
    }

    private static final ItemAttributeModifiers EMPTY_ATTRIBUTES = combatAttributes(3, 1.2);
    private static final Loadout STONE = new Loadout(combatAttributes(6, 1.2), new ProjectileTraits(Map.of(
            ProjectileTraits.Trait.PROPULSION, -2, ProjectileTraits.Trait.POWER, 2, ProjectileTraits.Trait.PUNCH, 2)), 10);
    private static final Loadout LOG = new Loadout(combatAttributes(4, 1.2), new ProjectileTraits(Map.of(
            ProjectileTraits.Trait.PROPULSION, -1, ProjectileTraits.Trait.POWER, 1, ProjectileTraits.Trait.PUNCH, 1)), 10);
    private static final Loadout PLANKS = new Loadout(combatAttributes(3, 1.4), ProjectileTraits.EMPTY, 10);
    private static final Loadout CRAFTING_TABLE = new Loadout(combatAttributes(4, 1.0), ProjectileTraits.EMPTY, 0);
    private static final Loadout DIRT = new Loadout(combatAttributes(3, 0.8), new ProjectileTraits(Map.of(
            ProjectileTraits.Trait.PROPULSION, -6, ProjectileTraits.Trait.PRECISION, -20, ProjectileTraits.Trait.PUNCH, -4)),
            2, slowness(0), slowness(2));
    private static final Loadout GRASS = new Loadout(combatAttributes(0, 0.8), ProjectileTraits.EMPTY, 0);
    private static final Loadout BEACON = new Loadout(combatAttributes(12, 1.0), SceptreLaser.BEACON);
    private static final Loadout REDSTONE = new Loadout(combatAttributes(7, 1.0), SceptreLaser.REDSTONE);
    private static final Loadout LIGHTNING_ROD = new Loadout(STONE.attributes(), FocusedCast.LIGHTNING);
    private static final Loadout TNT = new Loadout(EMPTY_ATTRIBUTES, FocusedCast.TNT);
    private static final Loadout OBSIDIAN = new Loadout(combatAttributes(10, 1.0), FocusedCast.OBSIDIAN);
    private static final Loadout BEDROCK = new Loadout(combatAttributes(22, 1.0), FocusedCast.BEDROCK);
    private final MagicProjectileItem projectileItem;

    private static PotionContents slowness(int amplifier) {
        return PotionContents.EMPTY.withEffectAdded(new MobEffectInstance(MobEffects.SLOWNESS, 40, amplifier));
    }

    private static Loadout loadoutFor(Item item) {
        if (item == Items.TNT) return TNT;
        if (item == Items.OBSIDIAN) return OBSIDIAN;
        if (item == Items.BEDROCK) return BEDROCK;
        if (item == Items.STONE) return STONE;
        if (item == Items.CRAFTING_TABLE) return CRAFTING_TABLE;
        if (item == Items.GRASS_BLOCK) return GRASS;
        if (item == Items.BEACON) return BEACON;
        if (item == Items.REDSTONE_BLOCK) return REDSTONE;
        if (item instanceof BlockItem block) {
            var state = block.getBlock().defaultBlockState();
            if (state.is(BlockTags.LIGHTNING_RODS)) return LIGHTNING_ROD;
            if (state.is(BlockTags.LOGS)) return LOG;
            if (state.is(BlockTags.PLANKS)) return PLANKS;
            if (state.is(BlockTags.DIRT)) return DIRT;
        }
        return null;
    }

    private static ItemAttributeModifiers combatAttributes(double damage, double speed) {
        // Vanilla players start with 1 attack damage and 4 attack speed.
        var modifiers = ItemAttributeModifiers.builder();
        if (damage > 0) {
            modifiers.add(Attributes.ATTACK_DAMAGE, new AttributeModifier(BASE_ATTACK_DAMAGE_ID, damage - 1,
                    AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND);
        }
        return modifiers.add(Attributes.ATTACK_SPEED, new AttributeModifier(BASE_ATTACK_SPEED_ID, speed - 4,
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

    public static boolean tryHealingTouch(Player player, Entity target) {
        var stack = player.getMainHandItem();
        if (!(stack.getItem() instanceof SceptreItem)) return false;
        var stored = stack.get(SOCKET);
        if (stored == null || stored.item().value() != Items.GRASS_BLOCK) return false;

        if (!player.level().isClientSide() && target instanceof LivingEntity living && living.isAlive()) {
            living.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 50), player);
        }
        player.resetOnlyAttackStrengthTicker();
        return true;
    }

    @Override
    public void hurtEnemy(ItemStack stack, LivingEntity target, LivingEntity attacker) {
        var stored = stack.get(SOCKET);
        if (stored == null || target.level().isClientSide()) return;
        var loadout = loadoutFor(stored.item().value());
        if (loadout != null) {
            loadout.meleeEffects().forEachEffect(effect -> target.addEffect(effect, attacker), 1.0F);
        }
    }

    private static Loadout equipped(ItemStack stack) {
        if (!(stack.getItem() instanceof SceptreItem)) return null;
        var stored = stack.get(SOCKET);
        return stored == null ? null : loadoutFor(stored.item().value());
    }

    public static int projectileCooldown(ItemStack stack) {
        var loadout = equipped(stack);
        return loadout == null ? 0 : loadout.cooldownTicks();
    }

    public static boolean usesCastingPose(ItemStack stack) {
        var loadout = equipped(stack);
        return loadout != null && loadout.held();
    }

    public static FocusCharge focusFor(ItemStack stack) {
        var loadout = equipped(stack);
        return loadout == null || loadout.focused() == null ? null : loadout.focused().charge;
    }

    @Override
    public int getUseDuration(ItemStack stack, LivingEntity user) {
        return usesCastingPose(stack) ? CAST_DURATION : super.getUseDuration(stack, user);
    }

    @Override
    public void onUseTick(Level level, LivingEntity user, ItemStack stack, int remainingTicks) {
        var loadout = equipped(stack);
        if (loadout == null || !loadout.held() || !user.isAlive() || user.isSpectator()) {
            user.stopUsingItem();
            return;
        }
        if (level instanceof ServerLevel server && user instanceof ServerPlayer player) {
            int age = CAST_DURATION - remainingTicks;
            if (loadout.focused() != null) loadout.focused().tick(server, player, age);
            else SceptreLaser.cast(server, player, loadout.laser(), age);
        }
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
            if (loadout.held()) {
                if (loadout.focused() != null && !loadout.focused().begin(player, hand)) return InteractionResult.FAIL;
                player.startUsingItem(hand);
                if (!level.isClientSide()) player.awardStat(Stats.ITEM_USED.get(this));
                return InteractionResult.CONSUME;
            }

            if (loadout == CRAFTING_TABLE) {
                if (player instanceof ServerPlayer serverPlayer) openCraftingTable(serverPlayer, sceptre);
                return InteractionResult.SUCCESS;
            }

            if (loadout == GRASS) {
                if (!level.isClientSide()) {
                    var dirt = new ItemStackTemplate(Items.DIRT, stored.components());
                    sceptre.set(SOCKET, dirt.withCount(stored.count()));
                    player.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 100, 1), player);
                    if (player instanceof ServerPlayer caster) {
                        SceptreMod.sendToViewers(caster, new GrassUsePayload(caster.getId(), hand.asArm(caster.getMainArm())));
                    }
                    level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.GENERIC_EAT.value(),
                            SoundSource.PLAYERS, 1.0F, 1.0F);
                    player.awardStat(Stats.ITEM_USED.get(this));
                }
                return InteractionResult.SUCCESS;
            }

            var projectile = projectileItem.getDefaultInstance();
            projectile.set(SceptreMod.APPEARANCE, new ItemStackTemplate(block));
            projectile.set(SceptreMod.TRAITS, loadout.traits());
            if (loadout.projectileEffects().hasEffects()) {
                projectile.set(DataComponents.POTION_CONTENTS, loadout.projectileEffects());
                projectile.set(DataComponents.POTION_DURATION_SCALE, 1.0F);
            }
            var arm = hand.asArm(player.getMainArm());
            var shot = MagicProjectileItem.launch(level, player, projectile, arm);
            if (shot != null && player instanceof ServerPlayer caster) {
                ProjectileShotPayload.send(caster, arm, shot.getId());
            }
            player.getCooldowns().addCooldown(sceptre, loadout.cooldownTicks());
            player.awardStat(Stats.ITEM_USED.get(this));
            return InteractionResult.CONSUME;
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

    private static void openCraftingTable(ServerPlayer player, ItemStack sceptre) {
        // CraftingMenu needs a real level access for recipe updates and returning unused inputs.
        var access = ContainerLevelAccess.create(player.level(), player.blockPosition());
        var provider = new SimpleMenuProvider((id, inventory, owner) -> new CraftingMenu(id, inventory, access) {
            @Override
            public boolean stillValid(Player user) {
                // Vanilla hand swaps move the same stack. A second, identical sceptre cannot keep this menu open.
                return user.isAlive() && (user.getMainHandItem() == sceptre || user.getOffhandItem() == sceptre)
                        && equipped(sceptre) == CRAFTING_TABLE;
            }
        }, Component.translatable("container.crafting"));
        if (player.openMenu(provider).isPresent()) {
            player.awardStat(Stats.INTERACT_WITH_CRAFTING_TABLE);
            player.awardStat(Stats.ITEM_USED.get(sceptre.getItem()));
        }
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
