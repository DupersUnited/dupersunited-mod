package wtf.dupers.dupersunited.features.screens.hud;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import wtf.dupers.dupersunited.MainClient;
import wtf.dupers.dupersunited.features.macrogui.MacroManager;
import wtf.dupers.dupersunited.modules.glitcha.MacroGuiSettingsModule;

import static wtf.dupers.dupersunited.MainClient.mc;

public final class MacroHud extends HudElement {
    public MacroHud() {
        this(4, 21);
    }

    private MacroHud(int x, int y) {
        super("macro", x, y);
    }

    @Override
    public void render(GuiGraphicsExtractor graphics) {
        MacroGuiSettingsModule settings = MainClient.MODULE_MANAGER.getModule(MacroGuiSettingsModule.class);
        boolean running = MacroManager.isRunning();
        if (!running && (settings == null || !settings.alwaysShowHudSetting.getValue())) {
            return;
        }

        Component title = Component.literal("Active GUI Macro").withStyle(ChatFormatting.LIGHT_PURPLE);
        Component status = running
            ? Component.literal("> ").withStyle(ChatFormatting.DARK_GRAY)
                .append(Component.literal(MacroManager.getRunningName()).withStyle(ChatFormatting.DARK_PURPLE))
            : Component.literal("> None").withStyle(ChatFormatting.DARK_GRAY);

        graphics.text(mc.font, title, textX(title), 0, 0xFFFFFFFF, true);
        graphics.text(mc.font, status, textX(status), 12, 0xFFFFFFFF, true);
    }

    @Override
    public String preview() {
        return MacroManager.isRunning()
            ? "§dActive Macro: §5" + MacroManager.getRunningName()
            : "§dActive GUI Macro";
    }

    @Override
    public HudElement at(int x, int y) {
        return new MacroHud(x, y);
    }

    private int textX(Component component) {
        return rightAligned ? BASE_W - mc.font.width(component) : 0;
    }
}
