package wtf.dupers.dupersunited.features.screens.hud;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import wtf.dupers.dupersunited.MainClient;

public final class HudManager {
    private static final List<HudElement> elements = new CopyOnWriteArrayList<>();
    private static final Map<String, HudElement> registry = new LinkedHashMap<>();
    private static final Map<String, String> legacyIds = Map.of(
        "saved gui", "saved_gui",
        "hud", "module_list"
    );

    private HudManager() {
    }

    public static void register(HudElement element) {
        String id = element.id.toLowerCase(Locale.ROOT);
        if (id.isBlank()) {
            throw new IllegalArgumentException("HUD element ID cannot be blank");
        }
        if (registry.putIfAbsent(id, element) != null) {
            throw new IllegalArgumentException("HUD element already registered: " + id);
        }
    }

    public static List<HudElement> elements() {
        return elements;
    }

    public static List<String> types() {
        return List.copyOf(registry.keySet());
    }

    public static List<HudElement> defaults() {
        return registry.values().stream()
            .filter(HudElement::enabledByDefault)
            .map(element -> element.at(element.x, element.y))
            .toList();
    }

    public static void setElements(List<HudElement> layout) {
        elements.clear();
        elements.addAll(layout);
    }

    public static void reset() {
        setElements(defaults());
    }

    public static HudElement create(String id, int x, int y) {
        String key = id.toLowerCase(Locale.ROOT);
        key = legacyIds.getOrDefault(key, key);
        HudElement prototype = registry.get(key);
        return prototype == null ? null : prototype.at(x, y);
    }

    public static void render(GuiGraphicsExtractor graphics, HudElement element) {
        var pose = graphics.pose();
        pose.pushMatrix();
        pose.translate(element.getScreenX(MainClient.mc.getWindow().getGuiScaledWidth()), element.y);
        pose.scale(element.scale, element.scale);
        element.render(graphics);
        pose.popMatrix();
    }
}
