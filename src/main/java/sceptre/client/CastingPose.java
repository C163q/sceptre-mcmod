package sceptre.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.state.GameRenderState;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import sceptre.LaserAim;
import sceptre.SceptreItem;

public final class CastingPose {
    static final RenderStateDataKey<Casting> CASTING = RenderStateDataKey.create();
    static final RenderStateDataKey<Casting> FIRST_PERSON_CASTING = RenderStateDataKey.create();
    private static final RenderStateDataKey<Matrix4fc> FIRST_PERSON_POSE = RenderStateDataKey.create();
    private static final RenderStateDataKey<ThirdPersonPose> THIRD_PERSON_POSE = RenderStateDataKey.create();

    interface Particles {
        void submit(PoseStack pose, SubmitNodeCollector collector, Matrix4fc model, Material.Baked block);
    }

    record Casting(HumanoidArm arm, Vec3 socket, Vec3 ray, float age, float hold, float brightness,
                   float sway, boolean projectile, Particles particles) {
        Casting withRecoil(float yaw, float pitch, float scale, float strength) {
            if (strength == 0) return this;
            var forward = Vec3.directionFromRotation(pitch, yaw);
            var up = Vec3.directionFromRotation(pitch - 90, yaw);
            var kicked = socket.add(forward.scale(-0.065 * scale * strength))
                    .add(up.scale(0.055 * scale * strength));
            return new Casting(arm, kicked, ray, age, hold, brightness, sway - 0.07F * strength, projectile, particles);
        }
    }

    private record ArmPose(Vector3f pivot, Quaternionf rotation) {}
    private record ThirdPersonPose(Matrix4fc item, ArmPose staffArm, ArmPose otherArm, float supportBlend) {}

    private CastingPose() {}

    static void apply(AvatarRenderState avatar, Casting casting, boolean supportsStaff) {
        avatar.setData(CASTING, casting);
        float headYaw = avatar.bodyRot + avatar.yRot;
        float openShoulder = supportsStaff ? (casting.arm() == HumanoidArm.RIGHT ? 12 : -12) : 0;
        avatar.bodyRot += Mth.wrapDegrees(headYaw + openShoulder - avatar.bodyRot)
                * LaserAim.raiseProgress(casting.age()) * casting.hold() * 0.82F;
        avatar.yRot = Mth.wrapDegrees(headYaw - avatar.bodyRot);
    }

    public static void prepareFirstPerson(GameRenderState frame, Matrix4fc worldProjection) {
        var level = frame.levelRenderState;
        var avatar = level.playerRenderState.avatarRenderState;
        var camera = level.cameraRenderState;
        if (avatar == null || camera == null || !camera.isFirstPerson) return;
        var casting = avatar.getData(FIRST_PERSON_CASTING);
        boolean shooting = SceptreItem.projectileCooldown(avatar.rightHandItemStack) > 0
                || SceptreItem.projectileCooldown(avatar.leftHandItemStack) > 0;
        if (casting == null && !shooting) return;

        // Project the same point through the world projection, including camera bob.
        var worldToClip = new Matrix4f(worldProjection).mul(camera.viewRotationMatrix);
        float aspect = (float) frame.windowRenderState.width / frame.windowRenderState.height;
        float hudSlope = (float) Math.tan(Math.toRadians(camera.hudFov) * 0.5);
        if (shooting) {
            avatar.setData(ProjectileRenderer.PROJECTION, new ProjectileRenderer.Projection(camera.viewRotationMatrix,
                    new Matrix4f(worldToClip).invert(), hudSlope, aspect));
        }
        if (casting == null) return;
        var muzzle = LaserStaffPose.project(worldToClip, vector(casting.socket()), hudSlope, aspect);
        if (muzzle == null) return;

        var farther = LaserStaffPose.project(worldToClip, vector(casting.socket().add(casting.ray())), hudSlope, aspect);
        var ray = farther == null || casting.ray().lengthSqr() == 0 ? new Vector3f() : farther.sub(muzzle).normalize();
        float side = casting.arm() == HumanoidArm.RIGHT ? 1 : -1;
        float tilt = (float) Math.toRadians(44) + casting.sway();
        var shaft = new Vector3f(-side * 0.21F, (float) Math.cos(tilt), -(float) Math.sin(tilt)).normalize();
        var rail = new Vector3f(side, 0, 0.55F);
        // Give wider world FOVs the same separation between the crosshair and the socket edges.
        float fovScale = Mth.clamp(0.25F + worldProjection.m11() * 0.525F, 0.69F, 1);
        float size = 0.88F * fovScale * (1 + 0.04F * Math.max(0, 1 - Math.abs(casting.age() - 3) / 2));
        var staff = LaserStaffPose.atSocket(muzzle, shaft, rail, ray, size);
        avatar.setData(FIRST_PERSON_POSE, new Matrix4f(camera.viewRotationMatrix).invert().mul(staff));
    }

