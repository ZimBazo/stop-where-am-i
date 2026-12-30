package swai.backrooms;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

@EventBusSubscriber(modid = Backrooms.ID, value = Dist.CLIENT)
final class RoomDust {
    @SubscribeEvent
    public static void drift(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        var level = mc.level;
        if (level == null || level.dimension() != Backrooms.RED_ROOMS || mc.isPaused()) return;
        var camera = mc.gameRenderer.getMainCamera();
        if (!camera.isInitialized()) return;
        var random = level.random;
        var center = camera.getPosition();
        for (int i = 0; i < 2; i++) {
            double x = center.x + random.nextDouble() * 12 - 6;
            double z = center.z + random.nextDouble() * 12 - 6;
            double y = center.y + random.nextDouble() * 3 - 1;
            if (level.isEmptyBlock(BlockPos.containing(x, y, z))) {
                level.addParticle(ParticleTypes.WHITE_ASH, x, y, z, 0, 0, 0);
            }
        }
    }
}
