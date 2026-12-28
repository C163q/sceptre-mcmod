package sceptre.client;

import com.google.gson.JsonObject;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import net.fabricmc.fabric.api.client.rendering.v1.FabricRenderState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.util.Util;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.item.ItemStack;
import sceptre.FallingBlockGroup;
import sceptre.LaserBeamPayload;
import sceptre.MagicProjectile;
import sceptre.SceptreMod;

/** Test client only. Commands come from the private run directory, never from the network. */
public final class MultiplayerProbe {
    public static LaserBeamPayload beam;
    public static String launchSound;
    private static final Path INPUT = Path.of("input");
    private static final int PORT = Integer.getInteger("probe.port");
    private static String scene = "start";
    private static String capture;
    private static boolean flight;
    private static boolean recoilPending;
    private static long sequence;
    private static JsonObject spawn;

    public static void spawned(MagicProjectile shot) {
        spawn = new JsonObject();
        spawn.addProperty("id", shot.getId());
        spawn.addProperty("age", shot.tickCount);
        spawn.addProperty("offset", shot.displayWeight(0));
    }

    public static void tick(Minecraft mc, Runnable use) throws Exception {
        if (!Files.exists(INPUT)) return;
        var lines = Files.readAllLines(INPUT);
        for (String action : lines) {
            if (action.equals("join")) {
                if (!(mc.gui.screen() instanceof TitleScreen title) || mc.gui.overlay() != null) return;
                var address = new ServerAddress("127.0.0.1", PORT);
                var data = new ServerData("Probe", "127.0.0.1:" + PORT, ServerData.Type.OTHER);
                ConnectScreen.startConnecting(title, mc, address, data, false, null);
            } else if (action.equals("stop")) {
                mc.stop();
            } else if (action.equals("leave")) {
                mc.disconnectFromWorld(Component.literal("Reconnect test"));
                mc.gui.setScreen(new TitleScreen());
            } else if (action.startsWith("scene ")) {
                scene = action.substring(6);
                spawn = null;
                capture = null;
                flight = false;
                recoilPending = false;
            } else if (action.startsWith("capture ")) {
                capture = action.substring(8);
            } else if (action.equals("use") || action.equals("tap")) {
                mc.options.keyUse.setDown(action.equals("use"));
                use.run();
            } else if (action.equals("release")) {
                mc.options.keyUse.setDown(false);
            } else if (action.equals("unload")) {
                mc.getConnection().send(new ServerboundPlayerActionPacket(
                        ServerboundPlayerActionPacket.Action.SWAP_ITEM_WITH_OFFHAND,
                        BlockPos.ZERO, Direction.DOWN));
            } else if (action.startsWith("slot ")) {
                mc.player.getInventory().setSelectedSlot(Integer.parseInt(action.substring(5)));
            } else {
                throw new IllegalArgumentException(action);
            }
        }
        Files.delete(INPUT);
    }

    private static String item(ItemStack stack) {
        var socket = stack.get(SceptreMod.SOCKET);
        return BuiltInRegistries.ITEM.getKey(socket == null ? stack.getItem() : socket.item().value()).toString();
    }

    // Entity render states have already been recycled by the end of the frame.
    private static CastingPose.Casting submitted;

    public static void held(AvatarRenderState avatar, HumanoidArm arm) {
        var local = avatar.id == Minecraft.getInstance().player.getId();
        var pose = ((FabricRenderState) avatar).getData(local ? CastingPose.FIRST_PERSON_CASTING : CastingPose.CASTING);
        if (pose != null && pose.arm() == arm) submitted = pose;
    }