    public static void placeFirstPersonItem(AvatarRenderState avatar, HumanoidArm arm,
                                            ItemStackRenderState item, PoseStack pose, SubmitNodeCollector collector) {
        placeItem(avatar, avatar.getData(FIRST_PERSON_CASTING), arm, item, pose, collector, avatar.getData(FIRST_PERSON_POSE), true);
    }

    public static void prepareThirdPerson(AvatarRenderState avatar, HumanoidModel<?> model, PoseStack rootPose) {
        var casting = avatar.getData(CASTING);
        if (casting == null) return;

        var arm = casting.arm();
        var held = arm == HumanoidArm.RIGHT ? model.rightArm : model.leftArm;
        var other = arm == HumanoidArm.RIGHT ? model.leftArm : model.rightArm;
        var reference = LaserAim.pose(avatar.bodyRot + avatar.yRot, avatar.xRot, avatar.scale,
                arm, avatar.isCrouching, casting.age());
        var modelFromWorld = new Matrix4f(rootPose.last().pose()).invert();
        var swayAxis = vector(reference.rail()).normalize().negate();
        // Mirror the upward kick for both one-handed shots and two-handed group launches.
        if (arm == HumanoidArm.LEFT && casting.ray().lengthSqr() == 0) swayAxis.negate();
        var shaft = vector(reference.shaft()).rotateAxis(casting.sway(), swayAxis.x, swayAxis.y, swayAxis.z).normalize();
        var staff = LaserStaffPose.atSocket(vector(casting.socket()), shaft, vector(reference.rail()),
                vector(casting.ray()), LaserAim.STAFF_SCALE * avatar.scale);

        var palm = staff.transformPosition(new Vector3f(0.5F, reference.gripY(), 0.5F));
        var main = aimArm(shoulder(held, avatar.isCrouching), modelFromWorld.transformPosition(palm).mul(16));
        var otherShoulder = shoulder(other, avatar.isCrouching);
        boolean supports = arm == HumanoidArm.RIGHT ? avatar.leftHandItemStack.isEmpty() : avatar.rightHandItemStack.isEmpty();
        float supportBlend = casting.projectile() ? 0 : LaserAim.raiseProgress(casting.age());
        Vector3f otherPalm;
        if (supports) {
            otherPalm = staff.transformPosition(new Vector3f(0.5F, reference.gripY() - 3.5F / 16, 0.5F));
            modelFromWorld.transformPosition(otherPalm).mul(16);
        } else {
            float side = arm == HumanoidArm.RIGHT ? 1 : -1;
            otherPalm = new Vector3f(otherShoulder).add(side * 2.6F, 8.4F, 1.5F);
        }
        avatar.setData(THIRD_PERSON_POSE, new ThirdPersonPose(staff, main, aimArm(otherShoulder, otherPalm), supportBlend));
    }

    private static Vector3f shoulder(ModelPart part, boolean crouching) {
        var initial = part.getInitialPose();
        return new Vector3f(initial.x(), initial.y() + (crouching ? 3.2F : 0), initial.z());
    }

    private static ArmPose aimArm(Vector3f shoulder, Vector3f palm) {
        var direction = new Vector3f(palm).sub(shoulder);
        float length = direction.length();
        if (length < 1.0E-5F) return new ArmPose(shoulder, new Quaternionf());
        direction.div(length);
        shoulder.fma(Mth.clamp(length - 8.5F, -1.5F, 2.4F), direction);
        return new ArmPose(shoulder, new Quaternionf().rotationTo(0, 1, 0, direction.x, direction.y, direction.z));
    }

