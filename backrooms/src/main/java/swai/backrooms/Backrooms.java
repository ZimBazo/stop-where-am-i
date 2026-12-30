package swai.backrooms;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;

@Mod(Backrooms.ID)
public final class Backrooms {
    public static final String ID = "swai_backrooms";
    public static final ResourceKey<Level> LEVEL_ZERO = ResourceKey.create(
            Registries.DIMENSION, ResourceLocation.fromNamespaceAndPath(ID, "level_0"));

    public Backrooms(IEventBus bus) {
        LobbyBlocks.register(bus);
    }
}
