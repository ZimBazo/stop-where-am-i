package swai.backrooms;

import java.util.function.Supplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.sounds.SoundEvent;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;

final class LobbySounds {
    private static final DeferredRegister<SoundEvent> SOUNDS =
            DeferredRegister.create(Registries.SOUND_EVENT, Backrooms.ID);
    static final Supplier<SoundEvent> LAMP_HUM = SOUNDS.register("lamp_hum", SoundEvent::createVariableRangeEvent);

    static void register(IEventBus bus) {
        SOUNDS.register(bus);
    }
}
