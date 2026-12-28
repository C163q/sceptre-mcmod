package multiplayer.mixin;

import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.sounds.SoundEvents;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import sceptre.client.MultiplayerProbe;

@Mixin(ClientPacketListener.class)
abstract class GroupSound {
    @Inject(method = "handleSoundEvent", at = @At("TAIL"))
    private void received(ClientboundSoundPacket packet, CallbackInfo ci) {
        var sound = packet.getSound().value();
        if (sound.equals(SoundEvents.WITHER_SHOOT) || sound.equals(SoundEvents.ANVIL_LAND)) {
            MultiplayerProbe.launchSound = sound.location().toString();
        }
    }
}
