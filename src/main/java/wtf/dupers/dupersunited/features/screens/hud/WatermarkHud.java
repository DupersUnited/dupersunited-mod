package wtf.dupers.dupersunited.features.screens.hud;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import wtf.dupers.dupersunited.MainClient;
import wtf.dupers.dupersunited.modules.render.WatermarkModule;

import static wtf.dupers.dupersunited.MainClient.mc;

public final class WatermarkHud extends HudElement {
    public WatermarkHud() {
        this(4, 4);
    }

    private WatermarkHud(int x, int y) {
        super("watermark", x, y);
    }

    @Override
    public void render(GuiGraphicsExtractor graphics) {
        WatermarkModule module = MainClient.MODULE_MANAGER.getModule(WatermarkModule.class);
        if (module == null || !module.isEnabled()) {
            return;
        }

        String text = module.watermarkText.getValue().replace('&', '§');
        int textX = rightAligned ? BASE_W - mc.font.width(text) : 0;
        graphics.text(mc.font, text, textX, 0, 0xFFFFFFFF, true);
    }

    @Override
    public String preview() {
        WatermarkModule module = MainClient.MODULE_MANAGER.getModule(WatermarkModule.class);
        return module != null && module.isEnabled()
            ? module.watermarkText.getValue().replace('&', '§')
            : "§7Watermark (disabled)";
    }

    @Override
    public HudElement at(int x, int y) {
        return new WatermarkHud(x, y);
    }
}
