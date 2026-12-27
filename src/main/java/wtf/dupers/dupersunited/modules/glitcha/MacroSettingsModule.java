package wtf.dupers.dupersunited.modules.glitcha;

import org.lwjgl.glfw.GLFW;
import wtf.dupers.dupersunited.api.module.Category;
import wtf.dupers.dupersunited.api.module.Module;
import wtf.dupers.dupersunited.api.module.settings.BindSetting;
import wtf.dupers.dupersunited.api.module.settings.BooleanSetting;
import wtf.dupers.dupersunited.api.module.settings.FloatSetting;
import wtf.dupers.dupersunited.api.module.settings.StringSetting;
import wtf.dupers.dupersunited.features.macros.Macros;

public class MacroSettingsModule extends Module {
    public final FloatSetting firstClickDelaySetting = register(new FloatSetting("FirstClickDelay", 500f, 1f, 1000f));
    public final FloatSetting clickIntervalSetting = register(new FloatSetting("ClickInterval", 250f, 1f, 1000f));

    // GUI Controls
    public final StringSetting recordNameSetting = register(new StringSetting("Record Name", "macro"));
    public final StringSetting recordGuiSetting = register(new StringSetting("Target GUI", "*"));
    public final BindSetting recordBindSetting = register(new BindSetting("Start Recording", GLFW.GLFW_KEY_UNKNOWN)
        .withCallback(key -> {
            if (key == null || key == GLFW.GLFW_KEY_UNKNOWN) return;
            startAutoRecord();
        }));

    // HUD
    public final BooleanSetting alwaysShowHudSetting = register(new BooleanSetting("Always Show HUD", false));

    private long lastRecordTime = 0;
    private static final long RECORD_COOLDOWN_MS = 1000;

    public MacroSettingsModule() {
        super("MacroSettings", "Allows you to change the settings of macros.", Category.glitcha);
    }

    private void startAutoRecord() {
        long currentTime = System.currentTimeMillis();
        if (currentTime - lastRecordTime < RECORD_COOLDOWN_MS) {
            return;
        }
        lastRecordTime = currentTime;

        Macros.getInstance().prepareRecording(recordNameSetting.getValue(), recordGuiSetting.getValue(), false);
    }

    @Override
    public void toggle() {
        setEnabled(!isEnabled());
    }
}
