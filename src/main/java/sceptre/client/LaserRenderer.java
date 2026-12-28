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
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import sceptre.FocusCharge;
import sceptre.LaserAim;
import sceptre.LaserBeamPayload;
import sceptre.SceptreItem;

final class LaserRenderer {
    private record Segment(Vec3 start, Vec3 end) {
        Segment lerp(Segment next, double amount) {
            return new Segment(start.lerp(next.start, amount), end.lerp(next.end, amount));
        }
    }

    private record DrawnBeam(LaserBeamPayload beam, Segment line, boolean blocked, float width) {}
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
        private LaserBeamPayload sampled;
        private Segment from;
        private Segment to;
        private double sampledAt;
        private double startedAt;
        private long particleSeed;
        private FocusCharge focusSkill;
        private double focusRadius;

        void receive(LaserBeamPayload next, long tick) {
            if (beam == null || next.pulse() || next.age() <= beam.age() || next.arm() != beam.arm()) {
                releasedAt = Double.NaN;
                wasHeld = false;
                timedOut = false;
                brightnessAtChange = targetBrightness = 1;
                socketOffset = null;
                sampled = null;
                particleSeed = tick * 17171 + next.casterId();
                focusSkill = null;
                focusRadius = Double.NaN;
            }
            changeBrightness(next.raising() || next.firing() || next.focus().isPresent() ? 1 : 0.40F, tick);
            beam = next;
            packetTick = tick;
        }

        private FocusCharge focus(Player caster) {
            if (beam.focus().isEmpty()) return null;
            var stack = beam.arm() == caster.getMainArm() ? caster.getMainHandItem() : caster.getOffhandItem();
            var skill = SceptreItem.focusFor(stack);
            if (focusSkill == null) focusSkill = skill;
            return skill == focusSkill ? skill : null;
        }

        private FocusCharge launchedGroup(Player caster) {
            var skill = focus(caster);
            if (skill != FocusCharge.OBSIDIAN && skill != FocusCharge.BEDROCK) return null;
            return skill.complete(beam.focus().get()) ? skill : null;
        }

        float recoil(Player caster, double time) {
            var skill = launchedGroup(caster);
            if (skill == null) return 0;
            float t = (float) (time - sampledAt);
            boolean bedrock = skill == FocusCharge.BEDROCK;
            float peak = bedrock ? 1.5F : 1.25F;
            float kick = t < peak ? smoothstep(t / peak)
                    : 1 - smoothstep(Mth.clamp((t - peak) / (bedrock ? 4 : 3), 0, 1));
            return kick * (bedrock ? 2.25F : 1.65F);
        }

        CastingPose.Particles particles(Player caster, double time, boolean held, FocusHud.Frame local) {
            if (beam.focus().isEmpty()) return held ? SocketParticles.held(caster, beam, age(time)) : null;
            var skill = focus(caster);
            if (skill == null) return null;
            var ring = beam.focus().get();
            if (held || Double.isNaN(focusRadius)) focusRadius = local == null ? ring.radius() : local.radius();
            // A predicted ring can close before the server decides whether the cast succeeds.
            float burst = skill.complete(ring) ? (float) (time - sampledAt) : -1;
            float elapsed = held ? 0 : (float) (time - releasedAt);
            return FocusParticles.sample(skill, focusRadius, age(time), elapsed, burst, particleSeed);
        }

        Segment sample(double time) {
            if (sampled != beam) {
                var next = new Segment(beam.start(), beam.end());
                if (sampled == null) {
                    from = next;
                    startedAt = time - beam.age();
                } else {
                    // Restart from the interpolated position if another packet arrives early.
                    var current = lineAt(time);
                    from = new Segment(current.start(), sampled.firing() && beam.firing() ? current.end() : next.end());
                }
                to = next;
                sampledAt = time;
                sampled = beam;
            }
            return lineAt(time);
        }

        private Segment lineAt(double time) {
            return from.lerp(to, Mth.clamp(time - sampledAt, 0, 1));
        }

        float age(double time) {
            return (float) Math.max(0, time - startedAt);
        }

        float width(double time) {
            if (beam.pulse()) return (float) Mth.clamp((sampledAt + PULSE_TICKS - time) / 1.25, 0, 1);
            return Mth.lerp(Mth.clamp(age(time) - LaserAim.RAISE_TICKS, 0, 1), 0.28F, 1);
        }

