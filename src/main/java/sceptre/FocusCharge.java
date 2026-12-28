package sceptre;

import net.minecraft.world.phys.Vec3;

/** Angular radii in degrees. The outer ring is anchored to a world direction, not a screen pixel. */
public record FocusCharge(double maximum, double minimum, int ticks) {
    public static final FocusCharge LIGHTNING = new FocusCharge(15, 2, 20);
    public static final FocusCharge TNT = new FocusCharge(20, 5, 30);
    public static final FocusCharge OBSIDIAN = new FocusCharge(12, 2, 60);
    public static final FocusCharge BEDROCK = new FocusCharge(9, 1, 80);
    private static final double EPSILON = 1.0E-6;

    public record Ring(Vec3 center, double radius) {}

    public FocusCharge {
        if (!(minimum > 0 && minimum < maximum && maximum < 90) || ticks <= 0) {
            throw new IllegalArgumentException("Invalid charge angles or duration");
        }
    }

    public Ring begin(Vec3 look) {
        return new Ring(look.normalize(), maximum);
    }

    public boolean complete(Ring ring) {
        return ring.radius() <= minimum + EPSILON;
    }

    public Ring tick(Ring ring, Vec3 look) {
        return advance(ring, look, 1);
    }

    public boolean contains(Ring ring, Vec3 look) {
        return requiredRadius(ring.center(), look) <= ring.radius() + EPSILON;
    }

    private double requiredRadius(Vec3 center, Vec3 aim) {
        return Math.toDegrees(Math.atan2(center.cross(aim).length(), center.dot(aim))) + minimum;
    }

    /** The HUD can advance by a fraction of a tick, or use zero to enforce containment only. */
    public Ring advance(Ring ring, Vec3 look, double elapsedTicks) {
        Vec3 aim = look.normalize();
        Vec3 center = ring.center();
        double required = requiredRadius(center, aim);
        double shrink = (maximum - minimum) / ticks * elapsedTicks;
        double radius = required > ring.radius() + EPSILON
                ? Math.min(maximum, required)
                : Math.max(minimum, ring.radius() - shrink);
        if (radius <= minimum + EPSILON) return new Ring(aim, minimum);
        if (required <= radius) return new Ring(center, radius);

        // At tangency, move just enough to preserve containment on the shortest great-circle arc.
        Vec3 tangent = center.subtract(aim.scale(aim.dot(center)));
        if (tangent.lengthSqr() < 1.0E-20) {
            // Opposite directions have infinitely many shortest arcs.
            tangent = aim.cross(Math.abs(aim.y) < 0.9 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0));
        }
        double offset = Math.toRadians(radius - minimum);
        Vec3 next = aim.scale(Math.cos(offset)).add(tangent.scale(Math.sin(offset) / tangent.length()));
        return new Ring(next.normalize(), radius);
    }
}
