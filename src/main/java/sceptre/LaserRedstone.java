package sceptre;

import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.Map;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.redstone.ExperimentalRedstoneUtils;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

public final class LaserRedstone {
    private static final AttachmentType<LaserRedstone> INPUTS = AttachmentRegistry.createDefaulted(
            Identifier.fromNamespaceAndPath("sceptre", "laser_redstone"), LaserRedstone::new);

    private record Input(EnumSet<Direction> faces, Block block, boolean conducts) {}

    private Map<BlockPos, Input> active = Map.of();
    private Map<BlockPos, Input> pending = new LinkedHashMap<>();

    private LaserRedstone() {}

    static void register() {
        ServerTickEvents.END_LEVEL_TICK.register(level -> {
            var inputs = level.getAttached(INPUTS);
            if (inputs != null) inputs.flush(level);
        });
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            for (var level : server.getAllLevels()) {
                var inputs = level.getAttached(INPUTS);
                if (inputs == null) continue;
                inputs.pending.clear();
                inputs.flush(level);
            }
        });
    }

    public static boolean powers(ServerLevel level, BlockPos source, Direction face) {
        var inputs = level.getAttached(INPUTS);
        if (inputs == null || inputs.active.isEmpty()) return false;

        // SignalGetter passes the direction from the receiver to the queried source.
        var input = inputs.active.get(source.relative(face.getOpposite()));
        return input != null && input.faces().contains(face);
    }

    static void illuminate(ServerLevel level, ServerPlayer caster, Vec3 muzzle, BlockHitResult endHit) {
        Vec3 end = endHit.getLocation();
        boolean blocked = endHit.getType() == HitResult.Type.BLOCK;
        var context = CollisionContext.of(caster);
        BlockGetter.traverseBlocks(muzzle, end, level, (world, pos) -> {
            if (blocked && pos.equals(endHit.getBlockPos())) return null;
            var state = world.getBlockState(pos);
            if (state.isAir() || state.getBlock() instanceof LiquidBlock) return null;
            var hit = state.getShape(world, pos, context).clip(muzzle, end, pos);
            if (hit != null) record(world, pos, state, hit.getDirection());
            return null;
        }, world -> null);
        if (blocked) {
            BlockPos pos = endHit.getBlockPos();
            record(level, pos, level.getBlockState(pos), endHit.getDirection());
        }
    }

    private static void record(ServerLevel level, BlockPos pos, BlockState state, Direction face) {
        var pending = level.getAttachedOrCreate(INPUTS).pending;
        var input = pending.get(pos);
        if (input != null && input.block() == state.getBlock()) {
            input.faces().add(face);
        } else {
            pending.put(pos.immutable(), new Input(EnumSet.of(face), state.getBlock(), state.isRedstoneConductor(level, pos)));
        }
    }

    private void flush(ServerLevel level) {
        if (active.isEmpty() && pending.isEmpty()) return;

        var previous = active;
        active = pending;
        pending = new LinkedHashMap<>();
        // Publish all new inputs before notifying any circuit to avoid intermediate pulses.
        for (var entry : active.entrySet()) {
            var before = previous.get(entry.getKey());
            var after = entry.getValue();
            if (!after.equals(before)) refresh(level, entry.getKey(), before, after);
        }
        for (var entry : previous.entrySet()) {
            if (!active.containsKey(entry.getKey())) refresh(level, entry.getKey(), entry.getValue(), null);
        }
    }

    private static void refresh(ServerLevel level, BlockPos target, Input before, Input after) {
        if (!level.hasChunk(SectionPos.blockToSectionCoord(target.getX()), SectionPos.blockToSectionCoord(target.getZ()))) return;

        var face = (after == null ? before : after).faces().iterator().next();
        var up = face.getAxis().isVertical() ? Direction.NORTH : Direction.UP;
        var orientation = ExperimentalRedstoneUtils.initialOrientation(level, face.getOpposite(), up);
        level.neighborChanged(target, Blocks.REPEATER, orientation);
        if ((before != null && before.conducts()) || (after != null && after.conducts())) {
            level.updateNeighborsAt(target, Blocks.REPEATER, orientation);
        }
    }
}
