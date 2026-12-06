package sceptre;

import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.tag.convention.v2.ConventionalBlockTags;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

final class SceptreLaser {
    record Profile(double range, float damage, int color, float diameter, boolean ignites) {}

    static final Profile BEACON = new Profile(32, 3, 0xFFFFFF, 0.16F, false);
    static final Profile REDSTONE = new Profile(16, 0.5F, 0xE62008, 0.12F, true);

    private static final ResourceKey<DamageType> DAMAGE_TYPE =
            ResourceKey.create(Registries.DAMAGE_TYPE, Identifier.fromNamespaceAndPath("sceptre", "laser"));

    private static final AttachmentType<Long> LAST_HEATED_TICK =
            AttachmentRegistry.create(Identifier.fromNamespaceAndPath("sceptre", "last_laser_heat"));

    private static final AttachmentType<Boolean> FIRING =
            AttachmentRegistry.create(Identifier.fromNamespaceAndPath("sceptre", "laser_firing"));

    private SceptreLaser() {}

    static void cast(ServerLevel level, ServerPlayer caster, Profile profile, int age) {
        Vec3 eye = caster.getEyePosition();
        Vec3 forward = caster.getLookAngle();
        HumanoidArm arm = caster.getUsedItemHand().asArm(caster.getMainArm());
        var pose = LaserAim.pose(caster.getYRot(), caster.getXRot(), caster.getScale(), arm, caster.isCrouching(), age);
        Vec3 muzzle = eye.add(pose.socket());
        boolean muzzleBlocked = level.clip(new BeamClip(eye, muzzle, caster)).getType() == HitResult.Type.BLOCK;
        Vec3 aimLimit = eye.add(forward.scale(profile.range() + pose.socket().length()));
        Vec3 aimPoint = muzzleBlocked ? muzzle : findAimPoint(level, caster, eye, aimLimit);
        boolean firing = LaserAim.focused(forward, muzzle, aimPoint,
                age == 0 || caster.getAttachedOrElse(FIRING, true), muzzleBlocked);
        caster.setAttached(FIRING, firing);
        if (!firing) {
            sync(caster, new LaserBeamPayload(caster.getId(), arm, age, muzzle, muzzle, profile.color(),
                    profile.diameter(), false, false));
            return;
        }

        Vec3 limit = muzzle.add(aimPoint.subtract(muzzle).normalize().scale(profile.range()));
        var blockHit = level.clip(new BeamClip(muzzle, limit, caster));
        Vec3 end = blockHit.getLocation();
        boolean blocked = blockHit.getType() == HitResult.Type.BLOCK;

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

        sync(caster, new LaserBeamPayload(caster.getId(), arm, age, muzzle, end, profile.color(), profile.diameter(), true, blocked));
    }

    private static Vec3 findAimPoint(ServerLevel level, ServerPlayer caster, Vec3 eye, Vec3 limit) {
        Vec3 end = level.clip(new BeamClip(eye, limit, caster)).getLocation();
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

    private static List<LivingEntity> targetsOnSegment(ServerLevel level, ServerPlayer caster, Vec3 start, Vec3 end) {
        return level.getEntitiesOfClass(LivingEntity.class, new AABB(start, end).inflate(1.0E-5),
                entity -> entity != caster && entity.isAlive() && !entity.isSpectator());
    }

    private static Vec3 intersection(AABB bounds, Vec3 start, Vec3 end) {
        return bounds.contains(start) ? start : bounds.clip(start, end).orElse(null);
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

    private static final class BeamClip extends ClipContext {
        BeamClip(Vec3 from, Vec3 to, ServerPlayer caster) {
            super(from, to, Block.COLLIDER, Fluid.NONE, caster);
        }

        @Override
        public VoxelShape getBlockShape(BlockState state, BlockGetter level, BlockPos pos) {
            if (!state.is(Blocks.TINTED_GLASS) && !state.is(ConventionalBlockTags.GLASS_BLOCKS_TINTED)
                    && (state.is(ConventionalBlockTags.GLASS_BLOCKS) || state.is(ConventionalBlockTags.GLASS_PANES))) {
                return Shapes.empty();
            }
            return super.getBlockShape(state, level, pos);
        }
    }
}