    public static void frame(GameRenderer renderer) throws IOException {
        var mc = Minecraft.getInstance();
        var drawn = beam;
        beam = null;
        var pose = submitted;
        submitted = null;
        if (mc.level == null || mc.player == null || mc.gui.screen() != null) return;
        var row = new JsonObject();
        row.addProperty("scene", scene);
        if (spawn != null) row.add("spawn", spawn);
        if (launchSound != null) {
            row.addProperty("launchSound", launchSound);
            launchSound = null;
        }
        row.addProperty("tick", mc.level.getGameTime());
        row.addProperty("ms", System.currentTimeMillis());
        row.addProperty("frame", ++sequence);
        row.addProperty("x", mc.player.getX());
        row.addProperty("y", mc.player.getY());
        var caster = mc.level.players().stream().filter(p -> p.getGameProfile().name().equals("Caster"))
                .findFirst().orElse(null);
        if (caster != null) {
            row.addProperty("main", item(caster.getMainHandItem()));
            row.addProperty("off", item(caster.getOffhandItem()));
            row.addProperty("using", caster.isUsingItem());
            row.addProperty("useItem", item(caster.getUseItem()));
            row.addProperty("socket", caster.getMainHandItem().get(SceptreMod.SOCKET) != null);
            if (caster == mc.player) {
                row.addProperty("cooldown", caster.getCooldowns().isOnCooldown(caster.getMainHandItem()));
            }
            if (pose != null) {
                row.addProperty("arm", pose.arm().name());
                row.addProperty("hold", pose.hold());
                row.addProperty("light", pose.brightness());
                row.addProperty("sway", pose.sway());
                row.addProperty("socketY", pose.socket().y);
                if (pose.particles() instanceof SocketParticles effect) row.addProperty("fx", effect.kind().name());
                if (pose.particles() instanceof FocusParticles effect) {
                    row.addProperty("fx", effect.burst() >= 0 ? "burst" : "charge");
                    row.addProperty("charge", effect.charge());
                    row.addProperty("opacity", effect.opacity());
                }
            }
        }
        if (drawn != null) {
            row.addProperty("beam", drawn.age());
            row.addProperty("start", drawn.start().toString());
            row.addProperty("end", drawn.end().toString());
        }
        for (var entity : mc.level.entitiesForRendering()) {
            if (entity instanceof MagicProjectile || entity instanceof PrimedTnt || entity instanceof FallingBlockGroup) {
                row.addProperty("entity", entity.getId());
                if (entity instanceof FallingBlockGroup group) {
                    row.addProperty("type", group.getType() == SceptreMod.BEDROCK_GROUP ? "bedrock" : "obsidian");
                    row.addProperty("cells", group.cells().size());
                } else {
                    row.addProperty("type", entity instanceof MagicProjectile ? "shot" : "tnt");
                }
                row.addProperty("z", entity.getZ());
                if (entity instanceof MagicProjectile shot) row.addProperty("offset", shot.displayWeight(0));
            }
        }
        String fx = row.has("fx") ? row.get("fx").getAsString() : "";
        // Capture launch and flight separately: local prediction can precede the entity spawn.
        boolean launched = capture != null && (capture.equals("now") || capture.equals(fx));
        double threshold = switch (scene) {
            case "obsidian" -> 6;
            case "bedrock" -> 8;
            case "tnt" -> 2;
            default -> 0;
        };
        boolean moving = flight && row.has("z") && row.get("z").getAsDouble() > threshold;
        boolean recoil = recoilPending && !moving && pose != null
                && pose.sway() < (scene.equals("bedrock") ? -0.13F : -0.095F);
        if (launched || moving || recoil) {
            Path path = Path.of(scene + (moving ? "-flight.png" : recoil ? "-recoil.png" : ".png"));
            Screenshot.takeScreenshot(renderer.mainRenderTarget(), image -> Util.ioPool().execute(() -> {
                try (image) {
                    Path temp = Path.of(path + ".part");
                    image.writeToFile(temp);
                    Files.move(temp, path);
                } catch (IOException e) {
                    throw new java.io.UncheckedIOException(e);
                }
            }));
            row.addProperty("image", path.toString());
            if (launched) {
                recoilPending = scene.equals("obsidian") || scene.equals("bedrock");
                flight = recoilPending || scene.equals("tnt") || scene.equals("shot");
                capture = null;
            }
            if (moving) flight = false;
            if (recoil) recoilPending = false;
        }
        Files.writeString(Path.of("frames.jsonl"), row + "\n", StandardOpenOption.CREATE, StandardOpenOption.APPEND);
    }
}
