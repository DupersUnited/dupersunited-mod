package wtf.dupers.dupersunited.features.screens.hud;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import wtf.dupers.dupersunited.api.module.settings.BooleanSetting;

import java.util.List;

public abstract class HudElement {
    public final String id;
    public int x;
    public int y;
    public float scale = 1.0f;
    public boolean rightAligned = false;

    public static final int BASE_W = 120;
    public static final int BASE_H = 10;

    protected HudElement(String id, int x, int y) {
        this.id = id;
        this.x = x;
        this.y = y;
    }

    public abstract void render(GuiGraphicsExtractor graphics);

    public abstract String preview();

    public abstract HudElement at(int x, int y);

    public List<BooleanSetting> settings() {
        return List.of();
    }

    public boolean hasTextShadow() {
        return true;
    }

    public boolean enabledByDefault() {
        return true;
    }

    public int getW() {
        return (int) (BASE_W * scale);
    }

    public int getH() {
        return (int) (BASE_H * scale);
    }

    public int getScreenX(int screenWidth) {
        return rightAligned ? screenWidth - x - getW() : x;
    }

    public boolean isHovered(double mx, double my, int screenWidth) {
        int sx = getScreenX(screenWidth);
        return mx >= sx && mx <= sx + getW() && my >= y && my <= y + getH();
    }

    public boolean isHovered(double mx, double my) {
        return isHovered(mx, my, Integer.MAX_VALUE);
    }
}
