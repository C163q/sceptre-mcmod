package sceptre;

import io.netty.buffer.ByteBuf;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.HumanoidArm;

public record ProjectileShotPayload(int casterId, HumanoidArm arm, int projectileId) implements CustomPacketPayload {
    public static final Type<ProjectileShotPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath("sceptre", "projectile_shot"));
    public static final StreamCodec<ByteBuf, ProjectileShotPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, ProjectileShotPayload::casterId,
            ByteBufCodecs.BOOL.map(left -> left ? HumanoidArm.LEFT : HumanoidArm.RIGHT, arm -> arm == HumanoidArm.LEFT),
            ProjectileShotPayload::arm,
            ByteBufCodecs.VAR_INT, ProjectileShotPayload::projectileId,
            ProjectileShotPayload::new);

    static void send(ServerPlayer caster, HumanoidArm arm, int projectileId) {
        var shot = new ProjectileShotPayload(caster.getId(), arm, projectileId);
        shot.sendTo(caster);
        for (var viewer : PlayerLookup.tracking(caster)) shot.sendTo(viewer);
    }

    private void sendTo(ServerPlayer viewer) {
        if (ServerPlayNetworking.canSend(viewer, TYPE)) ServerPlayNetworking.send(viewer, this);
    }

    @Override
    public Type<ProjectileShotPayload> type() {
        return TYPE;
    }
}
