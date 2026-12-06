package sceptre.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.state.GameRenderState;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.resources.model.cuboid.ItemTransform;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector4f;

public final class LaserCastingPose {
    // Centre of the socket and the palm point in the Blockbench model.
    private static final float SOCKET_Y = 19 / 16F;
    private static final float HANDLE_LENGTH = (19 - 2) / 16F;
    private static final float PALM_DISTANCE = 9 / 16F;

    static final RenderStateDataKey<Vec3> BEAM_ORIGIN = RenderStateDataKey.create();
    static final RenderStateDataKey<ItemTransform> STAFF_DISPLAY = RenderStateDataKey.create();
    private static final RenderStateDataKey<Matrix4fc> FIRST_PERSON_POSE = RenderStateDataKey.create();
    private static final RenderStateDataKey<ThirdPersonPose> THIRD_PERSON_POSE = RenderStateDataKey.create();

    private record ThirdPersonPose(HumanoidArm arm, Matrix4fc item, Vector3f shoulder, Vector3f grip) {}

    private LaserCastingPose() {}

    public static void prepareFirstPerson(GameRenderState frame, Matrix4fc worldProjection) {
        var level = frame.levelRenderState;
        var avatar = level.playerRenderState.avatarRenderState;
        var camera = level.cameraRenderState;
        if (avatar == null || camera == null || !camera.isFirstPerson) return;
        Vec3 origin = avatar.getData(BEAM_ORIGIN);
        if (origin == null) return;

        // Convert the world beam origin to the hand pass at the same screen pixel.
        var clip = new Vector4f((float) origin.x, (float) origin.y, (float) origin.z, 1);
        camera.viewRotationMatrix.transform(clip);
        worldProjection.transform(clip);
        if (clip.w <= 1.0E-4F) return;
        float depth = Math.max(0.65F, clip.w);
        float size = depth * (float) Math.tan(Math.toRadians(camera.hudFov) * 0.5) / clip.w;
        float aspect = (float) frame.windowRenderState.width / frame.windowRenderState.height;
        float roll = castingArm(avatar) == HumanoidArm.RIGHT ? -0.19F : 0.19F;
        var pose = new Matrix4f(camera.viewRotationMatrix).invert()
                .translate(clip.x * size * aspect, clip.y * size, -depth)
                .rotateY((float) Math.PI).rotateZ(roll).scale(0.54F)
                .translate(-0.5F, -SOCKET_Y, -0.5F);
        avatar.setData(FIRST_PERSON_POSE, pose);
    }

    public static void placeFirstPersonItem(AvatarRenderState avatar, ItemStackRenderState item, PoseStack pose) {
        placeItem(item, pose, castingArm(avatar), avatar.getData(FIRST_PERSON_POSE));
    }

    public static void prepareThirdPerson(AvatarRenderState avatar, HumanoidModel<?> model, PoseStack rootPose) {
        Vec3 origin = avatar.getData(BEAM_ORIGIN);
        if (origin == null) return;

        var arm = castingArm(avatar);
        var part = arm == HumanoidArm.RIGHT ? model.rightArm : model.leftArm;
        var initial = part.getInitialPose();
        var shoulder = new Vector3f(initial.x(), initial.y() + (avatar.isCrouching ? 3.2F : 0), initial.z());
        var root = rootPose.last().pose();
        var shoulderWorld = root.transformPosition(new Vector3f(shoulder).div(16));
        var muzzle = new Vector3f((float) origin.x, (float) origin.y, (float) origin.z);
        var toMuzzle = new Vector3f(muzzle).sub(shoulderWorld);
        float distance = toMuzzle.length();
        if (distance <= 1.0E-4F) return;

        toMuzzle.div(distance);
        float armLength = PALM_DISTANCE * avatar.scale;
        // Find the grip where the arm-length and handle-length spheres intersect.
        float staffLength = Mth.clamp(HANDLE_LENGTH * 0.76F * avatar.scale,
                Math.abs(distance - armLength) + 1.0E-4F, distance + armLength - 1.0E-4F);
        float along = (armLength * armLength - staffLength * staffLength + distance * distance) / (2 * distance);
        float drop = (float) Math.sqrt(Math.max(0, armLength * armLength - along * along));
        var down = new Vector3f(0, -1, 0);
        down.fma(-down.dot(toMuzzle), toMuzzle);
        if (down.lengthSquared() < 1.0E-5F) down.set(1, 0, 0).fma(-toMuzzle.x, toMuzzle);
        var grip = new Vector3f(shoulderWorld).fma(along, toMuzzle).fma(drop, down.normalize());

        var up = new Vector3f(muzzle).sub(grip).normalize();
        Vec3 forward = Vec3.directionFromRotation(0, avatar.bodyRot + avatar.yRot);
        var face = new Vector3f((float) forward.x, 0, (float) forward.z);
        var across = up.cross(face, new Vector3f());
        if (across.lengthSquared() < 1.0E-5F) across.set(0, 1, 0).cross(up);
        across.normalize();
        across.cross(up, face);
        if (arm == HumanoidArm.LEFT) {
            across.negate();
            face.negate();
        }
        var staff = new Matrix4f().setColumn(0, new Vector4f(across, 0))
                .setColumn(1, new Vector4f(up, 0)).setColumn(2, new Vector4f(face, 0))
                .setTranslation(muzzle).scale(staffLength / HANDLE_LENGTH)
                .translate(-0.5F, -SOCKET_Y, -0.5F);
        var gripInModel = new Matrix4f(root).invert().transformPosition(grip).mul(16);
        avatar.setData(THIRD_PERSON_POSE, new ThirdPersonPose(arm, staff, shoulder, gripInModel));
    }

    public static void poseArm(AvatarRenderState avatar, ModelPart rightArm, ModelPart leftArm) {
        var casting = avatar.getData(THIRD_PERSON_POSE);
        if (casting == null) return;
        var arm = casting.arm() == HumanoidArm.RIGHT ? rightArm : leftArm;
        var direction = new Vector3f(casting.grip()).sub(casting.shoulder()).normalize();
        var angles = new Quaternionf().rotationTo(0, 1, 0, direction.x, direction.y, direction.z)
                .getEulerAnglesZYX(new Vector3f());
        arm.setPos(casting.shoulder().x, casting.shoulder().y, casting.shoulder().z);
        arm.setRotation(angles.x, angles.y, angles.z);
    }

    public static void placeThirdPersonItem(AvatarRenderState avatar, HumanoidArm arm, ItemStackRenderState item, PoseStack pose) {
        var casting = avatar.getData(THIRD_PERSON_POSE);
        if (casting != null && casting.arm() == arm) placeItem(item, pose, arm, casting.item());
    }

    private static HumanoidArm castingArm(AvatarRenderState avatar) {
        return avatar.useItemHand.asArm(avatar.mainArm);
    }

    private static void placeItem(ItemStackRenderState item, PoseStack pose, HumanoidArm arm, Matrix4fc casting) {
        var display = item.getData(STAFF_DISPLAY);
        if (casting == null || display == null) return;

        // Both the staff and the socket content still receive the normal item display transform.
        var original = new PoseStack.Pose();
        display.apply(arm == HumanoidArm.LEFT, original);
        pose.setIdentity();
        pose.mulPose(casting);
        pose.mulPose(original.pose().invert());
    }
}
