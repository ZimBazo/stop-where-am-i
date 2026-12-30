package swai.backrooms;

import com.mojang.logging.LogUtils;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.level.GameType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;

/** Сервер ставит игроков на старт и перед люком. Все действия выполняют два клиента. */
@EventBusSubscriber(modid = Backrooms.ID, value = Dist.DEDICATED_SERVER)
public final class CoopServer {
    private static final Logger LOG = LogUtils.getLogger();
    private static final boolean ENABLED = Boolean.getBoolean("swai.coop");
    private static final BlockPos FIRST = new BlockPos(-6, -60, 4);
    private static final BlockPos SECOND = new BlockPos(6, -60, -4);
    private static final BlockPos HATCH = new BlockPos(26, 63, 40);
    private static final BlockPos APPROACH = HATCH.north(2).above();
    private static final BlockPos DUCT = HATCH.below(3);
    private enum Stage { JOIN, ORIGINS, ENTER, FIRST_DOWN, BLOCKED, CLEAR, SECOND_DOWN, BOTH_OUT, RETURN, END }
    private static Stage stage = Stage.JOIN;
    private static int ticks;
    private static boolean refusal;

    private static void check(boolean condition, String reason) {
        if (!condition) throw new IllegalStateException("SWAI COOP SERVER FAIL " + stage + " " + reason);
    }

    @SubscribeEvent
    public static void start(ServerStartedEvent event) {
        if (!ENABLED) return;
        var server = event.getServer();
        check(server.isDedicatedServer() && "127.0.0.1".equals(server.getLocalIp())
                && server.getOperatorUserPermissionLevel() == 2
                && "swai-coop-test".equals(server.getWorldData().getLevelName())
                && server.overworld().getSeed() == 1847L, "Неверное окружение");
        LOG.info("SWAI COOP SERVER READY 127.0.0.1:{}", server.getPort());
    }

    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        if (!ENABLED) return;
        // Подтверждение получения именно игровой подсказки об отказе со второго клиента.
        event.getDispatcher().register(Commands.literal("swai_coop_blocked").executes(ctx -> {
            var player = ctx.getSource().getPlayerOrException();
            check(stage == Stage.BLOCKED && player.getGameProfile().getName().equals("SwaiSecond"),
                    "Неожиданный отказ в спуске");
            refusal = true;
            return 1;
        }));
    }

    private static void place(ServerPlayer player, BlockPos pos) {
        player.teleportTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
        player.connection.resetPosition();
    }

    private static void signal(ServerPlayer player, String action) {
        player.sendSystemMessage(Component.literal("SWAI COOP " + action));
    }

    private static void record(Stage next, ServerPlayer a, ServerPlayer b) {
        LOG.info("SWAI COOP SERVER {} First {} {} Second {} {}", stage,
                a.level().dimension().location(), a.position(), b.level().dimension().location(), b.position());
        stage = next;
        ticks = 0;
    }

    private static boolean inDuct(ServerPlayer player) {
        return player.level().dimension() == Backrooms.LEVEL_ZERO && player.blockPosition().equals(DUCT)
                && player.getPose() == Pose.SWIMMING;
    }

    private static boolean outside(ServerPlayer player) {
        return player.level().dimension() == Backrooms.RED_ROOMS && player.onGround()
                && player.getPose() == Pose.STANDING && player.getBlockY() == 64;
    }

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post event) {
        if (!ENABLED) return;
        var server = event.getServer();
        var list = server.getPlayerList();
        check(++ticks < 2400, "Превышено время ожидания");
        if (stage == Stage.END) {
            if (list.getPlayerCount() == 0) {
                LOG.info("SWAI COOP SERVER PASS");
                server.halt(false);
            }
            return;
        }
        var a = list.getPlayerByName("SwaiFirst");
        var b = list.getPlayerByName("SwaiSecond");
        if (a == null || b == null) {
            check(stage == Stage.JOIN, "Клиент отключился до конца маршрута");
            return;
        }
        check(a.getHealth() == a.getMaxHealth() && b.getHealth() == b.getMaxHealth(), "Игрок получил урон");
        var office = server.getLevel(Backrooms.LEVEL_ZERO);
        if (a.level() == b.level() && Backrooms.isBackrooms(a.level())) {
            check(!a.getBoundingBox().intersects(b.getBoundingBox()),
                    "Наложение игроков " + a.position() + " и " + b.position());
        }
        switch (stage) {
            case JOIN -> {
                if (!a.onGround() || !b.onGround()) return;
                for (var player : new ServerPlayer[] { a, b }) {
                    check(player.gameMode.getGameModeForPlayer() == GameType.SURVIVAL, "Нужно выживание");
                    list.op(player.getGameProfile());
                }
                place(a, FIRST);
                place(b, SECOND);
                record(Stage.ORIGINS, a, b);
            }
            case ORIGINS -> {
                if (ticks < 20 || !a.onGround() || !b.onGround()) return;
                check(a.blockPosition().equals(FIRST) && b.blockPosition().equals(SECOND), "Сместились старты");
                record(Stage.ENTER, a, b);
                signal(a, "ENTER");
                signal(b, "ENTER");
            }
            case ENTER -> {
                if (a.level() != office || b.level() != office || !a.onGround() || !b.onGround()) return;
                record(Stage.FIRST_DOWN, a, b);
                place(a, APPROACH);
                signal(a, "DESCEND");
            }
            case FIRST_DOWN -> {
                if (!inDuct(a)) return;
                check(!office.getBlockState(HATCH).getValue(VentHatchBlock.OPEN), "Люк остался открыт");
                record(Stage.BLOCKED, a, b);
                place(b, APPROACH);
                signal(b, "DESCEND");
            }
            case BLOCKED -> {
                check(inDuct(a) && b.level() == office && b.blockPosition().equals(APPROACH),
                        "Игрок сдвинулся при занятом спуске");
                if (!refusal) return;
                check(office.getBlockState(HATCH).getValue(VentHatchBlock.OPEN), "Люк закрылся при отказе");
                record(Stage.CLEAR, a, b);
                signal(a, "CRAWL");
            }
            case CLEAR -> {
                // На сиде 1847 канал идёт на север. Повторяем спуск до выхода первого на 0.1.
                if (a.getBlockZ() > DUCT.getZ() - 3) return;
                check(b.level() == office && b.blockPosition().equals(APPROACH), "Второго перенесло вместе с первым");
                record(Stage.SECOND_DOWN, a, b);
                signal(b, "RETRY");
            }
            case SECOND_DOWN -> {
                if (!inDuct(b)) return;
                check(a.level() == office && a.getBlockY() == DUCT.getY(), "Игроки не застали друг друга в лазе");
                check(!office.getBlockState(HATCH).getValue(VentHatchBlock.OPEN), "Люк не закрылся за вторым");
                record(Stage.BOTH_OUT, a, b);
                signal(b, "CRAWL");
            }
            case BOTH_OUT -> {
                if (!outside(a) || !outside(b)) return;
                check(!a.blockPosition().equals(b.blockPosition())
                        && a.distanceToSqr(b) <= 16, "Игроки наложились или оказались далеко друг от друга");
                record(Stage.RETURN, a, b);
                signal(a, "RETURN");
                signal(b, "RETURN");
            }
            case RETURN -> {
                if (a.level() != server.overworld() || b.level() != server.overworld()
                        || !a.onGround() || !b.onGround()) return;
                check(a.blockPosition().equals(FIRST) && b.blockPosition().equals(SECOND), "Перепутаны точки возврата");
                record(Stage.END, a, b);
                signal(a, "END");
                signal(b, "END");
            }
        }
    }
}
