package wtf.dupers.dupersunited.features.macros;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.ContainerInput;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import wtf.dupers.dupersunited.SharedVariables;
import wtf.dupers.dupersunited.api.keybind.Keybind;
import wtf.dupers.dupersunited.commands.MainCommand;
import wtf.dupers.dupersunited.features.ModSettings;
import wtf.dupers.dupersunited.keybinds.KeybindManager;

import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.*;
import java.util.stream.Stream;
import static wtf.dupers.dupersunited.MainClient.mc;

public class Macros {
    private static Macros instance;
    private final Logger LOGGER = LoggerFactory.getLogger("Macros");

    public static final int MACRO_VERSION = 2;
    public static final Keybind RECORD_KEYBIND = new Keybind("Start Recording", GLFW.GLFW_KEY_UNKNOWN) {
        private long lastRecordTime;

        @Override
        public void onPress() {
            long now = System.currentTimeMillis();
            if (now - lastRecordTime < 1000) return;
            lastRecordTime = now;
            getInstance().prepareRecording(ModSettings.macroRecordName.getValue(), ModSettings.macroRecordGui.getValue(), false);
        }
    };

    // wait actions time out after this many ticks (30s) unless the action carries its own timeout
    public static final int DEFAULT_WAIT_TIMEOUT_TICKS = 600;

    public record Macro(String name, int key, List<MacroAction> actions, String description, int version, String code) {
        public Macro(String name, int key, List<MacroAction> actions, String description, int version) {
            this(name, key, actions, description, version, null);
        }
    }

    public enum ActionKind {
        CLICK("click", "<slot> [type] [button]", "Click an inventory slot", "0", Click.class),
        PAUSE_PACKETS("pause", "[gui title]", "Pause GUI packets", "", Gui.class),
        RESUME_PACKETS("resume", "", "Resume GUI packets", "", Gui.class),
        SAVE_GUI("savegui", "", "Save the open GUI", "", NoArguments.class),
        RESTORE_GUI("restoregui", "", "Restore the saved GUI", "", NoArguments.class),
        SEND_CHAT("chat", "<text>", "Send a chat message", "\"Hello!\"", Text.class),
        SEND_COMMAND("command", "<command>", "Run a command", "help", Text.class),
        WAIT_TICKS("wait", "<ticks>", "Wait game ticks", "20", Duration.class),
        WAIT_MS("waitms", "<ms>", "Wait milliseconds, rounded up to game ticks", "500", Duration.class),
        LOOK("look", "<yaw> <pitch>", "Set rotation", "0 0", Rotation.class),
        USE_ITEM("use", "", "Use the held item", "", NoArguments.class),
        ATTACK("attack", "", "Attack what is under the crosshair", "", NoArguments.class),
        DISCONNECT("disconnect", "[reason]", "Disconnect from the server", "", Text.class),
        CONNECT("connect", "<address>", "Connect to a server", "localhost", Text.class),
        CLOSE_GUI("closegui", "", "Close the current GUI", "", NoArguments.class),
        WAIT_FOR_GUI("waitforgui", "[timeout] [title]", "Wait for a new GUI to open", "", GuiWait.class),
        WAIT_FOR_GUI_CLOSE("waitforguiclose", "[timeout]", "Wait for the GUI to close", "", GuiWait.class),
        WAIT_FOR_TELEPORT("waitforteleport", "[timeout] [radius]", "Wait for a teleport", "", TeleportWait.class);

        public final String keyword;
        public final String syntax;
        public final String description;
        public final String example;
        final Class<? extends Arguments> argumentType;

        ActionKind(String keyword, String syntax, String description, String example, Class<? extends Arguments> argumentType) {
            this.keyword = keyword;
            this.syntax = syntax;
            this.description = description;
            this.example = example.isEmpty() ? keyword : keyword + " " + example;
            this.argumentType = argumentType;
        }
    }

    public sealed interface Arguments permits NoArguments, Click, Duration, Rotation, Text, Gui, GuiWait, TeleportWait {}
    public record NoArguments() implements Arguments {}
    public record Click(int slot, ContainerInput type, int button) implements Arguments {}
    public record Duration(int amount) implements Arguments {}
    public record Rotation(float yaw, float pitch) implements Arguments {}
    public record Text(String value) implements Arguments {}
    public record Gui(String title) implements Arguments {}
    public record GuiWait(String title, int timeoutTicks) implements Arguments {}
    public record TeleportWait(int radius, int timeoutTicks) implements Arguments {}

    private record LegacyAction(int slotId, ContainerInput type, int button, int count, int delay, String guiTitle,
                                long sinceLastMs, String text, float yaw, float pitch) {}

