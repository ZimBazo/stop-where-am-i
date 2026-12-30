package swai.backrooms;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.registries.DeferredRegister;

@Mod(Backrooms.ID)
public final class Backrooms {
    public static final String ID = "swai_backrooms";
    public static final ResourceKey<Level> LEVEL_ZERO = ResourceKey.create(
            Registries.DIMENSION, ResourceLocation.fromNamespaceAndPath(ID, "level_0"));
    public static final ResourceKey<Level> RED_ROOMS = ResourceKey.create(
            Registries.DIMENSION, ResourceLocation.fromNamespaceAndPath(ID, "level_0_1"));

    static boolean isBackrooms(Level level) {
        return level.dimension() == LEVEL_ZERO || level.dimension() == RED_ROOMS;
    }

    public Backrooms(IEventBus bus) {
        LobbyBlocks.register(bus);
        LobbySounds.register(bus);
        DeferredRegister<MapCodec<? extends ChunkGenerator>> generators =
                DeferredRegister.create(Registries.CHUNK_GENERATOR, ID);
        generators.register("level_0", () -> LevelZeroGenerator.CODEC);
        generators.register(bus);
        NeoForge.EVENT_BUS.addListener(Travel::register);
        NeoForge.EVENT_BUS.addListener(Travel::preventSpawnExplosion);
        NeoForge.EVENT_BUS.addListener(VentHatchBlock::checkExit);
    }
}
