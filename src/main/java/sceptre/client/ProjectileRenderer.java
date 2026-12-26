package sceptre.client;

import java.util.HashMap;
import java.util.Map;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientEntityEvents;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.ThrownItemRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.ThrownItemRenderState;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4fc;
import org.joml.Vector3f;
import sceptre.LaserAim;
import sceptre.MagicProjectile;
import sceptre.ProjectileShotPayload;

final class ProjectileRenderer extends ThrownItemRenderer<MagicProjectile> {
    private record Hand(int player, HumanoidArm arm) {}
    private record Launch(Vec3 muzzle, int owner, long tick) {}
    record Projection(Matrix4fc view, Matrix4fc clipToWorld, float slope, float aspect) {}
    static final RenderStateDataKey<Projection> PROJECTION = RenderStateDataKey.create();

    private static final Map<Hand, Vec3> sockets = new HashMap<>();
    private static final Map<Integer, Launch> launches = new HashMap<>();
    private static Vec3 camera;

    ProjectileRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    static void register() {
        // The spawn packet and shot notification may arrive in either order.
        ClientEntityEvents.ENTITY_LOAD.register((entity, level) -> {
            if (entity instanceof MagicProjectile projectile) {
                var launch = launches.remove(entity.getId());
                if (launch != null) start(projectile, launch);
            }
        });
    }

    static void reset() {
        sockets.clear();
        launches.clear();
        camera = null;
    }

    static void beginFrame(Vec3 position, long tick) {
        camera = position;
        sockets.clear();
        if (!launches.isEmpty()) launches.values().removeIf(launch -> tick - launch.tick() > 3);
    }

    // Keep the last displayed socket, including idle, partial raises and interrupted releases.
    static void recordSocket(AvatarRenderState avatar, HumanoidArm arm, Matrix4fc model, boolean firstPerson) {
        if (camera == null) return;
        var point = model.transformPosition(new Vector3f(0.5F, LaserAim.SOCKET_Y, 0.5F));
        if (firstPerson) {
            var projection = avatar.getData(PROJECTION);
            if (projection == null) return;
            projection.view().transformPosition(point);
            if (point.z >= -0.01F) return;
            float height = -point.z * projection.slope();
            point.set(point.x / (height * projection.aspect()), point.y / height, 0.5F);
            // Undo the HUD projection and put the socket at arm's length on the same screen ray.
            projection.clipToWorld().transformProject(point).normalize(1.15F * avatar.scale);
        }
        if (point.isFinite()) sockets.put(new Hand(avatar.id, arm), camera.add(new Vec3(point)));
    }

    static void shot(Level level, ProjectileShotPayload shot) {
        var muzzle = sockets.get(new Hand(shot.casterId(), shot.arm()));
        if (muzzle == null || !(level.getEntity(shot.casterId()) instanceof Player owner)) return;
        var eye = owner.getEyePosition();
        if (eye.distanceTo(muzzle) > 2 * owner.getScale() || blocked(owner, eye, muzzle)) return;
        // A ray through the center can miss a wall that overlaps the socket at a corner.
        double size = 6.0 / 16 * owner.getScale();
        if (!level.noBlockCollision(owner, AABB.ofSize(muzzle, size, size, size))) return;
        var launch = new Launch(muzzle, shot.casterId(), level.getGameTime());
        if (level.getEntity(shot.projectileId()) instanceof MagicProjectile projectile) start(projectile, launch);
        else launches.put(shot.projectileId(), launch);

        for (int i = 0; i < 4; i++) {
            var spark = muzzle.offsetRandom(level.getRandom(), 0.45F * owner.getScale());
            var particle = Minecraft.getInstance().particleEngine.createParticle(ParticleTypes.ELECTRIC_SPARK,
                    spark.x, spark.y, spark.z, 0, 0.02, 0);
            if (particle != null) {
                particle.scale(0.45F);
                particle.setLifetime(4);
            }
        }
    }

    private static boolean blocked(Player owner, Vec3 a, Vec3 b) {
        return owner.level().clip(new ClipContext(a, b, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, owner)).getType() == HitResult.Type.BLOCK;
    }

    private static void start(MagicProjectile projectile, Launch launch) {
        if (projectile.tickCount > 1 || !(projectile.level().getEntity(launch.owner()) instanceof Player owner)) return;
        var start = projectile.getPosition(0);
        var end = start.add(projectile.getDeltaMovement().scale(2));
        // Leave vanilla rendering intact when a nearby hit or cover could contradict the visual path.
        if (blocked(owner, start, end) || blocked(owner, start, launch.muzzle()) || blocked(owner, launch.muzzle(), end)
                || ProjectileUtil.getEntityHitResult(projectile.level(), projectile, start, end,
                    new AABB(start, end).inflate(1), entity -> entity != owner && entity.isPickable()) != null) return;
        projectile.setDisplayOffset(launch.muzzle().subtract(start));
    }

    @Override
    public boolean shouldRender(MagicProjectile projectile, Frustum frustum, double x, double y, double z, float partial) {
        // ThrowableProjectile normally hides nearby throws for their first two ticks.
        return projectile.displayWeight(partial) > 0 || super.shouldRender(projectile, frustum, x, y, z, partial);
    }

    @Override
    public void extractRenderState(MagicProjectile projectile, ThrownItemRenderState state, float partial) {
        super.extractRenderState(projectile, state, partial);
        float weight = projectile.displayWeight(partial);
        if (weight == 0) return;
        // ThrownItemRenderer uses GROUND. Its model center can sit above the entity origin.
        var center = state.item.getModelBoundingBox().getCenter().toVector3f().rotate(entityRenderDispatcher.camera.rotation());
        var offset = projectile.displayOffset(partial).subtract(new Vec3(center).scale(weight));
        state.x += offset.x;
        state.y += offset.y;
        state.z += offset.z;
    }
}
