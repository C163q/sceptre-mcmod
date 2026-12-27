package sceptre.client;

import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionContext;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import sceptre.FocusCharge;
import sceptre.LaserBeamPayload;
import sceptre.SceptreItem;

final class FocusHud implements HudElement {
    static final RenderStateDataKey<Frame> FRAME = RenderStateDataKey.create();

    record Frame(Vec3 axis, double radius, double focalPerHeight, FocusCharge skill) {}

    private static final double CORRECTION_HALF_LIFE = 2; // ticks
    private FocusCharge active;
    private FocusCharge.Ring predicted;
    private FocusCharge.Ring displayed;
    private FocusCharge.Ring confirmed;
    private int confirmedTicks;
    private double lastFrame;

    void reset() {
        active = null;
        predicted = displayed = confirmed = null;
    }

    void receive(LaserBeamPayload beam) {
        if (beam.focus().isEmpty()) {
            reset();
            return;
        }
        // The server labels the result of the first charge tick with age zero.
        if (confirmed != null && beam.age() < confirmedTicks) reset();
        confirmed = beam.focus().get();
        confirmedTicks = beam.age() + 1;
    }

    private FocusCharge.Ring predict(FocusCharge skill, Vec3 forward, double time) {
        int tick = (int) time;
        int steps = tick - (int) lastFrame;
        // Never feed sub-tick shrinkage back into the next tick. Even a slow
        // outward drag must be able to keep expanding the ring at high FPS.
        if (predicted == null) {
            predicted = confirmed == null ? skill.begin(forward) : confirmed;
        } else if (steps > 0) {
            predicted = skill.advance(predicted, forward, steps);
            if (confirmed != null && skill.contains(confirmed, forward)) {
                var target = skill.advance(confirmed, forward, Math.max(0, tick - confirmedTicks));
                predicted = blend(predicted, target, steps / CORRECTION_HALF_LIFE);
            }
        }

        var sample = skill.advance(predicted, forward, time - tick);
        if (displayed != null) {
            sample = blend(displayed, sample, (time - lastFrame) / 0.5);
        }
        lastFrame = time;
        displayed = skill.advance(sample, forward, 0);
        return displayed;
    }

    private static FocusCharge.Ring blend(FocusCharge.Ring from, FocusCharge.Ring to, double halfLives) {
        double weight = 1 - Math.pow(0.5, halfLives);
        var center = from.center().lerp(to.center(), weight).normalize();
        return new FocusCharge.Ring(center, Mth.lerp(weight, from.radius(), to.radius()));
    }

    void extract(LevelExtractionContext context) {
        var player = Minecraft.getInstance().player;
        var skill = player == null || !player.isUsingItem() ? null : SceptreItem.focusFor(player.getUseItem());
        if (skill == null) {
            reset();
            return;
        }
        double time = player.getTicksUsingItem(context.deltaTracker().getGameTimeDeltaPartialTick(false));
        if (active != null && (active != skill || time < lastFrame)) reset();
        active = skill;
        // The pulse can arrive a frame before vanilla clears the local use flag.
        if (confirmed != null && skill.complete(confirmed)) return;
        Vec3 forward = player.getLookAngle().normalize();
        Vec3 right = Vec3.directionFromRotation(0, player.getYRot() + 90).normalize();
        Vec3 up = right.cross(forward).normalize();
        var ring = predict(skill, forward, time);
        var center = new Vec3(ring.center().dot(right), -ring.center().dot(up), ring.center().dot(forward));
        double focalPerHeight = 0.5 / Math.tan(Math.toRadians(context.camera().getFov()) * 0.5);
        context.levelState().setData(FRAME, new Frame(center, ring.radius(), focalPerHeight, skill));
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor gui, DeltaTracker delta) {
        var frame = Minecraft.getInstance().gameRenderer.gameRenderState().levelRenderState.getData(FRAME);
        if (frame == null) return;
        double focal = gui.guiHeight() * frame.focalPerHeight();
        float thickness = Math.max(0.5F, gui.guiHeight() / 480F);
        var pose = gui.pose();
        pose.pushMatrix();
        pose.translate(gui.guiWidth() * 0.5F, gui.guiHeight() * 0.5F);
        drawRing(gui, frame.axis(), frame.radius(), focal, thickness, false);
        drawRing(gui, new Vec3(0, 0, 1), frame.skill().minimum(), focal, thickness, true);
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
