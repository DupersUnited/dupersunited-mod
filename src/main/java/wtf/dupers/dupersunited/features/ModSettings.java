package wtf.dupers.dupersunited.features;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import wtf.dupers.dupersunited.api.module.settings.BooleanSetting;
import wtf.dupers.dupersunited.api.module.settings.FloatSetting;
import wtf.dupers.dupersunited.api.module.settings.Setting;
import wtf.dupers.dupersunited.api.module.settings.StringSetting;

import java.util.List;

// mod-wide settings, intentionally not a module
public final class ModSettings {
    public static final BooleanSetting sendToggleMsg = new BooleanSetting("Send Toggle Msg", false);
    public static final BooleanSetting showModCapes = new BooleanSetting("Show Mod Capes", true);
    public static final BooleanSetting showDebugMessages = new BooleanSetting("Show Debug Messages", false);
    public static final BooleanSetting showBroadcasts = new BooleanSetting("Show Broadcasts", true);
    public static final BooleanSetting showServerInvites = new BooleanSetting("Show Server Invites", true);
    public static final BooleanSetting showGuiName = new BooleanSetting("Display GUI Name on Restore/Save GUI", true);
    public static final BooleanSetting alwaysShowMacroHud = new BooleanSetting("Always Show HUD", false);
    public static final FloatSetting macroFirstClickDelay = new FloatSetting("FirstClickDelay", 500f, 1f, 1000f);
    public static final FloatSetting macroClickInterval = new FloatSetting("ClickInterval", 250f, 1f, 1000f);
    public static final StringSetting macroRecordName = new StringSetting("Record Name", "macro");
    public static final StringSetting macroRecordGui = new StringSetting("Target GUI", "*");
    private static final List<Setting<?>> MACRO_SETTINGS = List.of(
        alwaysShowMacroHud, macroFirstClickDelay, macroClickInterval, macroRecordName, macroRecordGui);

    private ModSettings() {}

    // there has to be a better way of doing these
    public static JsonObject writeJson() {
        JsonObject root = new JsonObject();
        root.add(sendToggleMsg.getName(), sendToggleMsg.writeJson());
        root.add(showModCapes.getName(), showModCapes.writeJson());
        root.add(showDebugMessages.getName(), showDebugMessages.writeJson());
        root.add(showBroadcasts.getName(), showBroadcasts.writeJson());
        root.add(showServerInvites.getName(), showServerInvites.writeJson());
        root.add(showGuiName.getName(), showGuiName.writeJson());
        for (Setting<?> setting : MACRO_SETTINGS) root.add(setting.getName(), setting.writeJson());
        return root;
    }

    public static void readJson(JsonElement element) {
        if (!(element instanceof JsonObject root)) {
            return;
        }
        readMacroSettings(root);
        if (root.has(sendToggleMsg.getName())) {
            try {
                sendToggleMsg.readJson(root.get(sendToggleMsg.getName()));
            } catch (Exception ignored) {
            }
        }
        if (root.has(showModCapes.getName())) {
            try {
                showModCapes.readJson(root.get(showModCapes.getName()));
            } catch (Exception ignored) {
            }
        }
        if (root.has(showDebugMessages.getName())) {
            try {
                showDebugMessages.readJson(root.get(showDebugMessages.getName()));
            } catch (Exception ignored) {
            }
        }
        if (root.has(showBroadcasts.getName())) {
            try {
                showBroadcasts.readJson(root.get(showBroadcasts.getName()));
            } catch (Exception ignored) {
            }
        }
        if (root.has(showServerInvites.getName())) {
            try {
                showServerInvites.readJson(root.get(showServerInvites.getName()));
            } catch (Exception ignored) {
            }
        }
        if (root.has(showGuiName.getName())) {
            try {
                showGuiName.readJson(root.get(showGuiName.getName()));
            }
            catch (Exception ignored) {
            }
        }
    }

    static void readMacroSettings(JsonObject root) {
        for (Setting<?> setting : MACRO_SETTINGS) {
            if (!root.has(setting.getName())) continue;
            try {
                setting.readJson(root.get(setting.getName()));
            } catch (Exception ignored) {
            }
        }
    }

    // picks up the value from the old Mod Settings module entry, if present
    public static void migrateFromModuleEntry(JsonObject moduleData) {
        if (moduleData.has("settings")) {
            readJson(moduleData.getAsJsonObject("settings"));
        }
    }
}
