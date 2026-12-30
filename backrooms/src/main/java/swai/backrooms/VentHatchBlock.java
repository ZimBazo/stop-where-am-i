package swai.backrooms;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import swai.Lobby;
import swai.VentPlan;

import static swai.backrooms.LevelZeroGenerator.DUCT_Y;
import static swai.backrooms.LevelZeroGenerator.WALK_Y;

/** Даже открытый люк держит игрока. Спуск требует отдельного действия. */
final class VentHatchBlock extends Block {
    static final BooleanProperty OPEN = BlockStateProperties.OPEN;
    private static final MapCodec<VentHatchBlock> CODEC = simpleCodec(VentHatchBlock::new);

    VentHatchBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(OPEN, false));
    }

    @Override
    protected MapCodec<VentHatchBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(OPEN);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (level instanceof ServerLevel server && player instanceof ServerPlayer visitor) {
            boolean open = state.getValue(OPEN);
            if (open && visitor.isShiftKeyDown()) {
                if (!visitor.getMainHandItem().isEmpty() || !visitor.getOffhandItem().isEmpty()
                        || !descend(server, pos, visitor)) {
                    message(visitor, "blocked");
                    return InteractionResult.CONSUME;
                }
            }
            server.setBlockAndUpdate(pos, state.cycle(OPEN));
            server.playSound(null, pos, open ? SoundEvents.IRON_TRAPDOOR_CLOSE : SoundEvents.IRON_TRAPDOOR_OPEN,
                    SoundSource.BLOCKS, 0.65F, 0.9F);
            if (!open) message(visitor, "inspect");
        }
        return InteractionResult.sidedSuccess(level.isClientSide());
    }

    private static void message(ServerPlayer player, String key) {
        player.displayClientMessage(Component.translatable("vent." + Backrooms.ID + "." + key), true);
    }

    // Восстанавливаем мировые координаты по сиду, не доверяя поставленному вручную блоку.
    private static VentPlan plan(ServerLevel level, BlockPos pos) {
        int rx = Math.floorDiv(pos.getX(), Lobby.SIZE), rz = Math.floorDiv(pos.getZ(), Lobby.SIZE);
        var vent = VentPlan.choose(level.getSeed(), rx, rz, Lobby.region(level.getSeed(), rx, rz));
        return new VentPlan(rx * Lobby.SIZE + vent.x(), rz * Lobby.SIZE + vent.z(),
                vent.dx(), vent.dz(), vent.length());
    }

    private static boolean descend(ServerLevel level, BlockPos hatch, ServerPlayer player) {
        if (level.dimension() != Backrooms.LEVEL_ZERO || hatch.getY() != WALK_Y - 1 || player.isPassenger()) return false;
        var vent = plan(level, hatch);
        if (vent.x() != hatch.getX() || vent.z() != hatch.getZ()) return false;
        var start = new BlockPos(vent.x(), DUCT_Y, vent.z());
        var direction = Direction.fromDelta(vent.dx(), 0, vent.dz());
        var bounds = player.getDimensions(Pose.SWIMMING).makeBoundingBox(start.getBottomCenter());
        if (!level.getEntitiesOfClass(ServerPlayer.class, bounds).isEmpty() || !level.noCollision(bounds)) return false;
        // На стыке со старыми чанками вторая половина лаза может отсутствовать.
        for (int i = 0; i <= vent.length(); i++) {
            var pos = start.relative(direction, i);
            var floor = i == vent.length() ? LobbyBlocks.RED_CARPET : LobbyBlocks.DUCT;
            if (!level.getWorldBorder().isWithinBounds(pos) || !level.isEmptyBlock(pos)
                    || !level.getBlockState(pos.below()).is(floor.get())) return false;
        }
        if (!Travel.move(player, level, start, direction.toYRot(), 0)) return false;
        player.setPose(Pose.SWIMMING);
        return true;
    }

    static void checkExit(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.isSpectator() || !player.isAlive()
                || player.level().dimension() != Backrooms.LEVEL_ZERO || player.getBlockY() != DUCT_Y) return;
        var level = player.serverLevel();
        var feet = player.blockPosition();
        if (!level.getBlockState(feet.below()).is(LobbyBlocks.RED_CARPET.get()) || player.tickCount % 5 != 0) return;
        var vent = plan(level, feet);
        if (feet.getX() != vent.x() + vent.dx() * vent.length()
                || feet.getZ() != vent.z() + vent.dz() * vent.length()) return;

        var target = level.getServer().getLevel(Backrooms.RED_ROOMS);
        if (target != null) {
            var above = new BlockPos(vent.x(), WALK_Y, vent.z());
            var landing = BlockPos.findClosestMatch(above, 22, 0, pos -> Travel.openRoom(target, pos, player));
            if (landing.isPresent() && Travel.move(player, target, landing.get(), player.getYRot(), 0)) {
                message(player, "red");
                return;
            }
        }
        if (player.tickCount % 40 == 0) message(player, "no_exit");
    }
}