    public record MacroAction(ActionKind kind, Arguments arguments, long sinceLastMs) {
        public MacroAction {
            if (!kind.argumentType.isInstance(arguments)) throw new IllegalArgumentException("Invalid arguments for " + kind);
        }
        public int waitTimeoutTicks() {
            int ticks = switch (arguments) {
                case GuiWait wait -> wait.timeoutTicks();
                case TeleportWait wait -> wait.timeoutTicks();
                default -> 0;
            };
            return ticks > 0 ? ticks : DEFAULT_WAIT_TIMEOUT_TICKS;
        }

        public int slotId() { return arguments instanceof Click click ? click.slot() : -1; }
        public ContainerInput type() { return arguments instanceof Click click ? click.type() : null; }
        public int button() { return arguments instanceof Click click ? click.button() : 0; }
        public int count() {
            return switch (arguments) {
                case Duration duration -> duration.amount();
                case TeleportWait wait -> wait.radius();
                default -> 0;
            };
        }
        public String guiTitle() { return arguments instanceof Gui gui ? gui.title() : null; }
        public String text() {
            return switch (arguments) {
                case Text text -> text.value();
                case GuiWait wait -> wait.title();
                default -> null;
            };
        }
        public float yaw() { return arguments instanceof Rotation rotation ? rotation.yaw() : 0; }
        public float pitch() { return arguments instanceof Rotation rotation ? rotation.pitch() : 0; }

        public static MacroAction click(int slotId, ContainerInput type, int button) {
            return new MacroAction(ActionKind.CLICK, new Click(slotId, type, button), 0);
        }

        public static MacroAction pausePackets() {
            String title = (mc.gui.screen() != null) ? mc.gui.screen().getTitle().getString() : null;
            return pausePackets(title);
        }

        public static MacroAction pausePackets(String guiTitle) {
            return new MacroAction(ActionKind.PAUSE_PACKETS, new Gui(guiTitle), 0);
        }

        public static MacroAction resumePackets(String guiTitle) {
            return new MacroAction(ActionKind.RESUME_PACKETS, new Gui(guiTitle), 0);
        }

        public static MacroAction saveGui() {
            return new MacroAction(ActionKind.SAVE_GUI, new NoArguments(), 0);
        }

        public static MacroAction restoreGui() {
            return new MacroAction(ActionKind.RESTORE_GUI, new NoArguments(), 0);
        }

        public static MacroAction sendChat(String text) {
            return new MacroAction(ActionKind.SEND_CHAT, new Text(text), 0);
        }

        public static MacroAction sendCommand(String text) {
            return new MacroAction(ActionKind.SEND_COMMAND, new Text(text), 0);
        }

        public static MacroAction waitTicks(int ticks) {
            return new MacroAction(ActionKind.WAIT_TICKS, new Duration(Math.max(0, ticks)), 0);
        }

        public static MacroAction waitMs(int ms) {
            return new MacroAction(ActionKind.WAIT_MS, new Duration(Math.max(0, ms)), 0);
        }

        public static MacroAction look(float yaw, float pitch) {
            return new MacroAction(ActionKind.LOOK, new Rotation(yaw, pitch), 0);
        }

        public static MacroAction useItem() {
            return new MacroAction(ActionKind.USE_ITEM, new NoArguments(), 0);
        }

        public static MacroAction attack() {
            return new MacroAction(ActionKind.ATTACK, new NoArguments(), 0);
        }

        public static MacroAction disconnect(String reason) {
            return new MacroAction(ActionKind.DISCONNECT, new Text(reason), 0);
        }

        public static MacroAction connect(String address) {
            return new MacroAction(ActionKind.CONNECT, new Text(address), 0);
        }

        public static MacroAction closeGui() {
            return new MacroAction(ActionKind.CLOSE_GUI, new NoArguments(), 0);
        }

        public static MacroAction waitForGui(String title) {
            return waitForGui(title, DEFAULT_WAIT_TIMEOUT_TICKS);
        }

        public static MacroAction waitForGui(String title, int timeoutTicks) {
            return new MacroAction(ActionKind.WAIT_FOR_GUI, new GuiWait(title, Math.max(0, timeoutTicks)), 0);
        }

        public static MacroAction waitForGuiClose() {
            return waitForGuiClose(DEFAULT_WAIT_TIMEOUT_TICKS);
        }

        public static MacroAction waitForGuiClose(int timeoutTicks) {
            return new MacroAction(ActionKind.WAIT_FOR_GUI_CLOSE, new GuiWait(null, Math.max(0, timeoutTicks)), 0);
        }

