package sceptre.client;

import java.util.HashMap;
import java.util.Map;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionEvents;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.Items;
import sceptre.GrassUsePayload;
import sceptre.SceptreMod;

final class HealingParticles {
    private record Burst(HumanoidArm arm, long start) {}
    private record Frame(HumanoidArm arm, float age) {}

    private static final Map<Integer, Burst> bursts = new HashMap<>();
    private static final RenderStateDataKey<Frame> HEALING = RenderStateDataKey.create();

    private HealingParticles() {}

    static void register() {
        ClientPlayNetworking.registerGlobalReceiver(GrassUsePayload.TYPE, (use, context) ->
                bursts.put(use.casterId(), new Burst(use.arm(), context.player().level().getGameTime())));
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> bursts.clear());
        LevelExtractionEvents.END_EXTRACTION.register(context -> {
            if (bursts.isEmpty()) return;
            long tick = context.level().getGameTime();
            bursts.entrySet().removeIf(entry -> tick < entry.getValue().start()
                    || tick - entry.getValue().start() >= 12
                    || context.level().getEntity(entry.getKey()) == null);
            double time = (double) tick + context.deltaTracker().getGameTimeDeltaPartialTick(false);
            var level = context.levelState();
            var local = level.playerRenderState.avatarRenderState;
            if (local != null) extract(local, time);
            for (var state : level.entityRenderStates) {
                if (state instanceof AvatarRenderState avatar && avatar != local) extract(avatar, time);
            }
        });
    }

    private static void extract(AvatarRenderState avatar, double time) {
        var burst = bursts.get(avatar.id);
        if (burst == null) return;
        var stack = burst.arm() == HumanoidArm.RIGHT ? avatar.rightHandItemStack : avatar.leftHandItemStack;
        var stored = stack.get(SceptreMod.SOCKET);
        if (stored == null || (stored.item().value() != Items.DIRT && stored.item().value() != Items.GRASS_BLOCK)) {
            bursts.remove(avatar.id);
            return;
        }
        avatar.setData(HEALING, new Frame(burst.arm(), (float) (time - burst.start())));
    }

    static SocketParticles effect(AvatarRenderState avatar, HumanoidArm arm) {
        var burst = avatar.getData(HEALING);
        if (burst == null || burst.arm() != arm) return null;
        return new SocketParticles(SocketParticles.Kind.HEAL, burst.age(), 1, avatar.id);
    }
}
