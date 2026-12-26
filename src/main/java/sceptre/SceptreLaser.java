package sceptre;

import java.util.List;
import java.util.Optional;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

final class SceptreLaser {
    record Profile(double range, float damage, int color, float diameter, boolean ignites, boolean powersRedstone,
                   FocusCharge charge) {}

    private record Aim(Vec3 muzzle, Vec3 limit) {}

    static final Profile BEACON = new Profile(32, 3, 0xFFFFFF, 0.16F, false, false, null);
    static final Profile REDSTONE = new Profile(16, 0.5F, 0xE62008, 0.12F, true, true, null);
    static final Profile LIGHTNING = new Profile(16, 0, 0x8CEAFF, 0.14F, false, false, FocusCharge.LIGHTNING);

    private static final AttachmentType<FocusCharge.Ring> FOCUS =
            AttachmentRegistry.create(Identifier.fromNamespaceAndPath("sceptre", "focus"));

    private static final ResourceKey<DamageType> DAMAGE_TYPE =
            ResourceKey.create(Registries.DAMAGE_TYPE, Identifier.fromNamespaceAndPath("sceptre", "laser"));

    private static final AttachmentType<Long> LAST_HEATED_TICK =
            AttachmentRegistry.create(Identifier.fromNamespaceAndPath("sceptre", "last_laser_heat"));

    private static final AttachmentType<Boolean> FIRING =
            AttachmentRegistry.create(Identifier.fromNamespaceAndPath("sceptre", "laser_firing"));

    private SceptreLaser() {}

    static boolean begin(Player caster, InteractionHand hand, Profile profile) {
        if (profile.charge() == null) return true;
        if (aim(caster, profile, hand.asArm(caster.getMainArm()), true) == null) return false;
        if (!caster.level().isClientSide()) caster.setAttached(FOCUS, profile.charge().begin(caster.getLookAngle()));
        return true;
    }

    private static Vec3 socket(Player caster, HumanoidArm arm, int age) {
        return LaserAim.pose(caster.getYRot(), caster.getXRot(), caster.getScale(), arm, caster.isCrouching(), age).socket();
    }

    private static Aim aim(Player caster, Profile profile, HumanoidArm arm, boolean firing) {
        var level = caster.level();
        Vec3 eye = caster.getEyePosition();
        Vec3 forward = caster.getLookAngle();
        Vec3 offset = socket(caster, arm, LaserAim.RAISE_TICKS);
        Vec3 muzzle = eye.add(offset);
        boolean blocked = LaserAim.clip(level, caster, eye, muzzle).getType() == HitResult.Type.BLOCK;
        Vec3 aimLimit = eye.add(forward.scale(profile.range() + offset.length()));
        Vec3 aimPoint = blocked ? muzzle : closestHit(level, caster, eye,
                LaserAim.clip(level, caster, eye, aimLimit).getLocation());
        if (!LaserAim.focused(forward, muzzle, aimPoint, firing, blocked)) return null;
        return new Aim(muzzle, muzzle.add(aimPoint.subtract(muzzle).normalize().scale(profile.range())));
    }

