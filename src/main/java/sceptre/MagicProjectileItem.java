package sceptre;

import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;

public final class MagicProjectileItem extends Item {
    private static final ItemStackTemplate STONE = new ItemStackTemplate(Items.STONE);

    public MagicProjectileItem(Properties properties) {
        super(properties.stacksTo(16).useCooldown(0.5F).component(SceptreMod.APPEARANCE, STONE)
                .component(DataComponents.POTION_DURATION_SCALE, 0.125F));
    }

    public static ItemStack appearanceOf(ItemStack stack) {
        return stack.getOrDefault(SceptreMod.APPEARANCE, STONE).create();
    }

    static MagicProjectile launch(Level level, Player player, ItemStack stack, HumanoidArm launchArm) {
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.SNOWBALL_THROW,
                SoundSource.NEUTRAL, 0.5F, 0.4F / (level.getRandom().nextFloat() * 0.4F + 0.8F));
        if (level instanceof ServerLevel server) {
            var traits = stack.getOrDefault(SceptreMod.TRAITS, ProjectileTraits.EMPTY);
            return Projectile.spawnProjectileFromRotation(
                    (world, owner, item) -> new MagicProjectile(world, owner, item, launchArm), server, stack, player,
                    0.0F, traits.launchSpeed(), traits.launchSpread());
        }
        return null;
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        launch(level, player, stack, null);
        player.awardStat(Stats.ITEM_USED.get(this));
        stack.consume(1, player);
        return InteractionResult.SUCCESS;
    }
}
