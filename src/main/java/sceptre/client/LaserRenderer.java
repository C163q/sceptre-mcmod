package sceptre.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import sceptre.LaserBeamPayload;
import sceptre.SceptreItem;

final class LaserRenderer {
    private record DrawnBeam(LaserBeamPayload beam, float width) {}
    private record RenderBeams(List<DrawnBeam> beams, double time) {}

    private static final class Channel {
        LaserBeamPayload beam;
        long packetTick;
        double releasedAt = Double.NaN;
        double changedAt;
        float brightnessAtChange = 1;
        float targetBrightness = 1;
        boolean wasHeld;
        boolean timedOut;
        Vec3 socketOffset;

        void receive(LaserBeamPayload next, long tick) {
            if (beam == null || next.age() <= beam.age() || next.arm() != beam.arm()) {
                releasedAt = Double.NaN;
                wasHeld = false;
                timedOut = false;
                brightnessAtChange = targetBrightness = 1;
                socketOffset = null;
            }
            changeBrightness(next.firing() ? 1 : 0.40F, tick);
            beam = next;
            packetTick = tick;
        }

        void changeBrightness(float target, double time) {
            if (target == targetBrightness) return;
            brightnessAtChange = brightness(time);
            targetBrightness = target;
            changedAt = time;
        }

        float brightness(double time) {
            float t = (float) Mth.clamp((time - changedAt) / 2.5, 0, 1);
            return Mth.lerp(smoothstep(t), brightnessAtChange, targetBrightness);
        }

        boolean animate(Player caster, double time) {
            boolean held = caster.isUsingItem() && SceptreItem.hasLaser(caster.getUseItem())
                    && caster.getUsedItemHand().asArm(caster.getMainArm()) == beam.arm();
            boolean fresh = time - packetTick <= 4;
            if (held && fresh && (Double.isNaN(releasedAt) || timedOut)) {
                releasedAt = Double.NaN;
                timedOut = false;
                wasHeld = true;
                socketOffset = beam.start().subtract(caster.position());
                return true;
            }
            if (wasHeld && Double.isNaN(releasedAt)) {
                releasedAt = time;
                timedOut = held && !fresh;
            }
            return false;
        }
    }

    private static final Identifier TEXTURE = Identifier.fromNamespaceAndPath("sceptre", "textures/misc/laser.png");
    private static final RenderStateDataKey<RenderBeams> BEAMS = RenderStateDataKey.create();
    private static final double[] PROFILE = {-1, -0.30, 0, 0.30, 1};

    private static final int RELEASE_TICKS = 5;
    private final Map<Integer, Channel> received = new HashMap<>();
    private Level world;

