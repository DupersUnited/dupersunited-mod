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

    public static final int MACRO_VERSION = 7;
    public static final Keybind RECORD_KEYBIND = new Keybind("Start Recording", GLFW.GLFW_KEY_UNKNOWN) {
        private long lastRecordTime;

        @Override
        public void onPress() {
            long now = System.currentTimeMillis();
            if (now - lastRecordTime < 1000) return;
            lastRecordTime = now;
            getInstance().prepareRecording(false);
        }
    };

    // wait actions time out after this many ticks (30s) unless the action carries its own timeout
    public static final int DEFAULT_WAIT_TIMEOUT_TICKS = 600;
    static final MacroTime DEFAULT_WAIT_TIMEOUT = MacroTime.ticks(DEFAULT_WAIT_TIMEOUT_TICKS);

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
        SEND_CHAT("send", "<message>", "Send chat or run a /command (also: say)", "\"Hello!\"", Text.class),
        SEND_COMMAND("command", "<command>", "Run a command (also: run command)", "\"/help\"", Text.class),
        WAIT_TICKS("wait", "<number> [minecraft] <unit>", "Wait for a duration (also: halt, sleep)", "2 seconds", Duration.class),
        WAIT_MS("waitms", "<ms>", "Wait milliseconds, rounded up to game ticks", "500", Duration.class),
        LOOK("look", "<yaw> <pitch>", "Set rotation", "0 0", Rotation.class),
        USE_ITEM("use", "", "Use the held item", "", NoArguments.class),
        ATTACK("attack", "", "Attack what is under the crosshair", "", NoArguments.class),
        DISCONNECT("disconnect", "[reason]", "Disconnect from the server", "", Text.class),
        CONNECT("connect", "<address>", "Connect to a server", "localhost", Text.class),
        CLOSE_GUI("close", "[the] [current] gui", "Close the current GUI", "gui", NoArguments.class),
        WAIT_FOR_GUI("wait for gui", "[title] [within <duration>]", "Wait for a new GUI to open", "\"Large Chest\" within 5 seconds", GuiWait.class),
        WAIT_FOR_GUI_CLOSE("wait for gui-close", "[within <duration>]", "Wait for the GUI to close", "within 5 seconds", GuiWait.class),
        WAIT_FOR_TELEPORT("wait for teleport", "[radius] [within <duration>]", "Wait for a teleport", "within 5 seconds", TeleportWait.class),
        IF("if", "<boolean expression> {", "Run a block if the expression is true", "held item is \"minecraft:stick\" {\n    say \"Holding a stick\"\n}", Condition.class),
        ELSE("} else {", "", "Run the alternative block", "", NoArguments.class),
        END_IF("}", "", "End a block", "", NoArguments.class),
        WAIT_UNTIL("wait until", "<expression> [within <duration>]", "Wait for an expression to become true", "gui is closed within 5 seconds", ExpressionWait.class),
        REPEAT("repeat", "<count> times {", "Repeat a block up to 1000 times", "3 times {\n    notify \"Again\"\n}", Repeat.class),
        SET_NUMBER("set", "<variable> to <value>", "Store a number or text for this run", "{roll} to random 1 to 6", Assignment.class),
        NOTIFY("notify", "<text>", "Show a local message; %expression% inserts a value", "\"Selected slot: %selected hotbar slot%\"", Text.class),
        STOP("stop", "[reason]", "Stop the current macro", "", Text.class),
        BREAK("break", "", "Exit the innermost repeat block", "", NoArguments.class),
        CONTINUE("continue", "", "Skip to the next iteration of the innermost repeat block", "", NoArguments.class);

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

    public sealed interface Arguments permits NoArguments, Click, Duration, Rotation, Text, Gui, GuiWait, TeleportWait, Condition, ExpressionWait, Repeat, Assignment {}
    public record NoArguments() implements Arguments {}
    public record Click(int slot, ContainerInput type, int button) implements Arguments {}
    public record Duration(MacroTime time) implements Arguments {
        public Duration { Objects.requireNonNull(time, "Missing duration"); }
    }
    public record Rotation(float yaw, float pitch) implements Arguments {}
    public record Text(String value) implements Arguments {}
    public enum BooleanExpression { TRUE, FALSE, HOLDING, GUI_TITLE, EXPRESSION }
    public record Condition(BooleanExpression expression, String operand, boolean negated) implements Arguments {
        public Condition {
            Objects.requireNonNull(expression, "Missing boolean expression");
            if (expression == BooleanExpression.HOLDING || expression == BooleanExpression.GUI_TITLE) {
                Objects.requireNonNull(operand, "Missing expression operand");
            }
            if (expression == BooleanExpression.EXPRESSION) MacroExpressions.bool(operand);
        }
    }
    public record ExpressionWait(String expression, MacroTime timeout) implements Arguments {
        public ExpressionWait {
            MacroExpressions.bool(expression);
            Objects.requireNonNull(timeout, "Missing timeout");
        }
    }
    public record Repeat(int count) implements Arguments {
        public Repeat {
            if (count < 0 || count > 1000) throw new IllegalArgumentException("Repeat count must be between 0 and 1000");
        }
    }
    public record Assignment(String name, String expression) implements Arguments {
        public Assignment {
            if (!MacroExpressions.isVariable(name)) throw new IllegalArgumentException("Use a variable name like {roll}");
            MacroExpressions.value(expression);
        }
    }
    public record Gui(String title) implements Arguments {}
    public record GuiWait(String title, MacroTime timeout) implements Arguments {
        public GuiWait { Objects.requireNonNull(timeout, "Missing timeout"); }
    }
    public record TeleportWait(int radius, MacroTime timeout) implements Arguments {
        public TeleportWait { Objects.requireNonNull(timeout, "Missing timeout"); }
    }

    private record LegacyAction(int slotId, ContainerInput type, int button, int count, int delay, String guiTitle,
                                long sinceLastMs, String text, float yaw, float pitch) {}

    public record MacroAction(ActionKind kind, Arguments arguments, long sinceLastMs) {
        public MacroAction {
            if (!kind.argumentType.isInstance(arguments)) throw new IllegalArgumentException("Invalid arguments for " + kind);
        }
        public MacroTime timeout() {
            return switch (arguments) {
                case GuiWait wait -> wait.timeout();
                case ExpressionWait wait -> wait.timeout();
                case TeleportWait wait -> wait.timeout();
                default -> DEFAULT_WAIT_TIMEOUT;
            };
        }

        public int slotId() { return arguments instanceof Click click ? click.slot() : -1; }
        public ContainerInput type() { return arguments instanceof Click click ? click.type() : null; }
        public int button() { return arguments instanceof Click click ? click.button() : 0; }
        public int count() {
            return switch (arguments) {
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
            return waitFor(MacroTime.ticks(Math.max(0, ticks)));
        }

        public static MacroAction waitFor(MacroTime time) {
            return new MacroAction(ActionKind.WAIT_TICKS, new Duration(time), 0);
        }

        public static MacroAction waitMs(int ms) {
            return new MacroAction(ActionKind.WAIT_MS, new Duration(new MacroTime(Math.max(0, ms), MacroTime.Unit.MILLISECOND)), 0);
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
            return waitForGui(title, legacyTimeout(timeoutTicks));
        }

        public static MacroAction waitForGui(String title, MacroTime timeout) {
            return new MacroAction(ActionKind.WAIT_FOR_GUI, new GuiWait(title, timeout), 0);
        }

        public static MacroAction waitForGuiClose() {
            return waitForGuiClose(DEFAULT_WAIT_TIMEOUT_TICKS);
        }

        public static MacroAction waitForGuiClose(int timeoutTicks) {
            return waitForGuiClose(legacyTimeout(timeoutTicks));
        }

        public static MacroAction waitForGuiClose(MacroTime timeout) {
            return new MacroAction(ActionKind.WAIT_FOR_GUI_CLOSE, new GuiWait(null, timeout), 0);
        }

        public static MacroAction waitForTeleport(int radius) {
            return waitForTeleport(radius, DEFAULT_WAIT_TIMEOUT_TICKS);
        }

        public static MacroAction waitForTeleport(int radius, int timeoutTicks) {
            return waitForTeleport(radius, legacyTimeout(timeoutTicks));
        }

        public static MacroAction waitForTeleport(int radius, MacroTime timeout) {
            return new MacroAction(ActionKind.WAIT_FOR_TELEPORT, new TeleportWait(Math.max(0, radius), timeout), 0);
        }

        private static MacroTime legacyTimeout(int ticks) {
            return ticks > 0 ? MacroTime.ticks(ticks) : DEFAULT_WAIT_TIMEOUT;
        }

        public MacroAction withSinceLastMs(long ms) {
            return new MacroAction(kind, arguments, ms);
        }
    }

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private final Path MACRO_DIR = SharedVariables.DIRECTORY.resolve("macros");
    public static final String FILE_EXTENSION = ".macro";
    private static final String METADATA = "# macro-meta ";

    public Path macroFolder() throws IOException {
        return Files.createDirectories(MACRO_DIR);
    }

    private Path sourceFile(String name) { return MACRO_DIR.resolve(name + FILE_EXTENSION); }
    private Path legacyFile(String name) { return MACRO_DIR.resolve(name + ".json"); }

    public boolean isRecording = false;

    private String currentMacroName = "";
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

    public boolean prepareRecording(boolean includeMovement) {
        if (isRecording) {
            MainCommand.sendMessage("Finish the current recording with /du macro finish first.", true);
            return false;
        }
        int i = 1;
        while (isNameTaken("recording-" + i)) i++;
        currentMacroName = "recording-" + i;
        this.includeMovement = includeMovement;
        currentClicks.clear();
        lastActionTimestamp = 0;
        resetRecordTracker();

        Screen screen = mc.gui.screen();
        isRecording = true;
        MainCommand.sendMessage("Recording macro " + currentMacroName + ". Use /du macro finish to end the recording.", true);
        if (screen instanceof AbstractContainerScreen<?>) mc.gui.setScreen(screen);
        return true;
    }

    private void showRecordingNameTaken(String name) {
        MainCommand.sendMessage("Macro " + name + " already exists. Delete it before recording a new one with that name.", true);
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
        return registeredMacros.containsKey(name) || Files.exists(sourceFile(name)) || Files.exists(legacyFile(name));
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
                Macro existing = registeredMacros.get(target);
                if (!importedNames.contains(target) && existing != null && existing.key() == key && existing.description() == null
                    && sourceForEditor(macro).equals(sourceForEditor(existing))) break;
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
                    if (setMacroKey(macro.name(), keyCode)) super.setKeyCode(keyCode);
                }
            };

            KeybindManager.registerKeybind(keybind);
        }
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
                Files.writeString(temporary, encodeSource(macro));
                Files.move(temporary, sourceFile(macro.name()),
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

    public static String sourceForEditor(Macro macro) {
        if (macro.actions().isEmpty() && macro.code() != null) return macro.code();
        return MacroCode.restoreDraft(macro.code(), macro.actions());
    }

    private static String encodeSource(Macro macro) {
        JsonObject metadata = new JsonObject();
        if (macro.key() != GLFW.GLFW_KEY_UNKNOWN) metadata.addProperty("key", macro.key());
        if (macro.description() != null) metadata.addProperty("description", macro.description());
        String header = metadata.isEmpty() ? "" : METADATA + metadata + "\n";
        return header + sourceForEditor(macro);
    }

    private boolean sourceIsCurrent(Macro existing) {
        Path file = sourceFile(existing.name());
        if (!Files.exists(file)) return Files.exists(legacyFile(existing.name()));
        Macro onDisk = deserializeSource(file);
        return onDisk != null && Objects.equals(sourceForEditor(onDisk), sourceForEditor(existing))
            && onDisk.key() == existing.key() && Objects.equals(onDisk.description(), existing.description());
    }

    public boolean setMacroKey(String macroName, int keyCode) {
        Macro existing = getMacro(macroName);
        if (existing == null) return false;
        return setMacroKey(existing, keyCode);
    }

    public boolean setMacroKey(Macro existing, int keyCode) {
        if (!sourceIsCurrent(existing)) return false;
        Macro updated = new Macro(existing.name(), keyCode, existing.actions(), existing.description(), MACRO_VERSION, existing.code());
        if (!saveMacroToDisk(updated)) return false;
        registeredMacros.put(existing.name(), updated);
        return true;
    }

    public boolean setMacroDescription(String macroName, String description) {
        Macro existing = getMacro(macroName);
        if (existing == null || !sourceIsCurrent(existing)) return false;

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
        Path newFile = sourceFile(newName);
        if (renamed && isNameTaken(newName)) return false;
        Path original = sourceFile(oldName);
        if (!sourceIsCurrent(existing)) return false;
        Macro updated = new Macro(newName, key, new ArrayList<>(actions), existing.description(), MACRO_VERSION, code);
        if (!saveMacroToDisk(updated)) return false;
        if (renamed) {
            try {
                Files.deleteIfExists(legacyFile(oldName));
                Files.deleteIfExists(original);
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
            List<Path> paths = files.filter(Files::isRegularFile).sorted().toList();
            Map<String, Macro> macros = new LinkedHashMap<>();
            for (Path file : paths) {
                if (!file.getFileName().toString().endsWith(FILE_EXTENSION)) continue;
                Macro macro = deserializeSource(file);
                if (macro != null) macros.put(macro.name(), macro);
            }
            for (Path file : paths) {
                if (!file.getFileName().toString().endsWith(".json")) continue;
                Macro legacy = deserializeMacro(file);
                if (legacy == null || !isValidMacroName(legacy.name()) || macros.containsKey(legacy.name())) continue;
                Macro macro = legacy;
                String source = sourceForEditor(legacy);
                if (!Files.exists(sourceFile(legacy.name())) && MacroCode.parse(source).ok() && saveMacroToDisk(legacy)) {
                    Macro converted = deserializeSource(sourceFile(legacy.name()));
                    if (converted != null) {
                        macro = converted;
                        try {
                            Files.move(file, file.resolveSibling(file.getFileName() + ".bak"));
                        } catch (IOException e) {
                            LOGGER.warn("Could not archive legacy macro {}", file.getFileName(), e);
                        }
                    }
                }
                macros.put(macro.name(), macro);
            }
            return List.copyOf(macros.values());
        } catch (IOException e) {
            LOGGER.error("Error reading macro directory", e);
            return List.of();
        }
    }

    private @Nullable Macro deserializeSource(Path file) {
        String filename = file.getFileName().toString();
        String name = filename.substring(0, filename.length() - FILE_EXTENSION.length());
        if (!isValidMacroName(name)) return null;
        try {
            return decodeSource(name, Files.readString(file));
        } catch (IOException | RuntimeException e) {
            LOGGER.error("Error reading macro {}", filename, e);
            return null;
        }
    }

    private static Macro decodeSource(String name, String source) {
        int key = GLFW.GLFW_KEY_UNKNOWN;
        String description = null;
        if (source.startsWith(METADATA)) {
            int newline = source.indexOf('\n');
            int end = newline >= 0 ? newline : source.length();
            JsonObject metadata = GSON.fromJson(source.substring(METADATA.length(), end), JsonObject.class);
            if (metadata.has("key")) key = metadata.get("key").getAsInt();
            if (metadata.has("description")) description = metadata.get("description").getAsString();
            source = source.substring(newline >= 0 ? newline + 1 : end);
        }
        MacroCode.Result parsed = MacroCode.parse(source);
        return new Macro(name, key, parsed.ok() ? parsed.actions() : List.of(), description, MACRO_VERSION, source);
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
        var branches = MacroCode.branches(actions);
        if (branches.error() != null) throw new IllegalArgumentException(branches.error());
        return new Macro(name, key, actions, description, MACRO_VERSION, code);
    }

    private static MacroAction decodeAction(Gson gson, JsonObject object, String kind, int version) {
        ActionKind action = kind == null ? ActionKind.CLICK : ActionKind.valueOf(kind);
        if (version < 2) return migrateAction(action, gson.fromJson(object, LegacyAction.class));
        long delay = object.has("sinceLastMs") ? object.get("sinceLastMs").getAsLong() : 0;
        JsonObject data = object.getAsJsonObject("arguments");
        if (version == 2) {
            MacroAction migrated = switch (action) {
                case WAIT_TICKS -> MacroAction.waitTicks(data.get("amount").getAsInt());
                case WAIT_MS -> MacroAction.waitMs(data.get("amount").getAsInt());
                case WAIT_FOR_GUI -> MacroAction.waitForGui(data.has("title") ? data.get("title").getAsString() : null, data.get("timeoutTicks").getAsInt());
                case WAIT_FOR_GUI_CLOSE -> MacroAction.waitForGuiClose(data.get("timeoutTicks").getAsInt());
                case WAIT_FOR_TELEPORT -> MacroAction.waitForTeleport(data.get("radius").getAsInt(), data.get("timeoutTicks").getAsInt());
                default -> null;
            };
            if (migrated != null) return migrated.withSinceLastMs(delay);
        }
        if (version < 6 && (action == ActionKind.WAIT_UNTIL || action == ActionKind.IF && data.has("expression")
            && data.get("expression").getAsString().equals("EXPRESSION"))) {
            String key = action == ActionKind.IF ? "operand" : "expression";
            data.addProperty(key, MacroExpressions.migrateHolding(data.get(key).getAsString()));
        }
        Arguments arguments = gson.fromJson(data, action.argumentType);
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
            case IF, ELSE, END_IF, WAIT_UNTIL, REPEAT, SET_NUMBER, NOTIFY, STOP, BREAK, CONTINUE -> throw new IllegalArgumentException("Action requires typed arguments");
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

        try {
            boolean legacyDeleted = Files.deleteIfExists(legacyFile(name));
            if (Files.deleteIfExists(sourceFile(name)) || legacyDeleted) {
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