    public static void poseArm(AvatarRenderState avatar, ModelPart rightArm, ModelPart leftArm) {
        var casting = avatar.getData(CASTING);
        var pose = avatar.getData(THIRD_PERSON_POSE);
        if (casting == null || pose == null) return;

        boolean right = casting.arm() == HumanoidArm.RIGHT;
        poseArm(right ? rightArm : leftArm, pose.staffArm(), casting.hold());
        poseArm(right ? leftArm : rightArm, pose.otherArm(), casting.hold() * pose.supportBlend());
    }

    private static void poseArm(ModelPart arm, ArmPose target, float amount) {
        var pivot = new Vector3f(arm.x, arm.y, arm.z).lerp(target.pivot(), amount);
        var rotation = new Quaternionf().rotationZYX(arm.zRot, arm.yRot, arm.xRot)
                .slerp(target.rotation(), amount).getEulerAnglesZYX(new Vector3f());
        arm.setPos(pivot.x, pivot.y, pivot.z);
        arm.setRotation(rotation.x, rotation.y, rotation.z);
    }

    public static void placeThirdPersonItem(AvatarRenderState avatar, HumanoidArm arm,
                                            ItemStackRenderState item, PoseStack pose, SubmitNodeCollector collector) {
        var casting = avatar.getData(THIRD_PERSON_POSE);
        placeItem(avatar, avatar.getData(CASTING), arm, item, pose, collector, casting == null ? null : casting.item(), false);
    }

    private static void placeItem(AvatarRenderState avatar, Casting casting, HumanoidArm arm, ItemStackRenderState item,
                                  PoseStack pose, SubmitNodeCollector collector, Matrix4fc target, boolean firstPerson) {
        var socket = item.getData(SocketModel.SOCKET_LAYER);
        if (socket == null) return;
        boolean active = casting != null && casting.arm() == arm;
        socket.setBrightness(active ? casting.brightness() : 1);
        var display = new PoseStack.Pose();
        socket.display().apply(arm == HumanoidArm.LEFT, display);
        if (!active || target == null) {
            var current = new Matrix4f(pose.last().pose()).mul(display.pose());
            ProjectileRenderer.recordSocket(avatar, arm, current, firstPerson);
            var healing = HealingParticles.effect(avatar, arm);
            if (healing != null) healing.submit(pose, collector, current, socket.particle());
            return;
        }
        Matrix4fc transform = target;
        if (casting.hold() < 1) {
            var current = new Matrix4f(pose.last().pose()).mul(display.pose());
            transform = firstPerson ? blendGrip(current, target, casting.hold()) : blend(current, target, casting.hold());
        }
        if (casting.projectile()) ProjectileRenderer.recordSocket(avatar, arm, transform, firstPerson);
        if (casting.particles() != null) {
            casting.particles().submit(pose, collector, transform, socket.particle());
        }
        pose.setIdentity();
        pose.mulPose(transform);
        pose.mulPose(display.pose().invert());
    }

    private static Matrix4f blendGrip(Matrix4fc idle, Matrix4fc casting, float amount) {
        // Move the palm between the two poses, rotating the shaft around the point it is holding.
        var idleGrip = new Vector3f(0.5F, 2 / 16F, 0.5F);
        var castingGrip = new Vector3f(0.5F, 6.5F / 16, 0.5F);
        var palm = idle.transformPosition(idleGrip, new Vector3f())
                .lerp(casting.transformPosition(castingGrip, new Vector3f()), amount);
        var grip = idleGrip.lerp(castingGrip, amount);
        return blend(idle, casting, amount).setTranslation(palm).translate(-grip.x, -grip.y, -grip.z);
    }

    private static Matrix4f blend(Matrix4fc idle, Matrix4fc casting, float amount) {
        var offset = idle.getTranslation(new Vector3f()).lerp(casting.getTranslation(new Vector3f()), amount);
        var rotation = idle.getUnnormalizedRotation(new Quaternionf())
                .slerp(casting.getUnnormalizedRotation(new Quaternionf()), amount);
        var scale = idle.getScale(new Vector3f()).lerp(casting.getScale(new Vector3f()), amount);
        return new Matrix4f().translationRotateScale(offset, rotation, scale);
    }

    private static Vector3f vector(Vec3 value) {
        return new Vector3f((float) value.x, (float) value.y, (float) value.z);
    }
}
