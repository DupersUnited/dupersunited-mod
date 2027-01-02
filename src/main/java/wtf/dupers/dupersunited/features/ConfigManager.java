package wtf.dupers.dupersunited.features;

import com.google.gson.*;
import wtf.dupers.dupersunited.features.macros.Macros;
import wtf.dupers.dupersunited.MainClient;
import wtf.dupers.dupersunited.SharedVariables;
import wtf.dupers.dupersunited.features.screens.ClickGui;
import wtf.dupers.dupersunited.features.screens.hud.HudElement;
import wtf.dupers.dupersunited.features.screens.hud.HudManager;
import wtf.dupers.dupersunited.api.keybind.Keybind;
import wtf.dupers.dupersunited.keybinds.KeybindManager;
import wtf.dupers.dupersunited.api.module.Module;
import wtf.dupers.dupersunited.modules.misc.AutoReconnectModule;
import wtf.dupers.dupersunited.modules.misc.BrandSpoofModule;
import wtf.dupers.dupersunited.modules.misc.RpBypassModule;
import wtf.dupers.dupersunited.modules.misc.ServerAlertsModule;
import it.unimi.dsi.fastutil.objects.ObjectOpenHashSet;
import org.joml.Vector2i;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

public class ConfigManager {

    private static final Path CONFIG_FILE = SharedVariables.DIRECTORY.resolve("config.json");

    public static String addonToken = "";
    public static String addonApiBaseUrl = "https://dupersunited-server.dupers.wtf";
    public static String addonWsBaseUrl = "wss://dupersunited-server.dupers.wtf/ws/private";

    public static boolean firstLaunch = true;
    public static boolean agreedToPolicy = false;

    private static final JsonObject unregisteredData = new JsonObject();

    public static void save() {
        AsyncConfigs.save(serialize(), CONFIG_FILE, "config");
    }

    public static void saveBlocking() {
        AsyncConfigs.saveSync(serialize(), CONFIG_FILE, "config");
    }

    private static JsonObject serialize() {
        JsonObject root = new JsonObject();

        root.addProperty("firstLaunch", firstLaunch);
        root.addProperty("agreedToPolicy", agreedToPolicy);
        root.addProperty("addonToken", addonToken);
        root.addProperty("addonApiBaseUrl", addonApiBaseUrl);
        root.addProperty("addonWsBaseUrl", addonWsBaseUrl);
        root.add("modSettings", ModSettings.writeJson());

        JsonArray hud = new JsonArray();
        for (HudElement el : HudManager.elements()) {
            JsonObject pos = new JsonObject();
            pos.addProperty("id", el.id);
            pos.addProperty("x", el.x);
            pos.addProperty("y", el.y);
            pos.addProperty("scale", el.scale);
            pos.addProperty("rightAligned", el.rightAligned);
            hud.add(pos);
        }
        root.add("hud", hud);

        JsonObject moduleObj = new JsonObject();
        for (Module module : MainClient.MODULE_MANAGER.modules()) {
            JsonElement moduleData = module.writeJson();
            moduleObj.add(module.getIdentifier(), moduleData);
        }
        root.add("modules", moduleObj);

        JsonObject keybindsObj = new JsonObject();
        for (Keybind kb : KeybindManager.getRegisteredKeybinds().values()) {
            keybindsObj.addProperty(kb.getName(), kb.getKeyCode());
        }
        root.add("keybinds", keybindsObj);

        JsonObject clickguiCategories = new JsonObject();
        ClickGui.customCategories.forEach(clickguiCategories::addProperty);
        root.add("clickguiCategories", clickguiCategories);

        JsonObject clickguiCategoryPositions = new JsonObject();
        ClickGui.categoryPositions.forEach((category, pos) -> {
            JsonObject position = new JsonObject();
            position.addProperty("x", pos.x());
            position.addProperty("y", pos.y());
            clickguiCategoryPositions.add(category, position);
        });
        root.add("clickguiCategoryPositions", clickguiCategoryPositions);

        JsonObject clickguiCategoryExpandedModules = new JsonObject();
        ClickGui.categoryExpandedModules.forEach((category, modules) -> {
            JsonArray expandedModules = new JsonArray();
            modules.forEach(expandedModules::add);
            clickguiCategoryExpandedModules.add(category, expandedModules);
        });
        root.add("clickguiCategoryExpandedModules", clickguiCategoryExpandedModules);

        JsonObject clickguiCategoryCollapsed = new JsonObject();
        ClickGui.categoryCollapsed.forEach(clickguiCategoryCollapsed::addProperty);
        root.add("clickguiCategoryCollapsed", clickguiCategoryCollapsed);

        unregisteredData.asMap().forEach((section, entries) -> {
            JsonObject saved = root.getAsJsonObject(section);
            entries.getAsJsonObject().asMap().forEach(saved.asMap()::putIfAbsent);
        });

        return root;
    }