        public static MacroAction waitForTeleport(int radius) {
            return waitForTeleport(radius, DEFAULT_WAIT_TIMEOUT_TICKS);
        }

        public static MacroAction waitForTeleport(int radius, int timeoutTicks) {
            return new MacroAction(ActionKind.WAIT_FOR_TELEPORT, new TeleportWait(Math.max(0, radius), Math.max(0, timeoutTicks)), 0);
        }

        public MacroAction withSinceLastMs(long ms) {
            return new MacroAction(kind, arguments, ms);
        }
    }

    private final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private final Path MACRO_DIR = SharedVariables.DIRECTORY.resolve("macros");

    public boolean isRecording = false;
    private boolean waitingForTargetGui = false;

    private String currentMacroName = "";
    private String targetGuiName = "*";
    private boolean includeMovement;

    private final List<MacroAction> currentClicks = new ArrayList<>();
    private final Map<String, Macro> registeredMacros = new HashMap<>();
    private final Set<String> incompatibleMacros = new HashSet<>();

    private long lastActionTimestamp = 0;

    private long recordTickCount = 0;
    private boolean prevAttack = false;
    private boolean prevUse = false;
    private float prevYaw = 0;
    private float prevPitch = 0;
    private boolean lookInit = false;
    private long lastLookTick = 0;
    private boolean prevScreenWasContainer = false;

    private Macros() {
    }

    public static Macros getInstance() {
        if (instance == null) instance = new Macros();
        return instance;
    }

    public boolean prepareRecording(@Nullable String name, String guiName, boolean includeMovement) {
        if (isRecording || waitingForTargetGui) {
            MainCommand.sendMessage("Finish the current recording with /du macro finish first.", true);
            return false;
        }
        String candidate = (name == null || name.isBlank()) ? generateDefaultName() : normalizeName(name);
        if (!isValidMacroName(candidate)) {
            MainCommand.sendMessage("Invalid macro name.", true);
            return false;
        }
        if (getMacro(candidate) != null || isNameTaken(candidate)) {
            showRecordingNameTaken(candidate);
            return false;
        }

        currentMacroName = candidate;
        targetGuiName = guiName.isBlank() || guiName.equalsIgnoreCase("Any") ? "*" : guiName;
        this.includeMovement = includeMovement;
        currentClicks.clear();
        lastActionTimestamp = 0;
        resetRecordTracker();

        Screen screen = mc.gui.screen();
        if (targetGuiName.equals("*") || matchesTargetGui(screen)) {
            startRecording();
            if (screen instanceof AbstractContainerScreen<?>) mc.gui.setScreen(screen);
        } else {
            waitingForTargetGui = true;
            recordingNotice("Waiting for GUI \"" + targetGuiName + "\" to start recording " + currentMacroName + ".");
        }
        return true;
    }

    private void recordingNotice(String message) {
        MainCommand.sendMessage(message + " Use /du macro finish to end the recording.", true);
    }

    private void showRecordingNameTaken(String name) {
        MainCommand.sendMessage("Macro " + name + " already exists. Delete it before recording a new one with that name.", true);
    }

    private void startRecording() {
        isRecording = true;
        waitingForTargetGui = false;
        recordingNotice("Recording macro " + currentMacroName + ".");
    }

    private String generateDefaultName() {
        int i = 1;
        String candidate;
        do {
            candidate = "macro" + i;
            i++;
        } while (isNameTaken(candidate));
        return candidate;
    }

    public String getUniqueMacroName(String baseName) {
        if (!isValidMacroName(baseName)) {
            return generateDefaultName();
        }

        String base = normalizeName(baseName);
        String candidate = base;
        for (int suffix = 2; isNameTaken(candidate); suffix++) candidate = base + "-" + suffix;
        return candidate;
    }

    private boolean isNameTaken(String name) {
        return registeredMacros.containsKey(name) || Files.exists(MACRO_DIR.resolve(name + ".json"));
    }

    public Map<String, Macro> getRegisteredMacros() {
        return Collections.unmodifiableMap(registeredMacros);
    }

    public Collection<String> getMacroNames() {
        return Collections.unmodifiableSet(registeredMacros.keySet());
    }

    public Set<String> getIncompatibleMacros() {
        return Collections.unmodifiableSet(incompatibleMacros);
    }

