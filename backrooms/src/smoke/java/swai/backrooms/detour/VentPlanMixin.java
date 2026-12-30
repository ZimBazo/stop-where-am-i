package swai.backrooms.detour;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import swai.VentPlan;

/** Только для нового мира -Psmoke=detour. Генератор и обе проверки прохода получают один план. */
@Mixin(value = VentPlan.class, remap = false)
abstract class VentPlanMixin {
    @Inject(method = "choose", at = @At("RETURN"), cancellable = true)
    private static void moveHatch(long seed, int rx, int rz, char[][] cells, CallbackInfoReturnable<VentPlan> result) {
        if (seed != 1847L || rx != 0 || rz != 0 || !"detour".equals(System.getProperty("swai.approach"))) return;
        var vent = result.getReturnValue();
        result.setReturnValue(new VentPlan(14, 24, vent.dx(), vent.dz(), vent.length()));
    }
}