    void register() {
        ClientPlayNetworking.registerGlobalReceiver(LaserBeamPayload.TYPE, (payload, context) -> {
            var level = context.player().level();
            resetOnWorldChange(level);
            received.computeIfAbsent(payload.casterId(), ignored -> new Channel()).receive(payload, level.getGameTime());
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> resetOnWorldChange(null));
        LevelExtractionEvents.END_EXTRACTION.register(this::extract);
        LevelRenderEvents.COLLECT_SUBMITS.register(LaserRenderer::submit);
    }

    private void resetOnWorldChange(Level level) {
        if (world != level) {
            received.clear();
            world = level;
        }
    }

    private void extract(LevelExtractionContext context) {
        var level = context.level();
        resetOnWorldChange(level);
        long tick = level.getGameTime();
        if (received.isEmpty()) return;
        var levelState = context.levelState();
        float partial = context.deltaTracker().getGameTimeDeltaPartialTick(false);
        double time = tick + partial;
        var meshes = new ArrayList<DrawnBeam>();
        var poses = new HashMap<Integer, LaserCastingPose.Casting>();
        for (var iterator = received.values().iterator(); iterator.hasNext();) {
            var channel = iterator.next();
            var beam = channel.beam;
            if (!(level.getEntity(beam.casterId()) instanceof Player caster)) {
                iterator.remove();
                continue;
            }
            boolean held = channel.animate(caster, time);
            if ((!channel.wasHeld && time - channel.packetTick > 4) || time - channel.releasedAt >= RELEASE_TICKS) {
                iterator.remove();
                continue;
            }
            if (!channel.wasHeld) continue;

            float age = beam.age() + partial;
            float hold = held ? 1 : 1 - smoothstep((float) ((time - channel.releasedAt) / RELEASE_TICKS));
            Vec3 socket = held ? beam.start() : caster.getPosition(partial).add(channel.socketOffset);
            boolean firing = held && beam.firing();
            Vec3 ray = beam.end().subtract(beam.start()).normalize();
            float sway = firing ? energySway(age, beam.color()) : 0;
            poses.put(caster.getId(), new LaserCastingPose.Casting(beam.arm(),
                    socket.subtract(levelState.cameraRenderState.pos), ray, age, hold, Mth.lerp(hold, 1, channel.brightness(time)), sway));
            if (firing) meshes.add(new DrawnBeam(beam, Mth.lerp(Mth.clamp(age / 2, 0, 1), 0.28F, 1)));
        }

        if (!meshes.isEmpty()) levelState.setData(BEAMS, new RenderBeams(meshes, time));
        var local = levelState.playerRenderState.avatarRenderState;
        for (var entity : levelState.entityRenderStates) {
            if (entity instanceof AvatarRenderState avatar && avatar != local) setCastingPose(avatar, poses);
        }
        if (local != null) setCastingPose(local, poses);
    }

    private static void setCastingPose(AvatarRenderState avatar, Map<Integer, LaserCastingPose.Casting> poses) {
        var casting = poses.get(avatar.id);
        if (casting == null) return;
        var main = casting.arm() == HumanoidArm.RIGHT ? avatar.rightHandItemStack : avatar.leftHandItemStack;
        if (!SceptreItem.hasLaser(main)) return;
        var other = casting.arm() == HumanoidArm.RIGHT ? avatar.leftHandItemStack : avatar.rightHandItemStack;
        LaserCastingPose.apply(avatar, casting, other.isEmpty());
    }

    private static float smoothstep(float x) {
        return x * x * (3 - 2 * x);
    }

    private static float energySway(float age, int color) {
        boolean redstone = color == 0xE62008;
        return (float) (Math.sin(age * 0.31F) * 0.004
                + Math.sin(age * (redstone ? 4.1F : 2.4F)) * (redstone ? 0.008 : 0.004));
    }

    private static void submit(LevelRenderContext context) {
        var state = context.levelState().getData(BEAMS);
        if (state == null) return;

        Vec3 camera = context.levelState().cameraRenderState.pos;
        for (var drawn : state.beams()) {
            var beam = drawn.beam();
            Vec3 start = beam.start().subtract(camera);
            Vec3 end = beam.end().subtract(camera);
            context.submitNodeCollector().submitCustomGeometry(context.poseStack(), RenderTypes.beaconBeam(TEXTURE, true),
                    (pose, vertices) -> render(pose, vertices, start, end, beam, drawn.width(), state.time()));
        }
    }

    private static void render(PoseStack.Pose pose, VertexConsumer vertices, Vec3 start, Vec3 end,
                               LaserBeamPayload beam, float width, double time) {
        double length = start.distanceTo(end);
        if (length < 0.001) return;
        Vec3 direction = end.subtract(start).scale(1.0 / length);
        Vec3 across = start.cross(direction);
        if (across.lengthSqr() < 1.0E-6) across = direction.cross(Math.abs(direction.y) < 0.9
                ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0));
        Vec3 radius = across.normalize().scale(beam.diameter() * width * 0.5);

        int tint = ARGB.opaque(beam.color());
        int core = ARGB.srgbLerp(0.82F, tint, 0xFFFFFFFF);
        int[] colors = {ARGB.transparent(tint), ARGB.color(152, tint), ARGB.color(248, core),
                ARGB.color(152, tint), ARGB.transparent(tint)};
        Vec3 fadeStart = beam.blocked() ? end : end.subtract(direction.scale(Math.min(0.85, length * 0.4)));
        Vec3 litStart = start.add(direction.scale(Math.min(0.32, length * 0.2)));
        ribbon(pose, vertices, start, litStart, radius, colors, 0, 1, 0.05F);
        ribbon(pose, vertices, litStart, fadeStart, radius, colors, 1, 1);
        if (!beam.blocked()) ribbon(pose, vertices, fadeStart, end, radius, colors, 1, 0);

        double narrowLength = start.distanceTo(litStart);
        double pulseLength = length - narrowLength;
        double pulse = narrowLength + ((time * 0.9) % pulseLength + pulseLength) % pulseLength;
        Vec3 pulseCenter = start.add(direction.scale(pulse));
        Vec3 pulseStart = start.add(direction.scale(Math.max(narrowLength, pulse - 0.7)));
        Vec3 pulseEnd = start.add(direction.scale(Math.min(length, pulse + 0.25)));
        float strength = (float) Math.min(0.55, Math.min(pulse - narrowLength, length - pulse) * 0.65);
        Vec3 pulseWidth = radius.scale(0.48);
        ribbon(pose, vertices, pulseStart, pulseCenter, pulseWidth, colors, 0, strength);
        ribbon(pose, vertices, pulseCenter, pulseEnd, pulseWidth, colors, strength, 0);

        if (beam.blocked()) {
            Vec3 center = end.subtract(direction.scale(0.014));
            Vec3 view = center.normalize();
            Vec3 vertical = view.cross(radius).normalize().scale(beam.diameter() * width * 0.67);
            Vec3 lateral = radius.scale(1.34);
            flare(pose, vertices, center, lateral, vertical, tint, core);
        }
    }

