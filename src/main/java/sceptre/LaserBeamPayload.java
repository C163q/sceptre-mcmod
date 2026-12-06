package sceptre;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;

public record LaserBeamPayload(int casterId, Vec3 start, Vec3 end, int color, float diameter, boolean blocked)
        implements CustomPacketPayload {
    public static final Type<LaserBeamPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath("sceptre", "laser_beam"));
    public static final StreamCodec<ByteBuf, LaserBeamPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, LaserBeamPayload::casterId,
            Vec3.STREAM_CODEC, LaserBeamPayload::start,
            Vec3.STREAM_CODEC, LaserBeamPayload::end,
            ByteBufCodecs.INT, LaserBeamPayload::color,
            ByteBufCodecs.FLOAT, LaserBeamPayload::diameter,
            ByteBufCodecs.BOOL, LaserBeamPayload::blocked,
            LaserBeamPayload::new);

    @Override
    public Type<LaserBeamPayload> type() {
        return TYPE;
    }
}
