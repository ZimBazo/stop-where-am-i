package swai.backrooms;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/** Ближайший гудящий светильник и, на время перехода, затихающий предыдущий. */
@EventBusSubscriber(modid = Backrooms.ID, value = Dist.CLIENT)
final class LampHum extends AbstractTickableSoundInstance {
    private static final int RANGE = 9;
    private static final int FADE_TICKS = 10;
    private static final List<LampHum> ACTIVE = new ArrayList<>(2);
    private static int scanDelay;

    private final BlockPos lamp;
    private final boolean redRooms;
    private boolean selected = true;
    private int fade = 1;

    private LampHum(BlockPos lamp, boolean redRooms) {
        super(LobbySounds.LAMP_HUM.get(), SoundSource.AMBIENT, SoundInstance.createUnseededRandom());
        this.lamp = lamp;
        this.redRooms = redRooms;
        x = lamp.getX() + 0.5;
        y = lamp.getY() + 0.5;
        z = lamp.getZ() + 0.5;
        looping = true;
        pitch = 0.99F + Math.floorMod(lamp.hashCode(), 21) * 0.001F;
        volume = gain() / FADE_TICKS;
    }

    private float gain() {
        return redRooms ? 0.28F : 0.18F;
    }

    @Override
    public void tick() {
        fade = Mth.clamp(fade + (selected ? 1 : -1), 0, FADE_TICKS);
        volume = gain() * fade / FADE_TICKS;
        if (fade == 0) stop();
    }

    @SubscribeEvent
    public static void update(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        var sounds = mc.getSoundManager();
        ACTIVE.removeIf(hum -> hum.isStopped() || !sounds.isActive(hum));
        if (mc.level == null || !Backrooms.isBackrooms(mc.level)
                || mc.options.getSoundSourceVolume(SoundSource.MASTER) == 0
                || mc.options.getSoundSourceVolume(SoundSource.AMBIENT) == 0) {
            ACTIVE.forEach(hum -> hum.selected = false);
            scanDelay = 0;
            return;
        }
        if (mc.isPaused() || --scanDelay > 0) return;
        scanDelay = 5;
        var camera = mc.gameRenderer.getMainCamera();
        if (!camera.isInitialized()) return;
        var lamp = nearest(mc.level, camera.getPosition());
        boolean red = mc.level.dimension() == Backrooms.RED_ROOMS;
        boolean playing = false;
        for (var hum : ACTIVE) {
            hum.selected = hum.redRooms == red && hum.lamp.equals(lamp);
            playing |= hum.selected;
        }
        if (lamp != null && !playing && ACTIVE.size() < 2) {
            var hum = new LampHum(lamp, red);
            sounds.play(hum);
            if (sounds.isActive(hum)) ACTIVE.add(hum);
        }
    }

    private static BlockPos nearest(ClientLevel level, Vec3 listener) {
        // Проверяем два слоя подвесного потолка в уже загруженном мире клиента.
        var center = BlockPos.containing(listener);
        var pos = new BlockPos.MutableBlockPos();
        BlockPos nearest = null;
        double best = RANGE * RANGE;
        for (int y = 67; y <= 68; y++) {
            if (Math.abs(y + 0.5 - listener.y) >= RANGE) continue;
            for (int z = center.getZ() - RANGE; z <= center.getZ() + RANGE; z++) {
                for (int x = center.getX() - RANGE; x <= center.getX() + RANGE; x++) {
                    double distance = listener.distanceToSqr(x + 0.5, y + 0.5, z + 0.5);
                    if (distance >= best) continue;
                    var state = level.getBlockState(pos.set(x, y, z));
                    if (state.is(LobbyBlocks.FLUORESCENT_LIGHT.get()) || state.is(LobbyBlocks.RED_LIGHT.get())) {
                        best = distance;
                        nearest = pos.immutable();
                    }
                }
            }
        }
        return nearest;
    }

    static int activeCount() {
        return ACTIVE.size();
    }
}
