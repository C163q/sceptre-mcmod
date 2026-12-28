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
import net.minecraft.util.Mth;
import org.joml.Matrix4fc;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import sceptre.FocusCharge;
import sceptre.LaserAim;

/** One immutable sample of the charge or its server-confirmed discharge. */
record FocusParticles(FocusCharge skill, float age, float charge, float opacity, float burst, long seed)
        implements CastingPose.Particles {
    private static final Identifier SPARK = Identifier.withDefaultNamespace("glow");
    private static final Identifier FLAME = Identifier.withDefaultNamespace("flame");
    private static final Identifier SMOKE = Identifier.withDefaultNamespace("generic_7");
    private static final float HALF_BLOCK = 3 / 16F;
    private static final float TIP = HALF_BLOCK * 0.75F; // Centre of the copper cap, y = 14/16 of the block.

    static FocusParticles sample(FocusCharge skill, double radius, float age, float released, float burst, long seed) {
        if (burst >= (skill == FocusCharge.TNT ? 4 : 3)) return null;
        float charge = (float) Mth.clamp((skill.maximum() - radius) / (skill.maximum() - skill.minimum()), 0, 1);
        float opacity = burst >= 0 ? 1 : ramp((age - released) / 3) * ramp(1 - released / 3);
        return opacity <= 0 ? null : new FocusParticles(skill, age, charge, opacity, burst, seed);
    }

    private static float ramp(float t) {
        t = Mth.clamp(t, 0, 1);
        return t * t * (3 - 2 * t);
    }

    @Override
    public void submit(PoseStack pose, SubmitNodeCollector collector, Matrix4fc model, Material.Baked block) {
        var client = Minecraft.getInstance();
        var density = client.options.particles().get();
        if (density == ParticleStatus.MINIMAL) return;
        var camera = client.gameRenderer.gameRenderState().levelRenderState.cameraRenderState;
        var atlas = client.getAtlasManager().getAtlasOrThrow(AtlasIds.PARTICLES);
        boolean tnt = skill == FocusCharge.TNT;
        boolean group = skill == FocusCharge.OBSIDIAN || skill == FocusCharge.BEDROCK;
        var spark = atlas.getSprite(tnt ? FLAME : SPARK);
        var smoke = atlas.getSprite(SMOKE);
        int count = density == ParticleStatus.DECREASED ? 4 : 8;

        pose.pushPose();
        pose.setIdentity();
        pose.mulPose(model);
        var inverse = model.getUnnormalizedRotation(new Quaternionf()).conjugate();
        var tip = new Vector3f(0.5F, LaserAim.SOCKET_Y + (group ? 0 : tnt ? HALF_BLOCK : TIP), 0.5F);
        // Move along the sight line so the extra depth clearance doesn't displace the projected tip.
        var eye = model.transformPosition(tip, new Vector3f()).negate().normalize().rotate(inverse);
        if (tnt) {
            // When looking up at the underside, bring the fuse to the visible lip of the top face.
            float underside = ramp(0.55F - eye.y);
            float rim = HALF_BLOCK * underside / Math.max(0.2F, Math.max(Math.abs(eye.x), Math.abs(eye.z)));
            // On the exposed top face, bias the fuse above the narrow gold crossbar.
            var vertical = inverse.transform(new Vector3f(0, 1, 0));
            tip.add(eye.x * rim, 0, eye.z * rim + 0.085F * vertical.z * (1 - underside));
        }
        tip.fma(group ? 0.30F : 0.105F, eye);
        pose.translate(tip.x, tip.y, tip.z);
        pose.rotate(inverse.mul(camera.orientation));
        var up = camera.orientation.transformInverse(new Vector3f(0, 1, 0));
        collector.submitCustomGeometry(pose, RenderTypes.beaconBeam(spark.atlasLocation(), true), (origin, vertices) -> {
            var out = new Sprites(origin, vertices);
            if (tnt) fuse(out, spark, smoke, up, count);
            else if (group) orbit(out, spark, smoke, count);
            else lightning(out, spark, smoke, count);
        });
        pose.popPose();
    }

    private void orbit(Sprites out, TextureAtlasSprite spark, TextureAtlasSprite solid, int count) {
        boolean bedrock = skill == FocusCharge.BEDROCK;
        int halo = bedrock ? 0xFF729CBB : 0xFFA44FFF;
        int core = bedrock ? 0xFFF0FCFF : 0xFFE5C6FF;
        float t = Math.max(0, burst / 3);
        float light = opacity * (1 - t * t);
        for (int i = 0; i < count; i++) {
            double angle = Math.TAU * i / count + age * 0.15 + (seed & 255);
            float radius = 0.38F - 0.12F * charge + 0.46F * t * (2 - t);
            // Trace the square rim of the bedrock socket.
            if (bedrock) radius /= Math.max(Math.abs(Math.cos(angle)), Math.abs(Math.sin(angle)));
            float x = (float) Math.cos(angle) * radius, y = (float) Math.sin(angle) * radius;
            float size = (0.04F + 0.035F * charge) * (1 - t * 0.5F);
            out.draw(spark, x, y, 0, size * 2, ARGB.color(light * (0.45F + 0.45F * charge), halo));
            out.draw(solid, x, y, 0.01F, size, ARGB.color(light, core));
        }
    }

    private void lightning(Sprites out, TextureAtlasSprite spark, TextureAtlasSprite solid, int count) {
        var random = new Random(seed);
        if (burst >= 0) {
            float t = Mth.clamp(burst / 3, 0, 1);
            out.draw(spark, 0, 0, 0, 0.32F * (1 - t), ARGB.color(1 - t, 0xFFFFFFFF));
            for (int i = 0; i < count; i++) {
                double angle = (i + random.nextFloat()) * Math.TAU / count;
                float radius = (0.27F + random.nextFloat() * 0.30F) * (0.22F + 0.78F * t * (2 - t));
                float x = (float) Math.cos(angle) * radius, y = (float) Math.sin(angle) * radius;
                out.arc(solid, x, y, 0.014F * (1 - t), ARGB.color(1 - t, 0xFF8CEAFF));
                out.draw(spark, x, y, 0, 0.11F - 0.06F * t, ARGB.color(1 - t * t, 0xFFFFFFFF));
            }
            return;
        }

        int tint = ARGB.srgbLerp(charge, 0xFF52CFFF, 0xFFFFFFFF);
        for (int i = 0; i < count; i++) {
            // Progressively bring in faster streams without re-timing existing sparks on a turn.
            float phase = (float) i / count;
            float weight = ramp((charge + 0.28F - phase) * 4);
            if (weight == 0) continue;
            float cycle = age / (4 - 2 * phase) + phase * 2.61F;
            int generation = (int) cycle;
            float t = cycle - generation;
            random.setSeed(seed ^ generation * 0x9E3779B9L ^ i * 0x85EBCA77L);
            double angle = random.nextFloat() * Math.TAU + 0.14 * Math.sin(t * 17);
            float radius = (0.13F + 0.11F * random.nextFloat()) * (1 - t);
            float x = (float) Math.cos(angle) * radius, y = (float) Math.sin(angle) * radius;
            float light = opacity * weight * ramp(10 * t) * (1 - t * t);
            if (charge > 0.4F && i % 2 == 0) {
                out.arc(solid, x, y, 0.009F, ARGB.color(light * ramp((charge - 0.4F) * 2), 0xFFA4EEFF));
            }
            out.draw(spark, x, y, 0, 0.068F + charge * 0.036F, ARGB.color(light, tint));
        }
    }

    private void fuse(Sprites out, TextureAtlasSprite flame, TextureAtlasSprite smoke, Vector3f up, int count) {
        var random = new Random(seed);
        boolean fired = burst >= 0;
        // Spread the burst early, while the sparks are bright and the staff is still raised.
        float progress = fired ? burst / 4 : 0;
        float expansion = progress * (2 - progress);
        if (fired) count += count / 2;
        for (int i = 0; i < count / 2; i++) {
            float phase = 2F * i / count;
            float cycle = fired ? progress : age / 9 + phase;
            float t = cycle - (int) cycle;
            random.setSeed(seed ^ (int) cycle * 0x85EBCA77L ^ i * 0x9E3779B9L);
            float rise = t * (fired ? 0.19F : 0.32F);
            float spread = fired ? 0.05F + 0.30F * expansion : 0.07F * t;
            double angle = (phase + random.nextFloat() * 0.2F) * Math.TAU;
            float x = up.x * rise + (float) Math.cos(angle) * spread;
            float y = up.y * rise + (float) Math.sin(angle) * spread;
            float light = fired ? 0.78F : (0.38F + 0.26F * charge) * ramp(t * 7);
            float size = (fired ? 0.14F : 0.075F) + t * 0.12F;
            int tint = ARGB.srgbLerp(t, 0xFF938C82, 0xFFE2DFDB);
            out.draw(smoke, x, y, up.z * rise, size, ARGB.color(opacity * light * (1 - t), tint));
        }
        for (int i = 0; i < count; i++) {
            float phase = (float) i / count;
            float weight = fired ? 1 : ramp((charge + 0.28F - phase) * 4);
            if (weight == 0) continue;
            float cycle = fired ? progress : age / (4 - phase * 2) + phase * 1.62F;
            float t = cycle - (int) cycle;
            random.setSeed(seed ^ (int) cycle * 0x9E3779B9L ^ i * 0x85EBCA77L);
            double angle = fired ? (i + random.nextFloat()) * Math.TAU / count : random.nextFloat() * Math.TAU;
            float distance = fired ? (0.07F + 0.63F * expansion) * (0.56F + random.nextFloat() * 0.58F)
                    : (0.06F + 0.1F * random.nextFloat()) * t;
            float rise = t * (0.22F - 0.12F * t);
            float x = up.x * rise + (float) Math.cos(angle) * distance;
            float y = up.y * rise + (float) Math.sin(angle) * distance;
            float heat = fired ? 1 : 0.62F + charge * 0.38F;
            float light = opacity * weight * heat * (1 - t * t) * (fired ? 1 : ramp(12 * t));
            float size = (fired ? 0.105F : 0.085F) * (1 - 0.55F * t) * (0.8F + random.nextFloat() * 0.35F);
            int tint = ARGB.srgbLerp(t, 0xFFFFFFFF, 0xFFED5018);
            if (random.nextBoolean()) {
                out.draw(flame, x, y, up.z * rise + 0.01F, size, ARGB.color(light, tint));
            }
            int ember = ARGB.srgbLerp(t, 0xFFFFFAC5, 0xFFFF6714);
            out.draw(smoke, x, y, up.z * rise + 0.012F, size * 0.48F, ARGB.color(light, ember));
        }
    }

    private record Sprites(PoseStack.Pose pose, VertexConsumer vertices) {
        void draw(TextureAtlasSprite sprite, float x, float y, float z, float size, int color) {
            SocketParticles.quad(pose, vertices, sprite, x, y, z, size, color, 0, 0, 1);
        }

        void arc(TextureAtlasSprite sprite, float x, float y, float width, int color) {
            float a = x * 0.38F - y * 0.12F, b = y * 0.38F + x * 0.12F;
            float c = x * 0.64F + y * 0.09F, d = y * 0.64F - x * 0.09F;
            line(sprite, 0, 0, a, b, width, color);
            line(sprite, a, b, c, d, width, color);
            line(sprite, c, d, x, y, width, color);
        }

        private void line(TextureAtlasSprite sprite, float x, float y, float u, float v, float width, int color) {
            float dx = u - x, dy = v - y;
            float length = (float) Math.sqrt(dx * dx + dy * dy);
            if (length < 0.001F) return;
            float a = -dy * width / (2 * length), b = dx * width / (2 * length);
            float s = sprite.getU(0.5F), t = sprite.getV(0.5F);
            SocketParticles.vertex(pose, vertices, x - a, y - b, 0, s, t, color);
            SocketParticles.vertex(pose, vertices, u - a, v - b, 0, s, t, color);
            SocketParticles.vertex(pose, vertices, u + a, v + b, 0, s, t, color);
            SocketParticles.vertex(pose, vertices, x + a, y + b, 0, s, t, color);
        }
    }
}
