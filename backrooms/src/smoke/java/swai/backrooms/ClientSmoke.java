package swai.backrooms;

import com.mojang.logging.LogUtils;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.util.BitSet;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.zip.ZipFile;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.BackupConfirmScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Pose;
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
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import org.slf4j.Logger;
import swai.Lobby;
import swai.OfficePlan;
import swai.VentPlan;

/** Только для -Psmoke. Создаёт отдельный мир с нуля или из архива автотеста. */
@EventBusSubscriber(modid = Backrooms.ID, value = Dist.CLIENT)
public final class ClientSmoke {
    private static final Logger LOG = LogUtils.getLogger();
    private static final String NAME = "swai-smoke-" + UUID.randomUUID();
    private static final boolean ENABLED = Boolean.getBoolean("swai.smoke");
    private static final boolean VIEWS = Boolean.getBoolean("swai.views");
    private static final boolean APPROACH = System.getProperty("swai.approach") != null;
    private static final boolean DETOUR = "detour".equals(System.getProperty("swai.approach"));
    private static final int FORK_YAW = -36, FORK_PITCH = -3;
    private static final String FORK_ANGLES = " " + FORK_YAW + " " + FORK_PITCH;
    private static final BlockPos HATCH = DETOUR ? new BlockPos(14, 63, 24) : new BlockPos(26, 63, 40);
    private static final BlockPos START = HATCH.below(3);
    private enum Stage {
        BOOT, WORLD, ORIENT, ENTER, VIEW, SHOT, WALK, GLIMPSE, TURN, LOOK, GRATE, OPEN, INSPECT, CLOSE, REOPEN_HATCH, SNEAK,
        DESCEND, DUCT, SAVE, REOPEN, RESUME, CRAWL, RED, RETRACE, RED_VIEW, LEAVE, RETURN, END
    }
    private static Stage stage = Stage.BOOT;
    private static int ticks;
    private static BlockPos origin;
    private static BlockPos arrival;
    private static VentApproach approach;
    private record View(Vec3 eye, float yaw, float pitch, double fov, int width, int height) {}
    private static View firstView;
    private static double worldFov;
    private static BitSet firstCeiling;

    private static void next(Stage value) {
        LOG.info("SWAI SMOKE {}", value);
        stage = value;
        ticks = 0;
    }

    private static void fail(String reason) {
        throw new IllegalStateException("SWAI SMOKE FAIL " + stage + " " + reason);
    }