    public void loadMacros() {
        registeredMacros.clear();
        incompatibleMacros.clear();
        deserializeMacros().forEach(this::registerMacro);
        if (!incompatibleMacros.isEmpty()) {
            LOGGER.warn("Skipped incompatible macros (version {} required): {}", MACRO_VERSION, String.join(", ", incompatibleMacros));
            MainCommand.sendMessage(Component.literal("Skipped incompatible macros: ")
                .append(Component.literal(String.join(", ", incompatibleMacros)).withStyle(ChatFormatting.RED)), true);
        }
        for (Macro macro : registeredMacros.values().stream().sorted(Comparator.comparing(Macro::name)).toList()) {
            String name = normalizeName(macro.name());
            if (!name.equals(macro.name()) && isValidMacroName(macro.name())) {
                renameMacro(macro, getUniqueMacroName(name));
            }
        }
        if (importChatMacros()) archiveChatMacros();
        syncMacroKeybinds();
    }

    private boolean importChatMacros() {
        Path chatFile = SharedVariables.DIRECTORY.resolve("chatmacros.json");
        if (!Files.isRegularFile(chatFile)) return false;
        JsonElement root;
        try (Reader reader = Files.newBufferedReader(chatFile)) {
            root = GSON.fromJson(reader, JsonElement.class);
        } catch (IOException e) {
            LOGGER.error("Error importing chat macros", e);
            return false;
        }
        if (root == null || !root.isJsonArray()) return false;
        Set<String> importedNames = new HashSet<>();
        for (JsonElement el : root.getAsJsonArray()) {
            if (!el.isJsonObject()) continue;
            JsonObject chat = el.getAsJsonObject();
            if (!chat.has("name") || chat.get("name").isJsonNull()) continue;
            String name = chat.get("name").getAsString();
            int key = chat.has("keyCode") && !chat.get("keyCode").isJsonNull() ? chat.get("keyCode").getAsInt() : GLFW.GLFW_KEY_UNKNOWN;
            List<MacroAction> actions = new ArrayList<>();
            if (chat.has("messages") && chat.get("messages").isJsonArray()) {
                for (JsonElement msgEl : chat.getAsJsonArray("messages")) {
                    if (!msgEl.isJsonObject()) continue;
                    JsonObject msg = msgEl.getAsJsonObject();
                    if (!msg.has("text") || msg.get("text").isJsonNull()) continue;
                    String text = msg.get("text").getAsString();
                    int delay = msg.has("delayMs") && !msg.get("delayMs").isJsonNull() ? msg.get("delayMs").getAsInt() : 0;
                    if (text.isEmpty()) {
                        actions.add(MacroAction.waitMs(delay));
                    } else if (text.startsWith("/")) {
                        actions.add(MacroAction.sendCommand(text.substring(1)).withSinceLastMs(delay));
                    } else {
                        actions.add(MacroAction.sendChat(text).withSinceLastMs(delay));
                    }
                }
            }
            String base = name.isBlank() ? "macro" : normalizeName(name.replace('/', '-').replace('\\', '-').replaceAll("\\p{Cc}", "-"));
            String target = base;
            for (int suffix = 2; ; suffix++) {
                Macro macro = new Macro(target, key, actions, null, MACRO_VERSION);
                if (!importedNames.contains(target) && macro.equals(registeredMacros.get(target))) break;
                if (!isNameTaken(target)) {
                    if (!saveMacroToDisk(macro)) return false;
                    registeredMacros.put(target, macro);
                    break;
                }
                target = base + "-" + suffix;
            }
            importedNames.add(target);
        }
        return true;
    }

