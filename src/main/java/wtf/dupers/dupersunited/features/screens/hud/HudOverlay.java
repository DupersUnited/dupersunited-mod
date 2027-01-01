package wtf.dupers.dupersunited.features.screens.hud;

import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.ChatFormatting;
import net.minecraft.resources.Identifier;
import wtf.dupers.dupersunited.features.ServerInviteManager;
import wtf.dupers.dupersunited.modules.render.PanicModule;

import static wtf.dupers.dupersunited.MainClient.mc;

public final class HudOverlay {
    private HudOverlay() {
    }

    public static void init() {
        HudElementRegistry.addLast(
            Identifier.fromNamespaceAndPath("dupersunited", "overlay"),
            (graphics, deltaTracker) -> {
                if (mc.player == null || mc.gui.hud.isHidden() || PanicModule.isActive()) {
                    return;
                }
                ServerInviteManager.render(graphics);

                for (HudElement element : HudManager.elements()) {
                    HudManager.render(graphics, element);
                }
            }
        );
    }

    static String pingText() {
        var connection = mc.getConnection();
        var info = connection == null || mc.player == null ? null : connection.getPlayerInfo(mc.player.getUUID());
        String latency = info == null ? "--" : info.getLatency() + " ms";
        return ChatFormatting.LIGHT_PURPLE + "Ping: " + latency;
    }
}
