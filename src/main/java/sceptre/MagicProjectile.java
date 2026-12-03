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
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;

public final class MagicProjectile extends ThrowableItemProjectile {
    MagicProjectile(EntityType<? extends MagicProjectile> type, Level level) {
        super(type, level);
    }

    MagicProjectile(ServerLevel level, LivingEntity owner, ItemStack stack) {
        super(SceptreMod.MAGIC_PROJECTILE_TYPE, owner, level, MagicProjectileItem.appearanceOf(stack));
    }

    @Override
    protected Item getDefaultItem() {
        return Items.STONE;
    }

    @Override
    protected void onHitEntity(EntityHitResult hit) {
        super.onHitEntity(hit);
        if (level() instanceof ServerLevel server) {
            hit.getEntity().hurtServer(server, damageSources().thrown(this, getOwner()), 1.0F);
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
