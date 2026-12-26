package sceptre.client;

import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import sceptre.FocusCharge;
import sceptre.LaserBeamPayload;
import sceptre.SceptreItem;

final class FocusHud implements HudElement {
    private FocusCharge.Ring from;
    private FocusCharge.Ring to;
    private double received;
    private int age;

    void reset() {
        from = to = null;
    }

    void receive(LaserBeamPayload beam, double time) {
        if (beam.focus().isEmpty()) {
            reset();
            return;
        }
        var next = beam.focus().get();
        from = to == null || beam.age() <= age ? next : sample(time);
        to = next;
        received = time;
        age = beam.age();
    }

    private FocusCharge.Ring sample(double time) {
        double t = Mth.clamp(time - received, 0, 1);
        var center = from.center().lerp(to.center(), t).normalize();
        return new FocusCharge.Ring(center, Mth.lerp(t, from.radius(), to.radius()));
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor gui, DeltaTracker delta) {
        var client = Minecraft.getInstance();
        var player = client.player;
        var skill = player == null || !player.isUsingItem() ? null : SceptreItem.focusFor(player.getUseItem());
        if (skill == null) {
            reset();
            return;
        }
        // The pulse can arrive a frame before vanilla clears the local use flag.
        if (to != null && skill.complete(to)) return;
        var camera = client.gameRenderer.mainCamera();
        double time = player.level().getGameTime() + delta.getGameTimeDeltaPartialTick(false);
        Vec3 forward = player.getLookAngle().normalize();
        Vec3 right = Vec3.directionFromRotation(0, player.getYRot() + 90).normalize();
        Vec3 up = right.cross(forward).normalize();
        var ring = to == null ? skill.begin(forward) : skill.enclose(sample(time), forward);
        var center = new Vec3(ring.center().dot(right), -ring.center().dot(up), ring.center().dot(forward));
        double focal = gui.guiHeight() * 0.5 / Math.tan(Math.toRadians(camera.getFov()) * 0.5);
        float thickness = Math.max(0.5F, gui.guiHeight() / 480F);
        var pose = gui.pose();
        pose.pushMatrix();
        pose.translate(gui.guiWidth() * 0.5F, gui.guiHeight() * 0.5F);
        drawRing(gui, center, ring.radius(), focal, thickness, false);
        drawRing(gui, new Vec3(0, 0, 1), skill.minimum(), focal, thickness, true);
        pose.popMatrix();
    }

    // Project a circle on the viewing sphere. An off-axis circle is slightly elliptical on screen.
    private static void drawRing(GuiGraphicsExtractor gui, Vec3 axis, double radius, double focal,
                                 float thickness, boolean inner) {
        double slope = Math.tan(Math.toRadians(radius));
        Vec3 horizontal = new Vec3(axis.z, 0, -axis.x).normalize();
        Vec3 vertical = axis.cross(horizontal).scale(slope);
        horizontal = horizontal.scale(slope);
        int segments = inner ? 32 : 96;
        int color = inner ? 0xEAFFF3C5 : 0xCE8AF4FF;
        Vec3 previous = axis.add(horizontal);
        for (int i = 1; i <= segments; i++) {
            double angle = i * Math.TAU / segments;
            var next = axis.add(horizontal.scale(Math.cos(angle))).add(vertical.scale(Math.sin(angle)));
            // Leave breaks at the four arms of the vanilla crosshair.
            if (i % (segments / 4) > 1) {
                float x = (float) (focal * previous.x / previous.z);
                float y = (float) (focal * previous.y / previous.z);
                float dx = (float) (focal * next.x / next.z) - x;
                float dy = (float) (focal * next.y / next.z) - y;
                var pose = gui.pose();
                pose.pushMatrix();
                pose.translate(x, y).rotate((float) Math.atan2(dy, dx)).scale((float) Math.hypot(dx, dy), thickness / 2);
                gui.fill(0, -2, 1, 2, 0x72061A2C);
                gui.fill(0, -1, 1, 1, color);
                pose.popMatrix();
            }
            previous = next;
        }
    }
}
