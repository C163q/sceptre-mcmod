package sceptre;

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
import net.minecraft.world.InteractionHand;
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

    private SceptreLaser() {}

    static void cast(ServerLevel level, ServerPlayer caster, Profile profile) {
        Vec3 eye = caster.getEyePosition();
        Vec3 direction = caster.getLookAngle();
        var blockHit = level.clip(new BeamClip(eye, eye.add(direction.scale(profile.range())), caster));
        Vec3 end = blockHit.getLocation();
        boolean blocked = blockHit.getType() == HitResult.Type.BLOCK;

        var area = new AABB(eye, end).inflate(1.0E-5);
        var damageType = level.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE).getOrThrow(DAMAGE_TYPE);
        var damageSource = new DamageSource(damageType, caster);
        for (var target : level.getEntitiesOfClass(LivingEntity.class, area,
                entity -> entity != caster && entity.isAlive() && !entity.isSpectator())) {
            var bounds = target.getBoundingBox();
            if (bounds.contains(eye) || bounds.clip(eye, end).isPresent()) {
                if (profile.ignites() && !target.isInvulnerableTo(level, damageSource)
                        && (!(target instanceof Player victim) || victim.canHarmPlayer(caster))) {
                    heat(level, target);
                }
                target.hurtServer(level, damageSource, profile.damage());
            }
        }

        Vec3 right = Vec3.directionFromRotation(0, caster.getYRot() + 90);
        HumanoidArm arm = caster.getUsedItemHand() == InteractionHand.MAIN_HAND
                ? caster.getMainArm() : caster.getMainArm().getOpposite();
        double forward = Math.min(0.55, eye.distanceTo(end) * 0.5);
        Vec3 offset = eye.add(direction.scale(forward))
                .add(right.scale(arm == HumanoidArm.RIGHT ? 0.50 : -0.50)).add(0, 0.16, 0);
        Vec3 start = level.clip(new BeamClip(eye, offset, caster)).getType() == HitResult.Type.MISS ? offset : eye;

        var payload = new LaserBeamPayload(caster.getId(), start, end, profile.color(), profile.diameter(), blocked);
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
