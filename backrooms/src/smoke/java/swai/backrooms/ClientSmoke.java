package swai.backrooms;

import com.mojang.logging.LogUtils;
import java.io.File;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RespawnAnchorBlock;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import org.slf4j.Logger;
import swai.Lobby;

/** Только для -Psmoke. Создаёт собственный мир, никогда не выбирает существующий. */
@EventBusSubscriber(modid = Backrooms.ID, value = Dist.CLIENT)
public final class ClientSmoke {
    private static final Logger LOG = LogUtils.getLogger();
    private static final String NAME = "swai-smoke-" + UUID.randomUUID();
    private static final boolean ENABLED = Boolean.getBoolean("swai.smoke");
    private enum Stage { BOOT, WORLD, ENTER, VIEW, SHOT, SAVE, REOPEN, RESUME, RETURN, END }
    private static Stage stage = Stage.BOOT;
    private static int ticks;
    private static BlockPos origin;
    private static BlockPos arrival;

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
        if (stage == Stage.REOPEN) {
            if (!(mc.screen instanceof TitleScreen) || mc.getOverlay() != null) return;
            next(Stage.RESUME);
            mc.createWorldOpenFlows().openWorld(NAME, () -> fail("Не удалось открыть тестовый мир"));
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
                if (!checkChunks(mc.level)) return;
                arrival = feet.immutable();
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
            case SAVE -> {
                checkRespawnBlocks(mc);
                next(Stage.REOPEN);
                mc.level.disconnect();
                mc.disconnect();
                mc.setScreen(new TitleScreen());
            }
            case RESUME -> {
                if (!player.onGround() || player.tickCount < 20) return;
                if (mc.level.dimension() != Backrooms.LEVEL_ZERO || !feet.equals(arrival))
                    fail("После загрузки игрок оказался в " + mc.level.dimension() + " " + feet);
                next(Stage.RETURN);
                player.connection.sendCommand("swai return");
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

    private static void checkRespawnBlocks(Minecraft mc) {
        var server = mc.getSingleplayerServer();
        var id = mc.player.getUUID();
        server.submit(() -> {
            var player = server.getPlayerList().getPlayer(id);
            var level = player.serverLevel();
            if (!NAME.equals(server.getWorldData().getLevelName()) || level.dimension() != Backrooms.LEVEL_ZERO)
                fail("Неверный тестовый мир");
            var pos = arrival.east();
            var original = level.getBlockState(pos);
            var hit = new BlockHitResult(pos.getCenter(), Direction.UP, pos, false);
            for (var state : new net.minecraft.world.level.block.state.BlockState[]{
                    Blocks.RED_BED.defaultBlockState().setValue(BedBlock.PART, BedPart.HEAD),
                    Blocks.RESPAWN_ANCHOR.defaultBlockState().setValue(RespawnAnchorBlock.CHARGE, 1)}) {
                level.setBlock(pos, state, 2);
                player.gameMode.useItemOn(player, level, ItemStack.EMPTY, InteractionHand.MAIN_HAND, hit);
                if (level.getBlockState(pos) != state) fail("Изменён блок " + state);
            }
            level.setBlock(pos, original, 2);
            LOG.info("SWAI SMOKE bed and anchor intact");
        }).join();
    }

    // Пять чанков по каждой оси пересекают границы участков в 0 и 48.
    private static boolean checkChunks(ClientLevel level) {
        for (int z = -1; z <= 3; z++) {
            for (int x = -1; x <= 3; x++) {
                if (!level.getChunkSource().hasChunk(x, z)) return false;
            }
        }
        var pos = new BlockPos.MutableBlockPos();
        int lights = 0;
        for (int rz = -1; rz <= 1; rz++) {
            for (int rx = -1; rx <= 1; rx++) {
                char[][] cells = Lobby.region(1847L, rx, rz);
                for (int z = 0; z < Lobby.SIZE; z++) {
                    for (int x = 0; x < Lobby.SIZE; x++) {
                        int bx = rx * Lobby.SIZE + x, bz = rz * Lobby.SIZE + z;
                        if (bx < -16 || bz < -16 || bx >= 64 || bz >= 64) continue;
                        char cell = cells[z][x];
                        boolean wall = cell == '#' || cell == 'p';
                        var floor = cell == 'w' ? LobbyBlocks.DAMP_CARPET : LobbyBlocks.CARPET;
                        if (!level.getBlockState(pos.set(bx, 63, bz)).is(floor.get())
                                || level.getBlockState(pos.setY(64)).is(LobbyBlocks.BASEBOARD.get()) != wall
                                || level.isEmptyBlock(pos.setY(65)) == wall
                                || level.isEmptyBlock(pos.setY(66)) == wall
                                || level.getBlockState(pos.setY(67)).is(LobbyBlocks.FLUORESCENT_LIGHT.get()) != (cell == 'l'))
                            fail("Расхождение с планом в " + pos);
                        if (cell == 'l') lights++;
                    }
                }
            }
        }
        LOG.info("SWAI SMOKE 25 chunks, 6400 columns, {} lights", lights);
        return true;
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
            next(Stage.SAVE);
        }));
    }
}
