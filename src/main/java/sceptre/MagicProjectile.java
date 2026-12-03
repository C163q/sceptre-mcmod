package sceptre;

import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrowableItemProjectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;

public final class MagicProjectile extends ThrowableItemProjectile {
    private ProjectileTraits traits = ProjectileTraits.EMPTY;

    MagicProjectile(EntityType<? extends MagicProjectile> type, Level level) {
        super(type, level);
    }

    MagicProjectile(ServerLevel level, LivingEntity owner, ItemStack stack) {
        super(SceptreMod.MAGIC_PROJECTILE_TYPE, owner, level, MagicProjectileItem.appearanceOf(stack));
        traits = stack.getOrDefault(SceptreMod.TRAITS, ProjectileTraits.EMPTY);
    }

    @Override
    protected void addAdditionalSaveData(ValueOutput output) {
        super.addAdditionalSaveData(output);
        if (!traits.levels().isEmpty()) output.store("traits", ProjectileTraits.CODEC, traits);
    }

    @Override
    protected void readAdditionalSaveData(ValueInput input) {
        super.readAdditionalSaveData(input);
        traits = input.read("traits", ProjectileTraits.CODEC).orElse(ProjectileTraits.EMPTY);
    }

    @Override
    protected Item getDefaultItem() {
        return Items.STONE;
    }

    @Override
    protected void onHitEntity(EntityHitResult hit) {
        super.onHitEntity(hit);
        if (level() instanceof ServerLevel server) {
            hit.getEntity().hurtServer(server, damageSources().thrown(this, getOwner()), traits.baseDamage());
        }
    }

    @Override
    protected void onHit(HitResult hit) {
        super.onHit(hit);
        if (level() instanceof ServerLevel server) {
            var particles = new ItemParticleOption(ParticleTypes.ITEM, ItemStackTemplate.fromNonEmptyStack(getItem()));
            var pos = hit.getLocation();
            server.sendParticles(particles, pos.x, pos.y, pos.z, 8, 0, 0, 0, 0);
            discard();
        }
    }
}
