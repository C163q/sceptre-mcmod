package sceptre;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** The same union of grid-aligned boxes drives sweeping, rendering and placement. */
final class GroupShape {
    static final GroupShape BEDROCK = new GroupShape(5,
            new AABB(0, 1, 1, 5, 4, 4),
            new AABB(1, 0, 1, 4, 5, 4),
            new AABB(1, 1, 0, 4, 4, 5));

    static GroupShape cube(int side) {
        return new GroupShape(side, new AABB(0, 0, 0, side, side, side));
    }

    final int side;
    final List<BlockPos> cells;
    private final List<AABB> boxes;

    private GroupShape(int side, AABB... parts) {
        this.side = side;
        boxes = List.of(parts);
        int last = side - 1;
        cells = BlockPos.betweenClosedStream(BlockPos.ZERO, new BlockPos(last, last, last))
                .filter(pos -> boxes.stream().anyMatch(box -> box.contains(Vec3.atCenterOf(pos))))
                .map(BlockPos::immutable).toList();
    }

    List<AABB> at(AABB bounds) {
        if (boxes.size() == 1) return List.of(bounds);
        var min = bounds.getMinPosition();
        return boxes.stream().map(box -> box.move(min)).toList();
    }
}
