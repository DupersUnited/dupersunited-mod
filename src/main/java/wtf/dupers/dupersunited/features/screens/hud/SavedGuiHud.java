package wtf.dupers.dupersunited.features.screens.hud;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import wtf.dupers.dupersunited.MainClient;
import wtf.dupers.dupersunited.features.glitchutils.SaveGuiManager;

public final class SavedGuiHud extends HudElement {
    public SavedGuiHud() {
        this(4, 69);
    }

    private SavedGuiHud(int x, int y) {
        super("saved_gui", x, y);
    }

    @Override
    public void render(GuiGraphicsExtractor graphics) {
        if (SaveGuiManager.savedScreen == null) {
            return;
        }

        Component title = Component.literal("Saved GUI").withStyle(ChatFormatting.LIGHT_PURPLE);
        Component status = Component.literal("> ").withStyle(ChatFormatting.DARK_GRAY)
            .append(Component.literal(SaveGuiManager.guiName)
                .withStyle(SaveGuiManager.deadGui ? ChatFormatting.RED : ChatFormatting.DARK_GREEN))
            .append(SaveGuiManager.deadGui
                ? Component.literal(" (clientside only)").withStyle(ChatFormatting.RED)
                : Component.empty());

        graphics.text(MainClient.mc.font, title, textX(title), 0, 0xFFFFFFFF, true);
        graphics.text(MainClient.mc.font, status, textX(status), 12, 0xFFFFFFFF, true);
    }

    @Override
    public String preview() {
        return SaveGuiManager.savedScreen == null
            ? "§dSaved GUI"
            : "§dSaved: " + (SaveGuiManager.deadGui ? "§c" : "§3") + SaveGuiManager.guiName;
    }

    @Override
    public HudElement at(int x, int y) {
        return new SavedGuiHud(x, y);
    }

    private int textX(Component component) {
        return rightAligned ? BASE_W - MainClient.mc.font.width(component) : 0;
    }
}