        boolean isHeld() {
            return wasHeld && Double.isNaN(releasedAt);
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

        HumanoidArm activeArm(Player caster, double time) {
            // Keep the grip through the kick. Its return overlaps the normal lowering motion.
            if (launchedGroup(caster) != null && (sampled != beam || time - sampledAt < 2)) return beam.arm();
            if (!beam.pulse()) return castingArm(caster);
            var stack = beam.arm() == caster.getMainArm() ? caster.getMainHandItem() : caster.getOffhandItem();
            // The server ends use immediately. Keep the pose for a full pulse from its first rendered frame.
            boolean visible = sampled != beam || time - sampledAt < PULSE_TICKS;
            return visible && SceptreItem.focusFor(stack) != null ? beam.arm() : null;
        }

        boolean animate(Player caster, double time, Vec3 socket) {
            boolean held = activeArm(caster, time) == beam.arm();
            // Keep a confirmed cast through a brief network stall, only while the same arm is in use.
            boolean fresh = beam.pulse() || time - packetTick <= (wasHeld ? ACTIVE_TIMEOUT : START_TIMEOUT);
            if (held && fresh && (Double.isNaN(releasedAt) || timedOut)) {
                releasedAt = Double.NaN;
                timedOut = false;
                wasHeld = true;
                socketOffset = socket.subtract(caster.position());
                return true;
            }
            if (wasHeld && Double.isNaN(releasedAt)) {
                releasedAt = time;
                timedOut = held && !fresh;
            }
            return false;
        }
    }

    private static final class FirstPersonMotion {
        HumanoidArm arm;
        float progress;
        float age;

        void update(HumanoidArm activeArm, float elapsed) {
            if (activeArm != null && activeArm != arm) {
                arm = activeArm;
                progress = age = 0;
            } else if (activeArm != null) {
                age += elapsed;
                progress = Math.min(1, progress + elapsed / LaserAim.RAISE_TICKS);
            } else {
                progress = Math.max(0, progress - elapsed / RELEASE_TICKS);
                if (progress == 0) arm = null;
            }
        }
    }

    private static final Identifier TEXTURE = Identifier.fromNamespaceAndPath("sceptre", "textures/misc/laser.png");
    private static final RenderStateDataKey<RenderBeams> BEAMS = RenderStateDataKey.create();
    private static final double[] PROFILE = {-1, -0.30, 0, 0.30, 1};

    private static final int START_TIMEOUT = 4;
    private static final int ACTIVE_TIMEOUT = 12; // 500 ms at 20 TPS plus two ticks for packet and frame timing.
    private static final int PULSE_TICKS = 3;
    private static final int RELEASE_TICKS = 5;
    private final FocusHud focusHud = new FocusHud();
    private final Map<Integer, Channel> received = new HashMap<>();
    private FirstPersonMotion firstPerson = new FirstPersonMotion();
    private Level world;
    private double lastFrame;

