package wtf.dupers.dupersunited.features.screens.hud;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import wtf.dupers.dupersunited.MainClient;

public final class PingHud extends HudElement {
    public PingHud() {
        this(4, 117);
    }

    private PingHud(int x, int y) {
        super("ping", x, y);
    }

    @Override
    public void render(GuiGraphicsExtractor graphics) {
        String text = HudOverlay.pingText();
        int x = rightAligned ? BASE_W - MainClient.mc.font.width(text) : 0;
        graphics.text(MainClient.mc.font, text, x, 0, 0xFFFFFFFF, true);
    }

    @Override
    public String preview() {
        return HudOverlay.pingText();
    }

    @Override
    public HudElement at(int x, int y) {
        return new PingHud(x, y);
    }

    @Override
    public boolean enabledByDefault() {
        return false;
    }
}
