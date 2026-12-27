package sceptre.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.Random;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.data.AtlasIds;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ParticleStatus;
import net.minecraft.util.ARGB;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import org.joml.Matrix4fc;
import org.joml.Quaternionf;
import sceptre.LaserAim;
import sceptre.LaserBeamPayload;
import sceptre.SceptreItem;
import sceptre.SceptreMod;

/** Short, frame-sampled effects in the coordinate space of the displayed socket. */
record SocketParticles(Kind kind, float age, float strength, long seed) {
    enum Kind {
        FRAGMENTS(null), DUST("generic_6"), STARS("glitter_7"), SPARKS("glow"), FLAME("flame"), HEAL("glint");

        final Identifier sprite;

        Kind(String sprite) {
            this.sprite = sprite == null ? null : Identifier.withDefaultNamespace(sprite);
        }
    }

    private static final float SIZE_SCALE = 1.3F;
    private static final float BURST_TICKS = 5;

    static SocketParticles shot(float age, long seed) {
        return age < BURST_TICKS ? new SocketParticles(Kind.FRAGMENTS, age, 1, seed) : null;
    }

    static SocketParticles held(Player player, LaserBeamPayload beam, float age, FocusHud.Frame local) {
        var stack = beam.arm() == player.getMainArm() ? player.getMainHandItem() : player.getOffhandItem();
        var socket = stack.get(SceptreMod.SOCKET);
        if (socket == null) return null;
        var item = socket.item().value();
        if (beam.focus().isPresent()) {
            var skill = SceptreItem.focusFor(stack);
            if (skill == null) return null;
            double radius = local == null ? beam.focus().get().radius() : local.radius();
            float charge = (float) ((skill.maximum() - radius) / (skill.maximum() - skill.minimum()));
            var kind = item == Items.TNT ? Kind.FLAME : Kind.SPARKS;
            return new SocketParticles(kind, age, 0.5F + 0.5F * charge, player.getId());
        }
        if (!beam.firing()) return null;
        var kind = item == Items.REDSTONE_BLOCK ? Kind.DUST : Kind.STARS;
        return new SocketParticles(kind, Math.max(0, age - LaserAim.RAISE_TICKS), 1, player.getId());
    }

    void submit(PoseStack pose, SubmitNodeCollector collector, Matrix4fc model, Material.Baked block) {
        var client = Minecraft.getInstance();
        var density = client.options.particles().get();
        if (density == ParticleStatus.MINIMAL) return;
        var camera = client.gameRenderer.gameRenderState().levelRenderState.cameraRenderState;
        var sprite = kind == Kind.FRAGMENTS ? block.sprite()
                : client.getAtlasManager().getAtlasOrThrow(AtlasIds.PARTICLES).getSprite(kind.sprite);

        // Preserve the socket position and scale through the raise and recoil, then face the camera.
        pose.pushPose();
        pose.setIdentity();
        pose.mulPose(model);
        pose.translate(0.5F, LaserAim.SOCKET_Y, 0.5F);
        pose.rotate(model.getUnnormalizedRotation(new Quaternionf()).conjugate().mul(camera.orientation));
        int count = density == ParticleStatus.DECREASED ? 4 : 8;
        collector.submitCustomGeometry(pose, RenderTypes.beaconBeam(sprite.atlasLocation(), true),
                (origin, vertices) -> {
                    if (kind == Kind.FRAGMENTS) fragments(origin, vertices, sprite, count);
                    else channel(origin, vertices, sprite, count);
                });
        pose.popPose();
    }