    private static void migrateToggle(JsonObject root, boolean hadEntry, String legacyKey, Class<? extends Module> moduleClass) {
        if (hadEntry || !root.has(legacyKey)) {
            return;
        }
        Module module = MainClient.MODULE_MANAGER.getModule(moduleClass);
        if (module == null) {
            return;
        }
        try {
            module.setEnabled(root.get(legacyKey).getAsBoolean());
        } catch (Exception ignored) {
        }
    }

    public static CompletableFuture<Void> load() {
        return AsyncConfigs.load(JsonObject.class, CONFIG_FILE, "config").thenAccept(root -> {
            if (root == null) {
                loadHud(null);
                return;
            }
            if (root.has("firstLaunch")) {
                firstLaunch = root.get("firstLaunch").getAsBoolean();
            }
            if (root.has("agreedToPolicy")) {
                agreedToPolicy = root.get("agreedToPolicy").getAsBoolean();
            }
            if (root.has("addonToken")) {
                addonToken = root.get("addonToken").getAsString().trim();
            }
            if (root.has("addonApiBaseUrl")) {
                addonApiBaseUrl = root.get("addonApiBaseUrl").getAsString().trim();
            }
            if (root.has("addonWsBaseUrl")) {
                addonWsBaseUrl = root.get("addonWsBaseUrl").getAsString().trim();
            }

            loadHud(root.get("hud"));

            boolean backwardsCompat = !root.has("modules");
            JsonObject modulesObj = backwardsCompat ? root : root.getAsJsonObject("modules");

            for (String key : List.of("MacroGuiSettings", "dupersunited:MacroGuiSettings", "MacroSettings", "dupersunited:MacroSettings")) {
                if (!(modulesObj.remove(key) instanceof JsonObject module)
                    || !(module.get("settings") instanceof JsonObject settings)) continue;
                ModSettings.readMacroSettings(settings);
                JsonElement recordKey = settings.get(Macros.RECORD_KEYBIND.getName());
                if (recordKey != null) {
                    try {
                        Macros.RECORD_KEYBIND.setKeyCode(recordKey.getAsInt());
                    } catch (Exception ignored) {
                    }
                }
            }

            if (root.has("modSettings")) {
                ModSettings.readJson(root.get("modSettings"));
            } else {
                // moved out of the Mod Settings module, keep the old value
                for (String key : List.of("dupersunited:Mod Settings", "Mod Settings")) {
                    if (modulesObj.has(key) && modulesObj.get(key).isJsonObject()) {
                        ModSettings.migrateFromModuleEntry(modulesObj.remove(key).getAsJsonObject());
                        break;
                    }
                }
            }

            boolean hadAutoReconnect = modulesObj.has("dupersunited:AutoReconnect") || modulesObj.has("AutoReconnect");
            boolean hadRpBypass = modulesObj.has("dupersunited:RpBypass") || modulesObj.has("RpBypass");
            boolean hadBrandSpoof = modulesObj.has("dupersunited:BrandSpoof") || modulesObj.has("BrandSpoof");
            boolean hadServerAlerts = modulesObj.has("dupersunited:ServerAlerts") || modulesObj.has("ServerAlerts");

            for (Module module : MainClient.MODULE_MANAGER.modules()) {
                boolean useIdentifier = modulesObj.has(module.getIdentifier());
                if (!useIdentifier && !modulesObj.has(module.getName())) continue;

                JsonElement moduleData = modulesObj.remove(useIdentifier ? module.getIdentifier() : module.getName());
                module.readJson(moduleData);
            }

            migrateToggle(root, hadAutoReconnect, "autoReconnectEnabled", AutoReconnectModule.class);
            migrateToggle(root, hadRpBypass, "rpBypassEnabled", RpBypassModule.class);
            migrateToggle(root, hadBrandSpoof, "brandSpoofEnabled", BrandSpoofModule.class);
            migrateToggle(root, hadServerAlerts, "serverAlertsEnabled", ServerAlertsModule.class);

            if (!backwardsCompat) {
                unregisteredData.add("modules", modulesObj.deepCopy());
            }

            if (root.has("keybinds")) {
                JsonObject keybindsObj = root.getAsJsonObject("keybinds");
                for (Keybind kb : KeybindManager.getRegisteredKeybinds().values()) {
                    if (keybindsObj.has(kb.getName())) {
                        kb.setKeyCode(keybindsObj.remove(kb.getName()).getAsInt());
                    }
                }

                if (!keybindsObj.isEmpty()) {
                    unregisteredData.add("keybinds", keybindsObj.deepCopy());
                }
            }

            if (root.has("clickguiCategories")) {
                root.getAsJsonObject("clickguiCategories").asMap().forEach((module, category) -> {
                    ClickGui.customCategories.put(module, category.getAsString());
                });
            }

            if (root.has("clickguiCategoryPositions")) {
                root.getAsJsonObject("clickguiCategoryPositions").asMap().forEach((category, position) -> {
                    JsonObject positionObject = position.getAsJsonObject();
                    ClickGui.categoryPositions.computeIfAbsent(category, k -> new Vector2i())
                        .set(positionObject.get("x").getAsInt(), positionObject.get("y").getAsInt());
                });
            }

            if (root.has("clickguiCategoryExpandedModules")) {
                root.getAsJsonObject("clickguiCategoryExpandedModules").asMap().forEach((category, expandedModules) -> {
                    Set<String> set = ClickGui.categoryExpandedModules.computeIfAbsent(category, k -> new ObjectOpenHashSet<>());
                    expandedModules.getAsJsonArray().asList().forEach(el -> set.add(el.getAsString()));
                });
            }

            if (root.has("clickguiCategoryCollapsed")) {
                root.getAsJsonObject("clickguiCategoryCollapsed").asMap().forEach((category, collapsed) -> {
                    ClickGui.categoryCollapsed.put(category, collapsed.getAsBoolean());
                });
            }
        });
    }

