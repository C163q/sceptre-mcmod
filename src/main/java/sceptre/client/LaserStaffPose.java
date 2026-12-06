package sceptre.client;

import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector3f;
import org.joml.Vector4f;
import sceptre.LaserAim;

final class LaserStaffPose {
    private static final float CLEARANCE = (float) Math.toRadians(19);

    private LaserStaffPose() {}

    static Vector3f project(Matrix4fc worldToClip, Vector3f point, float hudSlope, float aspect) {
        var clip = worldToClip.transform(new Vector4f(point, 1));
        if (clip.w <= 1.0E-4F) return null;

        float depth = Math.max(0.97F, clip.w * 1.10F + 0.10F);
        float scale = depth * hudSlope / clip.w;
        return new Vector3f(clip.x * scale * aspect, clip.y * scale, -depth);
    }

    static Matrix4f atSocket(Vector3f socket, Vector3f shaft, Vector3f rail, Vector3f ray, float scale) {
        // The C frame is on model -X. Keep the beam inside an open face of the frame.
        if (ray.lengthSquared() > 1.0E-5F) {
            ray.normalize();
            float alongRay = shaft.dot(ray);
            if (Math.abs(alongRay) > Math.cos(CLEARANCE)) {
                var away = new Vector3f(shaft).fma(-alongRay, ray);
                if (away.lengthSquared() < 1.0E-5F) away.set(rail).fma(-rail.dot(ray), ray);
                shaft.set(ray).mul(Math.copySign((float) Math.cos(CLEARANCE), alongRay))
                        .fma((float) Math.sin(CLEARANCE), away.normalize());
            }
        }

        var across = new Vector3f(shaft).mul(rail.dot(shaft)).sub(rail).normalize();
        var face = across.cross(shaft, new Vector3f());
        if (!clearsFrame(across.dot(ray), shaft.dot(ray), face.dot(ray))) {
            // Keep the outside roll where possible when the actual ray is oblique.
            var open = new Vector3f(ray).fma(-ray.dot(shaft), shaft).normalize();
            float angle = (float) Math.atan2(shaft.dot(across.cross(open, new Vector3f())), across.dot(open));
            for (int step = 1; step <= 8; step++) {
                var candidate = new Vector3f(across).rotateAxis(angle * step / 8, shaft.x, shaft.y, shaft.z);
                var normal = candidate.cross(shaft, new Vector3f());
                if (clearsFrame(candidate.dot(ray), shaft.dot(ray), normal.dot(ray))) {
                    across = candidate;
                    face = normal;
                    break;
                }
            }
        }

        return new Matrix4f().setColumn(0, new Vector4f(across, 0))
                .setColumn(1, new Vector4f(shaft, 0))
                .setColumn(2, new Vector4f(face, 0))
                .setTranslation(socket).scale(scale).translate(-0.5F, -LaserAim.SOCKET_Y, -0.5F);
    }

    private static boolean clearsFrame(float x, float y, float z) {
        // The laser can leave through either broad face or through the +X opening.
        return Math.abs(z) >= 0.20F * Math.max(Math.abs(x), Math.abs(y)) || x >= 0.26F * Math.abs(y);
    }
}
