package sceptre.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.Random;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.server.level.ParticleStatus;
import net.minecraft.util.ARGB;
import net.minecraft.util.LightCoordsUtil;
import org.joml.Matrix4fc;
import org.joml.Quaternionf;
import sceptre.LaserAim;

/** Short, frame-sampled effects in the coordinate space of the displayed socket. */
record SocketParticles(float age, long seed) {
    private static final float BURST_TICKS = 5;

    static SocketParticles shot(float age, long seed) {
        return age < BURST_TICKS ? new SocketParticles(age, seed) : null;
    }

    void submit(PoseStack pose, SubmitNodeCollector collector, Matrix4fc model, Material.Baked block) {
        var client = Minecraft.getInstance();
        var density = client.options.particles().get();
        if (density == ParticleStatus.MINIMAL) return;
        var camera = client.gameRenderer.gameRenderState().levelRenderState.cameraRenderState;
        var sprite = block.sprite();

        // Preserve the socket position and scale through the raise and recoil, then face the camera.
        pose.pushPose();
        pose.setIdentity();
        pose.mulPose(model);
        pose.translate(0.5F, LaserAim.SOCKET_Y, 0.5F);
        pose.rotate(model.getUnnormalizedRotation(new Quaternionf()).conjugate().mul(camera.orientation));
        int count = density == ParticleStatus.DECREASED ? 4 : 8;
        collector.submitCustomGeometry(pose, RenderTypes.beaconBeam(sprite.atlasLocation(), true),
                (origin, vertices) -> fragments(origin, vertices, sprite, count));
        pose.popPose();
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
        float r = size * 0.5F;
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
