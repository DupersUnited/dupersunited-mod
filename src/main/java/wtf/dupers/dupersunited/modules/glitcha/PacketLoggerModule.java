package wtf.dupers.dupersunited.modules.glitcha;

import wtf.dupers.dupersunited.api.module.Category;
import wtf.dupers.dupersunited.api.module.Module;
import wtf.dupers.dupersunited.api.module.settings.BindSetting;
import wtf.dupers.dupersunited.features.glitchutils.packetlogger.PacketLogger;
import wtf.dupers.dupersunited.features.glitchutils.packetlogger.PacketLoggerScreen;
import net.minecraft.client.gui.screens.Screen;
import org.lwjgl.glfw.GLFW;

import static wtf.dupers.dupersunited.MainClient.mc;

public class PacketLoggerModule extends Module {
    public PacketLoggerModule() {
        super("PacketLogger", "Logs packets sent/received.", Category.glitcha);
        this.register(new BindSetting("GUI Bind", GLFW.GLFW_KEY_UNKNOWN).linkedTo(this));
    }

    @Override
    public void toggle() {
        setEnabled(!isEnabled());
    }

    public void openGUI() {
        Screen parent = mc.gui.screen();
        mc.execute(() -> mc.gui.setScreen(new PacketLoggerScreen(parent)));
    }

    @Override
    protected void onEnable() {
        PacketLogger.setCapturing(true);
    }

    @Override
    protected void onDisable() {
        PacketLogger.setCapturing(false);
    }
}