    private static void loadHud(JsonElement hud) {
        List<HudElement> layout = new ArrayList<>();
        if (hud != null && hud.isJsonArray()) {
            for (JsonElement entry : hud.getAsJsonArray()) {
                if (!entry.isJsonObject()) {
                    continue;
                }
                JsonObject pos = entry.getAsJsonObject();
                if (!pos.has("id") || !pos.get("id").isJsonPrimitive()) {
                    continue;
                }
                String id = pos.get("id").getAsString();
                HudElement element = HudManager.create(id, 4, 4);
                if (element != null) {
                    layout.add(readHudPosition(element, pos));
                }
            }
        } else {
            if (hud != null && hud.isJsonObject()) {
                hud.getAsJsonObject().asMap().forEach((id, pos) -> {
                    HudElement element = HudManager.create(id, 4, 4);
                    if (element != null && pos.isJsonObject()) {
                        layout.add(readHudPosition(element, pos.getAsJsonObject()));
                    }
                });
            }
            for (HudElement defaultElement : HudManager.defaults()) {
                if (layout.stream().noneMatch(element -> element.id.equals(defaultElement.id))) {
                    layout.add(defaultElement);
                }
            }
        }
        HudManager.setElements(layout);
    }

    private static HudElement readHudPosition(HudElement el, JsonObject pos) {
        try {
            if (pos.has("x")) {
                el.x = pos.get("x").getAsInt();
            }
            if (pos.has("y")) {
                el.y = pos.get("y").getAsInt();
            }
            if (pos.has("scale")) {
                float scale = pos.get("scale").getAsFloat();
                if (Float.isFinite(scale) && scale > 0) {
                    el.scale = scale;
                }
            }
            if (pos.has("rightAligned")) {
                el.rightAligned = pos.get("rightAligned").getAsBoolean();
            }
        } catch (IllegalStateException | UnsupportedOperationException | NumberFormatException ignored) {
        }
        return el;
    }
}
