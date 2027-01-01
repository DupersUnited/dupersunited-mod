package wtf.dupers.dupersunited.features.screens.hud;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import wtf.dupers.dupersunited.MainClient;
import wtf.dupers.dupersunited.api.module.Category;
import wtf.dupers.dupersunited.api.module.Module;
import wtf.dupers.dupersunited.features.glitchutils.SaveGuiManager;
import wtf.dupers.dupersunited.features.ServerInviteManager;
import wtf.dupers.dupersunited.features.macrogui.MacroManager;
import wtf.dupers.dupersunited.modules.glitcha.MacroGuiSettingsModule;
import wtf.dupers.dupersunited.modules.glitcha.TpsCounterModule;
import wtf.dupers.dupersunited.modules.render.HudModule;
import wtf.dupers.dupersunited.modules.render.PanicModule;
import wtf.dupers.dupersunited.modules.render.WatermarkModule;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;

import static wtf.dupers.dupersunited.MainClient.mc;
import static wtf.dupers.dupersunited.features.screens.TPSDisplay.*;

public final class HudOverlay {

    private HudOverlay() {}

    private static void drawScaled(GuiGraphicsExtractor graphics, HudElement el, Runnable draw) {
        int screenWidth = mc.getWindow().getGuiScaledWidth();
        int actualX = el.getScreenX(screenWidth);

        var pose = graphics.pose();
        pose.pushMatrix();
        pose.translate((float) actualX, (float) el.y);
        pose.scale(el.scale, el.scale);
        draw.run();
        pose.popMatrix();
    }

    public static void init() {
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("dupersunited", "overlay"), (graphics, deltaTracker) -> {
            if (mc.player == null || mc.gui.hud.isHidden() || PanicModule.isActive()) return;
            ServerInviteManager.render(graphics);

            for (HudElement el : HudElement.elements()) {
                drawScaled(graphics, el, () -> drawElement(graphics, el));
            }
        });
    }

    private static void drawElement(GuiGraphicsExtractor graphics, HudElement el) {
        switch (el.id) {
            case "Watermark" -> {
                WatermarkModule watermarkMod = MainClient.MODULE_MANAGER.getModule(WatermarkModule.class);
                if (watermarkMod == null || !watermarkMod.isEnabled()) return;
                String text = watermarkMod.watermarkText.getValue().replace("&", "§");
                graphics.text(mc.font, text, textX(el, mc.font.width(text)), 0, 0xFFFFFFFF, true);
            }
            case "Macro" -> {
                MacroGuiSettingsModule macroSettings = MainClient.MODULE_MANAGER.getModule(MacroGuiSettingsModule.class);
                boolean macroRunning = MacroManager.isRunning();
                if (!macroRunning && (macroSettings == null || !macroSettings.alwaysShowHudSetting.getValue())) return;
                Component l1 = Component.literal("Active GUI Macro").withStyle(ChatFormatting.LIGHT_PURPLE);
                Component l2 = macroRunning
                    ? Component.literal("> ").withStyle(ChatFormatting.DARK_GRAY)
                    .append(Component.literal(MacroManager.getRunningName()).withStyle(ChatFormatting.DARK_PURPLE))
                    : Component.literal("> None").withStyle(ChatFormatting.DARK_GRAY);

                graphics.text(mc.font, l1, textX(el, mc.font.width(l1)), 0, 0xFFFFFFFF, true);
                graphics.text(mc.font, l2, textX(el, mc.font.width(l2)), 12, 0xFFFFFFFF, true);
            }
            case "Saved GUI" -> {
                if (SaveGuiManager.savedScreen == null) return;
                Component line1 = Component.literal("Saved GUI").withStyle(ChatFormatting.LIGHT_PURPLE);
                Component line2 = Component.literal("> ").withStyle(ChatFormatting.DARK_GRAY)
                    .append(Component.literal(SaveGuiManager.guiName)
                        .withStyle(SaveGuiManager.deadGui ? ChatFormatting.RED : ChatFormatting.DARK_GREEN))
                    .append(SaveGuiManager.deadGui
                        ? Component.literal(" (clientside only)").withStyle(ChatFormatting.RED)
                        : Component.empty());

                graphics.text(mc.font, line1, textX(el, mc.font.width(line1)), 0, 0xFFFFFFFF, true);
                graphics.text(mc.font, line2, textX(el, mc.font.width(line2)), 12, 0xFFFFFFFF, true);
            }
            case "TPS Counter" -> {
                if (!MainClient.MODULE_MANAGER.isEnabled(TpsCounterModule.class) || lastPacketTime == -1) return;
                long timeSinceUpdate = System.currentTimeMillis() - lastPacketTime;
                double seconds = timeSinceUpdate / 1000.0;

                Component text = (seconds > 10.0)
                    ? Component.literal("TPS: ").withStyle(ChatFormatting.LIGHT_PURPLE)
                    .append(Component.literal("FROZEN").withStyle(ChatFormatting.RED, ChatFormatting.BOLD))
                    .append(Component.literal(" (").withStyle(ChatFormatting.GRAY))
                    .append(Component.literal(String.format("%.1fs", seconds)).withStyle(ChatFormatting.WHITE))
                    .append(Component.literal(")").withStyle(ChatFormatting.GRAY))
                    : Component.literal("TPS: ").withStyle(ChatFormatting.LIGHT_PURPLE)
                    .append(Component.literal(String.format("%.1f", tps)).withStyle(getTpsColorCode(tps)));

                graphics.text(mc.font, text, textX(el, mc.font.width(text)), 0, 0xFFFFFFFF, true);
            }
            case "Ping" -> {
                String text = pingText();
                graphics.text(mc.font, text, textX(el, mc.font.width(text)), 0, 0xFFFFFFFF, true);
            }
            case "HUD" -> {
                HudModule hudModule = MainClient.MODULE_MANAGER.getModule(HudModule.class);
                if (hudModule == null || !hudModule.isEnabled()) return;
                int i = 0;
                for (Module module : MainClient.MODULE_MANAGER.modules()) {
                    if (!hudModule.renderSetting.getValue() && module.getCategory().equals(Category.render)) continue;
                    if (!hudModule.miscSetting.getValue() && module.getCategory().equals(Category.misc)) continue;
                    if (!hudModule.glitchaSetting.getValue() && module.getCategory().equals(Category.glitcha)) continue;
                    if (!module.isEnabled()) continue;

                    Component name = Component.literal(module.getName()).withStyle(ChatFormatting.LIGHT_PURPLE);
                    graphics.text(mc.font, name, textX(el, mc.font.width(name)), i * 12, 0xFFFFFFFF, true);
                    i++;
                }
            }
        }
    }

    private static int textX(HudElement el, int textWidth) {
        return el.rightAligned ? HudElement.BASE_W - textWidth : 0;
    }

    static String pingText() {
        var connection = mc.getConnection();
        var info = connection == null || mc.player == null ? null : connection.getPlayerInfo(mc.player.getUUID());
        return ChatFormatting.LIGHT_PURPLE + "Ping: " + (info == null ? "--" : info.getLatency() + " ms");
    }
}
