package sceptre;

import java.util.List;
import java.util.function.BiConsumer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ColorParticleOption;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrowableItemProjectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

public final class MagicProjectile extends ThrowableItemProjectile {
    private static final EntityDataAccessor<List<ParticleOptions>> POTION_TRAIL =
            SynchedEntityData.defineId(MagicProjectile.class, EntityDataSerializers.PARTICLES);
    private static final EntityDataAccessor<Byte> LAUNCH_ARM =
            SynchedEntityData.defineId(MagicProjectile.class, EntityDataSerializers.BYTE);
    private static final byte NONE = 0, LEFT = 1, RIGHT = 2;
    private BiConsumer<MagicProjectile, HumanoidArm> launchListener;
    private Vec3 displayOffset = Vec3.ZERO;
    private PotionContents potion = PotionContents.EMPTY;
    private float potionDurationScale = 1.0F;
    private ProjectileTraits traits = ProjectileTraits.EMPTY;

    MagicProjectile(EntityType<? extends MagicProjectile> type, Level level) {
        super(type, level);
    }

    MagicProjectile(ServerLevel level, LivingEntity owner, ItemStack stack, HumanoidArm launchArm) {
        super(SceptreMod.MAGIC_PROJECTILE_TYPE, owner, level, MagicProjectileItem.appearanceOf(stack));
        if (launchArm != null) entityData.set(LAUNCH_ARM, launchArm == HumanoidArm.LEFT ? LEFT : RIGHT);
        traits = stack.getOrDefault(SceptreMod.TRAITS, ProjectileTraits.EMPTY);
        potionDurationScale = stack.getOrDefault(DataComponents.POTION_DURATION_SCALE, 1.0F);
        setPotion(stack.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY));
    }

    private void setPotion(PotionContents contents) {
        potion = contents;
        entityData.set(POTION_TRAIL, contents.hasEffects()
                ? List.of(ColorParticleOption.create(ParticleTypes.ENTITY_EFFECT, contents.getColor()))
                : List.of());
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(POTION_TRAIL, List.of());
        builder.define(LAUNCH_ARM, NONE);
    }

    // The client loads the entity before applying the rest of the same spawn bundle.
    public void onSceptreLaunch(BiConsumer<MagicProjectile, HumanoidArm> listener) {
        launchListener = listener;
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (key != LAUNCH_ARM || launchListener == null || tickCount != 0) return;
        byte arm = entityData.get(LAUNCH_ARM);
        if (arm == NONE) return;
        var listener = launchListener;
        launchListener = null;
        listener.accept(this, arm == LEFT ? HumanoidArm.LEFT : HumanoidArm.RIGHT);
    }

    // Client only. Both the rendered item and its potion particles start at the same socket.
    public void setDisplayOffset(Vec3 offset) {
        displayOffset = offset;
    }

    public float displayWeight(float partial) {
        if (displayOffset == Vec3.ZERO || tickCount > 2) return 0;
        return 1 - Math.max(0, tickCount - 1 + partial) / 2;
    }

    public Vec3 displayOffset(float partial) {
        float weight = displayWeight(partial);
        return weight == 0 ? Vec3.ZERO : displayOffset.scale(weight);
    }

    @Override
    public void tick() {
        // Never replay the launch when a viewer starts tracking a projectile in flight.
        if (tickCount == 1 && !level().isClientSide()) entityData.set(LAUNCH_ARM, NONE);
        super.tick();
        if (level().isClientSide()) {
            var offset = displayOffset(1);
            for (var particle : entityData.get(POTION_TRAIL)) {
                for (int i = 0; i < 2; i++) {
                    level().addParticle(particle, getRandomX(0.5) + offset.x, getRandomY() + offset.y,
                            getRandomZ(0.5) + offset.z, 0, 0, 0);
                }
            }
        }
    }

    @Override
    public Vec3 getMovementToShoot(double x, double y, double z, float speed, float spread) {
        if (spread <= 1.0F) return super.getMovementToShoot(x, y, z, speed, spread);
        // Sample a unit-speed throw so wide spread changes direction at any propulsion level.
        return super.getMovementToShoot(x, y, z, 1.0F, spread).normalize().scale(speed);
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
        if (potion.hasEffects()) {
            output.store("potion_contents", PotionContents.CODEC, potion);
            output.putFloat("potion_duration_scale", potionDurationScale);
        }
    }

    @Override
    protected void readAdditionalSaveData(ValueInput input) {
        super.readAdditionalSaveData(input);
        traits = input.read("traits", ProjectileTraits.CODEC).orElse(ProjectileTraits.EMPTY);
        potionDurationScale = input.getFloatOr("potion_duration_scale", 1.0F);
        setPotion(input.read("potion_contents", PotionContents.CODEC).orElse(PotionContents.EMPTY));
    }

    @Override
    protected Item getDefaultItem() {
        return Items.STONE;
    }

    @Override
    protected void onHitEntity(EntityHitResult hit) {
        super.onHitEntity(hit);
        if (level() instanceof ServerLevel server) {
            var target = hit.getEntity();
            boolean hitLanded = target.hurtServer(server, damageSources().thrown(this, getOwner()), traits.baseDamage());
            if (hitLanded && target instanceof LivingEntity living && potion.hasEffects()) {
                var source = getEffectSource();
                potion.forEachEffect(effect -> living.addEffect(effect, source), potionDurationScale);
            }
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
