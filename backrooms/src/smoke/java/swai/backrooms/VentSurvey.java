package swai.backrooms;

import com.mojang.logging.LogUtils;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

/** На сиде 1847 измеряем прямую видимость без учёта поворота камеры. */
final class VentSurvey {
    private static final Logger LOG = LogUtils.getLogger();

    static void check(Minecraft mc, BlockPos hatch, List<BlockPos> path) {
        expect(mc, hatch, LobbyBlocks.VENT_HATCH.get());
        if (mc.level.getBlockState(hatch).getValue(VentHatchBlock.OPEN))
            throw new IllegalStateException("SWAI SMOKE FAIL Люк открыт до замера");
        checkDuct(mc, hatch.below(3));

        boolean detour = hatch.equals(new BlockPos(14, 63, 24));
        var top = hatch.above().getBottomCenter();
        double height = mc.player.getEyeHeight(Pose.STANDING);
        for (int step = 0; step < path.size(); step++) {
            var eye = path.get(step).getBottomCenter().add(0, height, 0);
            boolean center = visible(mc, hatch, eye, top);
            int count = 0;
            for (int z = 0; z < 16; z++) {
                for (int x = 0; x < 16; x++) {
                    var point = top.add((x - 7.5) / 16, 0, (z - 7.5) / 16);
                    if (visible(mc, hatch, eye, point)) count++;
                }
            }
            LOG.info("SWAI SMOKE sight step {} eye {} visible {}/256 center {}", step, eye, count, center);
            // Угол решётки мелькает в проёме и скрывается до последнего поворота.
            boolean full = !detour || step >= 13;
            int expected = full ? 256 : step == 8 ? 6 : 0;
            if (center != full || count != expected)
                throw new IllegalStateException("SWAI SMOKE FAIL Видимость люка на шаге " + step);
        }
    }

    // При касании угла стены луч не проходит по обе стороны от точки.
    private static boolean visible(Minecraft mc, BlockPos hatch, Vec3 eye, Vec3 point) {
        if (!hits(mc, hatch, eye, point)) return false;
        double d = 0.0001;
        return hits(mc, hatch, eye, point.add(d, 0, 0)) && hits(mc, hatch, eye, point.add(-d, 0, 0))
                && hits(mc, hatch, eye, point.add(0, 0, d)) && hits(mc, hatch, eye, point.add(0, 0, -d));
    }

    private static boolean hits(Minecraft mc, BlockPos hatch, Vec3 eye, Vec3 point) {
        var hit = mc.level.clip(new ClipContext(eye, eye.lerp(point, 1.0001),
                ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, mc.player));
        return hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(hatch)
                && hit.getDirection() == Direction.UP;
    }

    private static void checkDuct(Minecraft mc, BlockPos start) {
        var metal = LobbyBlocks.DUCT.get();
        for (int north = -1; north <= 8; north++) {
            for (int side = -1; side <= 1; side++) {
                var pos = start.offset(side, 0, -north);
                boolean passage = side == 0 && north >= 0 && north <= 7;
                var lining = north >= 6 ? LobbyBlocks.RED_WALLPAPER.get() : metal;
                expect(mc, pos.below(2), Blocks.BEDROCK);
                expect(mc, pos.below(), passage && north == 7 ? LobbyBlocks.RED_CARPET.get() : metal);
                expect(mc, pos, passage ? Blocks.AIR : lining);
                expect(mc, pos.above(), passage && (north == 0 || north == 7) ? LobbyBlocks.RED_LIGHT.get() : metal);
                expect(mc, pos.above(2), Blocks.BEDROCK);
            }
        }
        LOG.info("SWAI SMOKE duct checked {} to {} with shell and foundation", start, start.north(7));
    }

    private static void expect(Minecraft mc, BlockPos pos, Block expected) {
        var state = mc.level.getBlockState(pos);
        if (!state.is(expected))
            throw new IllegalStateException("SWAI SMOKE FAIL В " + pos + " найден " + state + " вместо " + expected);
    }
}
