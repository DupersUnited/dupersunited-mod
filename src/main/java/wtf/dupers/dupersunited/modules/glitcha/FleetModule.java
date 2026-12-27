package wtf.dupers.dupersunited.modules.glitcha;

import net.minecraft.client.gui.screens.Screen;
import org.lwjgl.glfw.GLFW;
import wtf.dupers.dupersunited.api.module.Category;
import wtf.dupers.dupersunited.api.module.Module;
import wtf.dupers.dupersunited.api.module.settings.BindSetting;
import wtf.dupers.dupersunited.api.module.settings.ButtonSetting;
import wtf.dupers.dupersunited.api.module.settings.IntSetting;
import wtf.dupers.dupersunited.api.module.settings.ModeSetting;
import wtf.dupers.dupersunited.features.fleet.FleetNet;
import wtf.dupers.dupersunited.features.fleet.FleetScreen;
import wtf.dupers.dupersunited.modules.ModuleManager;

import static wtf.dupers.dupersunited.MainClient.mc;

public class FleetModule extends Module {
    private final ModeSetting mode = register(new ModeSetting("Mode", "Host", "Host", "Worker"));
    private final IntSetting port = register(new IntSetting("Port", 8778, 1024, 65535));
    private final IntSetting delay = register(new IntSetting("Delay (ms)", 0, 0, 10000));
    private final IntSetting stagger = register(new IntSetting("Stagger (ms)", 0, 0, 120000));
    private final ModeSetting order = register(new ModeSetting("Worker Order", "First to join", "Random", "First to join", "Last to join")
        .withCallback(this::onOrderChanged));
    private final ButtonSetting connect = register(new ButtonSetting("Connect / Host",
        () -> mode.getValue().equals("Worker") ? "Connect to Host" : "Host Fleet", this::connect));
    private final ButtonSetting disconnect = register(new ButtonSetting("Disconnect", this::disconnect));
    private final ButtonSetting open = register(new ButtonSetting("Open Control Center", this::openScreen));
    private String activeMode = "Host";
    private int activePort = 8778;
    private int activeDelay = 0;
    private int activeStagger = 0;
    private boolean applyingRemoteOrder;
    private String pendingMode;
    private int pendingPort;

    public FleetModule() {
        super("Fleet", "Control multiple Minecraft clients with one client.", Category.glitcha);
        this.register(new BindSetting("Keybind", GLFW.GLFW_KEY_UNKNOWN).linkedTo(this));
        delay.visible = () -> mode.getValue().equals("Host");
        stagger.visible = () -> mode.getValue().equals("Host");
        connect.visible = () -> FleetNet.state() == FleetNet.State.IDLE;
        disconnect.visible = () -> FleetNet.state() != FleetNet.State.IDLE;
    }

    public int getDelay() {
        return isEnabled() ? activeDelay : delay.getValue();
    }

    public int getStagger() {
        return isEnabled() ? activeStagger : stagger.getValue();
    }

    public String getWorkerOrder() {
        return order.getValue();
    }

    public boolean applyWorkerOrder(String value) {
        applyingRemoteOrder = true;
        try {
            return order.setValue(value);
        } finally {
            applyingRemoteOrder = false;
        }
    }

    private void onOrderChanged(String value) {
        if (!applyingRemoteOrder) FleetNet.updateWorkerOrder(value);
    }

    public String getConfiguredMode() {
        return mode.getValue();
    }

    public int getConfiguredPort() {
        return port.getValue();
    }

    public String getActiveMode() {
        return activeMode;
    }

    public int getActivePort() {
        return activePort;
    }

    private void connect() {
        start(mode.getValue(), port.getValue());
    }

    public void start(String targetMode, int targetPort) {
        if (FleetNet.state() != FleetNet.State.IDLE) {
            ModuleManager.moduleLog("Fleet", "already connected or hosting.");
            return;
        }
        pendingMode = targetMode;
        pendingPort = targetPort;
        if (isEnabled()) onEnable();
        else setEnabled(true);
    }

    public void disconnect() {
        if (FleetNet.state() == FleetNet.State.IDLE) {
            ModuleManager.moduleLog("Fleet", "not running.");
            return;
        }
        FleetNet.stop();
        ModuleManager.moduleLog("Fleet", "disconnected.");
    }

    private void openScreen() {
        Screen parent = mc.gui.screen();
        mc.execute(() -> mc.gui.setScreen(new FleetScreen(parent, this)));
    }

    @Override
    protected boolean loadEnabledState() {
        return false;
    }

    @Override
    protected void onEnable() {
        String targetMode = pendingMode != null ? pendingMode : mode.getValue();
        int targetPort = pendingMode != null ? pendingPort : port.getValue();
        pendingMode = null;
        activeMode = targetMode;
        activePort = targetPort;
        activeDelay = delay.getValue();
        activeStagger = stagger.getValue();
        if (FleetNet.state() != FleetNet.State.IDLE) {
            activeMode = FleetNet.state() == FleetNet.State.HOSTING ? "Host" : "Worker";
            return;
        }
        if (targetMode.equals("Worker") ? !FleetNet.connect(targetPort) : !FleetNet.host(targetPort)) setEnabled(false);
    }

    @Override
    protected void onDisable() {
        if (FleetNet.state() != FleetNet.State.IDLE) FleetNet.stop();
    }
}