    private void archiveChatMacros() {
        Path chatFile = SharedVariables.DIRECTORY.resolve("chatmacros.json");
        try {
            Files.move(chatFile, chatFile.resolveSibling("chatmacros.json.migrated"), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            LOGGER.error("Error archiving chat macros", e);
        }
    }

    public void syncMacroKeybinds() {
        List<String> toRemove = KeybindManager.getRegisteredKeybinds().keySet().stream()
            .filter(key -> key.startsWith("Macro: "))
            .toList();
        toRemove.forEach(KeybindManager::unregisterKeybind);

        for (Macro macro : registeredMacros.values()) {
            String keybindName = "Macro: " + macro.name();

            // resolve by name: the registry entry is replaced whenever the macro is edited
            Keybind keybind = new Keybind(keybindName, macro.key()) {
                @Override
                public void onPress() {
                    toggleMacro(macro.name());
                }

                @Override
                public void setKeyCode(int keyCode) {
                    super.setKeyCode(keyCode);
                    setMacroKey(macro.name(), keyCode);
                }
            };

            KeybindManager.registerKeybind(keybind);
        }
    }

    public void checkScreen(Screen screen) {
        if (waitingForTargetGui && matchesTargetGui(screen)) startRecording();
    }

    private boolean matchesTargetGui(@Nullable Screen screen) {
        return screen instanceof AbstractContainerScreen<?>
            && screen.getTitle().getString().toLowerCase(Locale.ROOT).contains(targetGuiName.toLowerCase(Locale.ROOT));
    }

    public void recordClick(int slotId, ContainerInput type, int button) {
        if (!isRecording) return;
        currentClicks.add(stampElapsed(MacroAction.click(slotId, type, button)));
    }

    public void recordAction(MacroAction action) {
        if (!isRecording) return;
        if (isGuiWait(action.kind()) && !currentClicks.isEmpty()
            && currentClicks.get(currentClicks.size() - 1).kind() == action.kind()) return;
        currentClicks.add(stampElapsed(action));
    }

    private static boolean isGuiWait(ActionKind kind) {
        return kind == ActionKind.WAIT_FOR_GUI || kind == ActionKind.WAIT_FOR_GUI_CLOSE;
    }

    private void resetRecordTracker() {
        recordTickCount = 0;
        prevAttack = prevUse = false;
        lookInit = false;
        lastLookTick = 0;
        prevScreenWasContainer = false;
    }

    public void recordTick() {
        if (!isRecording) return;
        if (mc.player == null) return;
        recordTickCount++;

        boolean attack = mc.options.keyAttack.isDown();
        if (attack && !prevAttack) recordAction(MacroAction.attack());
        prevAttack = attack;

        boolean use = mc.options.keyUse.isDown();
        if (use && !prevUse) recordAction(MacroAction.useItem());
        prevUse = use;

        if (includeMovement) recordLook();

        boolean container = mc.gui.screen() instanceof AbstractContainerScreen<?>;
        if (container && !prevScreenWasContainer) {
            recordAction(MacroAction.waitForGui(mc.gui.screen().getTitle().getString()));
        } else if (!container && prevScreenWasContainer) {
            recordAction(MacroAction.waitForGuiClose());
        }
        prevScreenWasContainer = container;
    }

    private void recordLook() {
        float yaw = mc.player.getYRot();
        float pitch = mc.player.getXRot();
        if (!lookInit) {
            prevYaw = yaw;
            prevPitch = pitch;
            lookInit = true;
        } else if (recordTickCount - lastLookTick >= 5
            && (Math.abs(yaw - prevYaw) > 2.0f || Math.abs(pitch - prevPitch) > 2.0f)) {
            prevYaw = yaw;
            prevPitch = pitch;
            lastLookTick = recordTickCount;
            recordAction(MacroAction.look(yaw, pitch));
        }
    }

    private MacroAction stampElapsed(MacroAction action) {
        long now = System.currentTimeMillis();
        long sinceLast = (lastActionTimestamp == 0) ? 0 : (now - lastActionTimestamp);
        lastActionTimestamp = now;
        return action.withSinceLastMs(sinceLast);
    }

    public void registerMacro(Macro macro) {
        if (registeredMacros.containsKey(macro.name())) return;
        registeredMacros.put(macro.name(), macro);
    }

    public void registerCloseGui() {
        if (!isRecording) return;

        MainCommand.sendMessage(Component.literal("Recording closed GUI."), true);
        recordAction(MacroAction.waitForGuiClose());
    }

    public void finalizeRecording() {
        if (waitingForTargetGui) {
            waitingForTargetGui = false;
            MainCommand.sendMessage(Component.literal("Cancelled the recording before its target GUI opened."), true);
            return;
        }
        if (!isRecording) {
            MainCommand.sendMessage(Component.literal("No macro recording is active."), true);
            return;
        }
        MainCommand.sendMessage(Component.literal("")
            .append(Component.literal("Ended").withStyle(ChatFormatting.RED))
            .append(Component.literal(" recording.")), true);
        isRecording = false;

        if (currentClicks.isEmpty()) {
            MainCommand.sendMessage(Component.literal("No actions recorded, macro was not saved."), true);
            return;
        }

        if (isNameTaken(currentMacroName)) {
            showRecordingNameTaken(currentMacroName);
            return;
        }
        Macro macro = new Macro(currentMacroName, GLFW.GLFW_KEY_UNKNOWN, new ArrayList<>(currentClicks), null, MACRO_VERSION);
        if (!saveMacroToDisk(macro)) {
            MainCommand.sendMessage(Component.literal("Could not save the recording."), true);
            return;
        }
        registeredMacros.put(macro.name(), macro);
        syncMacroKeybinds();
    }

    public boolean isValidMacroName(String name) {
        return name != null && !name.isBlank() && !name.contains("/") && !name.contains("\\")
            && name.chars().noneMatch(Character::isISOControl);
    }

    public static String normalizeName(String name) {
        return name.toLowerCase(Locale.ROOT).replaceAll("\\p{Zs}+", "-");
    }

    private boolean saveMacroToDisk(Macro macro) {
        if (!isValidMacroName(macro.name()) || !macro.name().equals(normalizeName(macro.name()))) return false;

        try {
            Files.createDirectories(MACRO_DIR);
            Path temporary = Files.createTempFile(MACRO_DIR, "macro-", ".tmp");
            try {
                try (Writer writer = Files.newBufferedWriter(temporary)) {
                    GSON.toJson(macro, writer);
                }
                Files.move(temporary, MACRO_DIR.resolve(macro.name() + ".json"),
                    StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } finally {
                Files.deleteIfExists(temporary);
            }
            return true;
        } catch (IOException e) {
            LOGGER.error("Error saving macro", e);
            return false;
        }
    }

    public boolean setMacroKey(String macroName, int keyCode) {
        Macro existing = getMacro(macroName);
        if (existing == null) return false;
        return setMacroKey(existing, keyCode);
    }

    public boolean setMacroKey(Macro existing, int keyCode) {
        Macro updated = new Macro(existing.name(), keyCode, existing.actions(), existing.description(), MACRO_VERSION, existing.code());
        if (!saveMacroToDisk(updated)) return false;
        registeredMacros.put(existing.name(), updated);
        return true;
    }

    public boolean setMacroDescription(String macroName, String description) {
        Macro existing = getMacro(macroName);
        if (existing == null) return false;

        Macro updated = new Macro(existing.name(), existing.key(), existing.actions(), description, MACRO_VERSION, existing.code());
        if (!saveMacroToDisk(updated)) return false;
        registeredMacros.put(existing.name(), updated);
        return true;
    }

    public List<String> validateMacro(String macroName) {
        List<String> problems = new ArrayList<>();
        Macro macro = getMacro(macroName);
        if (macro == null) {
            problems.add("Unknown macro: " + macroName);
            return problems;
        }
        if (macro.actions() == null || macro.actions().isEmpty()) {
            problems.add("Macro has no actions.");
            return problems;
        }
        int i = 0;
        for (MacroAction action : macro.actions()) {
            i++;
            if (action == null || action.kind() == null) {
                problems.add("Action " + i + " has no kind.");
                continue;
            }
            switch (action.kind()) {
                case SEND_CHAT, SEND_COMMAND, CONNECT -> {
                    if (action.text() == null || action.text().isBlank()) problems.add("Action " + i + " (" + action.kind().name().toLowerCase() + ") has no text.");
                }
                case WAIT_TICKS, WAIT_MS -> {
                    if (action.count() < 0 && action.sinceLastMs() < 0) problems.add("Action " + i + " (wait) has negative duration.");
                }
                default -> {}
            }
        }
        return problems;
    }

    public void createMacro(String name) {
        if (!isValidMacroName(name)) return;
        name = normalizeName(name);
        if (isNameTaken(name)) return;
        Macro macro = new Macro(name, GLFW.GLFW_KEY_UNKNOWN, new ArrayList<>(), null, MACRO_VERSION);
        if (!saveMacroToDisk(macro)) return;
        registeredMacros.put(macro.name(), macro);
        syncMacroKeybinds();
    }

    public boolean renameMacro(String oldName, String newName) {
        Macro existing = getMacro(oldName);
        if (existing == null) return false;
        return renameMacro(existing, newName);
    }

    public boolean renameMacro(Macro existing, String newName) {
        return saveMacroEdits(existing, newName, existing.actions(), existing.code());
    }

    public boolean saveMacroEdits(Macro existing, String newName, List<MacroAction> actions, String code) {
        return saveMacroEdits(existing, newName, existing.key(), actions, code);
    }

    public boolean saveMacroEdits(Macro existing, String newName, int key, List<MacroAction> actions, String code) {
        if (!isValidMacroName(newName) || !isValidMacroName(existing.name())) return false;
        newName = normalizeName(newName);
        String oldName = existing.name();
        boolean renamed = !oldName.equals(newName);
        Path newFile = MACRO_DIR.resolve(newName + ".json");
        if (renamed && (registeredMacros.containsKey(newName) || Files.exists(newFile))) return false;
        Macro updated = new Macro(newName, key, new ArrayList<>(actions), existing.description(), MACRO_VERSION, code);
        if (!saveMacroToDisk(updated)) return false;
        if (renamed) {
            try {
                Files.deleteIfExists(MACRO_DIR.resolve(oldName + ".json"));
            } catch (IOException e) {
                LOGGER.error("Failed to remove original macro after saving {}", newName, e);
                try {
                    Files.deleteIfExists(newFile);
                } catch (IOException cleanupError) {
                    LOGGER.error("Failed to remove replacement macro {}", newName, cleanupError);
                }
                return false;
            }
            registeredMacros.remove(oldName);
        }
        registeredMacros.put(newName, updated);
        syncMacroKeybinds();
        return true;
    }

    public boolean setMacroActions(String macroName, List<MacroAction> actions) {
        Macro existing = getMacro(macroName);
        if (existing == null) return false;
        return setMacroActions(existing, actions);
    }

    public boolean setMacroActions(Macro existing, List<MacroAction> actions) {
        return saveMacroEdits(existing, existing.name(), actions, null);
    }

    public void toggleMacro(String macroName) {
        Macro macro = getMacro(macroName);
        if (macro == null) return;
        toggleMacro(macro);
    }

    public void toggleMacro(Macro macro) {
        if (macro.actions().isEmpty()) {
            MainCommand.sendMessage(Component.literal("This macro has no actions. Add some in the macro editor first."), true);
            return;
        }
        if (MacroManager.isRunning() && MacroManager.getRunningName().equals(macro.name())) {
            MacroManager.stop();
            MainCommand.sendMessage(Component.literal("Macro ")
                .append(Component.literal(macro.name()).withStyle(ChatFormatting.AQUA))
                .append(" stopped."), true);
        } else {
            runMacro(macro);
            MainCommand.sendMessage(Component.literal("Macro ")
                .append(Component.literal(macro.name()).withStyle(ChatFormatting.AQUA))
                .append(" started."), true);
        }
    }

    public void runMacro(String name) {
        Macro macro = getMacro(name);
        if (macro == null) {
            LOGGER.warn("Macro not found.");
            return;
        }
        runMacro(macro);
    }

    public void runMacro(Macro macro) {
        List<MacroAction> actions = macro.actions;
        if (actions.isEmpty()) {
            LOGGER.warn("Empty macro.");
            return;
        }
        MacroManager.startMacro(macro);
    }

    public @Nullable Macro getMacro(String name) {
        Macro macro = registeredMacros.get(name);
        return macro != null || name == null ? macro : registeredMacros.get(normalizeName(name));
    }

    private List<Macro> deserializeMacros() {
        if (!Files.isDirectory(MACRO_DIR)) {
            return List.of();
        }

        try (Stream<Path> files = Files.list(MACRO_DIR)) {
            return files.filter(file -> file.getFileName().toString().endsWith(".json"))
                .map(Macros.getInstance()::deserializeMacro)
                .filter(Objects::nonNull)
                .toList();
        } catch (IOException e) {
            LOGGER.error("Error reading macro directory", e);
            return List.of();
        }
    }

    private @Nullable Macro deserializeMacro(Path file) {
        try (Reader reader = Files.newBufferedReader(file)) {
            return macroFromJson(GSON.fromJson(reader, JsonObject.class));
        } catch (IOException | RuntimeException e) {
            LOGGER.error("Error deserializing macro {}", file.getFileName(), e);
            return null;
        }
    }

    private @Nullable Macro macroFromJson(@Nullable JsonObject root) {
        if (root == null || !root.has("name")) return null;
        String name = root.get("name").getAsString();
        int fileVersion = root.has("version") && !root.get("version").isJsonNull() ? root.get("version").getAsInt() : 0;
        if (fileVersion > MACRO_VERSION) {
            incompatibleMacros.add(name);
            return null;
        }
        int key = root.has("key") ? root.get("key").getAsInt() : GLFW.GLFW_KEY_UNKNOWN;
        String description = root.has("description") && !root.get("description").isJsonNull() ? root.get("description").getAsString() : null;
        List<MacroAction> actions = new ArrayList<>();
        if (root.has("actions") && root.get("actions").isJsonArray()) {
            for (JsonElement el : root.getAsJsonArray("actions")) {
                if (!el.isJsonObject()) continue;
                JsonObject obj = el.getAsJsonObject();
                String kind = obj.has("kind") && !obj.get("kind").isJsonNull() ? obj.get("kind").getAsString() : null;
                if ("CLICK_SLOT_SPAM".equals(kind)) {
                    int slot = obj.has("slotId") ? obj.get("slotId").getAsInt() : -1;
                    int count = obj.has("count") ? obj.get("count").getAsInt() : 0;
                    int delay = obj.has("delay") ? obj.get("delay").getAsInt() : 0;
                    for (int i = 0; i < Math.max(0, count); i++) {
                        actions.add(MacroAction.click(slot, ContainerInput.PICKUP, 0).withSinceLastMs(i == 0 ? 0 : Math.max(0, delay)));
                    }
                } else if ("SAVE_AND_CLOSE_GUI".equals(kind)) {
                    actions.add(MacroAction.saveGui());
                    actions.add(MacroAction.closeGui());
                } else if ("WAIT".equals(kind)) {
                    LegacyAction action = GSON.fromJson(el, LegacyAction.class);
                    actions.add(MacroAction.waitMs(action.count()));
                } else {
                    actions.add(decodeAction(GSON, obj, kind, fileVersion));
                }
            }
        }
        String code = root.has("code") && root.get("code").isJsonPrimitive() && root.getAsJsonPrimitive("code").isString()
            ? root.get("code").getAsString() : null;
        return new Macro(name, key, actions, description, MACRO_VERSION, code);
    }

    private static MacroAction decodeAction(Gson gson, JsonObject object, String kind, int version) {
        ActionKind action = kind == null ? ActionKind.CLICK : ActionKind.valueOf(kind);
        if (version < 2) return migrateAction(action, gson.fromJson(object, LegacyAction.class));
        Arguments arguments = gson.fromJson(object.get("arguments"), action.argumentType);
        long delay = object.has("sinceLastMs") ? object.get("sinceLastMs").getAsLong() : 0;
        return new MacroAction(action, arguments, delay);
    }

    private static MacroAction migrateAction(ActionKind kind, LegacyAction old) {
        MacroAction action = switch (kind) {
            case CLICK -> old.slotId() == -19 ? MacroAction.waitForGuiClose()
                : MacroAction.click(old.slotId(), old.type() == null ? ContainerInput.PICKUP : old.type(), old.button());
            case PAUSE_PACKETS -> MacroAction.pausePackets(old.guiTitle());
            case RESUME_PACKETS -> MacroAction.resumePackets(old.guiTitle());
            case SAVE_GUI -> MacroAction.saveGui();
            case RESTORE_GUI -> MacroAction.restoreGui();
            case SEND_CHAT -> MacroAction.sendChat(old.text());
            case SEND_COMMAND -> MacroAction.sendCommand(old.text());
            case WAIT_TICKS -> MacroAction.waitTicks(old.count());
            case WAIT_MS -> MacroAction.waitMs(old.count());
            case LOOK -> MacroAction.look(old.yaw(), old.pitch());
            case USE_ITEM -> MacroAction.useItem();
            case ATTACK -> MacroAction.attack();
            case DISCONNECT -> MacroAction.disconnect(old.text());
            case CONNECT -> MacroAction.connect(old.text());
            case CLOSE_GUI -> MacroAction.closeGui();
            case WAIT_FOR_GUI -> MacroAction.waitForGui(old.text(), old.delay());
            case WAIT_FOR_GUI_CLOSE -> MacroAction.waitForGuiClose(old.delay());
            case WAIT_FOR_TELEPORT -> MacroAction.waitForTeleport(old.count(), old.delay());
        };
        return action.withSinceLastMs(old.sinceLastMs());
    }

    public @Nullable String exportJson(String name) {
        Macro macro = getMacro(name);
        return macro == null ? null : GSON.toJson(macro);
    }

    public boolean importJson(String name, String json) {
        if (!isValidMacroName(name)) return false;
        name = normalizeName(name);
        if (isNameTaken(name)) return false;

        try {
            Macro parsed = macroFromJson(GSON.fromJson(json, JsonObject.class));
            if (parsed == null) return false;

            Macro imported = new Macro(name, GLFW.GLFW_KEY_UNKNOWN, parsed.actions(), parsed.description(), MACRO_VERSION, parsed.code());
            if (!saveMacroToDisk(imported)) return false;
            registeredMacros.put(name, imported);
            syncMacroKeybinds();
            return true;
        } catch (Exception e) {
            LOGGER.error("Error importing macro", e);
            return false;
        }
    }

    public boolean deleteMacro(String name) {
        Macro existing = getMacro(name);
        if (existing == null) return false;
        return deleteMacro(existing);
    }

    public boolean deleteMacro(Macro macro) {
        String name = macro.name();
        if (!isValidMacroName(name)) return false;

        Path file = MACRO_DIR.resolve(name + ".json");
        try {
            if (Files.deleteIfExists(file)) {
                registeredMacros.remove(name);
                syncMacroKeybinds();
                LOGGER.info("Deleted macro: {}", name);
                return true;
            } else {
                LOGGER.warn("Macro not found: {}", name);
                return false;
            }
        } catch (IOException e) {
            LOGGER.error("Failed to delete macro", e);
            return false;
        }
    }
}
