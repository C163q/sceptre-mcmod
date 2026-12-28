package sceptre;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** The earliest simultaneous contacts on one straight segment of the flight. */
final class GroupImpact {
    private static final double EPSILON = 1.0E-7;
    private static final Direction.Axis[] AXES = Direction.Axis.values();
    final List<BlockPos> blocks = new ArrayList<>();
    final List<LivingEntity> targets = new ArrayList<>();
    double fraction = 1;

    static GroupImpact first(ServerLevel level, AABB bounds, List<AABB> boxes, Vec3 motion,
                             Player owner, Set<UUID> touching) {
        var impact = new GroupImpact();
        var sweep = bounds.expandTowards(motion).inflate(EPSILON);
        // Include shapes extending outside their own cell, such as fences.
        for (var pos : BlockPos.betweenClosed(sweep.inflate(1))) {
            if (!level.isInWorldBounds(pos) || !level.hasChunkAt(pos)) continue;
            var state = level.getBlockState(pos);
            if (state.isAir() || state.liquid()) continue;
            var shape = state.getCollisionShape(level, pos);
            if (shape.isEmpty()) shape = state.getShape(level, pos);
            double first = Double.POSITIVE_INFINITY;
            for (var part : shape.toAabbs()) {
                first = Math.min(first, firstEntry(boxes, motion, part.move(pos)));
            }
            if (impact.include(first)) impact.blocks.add(pos.immutable());
        }
        for (var target : level.getEntitiesOfClass(LivingEntity.class, sweep)) {
            if (target == owner || !target.isAlive() || target.isSpectator() || touching.contains(target.getUUID())) continue;
            if (owner != null && target instanceof Player player && !player.canHarmPlayer(owner)) continue;
            if (impact.include(firstEntry(boxes, motion, target.getBoundingBox()))) impact.targets.add(target);
        }
        return impact;
    }

    // Count an obstacle only once even when it overlaps several parts of the group.
    private static double firstEntry(List<AABB> boxes, Vec3 motion, AABB obstacle) {
        double first = Double.POSITIVE_INFINITY;
        for (var box : boxes) first = Math.min(first, entry(box, motion, obstacle));
        return first;
    }

    private boolean include(double time) {
        if (time > fraction + EPSILON) return false;
        if (time < fraction - EPSILON) {
            blocks.clear();
            targets.clear();
        }
        fraction = Math.min(fraction, time);
        return true;
    }

    // Intersect the three open overlap intervals. A tangential slide is not a hit.
    static double entry(AABB box, Vec3 motion, AABB obstacle) {
        double enter = 0, exit = Double.POSITIVE_INFINITY;
        for (var axis : AXES) {
            double speed = motion.get(axis);
            double near = obstacle.min(axis) - box.max(axis);
            double far = obstacle.max(axis) - box.min(axis);
            if (Math.abs(speed) < EPSILON) {
                if (near >= -EPSILON || far <= EPSILON) return Double.POSITIVE_INFINITY;
            } else {
                enter = Math.max(enter, (speed > 0 ? near : far) / speed);
                exit = Math.min(exit, (speed > 0 ? far : near) / speed);
            }
        }
        return enter < exit - EPSILON ? enter : Double.POSITIVE_INFINITY;
    }
}
