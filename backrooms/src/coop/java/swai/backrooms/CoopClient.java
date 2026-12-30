package swai.backrooms;

import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientChatReceivedEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.slf4j.Logger;

/** Обоими клиентами управляет сценарий локального сервера. Подключение через Quick Play. */
@EventBusSubscriber(modid = Backrooms.ID, value = Dist.CLIENT)
public final class CoopClient {
    private static final boolean ENABLED = Boolean.getBoolean("swai.coop");
    private static final Logger LOG = LogUtils.getLogger();
    private static final BlockPos HATCH = new BlockPos(26, 63, 40);
    private enum Action { WAIT, ENTER, DESCEND, SNEAK, CRAWL, RETURN, END }
    private static Action action = Action.WAIT;
    private static int ticks;
    private static BlockPos origin;

    @SubscribeEvent
    public static void message(ClientChatReceivedEvent.System event) {
        if (!ENABLED) return;
        var message = event.getMessage();
        if (event.isOverlay() && message.getContents() instanceof TranslatableContents text
                && text.getKey().equals("vent." + Backrooms.ID + ".blocked")) {
            LOG.info("SWAI COOP CLIENT blocked {}", text.getKey());
            Minecraft.getInstance().player.connection.sendCommand("swai_coop_blocked");
            return;
        }
        action = switch (message.getString()) {
            case "SWAI COOP ENTER" -> Action.ENTER;
            case "SWAI COOP DESCEND" -> Action.DESCEND;
            case "SWAI COOP RETRY" -> Action.SNEAK;
            case "SWAI COOP CRAWL" -> Action.CRAWL;
            case "SWAI COOP RETURN" -> Action.RETURN;
            case "SWAI COOP END" -> Action.END;
            default -> action;
        };
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        if (!ENABLED) return;
        var mc = Minecraft.getInstance();
        if (++ticks == 1) {
            mc.options.pauseOnLostFocus = false;
            mc.options.tutorialStep = TutorialSteps.NONE;
            mc.options.framerateLimit().set(30);
            mc.options.renderDistance().set(4);
            mc.options.getSoundSourceOptionInstance(SoundSource.MASTER).set(0.0);
        }
        if (ticks > 3600 || mc.screen instanceof DisconnectedScreen)
            throw new IllegalStateException("SWAI COOP CLIENT FAIL " + action + " " + mc.screen);
        if (mc.screen instanceof AccessibilityOnboardingScreen onboarding) onboarding.onClose();
        var player = mc.player;
        if (player == null || mc.level == null || mc.gameMode == null) return;
        boolean crawl = action == Action.CRAWL && mc.level.dimension() == Backrooms.LEVEL_ZERO;
        mc.options.keyUp.setDown(crawl && player.getBlockY() == 60);
        if (mc.screen != null || mc.getOverlay() != null) return;
        switch (action) {
            case ENTER, RETURN -> {
                if (mc.level.dimension() != (action == Action.ENTER ? Level.OVERWORLD : Backrooms.RED_ROOMS)) return;
                if (action == Action.ENTER) origin = player.blockPosition().immutable();
                LOG.info("SWAI COOP CLIENT {} {}", action, player.blockPosition());
                player.connection.sendCommand(action == Action.ENTER ? "swai enter" : "swai return");
                action = Action.WAIT;
            }
            case DESCEND, SNEAK -> {
                if (mc.level.dimension() != Backrooms.LEVEL_ZERO || !player.onGround()
                        || !player.blockPosition().equals(HATCH.north(2).above())) return;
                var hatch = mc.level.getBlockState(HATCH);
                if (!hatch.is(LobbyBlocks.VENT_HATCH.get())) return;
                boolean sneak = action == Action.SNEAK;
                if (hatch.getValue(VentHatchBlock.OPEN) != sneak) return;
                mc.options.keyShift.setDown(sneak);
                // Ждём, пока игрок отправит серверу изменение состояния приседа.
                if (player.isShiftKeyDown() != sneak) return;
                player.setYRot(0);
                player.setXRot(38);
                var hit = player.pick(4.5, 1, false);
                if (!(hit instanceof BlockHitResult block) || !block.getBlockPos().equals(HATCH)
                        || !mc.gameMode.useItemOn(player, InteractionHand.MAIN_HAND, block).consumesAction())
                    throw new IllegalStateException("SWAI COOP CLIENT FAIL " + action + " " + hit.getLocation());
                LOG.info("SWAI COOP CLIENT {} {}", action, player.position());
                mc.options.keyShift.setDown(false);
                action = sneak ? Action.WAIT : Action.SNEAK;
            }
            case CRAWL -> {
                if (crawl) {
                    player.setYRot(180);
                    player.setXRot(0);
                } else if (mc.level.dimension() == Backrooms.RED_ROOMS) {
                    LOG.info("SWAI COOP CLIENT red {}", player.blockPosition());
                    action = Action.WAIT;
                }
            }
            case END -> {
                if (mc.level.dimension() != Level.OVERWORLD) return;
                if (!player.blockPosition().equals(origin))
                    throw new IllegalStateException("SWAI COOP CLIENT FAIL " + player.blockPosition() + " вместо " + origin);
                LOG.info("SWAI COOP CLIENT PASS {} {}", player.getName().getString(), player.blockPosition());
                action = Action.WAIT;
                mc.stop();
            }
            case WAIT -> {}
        }
    }
}
