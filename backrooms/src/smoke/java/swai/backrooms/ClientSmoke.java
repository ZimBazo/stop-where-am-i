package swai.backrooms;

import com.mojang.logging.LogUtils;
import java.io.File;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import org.slf4j.Logger;

/** Только для -Psmoke. Создаёт собственный мир, никогда не выбирает существующий. */
@EventBusSubscriber(modid = Backrooms.ID, value = Dist.CLIENT)
public final class ClientSmoke {
    private static final Logger LOG = LogUtils.getLogger();
    private static final String NAME = "swai-smoke-" + UUID.randomUUID();
    private static final boolean ENABLED = Boolean.getBoolean("swai.smoke");
    private enum Stage { BOOT, WORLD, ENTER, VIEW, SHOT, RETURN, END }
    private static Stage stage = Stage.BOOT;
    private static int ticks;
    private static BlockPos origin;

    private static void next(Stage value) {
        LOG.info("SWAI SMOKE {}", value);
        stage = value;
        ticks = 0;
    }

    private static void fail(String reason) {
        throw new IllegalStateException("SWAI SMOKE FAIL " + stage + " " + reason);
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        if (!ENABLED || stage == Stage.END) return;
        var mc = Minecraft.getInstance();
        if (++ticks > 2400) fail("Тайм-аут " + mc.screen);
        if (stage == Stage.BOOT) {
            if (!mc.isGameLoadFinished() || mc.getOverlay() != null || mc.level != null) return;
            next(Stage.WORLD);
            mc.options.pauseOnLostFocus = false;
            mc.options.tutorialStep = TutorialSteps.NONE;
            mc.options.hideGui = true;
            mc.options.renderDistance().set(5);
            mc.options.simulationDistance().set(5);
            mc.options.getSoundSourceOptionInstance(SoundSource.MASTER).set(0.0);
            var settings = new LevelSettings(NAME, GameType.CREATIVE, false, Difficulty.PEACEFUL,
                    true, new GameRules(), WorldDataConfiguration.DEFAULT);
            mc.createWorldOpenFlows().createFreshLevel(NAME, settings,
                    new WorldOptions(1847L, false, false),
                    access -> access.registryOrThrow(Registries.WORLD_PRESET)
                            .getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(),
                    mc.screen);
            return;
        }
        if (mc.player == null || mc.level == null || mc.screen != null || mc.getOverlay() != null) return;
        var player = mc.player;
        var feet = player.blockPosition();
        switch (stage) {
            case WORLD -> {
                if (!player.onGround() || player.tickCount < 20) return;
                origin = feet.immutable();
                LOG.info("SWAI SMOKE origin {}", origin);
                next(Stage.ENTER);
                player.connection.sendCommand("swai enter");
            }
            case ENTER -> {
                if (mc.level.dimension() != Backrooms.LEVEL_ZERO || !player.onGround()
                        || !mc.levelRenderer.isSectionCompiled(feet) || ticks < 40) return;
                var floor = mc.level.getBlockState(feet.below());
                var roof = mc.level.getBlockState(feet.above(3));
                LOG.info("SWAI SMOKE feet {} floor {} ceiling {}", feet, floor, roof);
                if (feet.getY() != 64 || !mc.level.isEmptyBlock(feet) || !mc.level.isEmptyBlock(feet.above())
                        || !mc.level.isEmptyBlock(feet.above(2))
                        || !(floor.is(LobbyBlocks.CARPET.get()) || floor.is(LobbyBlocks.DAMP_CARPET.get()))
                        || !(roof.is(LobbyBlocks.CEILING_TILE.get()) || roof.is(LobbyBlocks.FLUORESCENT_LIGHT.get())
                        || roof.is(LobbyBlocks.VENT.get()))) fail("Неверное строение комнаты");
                int best = 0;
                for (Direction face : Direction.Plane.HORIZONTAL) {
                    int distance = 1;
                    while (distance < 30 && mc.level.isEmptyBlock(feet.relative(face, distance).above())) distance++;
                    if (distance > best) {
                        best = distance;
                        player.setYRot(face.toYRot() + 8);
                    }
                }
                player.setXRot(-4);
                next(Stage.VIEW);
            }
            case RETURN -> {
                if (mc.level.dimension() != Level.OVERWORLD || !player.onGround() || ticks < 20) return;
                if (!feet.equals(origin)) fail("Возврат в " + feet + " вместо " + origin);
                LOG.info("SWAI SMOKE PASS {}", feet);
                next(Stage.END);
                mc.stop();
            }
            default -> {}
        }
    }

    @SubscribeEvent
    public static void frame(RenderFrameEvent.Post event) {
        if (!ENABLED || stage != Stage.VIEW || ticks < 60) return;
        var mc = Minecraft.getInstance();
        if (mc.screen != null || mc.getOverlay() != null || mc.levelRenderer.countRenderedSections() < 1) return;
        next(Stage.SHOT);
        String filename = NAME + ".png";
        Screenshot.grab(mc.gameDirectory, filename, mc.getMainRenderTarget(), result -> mc.execute(() -> {
            File png = new File(new File(mc.gameDirectory, "screenshots"), filename);
            if (!png.isFile() || png.length() == 0) fail(result.getString());
            LOG.info("SWAI SMOKE screenshot {}", png);
            next(Stage.RETURN);
            mc.player.connection.sendCommand("swai return");
        }));
    }
}
