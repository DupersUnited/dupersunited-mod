package wtf.dupers.dupersunited.features.screens.hud;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import wtf.dupers.dupersunited.MainClient;
import wtf.dupers.dupersunited.api.module.Category;
import wtf.dupers.dupersunited.api.module.Module;
import wtf.dupers.dupersunited.modules.render.HudModule;

public final class ModuleListHud extends HudElement {
    public ModuleListHud() {
        this(4, 93);
    }

    private ModuleListHud(int x, int y) {
        super("module_list", x, y);
    }

    @Override
    public void render(GuiGraphicsExtractor graphics) {
        HudModule hud = MainClient.MODULE_MANAGER.getModule(HudModule.class);
        if (hud == null || !hud.isEnabled()) {
            return;
        }

        int line = 0;
        for (Module module : MainClient.MODULE_MANAGER.modules()) {
            if (!hud.renderSetting.getValue() && module.getCategory().equals(Category.render)) {
                continue;
            }
            if (!hud.miscSetting.getValue() && module.getCategory().equals(Category.misc)) {
                continue;
            }
            if (!hud.glitchaSetting.getValue() && module.getCategory().equals(Category.glitcha)) {
                continue;
            }
            if (!module.isEnabled()) {
                continue;
            }

            Component name = Component.literal(module.getName()).withStyle(ChatFormatting.LIGHT_PURPLE);
            int textX = rightAligned ? BASE_W - MainClient.mc.font.width(name) : 0;
            graphics.text(MainClient.mc.font, name, textX, line * 12, 0xFFFFFFFF, true);
            line++;
        }
    }

    @Override
    public String preview() {
        return !MainClient.MODULE_MANAGER.isEnabled(HudModule.class)
            ? "§7Module List (disabled)"
            : "§dModule List";
    }

    @Override
    public HudElement at(int x, int y) {
        return new ModuleListHud(x, y);
    }
}
