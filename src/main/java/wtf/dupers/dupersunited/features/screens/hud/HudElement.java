package wtf.dupers.dupersunited.features.screens.hud;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

public class HudElement {
    public static final List<String> TYPES = List.of("Watermark", "Macro", "Saved GUI", "TPS Counter", "HUD", "Ping");
    private static volatile List<HudElement> elements = new CopyOnWriteArrayList<>(defaults());

    public static List<HudElement> elements() {
        return elements;
    }

    public static void setElements(List<HudElement> layout) {
        elements = new CopyOnWriteArrayList<>(layout);
    }

    public static List<HudElement> defaults() {
        return List.of(new HudElement("Watermark", 4, 4), new HudElement("Macro", 4, 21),
            new HudElement("Saved GUI", 4, 69), new HudElement("TPS Counter", 4, 93), new HudElement("HUD", 4, 117));
    }

    public final String id;
    public int x, y;
    public float scale = 1.0f;
    public boolean rightAligned = false;

    static final int BASE_W = 120;
    static final int BASE_H = 10;

    public HudElement(String id, int x, int y) {
        this.id = id;
        this.x = x;
        this.y = y;
    }

    public int getW() {
        return (int)(BASE_W * scale);
    }

    public int getH() {
        return (int)(BASE_H * scale);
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