    private void channel(PoseStack.Pose origin, VertexConsumer vertices, TextureAtlasSprite sprite, int count) {
        var random = new Random(seed);
        for (int i = 0; i < count; i++) {
            float phase = i / (float) count;
            float cycle = age / (kind == Kind.SPARKS ? 4 : 10) + phase;
            int generation = (int) cycle;
            float t = cycle - generation;
            random.setSeed(seed * 17171 + i * 139 + generation * 937);
            float fade = (float) Math.sin(t * Math.PI);
            double angle = phase * Math.TAU;
            float z = random.nextFloat() * 0.1F;
            float size = 0.05F + 0.03F * random.nextFloat();
            float x, y;
            int color;
            switch (kind) {
                case DUST -> {
                    float red = (random.nextFloat() * 0.2F + 0.8F) * (random.nextFloat() * 0.4F + 0.6F);
                    color = ARGB.colorFromFloat(fade, red, 0, 0);
                    angle = angle * 3 + generation * 2.4 + t * 0.7;
                    float radius = 0.38F - 0.15F * t;
                    x = (float) Math.cos(angle) * radius;
                    y = (float) Math.sin(angle) * radius;
                }
                case STARS -> {
                    // Two staggered sets of stars revolve around the beam.
                    angle += age * 0.12;
                    float pulse = (float) (0.75 + 0.25 * Math.cos(2 * angle + age * 0.25));
                    color = ARGB.color(pulse, 0xFFE1FDFF);
                    float radius = i % 2 == 0 ? 0.31F : 0.26F;
                    x = (float) Math.cos(angle) * radius;
                    y = (float) Math.sin(angle) * radius;
                    size = (i % 2 == 0 ? 0.085F : 0.055F) * pulse;
                    z = (float) Math.cos(angle * 2) * 0.08F;
                }
                case SPARKS -> {
                    color = ARGB.color(fade, 0xFF97EFFF);
                    angle = angle * 3 + generation * 2.4 + 0.1 * Math.sin(13 * t);
                    float radius = 0.10F + 0.22F * t;
                    x = (float) Math.cos(angle) * radius;
                    y = (float) Math.sin(angle) * radius;
                    // A smaller afterimage turns each brief glint into a radial spark.
                    quad(origin, vertices, sprite, x * 0.78F, y * 0.78F, z, size * strength * 0.55F,
                            ARGB.color(fade * 0.7F, 0xFF4ECFFF), 0, 0, 1);
                }
                case HEAL -> {
                    float rise = (age - phase * 3) / 9;
                    if (rise <= 0 || rise >= 1) continue;
                    color = ARGB.color((float) Math.sin(Math.PI * rise), 0xFFFFFFFF);
                    x = (float) Math.cos(angle) * (0.24F + rise * 0.08F);
                    y = (float) Math.sin(angle) * 0.19F + 0.24F * rise;
                    z = 0.13F;
                    size = 0.075F;
                }
                case FLAME -> {
                    color = ARGB.color(fade, 0xFFFFFFFF);
                    x = (i % 2 == 0 ? 1 : -1) * (0.21F + 0.08F * random.nextFloat() + 0.03F * (float) Math.sin(8 * t));
                    y = -0.13F + 0.55F * t;
                    size *= 1.9F - t;
                }
                default -> throw new IllegalStateException();
            }
            quad(origin, vertices, sprite, x, y, z, size * strength, color, 0, 0, 1);
        }
    }

    private void fragments(PoseStack.Pose origin, VertexConsumer vertices, TextureAtlasSprite sprite, int count) {
        var random = new Random(seed);
        float t = age / BURST_TICKS;
        int color = ARGB.multiplyAlpha(0xFFFFFFFF, 1 - t * t);
        for (int i = 0; i < count; i++) {
            double angle = (i + random.nextFloat()) * Math.TAU / count;
            float distance = 0.19F + (0.15F + 0.12F * random.nextFloat()) * (2 - t) * t;
            float x = (float) Math.cos(angle) * distance;
            float y = (float) Math.sin(angle) * distance + 0.12F * t - 0.24F * t * t;
            float size = (0.034F + 0.032F * random.nextFloat()) * (1 - t * 0.55F);
            quad(origin, vertices, sprite, x, y, random.nextFloat() * 0.16F, size, color,
                    random.nextFloat() * 0.75F, random.nextFloat() * 0.75F, 0.25F);
        }
    }

    private static void quad(PoseStack.Pose pose, VertexConsumer vertices, TextureAtlasSprite sprite,
                             float x, float y, float z, float size, int color, float u, float v, float span) {
        float r = size * SIZE_SCALE * 0.5F;
        float u0 = sprite.getU(u), u1 = sprite.getU(u + span);
        float v0 = sprite.getV(v), v1 = sprite.getV(v + span);
        vertex(pose, vertices, x - r, y - r, z, u0, v1, color);
        vertex(pose, vertices, x + r, y - r, z, u1, v1, color);
        vertex(pose, vertices, x + r, y + r, z, u1, v0, color);
        vertex(pose, vertices, x - r, y + r, z, u0, v0, color);
    }

    private static void vertex(PoseStack.Pose pose, VertexConsumer vertices, float x, float y, float z,
                               float u, float v, int color) {
        vertices.addVertex(pose, x, y, z).setColor(color).setUv(u, v)
                .setLight(LightCoordsUtil.FULL_BRIGHT).setNormal(pose, 0, 0, 1);
    }
}
