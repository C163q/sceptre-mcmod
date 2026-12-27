package sceptre;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.HumanoidArm;

public record GrassUsePayload(int casterId, HumanoidArm arm) implements CustomPacketPayload {
    public static final Type<GrassUsePayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath("sceptre", "grass_use"));
    public static final StreamCodec<ByteBuf, GrassUsePayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, GrassUsePayload::casterId,
            ByteBufCodecs.BOOL.map(left -> left ? HumanoidArm.LEFT : HumanoidArm.RIGHT, arm -> arm == HumanoidArm.LEFT),
            GrassUsePayload::arm, GrassUsePayload::new);

    @Override
    public Type<GrassUsePayload> type() {
        return TYPE;
    }
}
