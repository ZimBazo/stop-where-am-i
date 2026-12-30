package swai.backrooms;

import com.mojang.logging.LogUtils;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

/** Маршрут по загруженному офису. На прямых идём без остановки до поворота или точки съёмки. */
final class VentApproach {
    private static final List<Direction> ORDER = List.of(
            Direction.SOUTH, Direction.WEST, Direction.NORTH, Direction.EAST);
    private final List<BlockPos> path;
    private final boolean detour;
    private int step;

    VentApproach(Minecraft mc, BlockPos start, BlockPos hatch) {
        detour = hatch.getX() != start.getX();
        path = shortest(mc.level, start, hatch.above());
        LogUtils.getLogger().info("SWAI SMOKE approach {} steps {}", path.size() - 1, path);
        if (path.size() != 17) throw new IllegalStateException("SWAI SMOKE FAIL Изменилась длина пути");
        VentSurvey.check(mc, hatch, path);
        mc.player.setYRot(0);
        mc.player.setXRot(12);
    }

    // При равной длине выбираем южный обход со схемы vent-positions.png.
    private static List<BlockPos> shortest(ClientLevel level, BlockPos start, BlockPos goal) {
        var queue = new ArrayDeque<BlockPos>();
        var previous = new HashMap<BlockPos, BlockPos>();
        queue.add(start);
        previous.put(start, start);
        while (!queue.isEmpty()) {
            var pos = queue.remove();
            if (pos.equals(goal)) {
                var path = new ArrayList<BlockPos>();
                for (; !pos.equals(start); pos = previous.get(pos)) path.addFirst(pos);
                path.addFirst(start);
                return path;
            }
            for (var direction : ORDER) {
                var next = pos.relative(direction);
                if (start.distManhattan(next) > 16 || previous.containsKey(next)
                        || !level.isEmptyBlock(next) || !level.isEmptyBlock(next.above())
                        || !level.getBlockState(next.below()).isFaceSturdy(level, next.below(), Direction.UP)) continue;
                previous.put(next, pos);
                queue.add(next);
            }
        }
        throw new IllegalStateException("SWAI SMOKE FAIL Нет пути к решётке за 16 шагов");
    }

    /** Возвращает номер остановки для снимка или осмотра, пока идём — минус один. */
    int walk(Minecraft mc) {
        var player = mc.player;
        var next = path.get(step + 1);
        var delta = next.subtract(path.get(step));
        var direction = Direction.fromDelta(delta.getX(), 0, delta.getZ());
        player.setYRot(direction.toYRot());
        player.setXRot(12);
        var feet = player.blockPosition();
        if (!feet.equals(path.get(step)) && !feet.equals(next))
            throw new IllegalStateException("SWAI SMOKE FAIL Сошли с маршрута в " + feet);

        // С двух блоков можно навести прицел на решётку и нажать ПКМ.
        boolean inspect = step + 1 == 14;
        boolean photo = detour && (step + 1 == 8 || step + 1 == 13);
        boolean turn = !next.relative(direction).equals(path.get(step + 2));
        boolean stop = inspect || photo || turn;
        double remaining = next.getBottomCenter().subtract(player.position()).dot(Vec3.atLowerCornerOf(delta));
        boolean forward = !stop || remaining > 0.35;
        mc.options.keyUp.setDown(forward);
        if (!feet.equals(next) || stop && (forward || player.getDeltaMovement().horizontalDistanceSqr() > 1.0e-6))
            return -1;
        step++;
        if (photo) {
            // До блока дошли пешком. Выровнять вид с его центра для сравнения с лучами.
            var center = next.getBottomCenter();
            player.connection.sendCommand("tp @s " + center.x + " " + center.y + " " + center.z + " 90 12");
        }
        return inspect || photo ? step : -1;
    }
}
