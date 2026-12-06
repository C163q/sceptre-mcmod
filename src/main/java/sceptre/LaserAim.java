package sceptre;

import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.phys.Vec3;

public final class LaserAim {
    public static final float STAFF_SCALE = 0.99F;
    public static final float SOCKET_Y = 19 / 16F;
    public static final int RAISE_TICKS = 4;

    private static final double KEEP_FIRING = Math.cos(Math.toRadians(35));
    private static final double RESUME_FIRING = Math.cos(Math.toRadians(30));

    public record Pose(Vec3 grip, Vec3 socket, Vec3 shaft, Vec3 rail, float gripY) {}

    private LaserAim() {}

    public static Pose pose(float yaw, float pitch, float scale, HumanoidArm arm, boolean crouching, float age) {
        float raise = raiseProgress(age);
        float aimPitch = Mth.clamp(pitch, -72, 72);
        int side = arm == HumanoidArm.RIGHT ? 1 : -1;
        Vec3 forward = Vec3.directionFromRotation(0, yaw);
        Vec3 outside = new Vec3(-forward.z, 0, forward.x).scale(side);
        Vec3 shoulder = outside.scale(5 / 16.0).add(0, crouching ? -0.28 : -0.30, 0);
        Vec3 reach = direction(forward, outside, Mth.lerp(raise, 76, aimPitch + 15), -6 * raise);
        float gripY = Mth.lerp(raise, 2, 6.5F) / 16;
        Vec3 shaft = direction(forward, outside, Mth.lerp(raise, -84, aimPitch - 22), Mth.lerp(raise, 28, 2));
        Vec3 grip = shoulder.add(reach.scale(0.495));
        Vec3 socket = grip.add(shaft.scale((SOCKET_Y - gripY) * STAFF_SCALE))
                .subtract(direction(forward, outside, aimPitch, 0).scale(recoil(age)));
        Vec3 rail = outside.subtract(forward.scale(0.55));
        return new Pose(grip.scale(scale), socket.scale(scale), shaft, rail, gripY);
    }

    public static float raiseProgress(float age) {
        float t = 1 - Mth.clamp(age / RAISE_TICKS, 0, 1);
        return 1 - t * t * t;
    }

    static boolean focused(Vec3 forward, Vec3 muzzle, Vec3 aim, boolean firing, boolean muzzleBlocked) {
        Vec3 direction = aim.subtract(muzzle);
        double length = direction.length();
        return !muzzleBlocked && length > 1.0E-5
                && direction.dot(forward) >= length * (firing ? KEEP_FIRING : RESUME_FIRING);
    }

    private static Vec3 direction(Vec3 forward, Vec3 outside, float pitch, float turn) {
        double tilt = Math.toRadians(pitch);
        double yaw = Math.toRadians(turn);
        return forward.scale(Math.cos(yaw)).add(outside.scale(Math.sin(yaw)))
                .scale(Math.cos(tilt)).add(0, -Math.sin(tilt), 0);
    }

    private static double recoil(float age) {
        return 0.04 * Mth.clamp(1 - Math.abs(age - 1) / 2, 0, 1);
    }
}