    private static void ribbon(PoseStack.Pose pose, VertexConsumer vertices, Vec3 start, Vec3 end, Vec3 radius,
                               int[] colors, float startAlpha, float endAlpha) {
        ribbon(pose, vertices, start, end, radius, colors, startAlpha, endAlpha, 1);
    }

    private static void ribbon(PoseStack.Pose pose, VertexConsumer vertices, Vec3 start, Vec3 end, Vec3 radius,
                               int[] colors, float startAlpha, float endAlpha, float startWidth) {
        for (int index = 0; index < PROFILE.length - 1; index++) {
            Vec3 left = radius.scale(PROFILE[index]);
            Vec3 right = radius.scale(PROFILE[index + 1]);
            vertex(pose, vertices, start.add(left.scale(startWidth)), ARGB.multiplyAlpha(colors[index], startAlpha));
            vertex(pose, vertices, start.add(right.scale(startWidth)), ARGB.multiplyAlpha(colors[index + 1], startAlpha));
            vertex(pose, vertices, end.add(right), ARGB.multiplyAlpha(colors[index + 1], endAlpha));
            vertex(pose, vertices, end.add(left), ARGB.multiplyAlpha(colors[index], endAlpha));
        }
    }

    private static void flare(PoseStack.Pose pose, VertexConsumer vertices, Vec3 center, Vec3 across, Vec3 up,
                              int tint, int core) {
        int edge = ARGB.transparent(tint);
        int inner = ARGB.color(160, tint);
        int highlight = ARGB.color(240, core);
        Vec3[] edges = {across, up.scale(-1), across.scale(-1), up};
        for (int corner = 0; corner < edges.length; corner++) {
            Vec3 a = edges[corner];
            Vec3 b = edges[(corner + 1) % edges.length];
            vertex(pose, vertices, center, highlight);
            vertex(pose, vertices, center.add(a), inner);
            vertex(pose, vertices, center.add(a).add(b), edge);
            vertex(pose, vertices, center.add(b), inner);
        }
    }

    private static void vertex(PoseStack.Pose pose, VertexConsumer vertices, Vec3 point, int color) {
        vertices.addVertex(pose, (float) point.x, (float) point.y, (float) point.z).setColor(color)
                .setUv(0.5F, 0.5F).setLight(LightCoordsUtil.FULL_BRIGHT).setNormal(pose, 0, 1, 0);
    }
}
