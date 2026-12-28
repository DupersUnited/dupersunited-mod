package wtf.dupers.dupersunited.modules.render;

import org.lwjgl.glfw.GLFW;
import wtf.dupers.dupersunited.MainClient;
import wtf.dupers.dupersunited.api.module.Category;
import wtf.dupers.dupersunited.api.module.Module;
import wtf.dupers.dupersunited.api.module.settings.BindSetting;
import wtf.dupers.dupersunited.commands.MainCommand;
import wtf.dupers.dupersunited.features.screens.ClickGui;

public class PanicModule extends Module {
    public PanicModule() {
        super("Panic", "Disables DupersUnited modules, hides its HUD, and clears its chat messages.", Category.render);
        register(new BindSetting("Keybind", GLFW.GLFW_KEY_UNKNOWN).linkedTo(this));
    }

    public static boolean isActive() {
        return MainClient.MODULE_MANAGER != null && MainClient.MODULE_MANAGER.isEnabled(PanicModule.class);
    }

    @Override
    protected void onEnable() {
        for (Module module : MainClient.getModules()) {
            if (module != this && MainClient.MOD_ID.equals(module.namespace)) module.setEnabled(false);
        }
        MainClient.mc.execute(() -> {
            MainCommand.clearMessages();
            if (MainClient.mc.gui.screen() instanceof ClickGui clickGui) clickGui.onClose();
        });
    }
}
