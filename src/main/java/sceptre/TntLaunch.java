package sceptre;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

final class TntLaunch {
    private static final double SPEED = 1.25;
    private static final double SPREAD = Math.toRadians(1.5);

    private TntLaunch() {}

    private static Vec3 muzzle(Player caster, HumanoidArm arm) {
        return caster.getEyePosition().add(SceptreLaser.socket(caster, arm, LaserAim.RAISE_TICKS));
    }

    static boolean hasRoom(Player caster, HumanoidArm arm) {
        var level = caster.level();
        var center = muzzle(caster, arm);
        var type = EntityTypes.TNT;
        // Check both the path to the socket and the full volume of the spawned TNT, including glass.
        var path = new ClipContext(caster.getEyePosition(), center, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, caster);
        return level.clip(path).getType() == HitResult.Type.MISS && level.noBlockCollision(caster,
                AABB.ofSize(center, type.getWidth(), type.getHeight(), type.getWidth()));
    }

    static boolean fire(ServerLevel level, ServerPlayer caster, HumanoidArm arm) {
        if (!level.getGameRules().get(GameRules.TNT_EXPLODES) || !hasRoom(caster, arm)) return false;
        var center = muzzle(caster, arm);
        var tnt = new PrimedTnt(level, center.x, center.y - EntityTypes.TNT.getHeight() / 2, center.z, caster);
        tnt.setDeltaMovement(velocity(caster));
        if (!level.addFreshEntity(tnt)) return false;

        ProjectileShotPayload.send(caster, arm, tnt.getId());
        level.playSound(null, tnt.getX(), tnt.getY(), tnt.getZ(), SoundEvents.TNT_PRIMED, SoundSource.BLOCKS, 1, 1);
        level.gameEvent(caster, GameEvent.PRIME_FUSE, tnt.blockPosition());
        return true;
    }

    private static Vec3 velocity(Player caster) {
        // Uniform solid angle in a narrow cone. The shaft's tilt does not change the launch angle.
        var random = caster.getRandom();
        double cos = 1 - random.nextDouble() * (1 - Math.cos(SPREAD));
        double sin = Math.sqrt(1 - cos * cos);
        double roll = random.nextDouble() * Math.TAU;
        var forward = caster.getLookAngle().normalize();
        var right = Vec3.directionFromRotation(0, caster.getYRot() + 90);
        var up = right.cross(forward);
        return forward.scale(cos).add(right.scale(sin * Math.cos(roll)))
                .add(up.scale(sin * Math.sin(roll))).normalize().scale(SPEED);
    }
}
