package sceptre;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.phys.Vec3;

public record LaserBeamPayload(int casterId, HumanoidArm arm, int age, Vec3 start, Vec3 end,
                               int color, float diameter, boolean firing, boolean blocked)
        implements CustomPacketPayload {
    public static final Type<LaserBeamPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath("sceptre", "laser_casting"));
    public static final StreamCodec<ByteBuf, LaserBeamPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, LaserBeamPayload::casterId,
            ByteBufCodecs.BOOL.map(left -> left ? HumanoidArm.LEFT : HumanoidArm.RIGHT, arm -> arm == HumanoidArm.LEFT),
            LaserBeamPayload::arm,
            ByteBufCodecs.VAR_INT, LaserBeamPayload::age,
            Vec3.STREAM_CODEC, LaserBeamPayload::start,
            Vec3.STREAM_CODEC, LaserBeamPayload::end,
            ByteBufCodecs.INT, LaserBeamPayload::color,
            ByteBufCodecs.FLOAT, LaserBeamPayload::diameter,
            ByteBufCodecs.BOOL, LaserBeamPayload::firing,
            ByteBufCodecs.BOOL, LaserBeamPayload::blocked,
            LaserBeamPayload::new);

    public boolean raising() {
        return age < LaserAim.RAISE_TICKS;
    }

    @Override
    public Type<LaserBeamPayload> type() {
        return TYPE;
    }
}
