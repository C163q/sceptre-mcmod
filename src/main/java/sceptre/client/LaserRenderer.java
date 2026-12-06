package sceptre.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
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
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import sceptre.LaserBeamPayload;
import sceptre.SceptreItem;

final class LaserRenderer {
    private record ReceivedBeam(LaserBeamPayload beam, long tick) {}
    private record RenderBeams(List<LaserBeamPayload> beams, double time) {}

    private static final Identifier TEXTURE = Identifier.fromNamespaceAndPath("sceptre", "textures/misc/laser.png");
    private static final RenderStateDataKey<RenderBeams> BEAMS = RenderStateDataKey.create();
    private static final double[] PROFILE = {-1, -0.30, 0, 0.30, 1};

    private final Map<Integer, ReceivedBeam> received = new HashMap<>();
    private Level world;

    void register() {
        ClientPlayNetworking.registerGlobalReceiver(LaserBeamPayload.TYPE, (payload, context) -> {
            var level = context.player().level();
            resetOnWorldChange(level);
            received.put(payload.casterId(), new ReceivedBeam(payload, level.getGameTime()));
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
        received.values().removeIf(entry -> tick - entry.tick() > 3);
        if (received.isEmpty()) return;

        var beams = received.values().stream().map(ReceivedBeam::beam).filter(beam ->
                level.getEntity(beam.casterId()) instanceof Player caster
                        && caster.isUsingItem() && caster.getUseItem().getItem() instanceof SceptreItem).toList();
        if (beams.isEmpty()) return;

        var levelState = context.levelState();
        double time = tick + context.deltaTracker().getGameTimeDeltaPartialTick(false);
        levelState.setData(BEAMS, new RenderBeams(beams, time));
        var origins = new HashMap<Integer, Vec3>();
        for (var beam : beams) origins.put(beam.casterId(), beam.start().subtract(levelState.cameraRenderState.pos));
        for (var entity : levelState.entityRenderStates) {
            if (entity instanceof AvatarRenderState avatar) setCastingOrigin(avatar, origins);
        }
        var local = levelState.playerRenderState.avatarRenderState;
        if (local != null) setCastingOrigin(local, origins);
    }

    private static void setCastingOrigin(AvatarRenderState avatar, Map<Integer, Vec3> origins) {
        if (avatar.isUsingItem) avatar.setData(LaserCastingPose.BEAM_ORIGIN, origins.get(avatar.id));
    }

    private static void submit(LevelRenderContext context) {
        var state = context.levelState().getData(BEAMS);
        if (state == null) return;

        Vec3 camera = context.levelState().cameraRenderState.pos;
        for (var beam : state.beams()) {
            Vec3 start = beam.start().subtract(camera);
            Vec3 end = beam.end().subtract(camera);
            context.submitNodeCollector().submitCustomGeometry(context.poseStack(), RenderTypes.beaconBeam(TEXTURE, true),
                    (pose, vertices) -> render(pose, vertices, start, end, beam, state.time()));
        }
    }

    private static void render(PoseStack.Pose pose, VertexConsumer vertices, Vec3 start, Vec3 end,
                               LaserBeamPayload beam, double time) {
        double length = start.distanceTo(end);
        if (length < 0.001) return;
        Vec3 direction = end.subtract(start).scale(1.0 / length);
        Vec3 across = start.cross(direction);
        if (across.lengthSqr() < 1.0E-6) across = direction.cross(Math.abs(direction.y) < 0.9
                ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0));
        Vec3 radius = across.normalize().scale(beam.diameter() * 0.5);

        int tint = ARGB.opaque(beam.color());
        int core = ARGB.srgbLerp(0.82F, tint, 0xFFFFFFFF);
        int[] colors = {ARGB.transparent(tint), ARGB.color(152, tint), ARGB.color(248, core),
                ARGB.color(152, tint), ARGB.transparent(tint)};
        Vec3 fadeStart = beam.blocked() ? end : end.subtract(direction.scale(Math.min(0.85, length * 0.4)));
        Vec3 litStart = start.add(direction.scale(Math.min(0.20, length * 0.2)));
        ribbon(pose, vertices, start, litStart, radius, colors, 0, 1);
        ribbon(pose, vertices, litStart, fadeStart, radius, colors, 1, 1);
        if (!beam.blocked()) ribbon(pose, vertices, fadeStart, end, radius, colors, 1, 0);

        double pulse = ((time * 0.9) % length + length) % length;
        Vec3 pulseCenter = start.add(direction.scale(pulse));
        Vec3 pulseStart = start.add(direction.scale(Math.max(0, pulse - 0.7)));
        Vec3 pulseEnd = start.add(direction.scale(Math.min(length, pulse + 0.25)));
        float strength = (float) Math.min(0.55, Math.min(pulse, length - pulse) * 0.65);
        Vec3 pulseWidth = radius.scale(0.48);
        ribbon(pose, vertices, pulseStart, pulseCenter, pulseWidth, colors, 0, strength);
        ribbon(pose, vertices, pulseCenter, pulseEnd, pulseWidth, colors, strength, 0);

        if (beam.blocked()) {
            Vec3 center = end.subtract(direction.scale(0.014));
            Vec3 view = center.normalize();
            Vec3 vertical = view.cross(radius).normalize().scale(beam.diameter() * 0.67);
            Vec3 lateral = radius.scale(1.34);
            flare(pose, vertices, center, lateral, vertical, tint, core);
        }
    }

    private static void ribbon(PoseStack.Pose pose, VertexConsumer vertices, Vec3 start, Vec3 end, Vec3 radius,
                               int[] colors, float startAlpha, float endAlpha) {
        for (int index = 0; index < PROFILE.length - 1; index++) {
            Vec3 left = radius.scale(PROFILE[index]);
            Vec3 right = radius.scale(PROFILE[index + 1]);
            vertex(pose, vertices, start.add(left), ARGB.multiplyAlpha(colors[index], startAlpha));
            vertex(pose, vertices, start.add(right), ARGB.multiplyAlpha(colors[index + 1], startAlpha));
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
