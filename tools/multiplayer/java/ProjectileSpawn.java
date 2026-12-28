package multiplayer.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import sceptre.MagicProjectile;
import sceptre.client.MultiplayerProbe;

@Mixin(ClientPacketListener.class)
abstract class ProjectileSpawn {
    // Inspect the entity before a later shot notification or the first client tick can mask a race.
    @Inject(method = "handleBundlePacket", at = @At("TAIL"))
    private void received(ClientboundBundlePacket bundle, CallbackInfo ci) {
        for (var packet : bundle.subPackets()) {
            if (packet instanceof ClientboundAddEntityPacket spawn
                    && Minecraft.getInstance().level.getEntity(spawn.getId()) instanceof MagicProjectile shot) {
                MultiplayerProbe.spawned(shot);
            }
        }
    }
}
