package sceptre;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.Vec3;

final class ObsidianLaunch {
    private static final double SPEED = 1.5;

    private ObsidianLaunch() {}

    static boolean fire(ServerLevel level, ServerPlayer caster, HumanoidArm arm) {
        var group = SceptreMod.OBSIDIAN_GROUP.create(level, EntitySpawnReason.TRIGGERED);
        if (group == null) return false;
        var look = caster.getLookAngle();
        // Keep cardinal shots parallel to grid faces despite float yaw round-off.
        var direction = new Vec3(clean(look.x), clean(look.y), clean(look.z)).normalize();
        double half = group.side() * 0.5;
        var center = launchCenter(caster, direction, half);
        group.setPos(center.x, center.y - half, center.z);
        group.setOwner(caster);
        group.setDeltaMovement(direction.scale(SPEED));
        if (!level.addFreshEntity(group)) return false;
        ProjectileShotPayload.send(caster, arm, group.getId());
        level.playSound(null, center.x, center.y, center.z, SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 0.65F, 0.65F);
        level.gameEvent(caster, GameEvent.PROJECTILE_SHOOT, group.blockPosition());
        return true;
    }

    private static double clean(double value) {
        return Math.abs(value) < 1.0E-6 ? 0 : value;
    }

    private static Vec3 launchCenter(ServerPlayer caster, Vec3 direction, double half) {
        // Lift horizontal shots off the floor. Leave half a block for grid snapping on immediate impact.
        var origin = caster.getEyePosition().add(0, 0.8 * (1 - Math.abs(direction.y)), 0);
        var clearance = caster.getBoundingBox().inflate(half + 0.5);
        double horizontal = (half + 0.5 + caster.getBbWidth() / 2) / Math.max(Math.abs(direction.x), Math.abs(direction.z));
        double vertical = direction.y == 0 ? Double.POSITIVE_INFINITY
                : ((direction.y > 0 ? clearance.maxY : clearance.minY) - origin.y) / direction.y;
        return origin.add(direction.scale(Math.min(horizontal, vertical)));
    }
}
