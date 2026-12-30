package swai.backrooms;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.Optional;
import java.util.Set;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.RespawnAnchorBlock;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/** Отладочный путь для оператора. Не задаёт правила выхода и возрождения в выживании. */
final class Travel {
    private static final String RETURN_POS = Backrooms.ID + ":return_pos_v1";
    private static final String MESSAGE = "commands." + Backrooms.ID + ".";
    private static final BlockPos ENTRY = new BlockPos(24, LevelZeroGenerator.WALK_Y, 24);

    // В обоих измерениях точки возрождения отключены. Иначе ваниль взрывает блок.
    static void preventSpawnExplosion(PlayerInteractEvent.RightClickBlock event) {
        var level = event.getLevel();
        if (!Backrooms.isBackrooms(level)) return;
        var block = level.getBlockState(event.getPos()).getBlock();
        if (block instanceof BedBlock || block instanceof RespawnAnchorBlock) {
            event.setUseBlock(TriState.FALSE);
            if (level.isClientSide() && !event.getEntity().isSecondaryUseActive()) {
                event.getEntity().displayClientMessage(Component.translatable(MESSAGE + "no_respawn"), true);
            }
        }
    }

    static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("swai")
                .requires(source -> source.hasPermission(2))
                .then(Commands.literal("enter").executes(ctx -> travel(ctx.getSource(), true)))
                .then(Commands.literal("return").executes(ctx -> travel(ctx.getSource(), false))));
    }

    private static int travel(CommandSourceStack source, boolean entering) throws CommandSyntaxException {
        var player = source.getPlayerOrException();
        if (entering ? player.level().dimension() != Level.OVERWORLD : !Backrooms.isBackrooms(player.level())) {
            return fail(source, entering ? "overworld_only" : "backrooms_only");
        }
        var target = source.getServer().getLevel(entering ? Backrooms.LEVEL_ZERO : Level.OVERWORLD);
        if (target == null) return fail(source, "missing_dimension");

        var data = player.getPersistentData();
        var origin = player.blockPosition();
        // За пределами высоты мира упаковка BlockPos в long может изменить Y.
        boolean saveOrigin = entering && player.serverLevel().isInWorldBounds(origin);
        Optional<BlockPos> landing = Optional.empty();
        if (entering) {
            landing = BlockPos.findClosestMatch(ENTRY, 22, 0, pos -> openRoom(target, pos, player));
        } else if (data.contains(RETURN_POS, Tag.TAG_LONG)) {
            var saved = BlockPos.of(data.getLong(RETURN_POS));
            landing = BlockPos.findClosestMatch(saved, 4, 3, pos -> safe(target, pos, player));
        }
        boolean fallback = !entering && landing.isEmpty();
        if (fallback) {
            landing = BlockPos.findClosestMatch(target.getSharedSpawnPos(), 10, 6, pos -> safe(target, pos, player));
        }
        if (landing.isEmpty()) return fail(source, "no_space");

        if (!move(player, target, landing.get(), player.getYRot(), player.getXRot())) return fail(source, "cancelled");
        if (saveOrigin) data.putLong(RETURN_POS, origin.asLong());
        else data.remove(RETURN_POS);

        String result = entering ? "entered" : fallback ? "spawn" : "returned";
        source.sendSuccess(() -> Component.translatable(MESSAGE + result), false);
        return 1;
    }

    static boolean move(ServerPlayer player, ServerLevel target, BlockPos feet, float yaw, float pitch) {
        var pos = feet.getBottomCenter();
        // NeoForge позволяет отменить смену измерения внутри teleportTo.
        if (!player.teleportTo(target, pos.x, pos.y, pos.z, Set.of(), yaw, pitch)
                || player.serverLevel() != target) return false;
        player.setDeltaMovement(Vec3.ZERO);
        player.resetFallDistance();
        return true;
    }

    static boolean openRoom(ServerLevel level, BlockPos pos, ServerPlayer player) {
        if (!safe(level, pos, player)) return false;
        for (var direction : Direction.Plane.HORIZONTAL) {
            if (!safe(level, pos.relative(direction), player)) return false;
        }
        return true;
    }

    private static boolean safe(ServerLevel level, BlockPos feet, ServerPlayer player) {
        var floor = feet.below();
        var bounds = player.getDimensions(Pose.STANDING).makeBoundingBox(feet.getBottomCenter());
        if (!level.isInWorldBounds(floor) || bounds.maxY > level.getMaxBuildHeight()
                || !level.getWorldBorder().isWithinBounds(bounds)) return false;

        var ground = level.getBlockState(floor);
        return ground.isFaceSturdy(level, floor, Direction.UP)
                && ground.getFluidState().isEmpty() && !player.getType().isBlockDangerous(ground)
                && level.isEmptyBlock(feet) && level.isEmptyBlock(feet.above())
                && level.noCollision(bounds) && !level.containsAnyLiquid(bounds)
                && freeOfPlayers(level, bounds);
    }

    // Сразу после перехода игрок уже в списке уровня, но чанк ещё может быть
    // недоступен поиску сущностей по области. Наблюдатели места не занимают.
    static boolean freeOfPlayers(ServerLevel level, AABB bounds) {
        for (var other : level.players()) {
            if (!other.isSpectator() && other.getBoundingBox().intersects(bounds)) return false;
        }
        return true;
    }

    private static int fail(CommandSourceStack source, String key) {
        source.sendFailure(Component.translatable(MESSAGE + key));
        return 0;
    }
}