    static void cast(ServerLevel level, ServerPlayer caster, Profile profile, int age) {
        HumanoidArm arm = caster.getUsedItemHand().asArm(caster.getMainArm());
        if (profile.charge() != null) {
            charge(level, caster, profile, arm, age);
            return;
        }
        if (age < LaserAim.RAISE_TICKS) {
            syncIdle(caster, profile, arm, age, caster.getEyePosition().add(socket(caster, arm, age)));
            return;
        }

        var aim = aim(caster, profile, arm, age == LaserAim.RAISE_TICKS || caster.getAttachedOrElse(FIRING, true));
        caster.setAttached(FIRING, aim != null);
        if (aim == null) {
            syncIdle(caster, profile, arm, age, caster.getEyePosition().add(socket(caster, arm, age)));
            return;
        }

        Vec3 muzzle = aim.muzzle();
        var blockHit = LaserAim.clip(level, caster, muzzle, aim.limit());
        Vec3 end = blockHit.getLocation();
        boolean blocked = blockHit.getType() == HitResult.Type.BLOCK;
        sync(caster, new LaserBeamPayload(caster.getId(), arm, age, muzzle, end, profile.color(),
                profile.diameter(), true, blocked, Optional.empty()));
        if (profile.powersRedstone()) LaserRedstone.illuminate(level, caster, muzzle, blockHit);

        var damageType = level.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE).getOrThrow(DAMAGE_TYPE);
        var damageSource = new DamageSource(damageType, caster);
        for (var target : targetsOnSegment(level, caster, muzzle, end)) {
            if (intersection(target.getBoundingBox(), muzzle, end) == null) continue;
            if (profile.ignites() && !target.isInvulnerableTo(level, damageSource)
                    && (!(target instanceof Player victim) || victim.canHarmPlayer(caster))) {
                heat(level, target);
            }
            target.hurtServer(level, damageSource, profile.damage());
        }
    }

    private static void charge(ServerLevel level, ServerPlayer caster, Profile profile, HumanoidArm arm, int age) {
        // Validate the fully raised pose throughout the wind-up, even while the hand is still moving.
        var aim = aim(caster, profile, arm, true);
        var previous = caster.getAttached(FOCUS);
        if (aim == null || previous == null) {
            caster.removeAttached(FOCUS);
            caster.stopUsingItem();
            return;
        }
        var ring = profile.charge().tick(previous, caster.getLookAngle());
        if (!profile.charge().complete(ring)) {
            caster.setAttached(FOCUS, ring);
            var start = caster.getEyePosition().add(socket(caster, arm, age));
            sync(caster, new LaserBeamPayload(caster.getId(), arm, age, start, start, profile.color(),
                    profile.diameter(), false, false, Optional.of(ring)));
            return;
        }

        strike(level, caster, profile, arm, age, ring, aim);
        caster.removeAttached(FOCUS);
        caster.stopUsingItem();
    }

    private static void strike(ServerLevel level, ServerPlayer caster, Profile profile, HumanoidArm arm,
                               int age, FocusCharge.Ring ring, Aim aim) {
        var hit = LaserAim.clip(level, caster, aim.muzzle(), aim.limit());
        Vec3 end = closestHit(level, caster, aim.muzzle(), hit.getLocation());
        var bolt = EntityTypes.LIGHTNING_BOLT.create(level, EntitySpawnReason.TRIGGERED);
        if (bolt == null) return;
        bolt.snapTo(end);
        bolt.setCause(caster);
        if (!level.addFreshEntity(bolt)) return;

        boolean impact = hit.getType() == HitResult.Type.BLOCK || !end.equals(hit.getLocation());
        sync(caster, new LaserBeamPayload(caster.getId(), arm, age, aim.muzzle(), end, profile.color(),
                profile.diameter(), true, impact, Optional.of(ring)));
        caster.getCooldowns().addCooldown(caster.getUseItem(), 60);
    }

    private static Vec3 closestHit(Level level, Player caster, Vec3 eye, Vec3 end) {
        Vec3 closest = end;
        double closestDistance = eye.distanceToSqr(end);
        for (var target : targetsOnSegment(level, caster, eye, end)) {
            Vec3 hit = intersection(target.getBoundingBox(), eye, end);
            if (hit != null && eye.distanceToSqr(hit) < closestDistance) {
                closest = hit;
                closestDistance = eye.distanceToSqr(hit);
            }
        }
        return closest;
    }

    private static List<LivingEntity> targetsOnSegment(Level level, Player caster, Vec3 start, Vec3 end) {
        return level.getEntitiesOfClass(LivingEntity.class, new AABB(start, end).inflate(1.0E-5),
                entity -> entity != caster && entity.isAlive() && !entity.isSpectator());
    }

    private static Vec3 intersection(AABB bounds, Vec3 start, Vec3 end) {
        return bounds.contains(start) ? start : bounds.clip(start, end).orElse(null);
    }

    private static void syncIdle(ServerPlayer caster, Profile profile, HumanoidArm arm, int age, Vec3 muzzle) {
        sync(caster, new LaserBeamPayload(caster.getId(), arm, age, muzzle, muzzle, profile.color(),
                profile.diameter(), false, false, Optional.empty()));
    }

    private static void sync(ServerPlayer caster, LaserBeamPayload payload) {
        send(caster, payload);
        for (ServerPlayer viewer : PlayerLookup.tracking(caster)) {
            if (viewer != caster) send(viewer, payload);
        }
    }

    private static void heat(ServerLevel level, LivingEntity target) {
        if (target.fireImmune() || target.isInWaterOrRain() || target.isInPowderSnow) return;

        long tick = level.getGameTime();
        long lastHeated = target.getAttachedOrElse(LAST_HEATED_TICK, Long.MIN_VALUE);
        if (lastHeated == tick) return;
        target.setAttached(LAST_HEATED_TICK, tick);

        int remaining = target.getRemainingFireTicks();
        if (lastHeated != tick - 1 || remaining <= 0) {
            target.setRemainingFireTicks(Math.max(40, remaining));
        } else if (remaining < Short.MAX_VALUE) {
            // Match vanilla fire contact for a burning player. The entity ticks the fire down separately.
            int added = level.getRandom().nextInt(1, 3);
            target.setRemainingFireTicks(Math.min(remaining + added, Short.MAX_VALUE));
        }
        target.clearFreeze();
    }

    private static void send(ServerPlayer player, LaserBeamPayload payload) {
        if (ServerPlayNetworking.canSend(player, LaserBeamPayload.TYPE)) {
            ServerPlayNetworking.send(player, payload);
        }
    }
}
