package sceptre.client;

import java.util.HashMap;
import java.util.Map;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import sceptre.LaserAim;
import sceptre.ProjectileShotPayload;
import sceptre.SceptreItem;
import sceptre.SceptreMod;

public final class ProjectileCasting {
    private static final Map<Integer, Motion> motions = new HashMap<>();
    private static Level world;
    private static int localProjectileId = -1;

    private ProjectileCasting() {}

    static void register() {
        ClientPlayNetworking.registerGlobalReceiver(ProjectileShotPayload.TYPE, (shot, context) -> {
            var local = context.player();
            reset(local.level());
            if (shot.casterId() == local.getId()) localProjectileId = shot.projectileId();
            ProjectileRenderer.shot(world, shot);
            if (shot.casterId() != local.getId() && world.getEntity(shot.casterId()) instanceof Player player) {
                fire(player, shot.arm());
            }
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> reset(null));
        LevelExtractionEvents.END_EXTRACTION.register(ProjectileCasting::extract);
    }

    private static void reset(Level level) {
        if (world == level) return;
        localProjectileId = -1;
        motions.clear();
        ProjectileRenderer.reset();
        world = level;
    }

    public static boolean isLocalProjectile(int id) {
        return id == localProjectileId;
    }

    public static void localShot(Player player, InteractionHand hand) {
        reset(player.level());
        fire(player, hand.asArm(player.getMainArm()));
    }

    private static void fire(Player player, HumanoidArm arm) {
        var hand = arm == player.getMainArm() ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
        var stack = player.getItemInHand(hand);
        int cooldown = SceptreItem.projectileCooldown(stack);
        if (cooldown == 0) return;
        var motion = motions.get(player.getId());
        if (motion == null || motion.arm != arm || !motion.matches(player)) {
            motion = new Motion(arm, hand, stack.get(SceptreMod.SOCKET), cooldown);
            motions.put(player.getId(), motion);
        }
        motion.pending = true;
    }

    private static final class Motion {
        final HumanoidArm arm;
        final InteractionHand hand;
        final ItemStackTemplate block;
        final int cooldown;
        boolean pending;
        double fired;
        double lastFrame = Double.NaN;
        float progress;
        float previousKick;

        Motion(HumanoidArm arm, InteractionHand hand, ItemStackTemplate block, int cooldown) {
            this.arm = arm;
            this.hand = hand;
            this.block = block;
            this.cooldown = cooldown;
        }

        boolean matches(Player player) {
            var stack = player.getItemInHand(hand);
            return player.isAlive() && !player.isSpectator() && hand.asArm(player.getMainArm()) == arm
                    && SceptreItem.projectileCooldown(stack) > 0 && block.equals(stack.get(SceptreMod.SOCKET));
        }

        boolean update(double time, boolean local) {
            float delta = Double.isNaN(lastFrame) ? 0 : (float) Math.max(0, time - lastFrame);
            if (pending) {
                previousKick = Double.isNaN(lastFrame) ? 0 : kick(lastFrame);
                fired = time;
                pending = false;
            }
            lastFrame = time;
            // Observers only get shot events. Bridge the vanilla four-tick repeat interval.
            double age = time - fired;
            boolean held = local ? Minecraft.getInstance().options.keyUse.isDown() && age <= cooldown + 5
                    : age <= cooldown + 3;
            progress = Mth.clamp(progress + (held || age < 6 ? delta / 3 : -delta / 5), 0, 1);
            return age < 6 || progress > 0;
        }

        float kick(double time) {
            float age = (float) (time - fired);
            if (age < 1) return Mth.lerp(ease(age), previousKick, 1);
            return 1 - ease(Mth.clamp((age - 1) / 2.5F, 0, 1));
        }

        CastingPose.Casting pose(Player player, float yaw, float pitch, Vec3 eye) {
            float scale = player.getScale();
            float recoil = kick(lastFrame) * (cooldown < 4 ? 0.7F : 1);
            var reference = LaserAim.pose(yaw, pitch, scale, arm, player.isCrouching(), LaserAim.RAISE_TICKS);
            var forward = Vec3.directionFromRotation(pitch, yaw);
            var up = Vec3.directionFromRotation(pitch - 90, yaw);
            var socket = eye.add(reference.socket()).add(forward.scale(-0.065 * scale * recoil))
                    .add(up.scale(0.055 * scale * recoil));
            return new CastingPose.Casting(arm, socket, Vec3.ZERO, LaserAim.RAISE_TICKS,
                    ease(progress), lastFrame - fired < 1.5 ? 2 : 1, -0.07F * recoil, true,
                    SocketParticles.shot((float) (lastFrame - fired), (long) fired + player.getId()));
        }

        private static float ease(float t) {
            return t * t * (3 - 2 * t);
        }
    }

    private static void extract(LevelExtractionContext context) {
        reset(context.level());
        ProjectileRenderer.beginFrame(context.levelState().cameraRenderState.pos, world.getGameTime());
        if (motions.isEmpty()) return;
        var client = Minecraft.getInstance();
        var frame = context.levelState();
        float partial = context.deltaTracker().getGameTimeDeltaPartialTick(false);
        double time = (double) world.getGameTime() + partial;
        motions.entrySet().removeIf(entry -> !(world.getEntity(entry.getKey()) instanceof Player player)
                || !entry.getValue().matches(player) || !entry.getValue().update(time, player == client.player));
        var camera = frame.cameraRenderState;
        var local = frame.playerRenderState.avatarRenderState;
        if (local != null && camera.isFirstPerson && motions.containsKey(local.id)) {
            var motion = motions.get(local.id);
            local.setData(CastingPose.FIRST_PERSON_CASTING,
                    motion.pose(client.player, camera.yRot, camera.xRot, Vec3.ZERO));
        }
        for (var state : frame.entityRenderStates) {
            if (!(state instanceof AvatarRenderState avatar)) continue;
            var motion = motions.get(avatar.id);
            if (motion == null || !(world.getEntity(avatar.id) instanceof Player player)) continue;
            var eye = player.getEyePosition(partial).subtract(camera.pos);
            CastingPose.apply(avatar, motion.pose(player, avatar.bodyRot + avatar.yRot, avatar.xRot, eye), false);
        }
    }
}
