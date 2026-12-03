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
import net.minecraft.world.phys.Vec3;

public final class MagicProjectile extends ThrowableItemProjectile {
    private ProjectileTraits traits = ProjectileTraits.EMPTY;

    MagicProjectile(EntityType<? extends MagicProjectile> type, Level level) {
        super(type, level);
    }

    MagicProjectile(ServerLevel level, LivingEntity owner, ItemStack stack) {
        super(SceptreMod.MAGIC_PROJECTILE_TYPE, owner, level, MagicProjectileItem.appearanceOf(stack));
        traits = stack.getOrDefault(SceptreMod.TRAITS, ProjectileTraits.EMPTY);
    }

    public Vec3 adjustKnockback(Vec3 previous, Vec3 vanilla, Vec3 opposingImpulse) {
        int punch = traits.levels().getOrDefault(ProjectileTraits.Trait.PUNCH, 0);
        if (punch == 0) return vanilla;

        // Vanilla's default hit has strength 0.4. Scale only this hit's change in motion.
        if (punch < 0) {
            double remaining = Math.max(0.0, 1.0 + punch * (0.1 / 0.4));
            return previous.lerp(vanilla, remaining);
        }

        // Vanilla subtracts this horizontal vector after resistance and direction are resolved.
        double horizontalScale = punch * (0.1 / 0.4);
        double lift = opposingImpulse.horizontalDistance() * punch * (0.02 / 0.4);
        return vanilla.add(-opposingImpulse.x * horizontalScale, lift, -opposingImpulse.z * horizontalScale);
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