    void register() {
        HudElementRegistry.attachElementBefore(VanillaHudElements.CROSSHAIR,
                Identifier.fromNamespaceAndPath("sceptre", "focus"), focusHud);
        ClientPlayNetworking.registerGlobalReceiver(LaserBeamPayload.TYPE, (payload, context) -> {
            var level = context.player().level();
            resetOnWorldChange(level);
            if (context.player().getId() == payload.casterId()) {
                focusHud.receive(payload);
            }
            received.computeIfAbsent(payload.casterId(), ignored -> new Channel()).receive(payload, level.getGameTime());
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> resetOnWorldChange(null));
        LevelExtractionEvents.END_EXTRACTION.register(this::extract);
        LevelRenderEvents.COLLECT_SUBMITS.register(LaserRenderer::submit);
    }

    private void resetOnWorldChange(Level level) {
        if (world != level) {
            received.clear();
            focusHud.reset();
            firstPerson = new FirstPersonMotion();
            lastFrame = 0;
            world = level;
        }
    }

    private void extract(LevelExtractionContext context) {
        var level = context.level();
        resetOnWorldChange(level);
        focusHud.extract(context);
        long tick = level.getGameTime();
        var levelState = context.levelState();
        var local = levelState.playerRenderState.avatarRenderState;
        var camera = levelState.cameraRenderState;
        boolean inFirstPerson = local != null && camera.isFirstPerson;
        Player localPlayer = local != null && level.getEntity(local.id) instanceof Player player ? player : null;
        float partial = context.deltaTracker().getGameTimeDeltaPartialTick(false);
        // Server clock corrections after a stall must not replay a finished burst or reverse the release.
        double time = Math.max(lastFrame, (double) tick + partial);
        var channelForPlayer = local == null ? null : received.get(local.id);
        HumanoidArm active = localPlayer == null ? null : castingArm(localPlayer);
        if (localPlayer != null && active == null && channelForPlayer != null) {
            active = channelForPlayer.activeArm(localPlayer, time);
        }
        firstPerson.update(active, (float) (time - lastFrame));
        lastFrame = time;
        if (received.isEmpty() && (!inFirstPerson || firstPerson.arm == null)) return;

        var meshes = new ArrayList<DrawnBeam>();
        var poses = new HashMap<Integer, CastingPose.Casting>();
        for (var iterator = received.values().iterator(); iterator.hasNext();) {
            var channel = iterator.next();
            var beam = channel.beam;
            if (!(level.getEntity(beam.casterId()) instanceof Player caster)) {
                iterator.remove();
                continue;
            }
            var line = channel.sample(time);
            boolean held = channel.animate(caster, time, line.start());
            if ((!channel.wasHeld && time - channel.packetTick > START_TIMEOUT) || time - channel.releasedAt >= RELEASE_TICKS) {
                iterator.remove();
                continue;
            }
            if (!channel.wasHeld) continue;

            float age = channel.age(held ? time : channel.releasedAt);
            float hold = held ? 1 : 1 - smoothstep((float) ((time - channel.releasedAt) / RELEASE_TICKS));
            Vec3 socket = held ? line.start() : caster.getPosition(partial).add(channel.socketOffset);
            boolean firing = held && beam.firing();
            Vec3 ray = line.end().subtract(line.start()).normalize();
            float sway = firing ? energySway(age, beam.color()) : 0;
            var focus = caster == localPlayer ? levelState.getData(FocusHud.FRAME) : null;
            var particles = channel.particles(caster, time, held, focus);
            var pose = new CastingPose.Casting(beam.arm(), socket.subtract(camera.pos), ray, age, hold,
                    Mth.lerp(hold, 1, channel.brightness(time)), sway, false, particles);
            poses.put(caster.getId(), pose.withRecoil(caster.getViewYRot(partial), caster.getViewXRot(partial),
                    caster.getScale(), channel.recoil(caster, time)));
            if (firing && (!inFirstPerson || local.id != caster.getId())) {
                var drawn = clipBeam(caster, beam, line, channel.width(time));
                if (drawn != null) meshes.add(drawn);
            }
        }

        if (inFirstPerson && localPlayer != null && firstPerson.arm != null) {
            extractFirstPerson(localPlayer, local, camera, time, meshes, poses.get(local.id));
        }
        if (!meshes.isEmpty()) levelState.setData(BEAMS, new RenderBeams(meshes, time));
        for (var entity : levelState.entityRenderStates) {
            if (entity instanceof AvatarRenderState avatar && avatar != local) setCastingPose(avatar, poses);
        }
        if (local != null) setCastingPose(local, poses);
    }

    private void extractFirstPerson(Player player, AvatarRenderState avatar,
                                    CameraRenderState camera, double time, List<DrawnBeam> meshes,
                                    CastingPose.Casting worldPose) {
        var arm = firstPerson.arm;
        float age = firstPerson.age;
        var channel = received.get(avatar.id);
        boolean sameArm = channel != null && channel.beam.arm() == arm;
        boolean raised = sameArm && channel.isHeld() && !channel.beam.raising();
        // The server confirms the end of the raise, including when a render frame was skipped.
        if (raised) firstPerson.progress = 1;
        float hold = smoothstep(firstPerson.progress);
        // The local muzzle follows the rendered camera between server snapshots.
        var reference = LaserAim.pose(camera.yRot, camera.xRot, player.getScale(), arm,
                player.isCrouching(), LaserAim.RAISE_TICKS);
        Vec3 ray = Vec3.ZERO;
        float brightness = 1;
        float sway = 0;
        if (sameArm) {
            brightness = Mth.lerp(hold, 1, channel.brightness(time));
            if (raised && channel.beam.firing()) {
                Vec3 muzzle = camera.pos.add(reference.socket());
                Vec3 end = channel.lineAt(time).end();
                Vec3 direction = end.subtract(muzzle);
                if (direction.dot(Vec3.directionFromRotation(camera.xRot, camera.yRot)) > 0
                        && LaserAim.clip(player.level(), player, camera.pos, muzzle).getType() != HitResult.Type.BLOCK) {
                    ray = direction.normalize();
                    sway = energySway(age, channel.beam.color());
                    var drawn = clipBeam(player, channel.beam, new Segment(muzzle, end), channel.width(time));
                    if (drawn != null) meshes.add(drawn);
                }
            }
        }
        var particles = sameArm && worldPose != null && (!channel.beam.firing() || ray.lengthSqr() > 0)
                ? worldPose.particles() : null;
        var pose = new CastingPose.Casting(arm, reference.socket(), ray, age, hold, brightness, sway, false, particles);
        float recoil = sameArm && worldPose != null ? channel.recoil(player, time) : 0;
        avatar.setData(CastingPose.FIRST_PERSON_CASTING, pose.withRecoil(camera.yRot, camera.xRot, player.getScale(), recoil));
    }

    private static HumanoidArm castingArm(Player caster) {
        if (!caster.isUsingItem()) return null;
        var hand = caster.getUsedItemHand();
        // On entering tracking range the use flag can arrive before the equipment packet.
        var stack = caster instanceof RemotePlayer ? caster.getItemInHand(hand) : caster.getUseItem();
        return SceptreItem.usesCastingPose(stack) ? hand.asArm(caster.getMainArm()) : null;
    }

    private static DrawnBeam clipBeam(Player caster, LaserBeamPayload beam, Segment line, float width) {
        Vec3 direction = line.end().subtract(line.start()).normalize();
        var hit = LaserAim.clip(caster.level(), caster, line.start(), line.end().add(direction.scale(1.0E-4)));
        boolean blocked = hit.getType() == HitResult.Type.BLOCK;
        Vec3 end = blocked ? hit.getLocation() : line.end();
        if (line.start().distanceToSqr(end) < 1.0E-6) return null;
        return new DrawnBeam(beam, new Segment(line.start(), end), blocked, width);
    }

    private static void setCastingPose(AvatarRenderState avatar, Map<Integer, CastingPose.Casting> poses) {
        var casting = poses.get(avatar.id);
        if (casting == null) return;
        var main = casting.arm() == HumanoidArm.RIGHT ? avatar.rightHandItemStack : avatar.leftHandItemStack;
        if (!SceptreItem.usesCastingPose(main)) return;
        var other = casting.arm() == HumanoidArm.RIGHT ? avatar.leftHandItemStack : avatar.rightHandItemStack;
        CastingPose.apply(avatar, casting, other.isEmpty());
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
            Vec3 start = drawn.line().start().subtract(camera);
            Vec3 end = drawn.line().end().subtract(camera);
            context.submitNodeCollector().submitCustomGeometry(context.poseStack(), RenderTypes.beaconBeam(TEXTURE, true),
                    (pose, vertices) -> render(pose, vertices, start, end, beam, drawn.width(), state.time(), drawn.blocked()));
        }
    }

    private static void render(PoseStack.Pose pose, VertexConsumer vertices, Vec3 start, Vec3 end,
                               LaserBeamPayload beam, float width, double time, boolean blocked) {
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
        Vec3 fadeStart = blocked ? end : end.subtract(direction.scale(Math.min(0.85, length * 0.4)));
        Vec3 litStart = start.add(direction.scale(Math.min(0.32, length * 0.2)));
        ribbon(pose, vertices, start, litStart, radius, colors, 0, 1, 0.05F);
        ribbon(pose, vertices, litStart, fadeStart, radius, colors, 1, 1);
        if (!blocked) ribbon(pose, vertices, fadeStart, end, radius, colors, 1, 0);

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

        if (blocked) {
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