    private static void restoreCopy(Minecraft mc, String filename) {
        var match = Pattern.compile("\\d{4}-\\d{2}-\\d{2}_\\d{2}-\\d{2}-\\d{2}_(swai-smoke-[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12})\\.zip")
                .matcher(filename);
        if (!match.matches()) fail("Нужно имя архива автотеста из backups/");
        String prefix = match.group(1) + "/";
        String expected = System.getProperty("swai.smokeOrigin", "");
        if (!expected.matches("-?\\d+,-?\\d+,-?\\d+")) fail("Укажи -PsmokeOrigin=X,Y,Z из первого прогона");
        String[] xyz = expected.split(",");
        origin = new BlockPos(Integer.parseInt(xyz[0]), Integer.parseInt(xyz[1]), Integer.parseInt(xyz[2]));

        var root = mc.gameDirectory.toPath().toAbsolutePath().normalize();
        var archive = root.resolve("backups").resolve(filename);
        var saves = root.resolve("saves");
        if (Files.isSymbolicLink(archive.getParent()) || Files.isSymbolicLink(saves)
                || !Files.isRegularFile(archive, LinkOption.NOFOLLOW_LINKS)) fail("Проверь архив и каталог миров");
        try (var zip = new ZipFile(archive.toFile())) {
            if (zip.getEntry(prefix + "level.dat") == null) fail("В архиве нет ожидаемого мира");
            var copy = Files.createDirectory(Files.createDirectories(saves).resolve(NAME));
            LOG.info("SWAI SMOKE restore {} -> {} expected {}", filename, NAME, origin);
            for (var entries = zip.entries(); entries.hasMoreElements();) {
                var entry = entries.nextElement();
                if (!entry.getName().startsWith(prefix)) fail("Посторонний файл в архиве");
                if (entry.isDirectory()) continue;
                var target = copy.resolve(entry.getName().substring(prefix.length())).normalize();
                if (!target.startsWith(copy)) fail("Файл за пределами копии");
                Files.createDirectories(target.getParent());
                try (var input = zip.getInputStream(entry)) {
                    Files.copy(input, target);
                }
            }
        } catch (IOException error) {
            throw new IllegalStateException("SWAI SMOKE FAIL Не удалось создать копию " + NAME, error);
        }
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        if (!ENABLED || stage == Stage.END) return;
        var mc = Minecraft.getInstance();
        if (++ticks > 1800) fail("Тайм-аут " + mc.screen + " " + mc.player);
        if (stage == Stage.BOOT) {
            if (!mc.isGameLoadFinished() || mc.getOverlay() != null || mc.level != null) return;
            mc.options.pauseOnLostFocus = false;
            mc.options.tutorialStep = TutorialSteps.NONE;
            mc.options.hideGui = true;
            if (VIEWS || APPROACH) {
                mc.options.setCameraType(CameraType.FIRST_PERSON);
                mc.options.fov().set(70);
                mc.options.bobView().set(false);
            }
            mc.options.renderDistance().set(5);
            mc.options.simulationDistance().set(5);
            mc.options.getSoundSourceOptionInstance(SoundSource.MASTER).set(0.01);
            mc.options.getSoundSourceOptionInstance(SoundSource.AMBIENT).set(1.0);
            mc.options.getSoundSourceOptionInstance(SoundSource.MUSIC).set(0.0);
            String backup = System.getProperty("swai.smokeBackup");
            if (backup != null) {
                if (APPROACH) fail("Для сравнения подходов нужен новый мир");
                restoreCopy(mc, backup);
                next(Stage.REOPEN);
                return;
            }
            next(Stage.WORLD);
            var mode = Boolean.getBoolean("swai.survival") ? GameType.SURVIVAL : GameType.CREATIVE;
            LOG.info("SWAI SMOKE mode {} world {}", mode, NAME);
            var settings = new LevelSettings(NAME, mode, false, Difficulty.PEACEFUL,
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
        // Только при первом повторном открытии собственного мира с экспериментальными измерениями.
        if (stage == Stage.RESUME && mc.screen instanceof BackupConfirmScreen dialog
                && dialog.getTitle().equals(Component.translatable("selectWorld.backupQuestion.experimental"))) {
            var backup = Component.translatable("selectWorld.backupJoinConfirmButton");
            for (var child : dialog.children()) {
                if (child instanceof Button button && button.getMessage().equals(backup)) {
                    LOG.info("SWAI SMOKE backup test world {}", NAME);
                    button.onPress();
                    return;
                }
            }
        }
        if (mc.player == null || mc.level == null || mc.screen != null || mc.getOverlay() != null) return;
        var player = mc.player;
        var feet = player.blockPosition();
        switch (stage) {
            case WORLD -> {
                if (!player.onGround() || player.tickCount < 20) return;
                origin = feet.immutable();
                LOG.info("SWAI SMOKE origin {}", origin);
                if (VIEWS) {
                    // Как в памятке для прогулки. В чате останутся только координаты обычного мира.
                    player.connection.sendCommand("tp @s ~ ~ ~" + FORK_ANGLES);
                    next(Stage.ORIENT);
                    return;
                }
                next(Stage.ENTER);
                player.connection.sendCommand("swai enter");
            }
            case ORIENT -> {
                if (player.getYRot() != FORK_YAW || player.getXRot() != FORK_PITCH) return;
                next(Stage.ENTER);
                player.connection.sendCommand("swai enter");
            }
            case ENTER -> {
                if (mc.level.dimension() != Backrooms.LEVEL_ZERO || !player.onGround()
                        || !mc.levelRenderer.isSectionCompiled(feet) || ticks < 40) return;
                if (!checkChunks(mc.level)) return;
                arrival = feet.immutable();
                if (!feet.equals(new BlockPos(26, 64, 24))) fail("Сместился вход " + feet);
                checkHum();
                checkRespawnBlocks(mc);
                if (APPROACH) approach = new VentApproach(mc, arrival, HATCH);
                else if (!VIEWS) lookAlongHall(mc, feet);
                next(Stage.VIEW);
            }
            case WALK -> {
                if (APPROACH) {
                    switch (approach.walk(mc)) {
                        case 8 -> next(Stage.GLIMPSE);
                        case 13 -> next(Stage.TURN);
                        case 14 -> next(Stage.LOOK);
                    }
                    return;
                }
                player.setYRot(0);
                player.setXRot(5);
                mc.options.keyUp.setDown(player.getZ() < 38.1);
                if (player.getZ() >= 38.1) next(Stage.LOOK);
            }
            case LOOK -> {
                player.setXRot(38);
                if (ticks < 12) return;
                next(Stage.GRATE);
            }
            case OPEN -> {
                if (ticks == 1) useHatch(mc);
                if (!open(mc)) return;
                next(Stage.INSPECT);
            }
            case CLOSE -> {
                if (ticks == 1) useHatch(mc);
                if (open(mc)) return;
                useHatch(mc);
                next(Stage.REOPEN_HATCH);
            }
            case REOPEN_HATCH -> {
                if (open(mc)) next(Stage.SNEAK);
            }
            case SNEAK -> {
                mc.options.keyShift.setDown(true);
                if (ticks < 8 || !player.isShiftKeyDown()) return;
                checkBlockedDuct(mc);
                useHatch(mc);
                next(Stage.DESCEND);
            }
            case DESCEND -> {
                mc.options.keyShift.setDown(false);
                if (feet.getY() != 60 || ticks < 15) return;
                checkCrawl(mc);
                next(Stage.DUCT);
            }
            case SAVE -> {
                checkCrawl(mc);
                next(Stage.REOPEN);
                mc.level.disconnect();
                mc.disconnect();
                mc.setScreen(new TitleScreen());
            }
            case RESUME -> {
                if (!player.onGround() || player.tickCount < 20) return;
                LOG.info("SWAI SMOKE resumed mode {}", mc.gameMode.getPlayerMode());
                checkCrawl(mc);
                next(Stage.CRAWL);
            }
            case CRAWL -> {
                if (mc.level.dimension() == Backrooms.RED_ROOMS) {
                    mc.options.keyUp.setDown(false);
                    next(Stage.RED);
                    return;
                }
                if (ticks > 300 || feet.getY() != 60 || player.getHealth() < player.getMaxHealth())
                    fail("Не пройден лаз " + player.position() + " " + player.getPose());
                mc.options.keyUp.setDown(true);
            }
            case RED -> {
                if (!player.onGround() || !mc.levelRenderer.isSectionCompiled(feet) || ticks < 50) return;
                if (!checkChunks(mc.level)) return;
                if (feet.getY() != 64 || !mc.level.getBlockState(feet.below()).is(LobbyBlocks.RED_CARPET.get())
                        || player.getPose() != Pose.STANDING) fail("Неверный выход " + feet);
                LOG.info("SWAI SMOKE red rooms {}", feet);
                if (APPROACH && !feet.equals(DETOUR ? HATCH.above().north() : HATCH.above()))
                    fail("Изменилось место выхода " + feet);
                checkHum();
                if (VIEWS) {
                    next(Stage.RETRACE);
                } else {
                    lookAlongHall(mc, feet);
                    next(Stage.RED_VIEW);
                }
            }
            case RETRACE -> {
                // Возвращаемся к той же развилке пешком, затем выравниваем камеру внутри блока.
                player.setYRot(180);
                player.setXRot(0);
                boolean walk = player.getZ() > arrival.getZ() + 0.85;
                mc.options.keyUp.setDown(walk);
                if (walk || player.getDeltaMovement().horizontalDistanceSqr() > 1.0e-6) return;
                if (!feet.equals(arrival)) fail("Не дошли до развилки " + feet);
                LOG.info("SWAI SMOKE reached fork {}", player.position());
                var center = arrival.getBottomCenter();
                player.connection.sendCommand("tp @s " + center.x + " " + center.y + " " + center.z + FORK_ANGLES);
                next(Stage.RED_VIEW);
            }
            case LEAVE -> {
                next(Stage.RETURN);
                player.connection.sendCommand("swai return");
            }
            case RETURN -> {
                if (mc.level.dimension() != Level.OVERWORLD || !player.onGround() || ticks < 20) return;
                if (LampHum.activeCount() != 0) fail("В обычном мире остался гул");
                if (!feet.equals(origin)) fail("Возврат в " + feet + " вместо " + origin);
                LOG.info("SWAI SMOKE PASS {}", feet);
                next(Stage.END);
                mc.stop();
            }
            default -> {}
        }
    }

    private static void checkHum() {
        LOG.info("SWAI SMOKE active lamps {}", LampHum.activeCount());
        if (LampHum.activeCount() < 1 || LampHum.activeCount() > 2) fail("Неверное число источников звука");
    }

    private static void lookAlongHall(Minecraft mc, BlockPos feet) {
        int best = 0;
        for (Direction face : Direction.Plane.HORIZONTAL) {
            int distance = 1;
            while (distance < 30 && mc.level.isEmptyBlock(feet.relative(face, distance).above())) distance++;
            if (distance > best) {
                best = distance;
                mc.player.setYRot(face.toYRot() + 8);
            }
        }
        mc.player.setXRot(-4);
    }

    private static boolean open(Minecraft mc) {
        return mc.level.getBlockState(HATCH).getValue(VentHatchBlock.OPEN);
    }

    private static void useHatch(Minecraft mc) {
        var player = mc.player;
        // За время съёмки прицел может сместиться, а при приседании меняется высота глаз.
        player.lookAt(EntityAnchorArgument.Anchor.EYES, HATCH.above().getBottomCenter());
        var hit = player.pick(4.5, 1, false);
        if (!(hit instanceof BlockHitResult block) || hit.getType() != HitResult.Type.BLOCK
                || !block.getBlockPos().equals(HATCH)
                || !mc.gameMode.useItemOn(player, InteractionHand.MAIN_HAND, block).consumesAction())
            fail("Не удалось нажать на люк " + player.position() + " " + hit.getLocation());
    }

    private static void checkCrawl(Minecraft mc) {
        var player = mc.player;
        LOG.info("SWAI SMOKE duct {} {}", player.position(), player.getPose());
        if (mc.level.dimension() != Backrooms.LEVEL_ZERO || !player.blockPosition().equals(START)
                || player.getPose() != Pose.SWIMMING || player.getHealth() < player.getMaxHealth() || open(mc))
            fail("Неверное положение игрока или состояние люка");
    }

    private static void checkBlockedDuct(Minecraft mc) {
        var server = mc.getSingleplayerServer();
        var id = mc.player.getUUID();
        server.submit(() -> {
            var player = server.getPlayerList().getPlayer(id);
            var level = player.serverLevel();
            var obstacle = START.north(3);
            if (!player.isShiftKeyDown() || !level.isEmptyBlock(obstacle)) fail("Не готова проверка препятствия");
            level.setBlock(obstacle, Blocks.STONE.defaultBlockState(), 2);
            try {
                var hit = new BlockHitResult(HATCH.getCenter(), Direction.UP, HATCH, false);
                player.gameMode.useItemOn(player, level, ItemStack.EMPTY, InteractionHand.MAIN_HAND, hit);
                if (player.getBlockY() != 64 || !level.getBlockState(HATCH).getValue(VentHatchBlock.OPEN))
                    fail("Игрок попал в перекрытый лаз");
            } finally {
                level.setBlock(obstacle, Blocks.AIR.defaultBlockState(), 2);
            }
            LOG.info("SWAI SMOKE blocked duct refused");
        }).join();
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
        boolean red = level.dimension() == Backrooms.RED_ROOMS;
        var base = red ? LobbyBlocks.RED_BASEBOARD : LobbyBlocks.BASEBOARD;
        var lamp = red ? LobbyBlocks.RED_LIGHT : LobbyBlocks.FLUORESCENT_LIGHT;
        int lights = 0;
        var ceiling = new BitSet(6400);
        for (int rz = -1; rz <= 1; rz++) {
            for (int rx = -1; rx <= 1; rx++) {
                char[][] cells = Lobby.region(1847L, rx, rz);
                var vent = VentPlan.choose(1847L, rx, rz, cells);
                var office = APPROACH ? OfficePlan.at(1847L, rx * Lobby.SIZE, rz * Lobby.SIZE, false) : null;
                for (int z = 0; z < Lobby.SIZE; z++) {
                    for (int x = 0; x < Lobby.SIZE; x++) {
                        int bx = rx * Lobby.SIZE + x, bz = rz * Lobby.SIZE + z;
                        if (bx < -16 || bz < -16 || bx >= 64 || bz >= 64) continue;
                        char cell = cells[z][x];
                        boolean wall = cell == '#' || cell == 'p';
                        int distance = Math.abs(x - vent.x()) + Math.abs(z - vent.z());
                        var floor = red ? LobbyBlocks.RED_CARPET.get()
                                : distance == 0 ? LobbyBlocks.VENT_HATCH.get()
                                : distance == 1 && !wall ? LobbyBlocks.SCORCHED_CARPET.get()
                                : cell == 'w' ? LobbyBlocks.DAMP_CARPET.get() : LobbyBlocks.CARPET.get();
                        boolean high = level.isEmptyBlock(pos.set(bx, 67, bz));
                        if (APPROACH && high != (!wall && office.raised(bx, bz))) fail("Высота потолка в " + pos);
                        ceiling.set((bz + 16) * 80 + bx + 16, high);
                        if (!level.getBlockState(pos.set(bx, 63, bz)).is(floor)
                                || level.getBlockState(pos.setY(64)).is(base.get()) != wall
                                || level.isEmptyBlock(pos.setY(65)) == wall
                                || level.isEmptyBlock(pos.setY(66)) == wall
                                || level.isEmptyBlock(pos.setY(68)) || !level.getBlockState(pos.setY(69)).is(Blocks.BEDROCK)
                                || level.getBlockState(pos.setY(high ? 68 : 67)).is(lamp.get()) != (cell == 'l'))
                            fail("Расхождение с планом в " + pos);
                        if (cell == 'l') lights++;
                    }
                }
            }
        }
        int raised = ceiling.cardinality();
        if (raised == 0 || lights != 154) fail("Нет высоких секций или изменилось число ламп");
        if (VIEWS || APPROACH) {
            if (!red) firstCeiling = ceiling;
            else if (!ceiling.equals(firstCeiling)) fail("Не совпали высоты потолка на 0 и 0.1");
        }
        LOG.info("SWAI SMOKE 25 chunks, 6400 columns, {} lights, {} raised", lights, raised);
        return true;
    }

    @SubscribeEvent
    public static void fov(ViewportEvent.ComputeFov event) {
        // Не подменять поле зрения мира отдельным значением для отрисовки рук.
        if (ENABLED && (VIEWS || APPROACH) && event.usedConfiguredFov()) worldFov = event.getFOV();
    }

    private static void compareView(Minecraft mc) {
        var camera = mc.gameRenderer.getMainCamera();
        var target = mc.getMainRenderTarget();
        var view = new View(camera.getPosition(), camera.getYRot(), camera.getXRot(), worldFov,
                target.width, target.height);
        LOG.info("SWAI SMOKE camera {} {}", stage, view);
        if (APPROACH) {
            var feet = switch (stage) {
                case GLIMPSE -> new BlockPos(20, 64, 26);
                case TURN -> new BlockPos(17, 64, 24);
                default -> arrival;
            };
            var eye = feet.getBottomCenter().add(0, mc.player.getEyeHeight(Pose.STANDING), 0);
            if (view.eye().distanceTo(eye) > 0.001 || view.yaw() != (stage == Stage.VIEW ? 0 : 90)
                    || view.pitch() != 12 || view.fov() != 70) fail("Сместился ракурс " + view);
            return;
        }
        if (!mc.player.blockPosition().equals(arrival) || view.yaw() != FORK_YAW || view.pitch() != FORK_PITCH
                || view.fov() != 70) fail("Сместился ракурс " + view);
        if (stage == Stage.VIEW) firstView = view;
        else if (!view.equals(firstView)) fail("Камера на 0.1 отличается от " + firstView);
    }

    @SubscribeEvent
    public static void frame(RenderFrameEvent.Post event) {
        if (!ENABLED || ticks < 45) return;
        Stage after = switch (stage) {
            case VIEW, GLIMPSE, TURN -> Stage.WALK;
            case GRATE -> Stage.OPEN;
            case INSPECT -> Stage.CLOSE;
            case DUCT -> Stage.SAVE;
            case RED_VIEW -> Stage.LEAVE;
            default -> null;
        };
        if (after == null) return;
        var mc = Minecraft.getInstance();
        if (mc.screen != null || mc.getOverlay() != null || mc.levelRenderer.countRenderedSections() < 1) return;
        if (VIEWS && (stage == Stage.VIEW || stage == Stage.RED_VIEW)
                || APPROACH && after == Stage.WALK) compareView(mc);
        String filename = NAME + "-" + stage + ".png";
        next(Stage.SHOT);
        Screenshot.grab(mc.gameDirectory, filename, mc.getMainRenderTarget(), result -> mc.execute(() -> {
            File png = new File(new File(mc.gameDirectory, "screenshots"), filename);
            if (!png.isFile() || png.length() == 0) fail(result.getString());
            LOG.info("SWAI SMOKE screenshot {}", png);
            next(after);
        }));
    }
}
