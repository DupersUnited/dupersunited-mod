package wtf.dupers.dupersunited.features.macros;

import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import wtf.dupers.dupersunited.commands.MainCommand;
import wtf.dupers.dupersunited.features.ModSettings;
import wtf.dupers.dupersunited.features.glitchutils.*;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import static wtf.dupers.dupersunited.MainClient.mc;

public class MacroManager {

    private static List<Macros.MacroAction> activeSequence = new ArrayList<>();
    private static int[] branchTargets = new int[0];
    private static final ArrayDeque<Integer> loopIndices = new ArrayDeque<>();
    private static final HashMap<String, Object> variables = new HashMap<>();
    private static final HashMap<String, MacroExpressions.BooleanValue> conditions = new HashMap<>();
    private static final HashMap<String, MacroExpressions.Value> values = new HashMap<>();
    private static final HashMap<String, MacroExpressions.Value> messages = new HashMap<>();
    private static final MacroExpressions.Context expressionContext = new MacroExpressions.Context() {
        public String guiTitle() { return mc.gui.screen() == null ? null : mc.gui.screen().getTitle().getString(); }

        public String heldItem() {
            var stack = mc.player.getMainHandItem();
            return stack.isEmpty() ? "" : BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
        }

        public int itemCount(String item) {
            int count = 0;
            for (var stack : mc.player.getInventory().getNonEquipmentItems()) {
                if (isItem(stack, item)) count += stack.getCount();
            }
            return count;
        }

        public int loopIndex() {
            if (loopIndices.isEmpty()) throw new IllegalArgumentException("loop index is only available inside repeat");
            return loopIndices.peek();
        }

        public Object variable(String name) {
            Object value = variables.get(name);
            if (value == null) throw new IllegalArgumentException("Variable " + name + " has not been set");
            return value;
        }

        public boolean isSet(String name) { return variables.containsKey(name); }

        public String slotItem(int slot) {
            if (!(mc.gui.screen() instanceof AbstractContainerScreen<?> screen) || slot >= screen.getMenu().slots.size()) return null;
            ItemStack stack = screen.getMenu().getSlot(slot).getItem();
            return stack.isEmpty() ? "" : BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
        }

        public int selectedSlot() { return mc.player.getInventory().getSelectedSlot(); }
        public double health() { return mc.player.getHealth(); }
        public int hunger() { return mc.player.getFoodData().getFoodLevel(); }
        public boolean onGround() { return mc.player.onGround(); }
        public String serverAddress() {
            ServerData server = mc.getCurrentServer();
            return server == null ? "" : server.ip;
        }

        public String dimension() { return mc.level == null ? "" : mc.level.dimension().identifier().toString(); }
        public boolean singleplayer() { return mc.hasSingleplayerServer(); }
    };
    private static int currentIndex = -1;
    private static List<Integer> sourceLines = List.of();
    private static String runningMacroName = "";

    private static long lastActionTick = 0;
    private static long lastActionNanos;
    private static long pausedAtNanos;
    private static long tickCount = 0;
    private static int lastSyncId = -1;
    private static boolean paused = false;
    private static boolean stepOnce = false;
    private static int lastLoggedIndex = -1;
    private static boolean verboseChat = false;

    private static int teleportSeq = 0;
    private static int teleportSeqAtAction = 0;
    private static double lastTeleportDistance = 0;

    static long msToTicks(long ms) {
        return Math.max(1, ms / 50 + (ms % 50 > 0 ? 1 : 0));
    }

    private static boolean actionReady(Macros.MacroAction action) {
        long ticks = tickCount - lastActionTick;
        if (action.sinceLastMs() > 0 && ticks < msToTicks(action.sinceLastMs())) return false;
        if (!(action.arguments() instanceof Macros.Duration duration)) return true;
        if (action.kind() == Macros.ActionKind.WAIT_MS) return ticks >= msToTicks((long) duration.time().amount());
        return duration.time().elapsed(ticks, System.nanoTime() - lastActionNanos);
    }

    public static boolean startVerboseChatMacro(Macros.Macro macro) {
        if (macro.actions().isEmpty() || !isChatOnly(macro.actions())) return false;
        startMacro(macro);
        verboseChat = true;
        return true;
    }

    public static boolean isChatOnly(List<Macros.MacroAction> steps) {
        for (Macros.MacroAction action : steps) {
            switch (action.kind()) {
                case SEND_CHAT, WAIT_TICKS, WAIT_MS, IF, ELSE, END_IF, WAIT_UNTIL, REPEAT, SET_NUMBER, NOTIFY, STOP, BREAK, CONTINUE -> {}
                default -> { return false; }
            }
        }
        return true;
    }

    public static void startMacro(Macros.Macro macro) {
        List<Macros.MacroAction> steps = macro.actions();
        var branches = MacroCode.branches(steps);
        if (branches.error() != null) {
            MainCommand.sendMessage(Component.literal(branches.error()).withStyle(ChatFormatting.RED), true);
            return;
        }
        branchTargets = branches.targets();
        clearExpressions();
        verboseChat = false;
        runningMacroName = macro.name();
        activeSequence = new ArrayList<>(steps);
        var lines = MacroCode.parse(MacroCode.restoreDraft(macro.code(), steps)).lines();
        sourceLines = lines.size() == steps.size() ? lines : List.of();
        currentIndex = 0;
        lastLoggedIndex = -1;
        paused = false;
        stepOnce = false;
        lastActionTick = tickCount;
        lastActionNanos = System.nanoTime();
        teleportSeqAtAction = teleportSeq;
        lastSyncId = mc.gui.screen() instanceof AbstractContainerScreen<?> screen
            ? screen.getMenu().containerId
            : -1;
    }

    public static void onTeleport(double distance) {
        teleportSeq++;
        lastTeleportDistance = distance;
    }

    public static void stop() {
        clearExpressions();
        currentIndex = -1;
        lastLoggedIndex = -1;
        activeSequence.clear();
        runningMacroName = "";
        paused = false;
        stepOnce = false;
    }

    private static void clearExpressions() {
        loopIndices.clear();
        variables.clear();
        conditions.clear();
        values.clear();
        messages.clear();
    }

    public static void pause() {
        if (isRunning() && (!paused || stepOnce)) {
            pausedAtNanos = System.nanoTime();
            paused = true;
            stepOnce = false;
        }
    }

    public static void resume() {
        if (paused && !stepOnce) lastActionNanos += System.nanoTime() - pausedAtNanos;
        paused = false;
        stepOnce = false;
    }

    public static void step() {
        if (currentIndex != -1) {
            if (paused && !stepOnce) lastActionNanos += System.nanoTime() - pausedAtNanos;
            paused = true;
            stepOnce = true;
        }
    }

    public static boolean isPaused() {
        return paused && currentIndex != -1;
    }

    public static boolean isRunning() {
        return currentIndex != -1;
    }

    public static String getRunningName() {
        return runningMacroName;
    }

    public static String getRunStatus() {
        if (!isRunning()) return "Idle";
        if (currentIndex >= activeSequence.size()) return "Finishing";
        String state = paused && !stepOnce ? "Paused" : switch (activeSequence.get(currentIndex).kind()) {
            case CLICK, WAIT_FOR_GUI -> "Waiting for GUI";
            case WAIT_FOR_GUI_CLOSE -> "Waiting for GUI to close";
            case WAIT_FOR_TELEPORT -> "Waiting for teleport";
            case WAIT_MS, WAIT_TICKS, WAIT_UNTIL -> "Waiting";
            default -> "Running";
        };
        return state + " · " + stepLocation();
    }

    private static String stepLocation() {
        return currentIndex < sourceLines.size() ? "line " + sourceLines.get(currentIndex)
            : "step " + (currentIndex + 1) + "/" + activeSequence.size();
    }

    public static void tick() {
        if (currentIndex == -1) return;

        if (mc.player == null || mc.gameMode == null) {
            stop();
            return;
        }

        if (currentIndex >= activeSequence.size()) {
            MainCommand.sendMessage(Component.literal("Macro ")
                .append(Component.literal(runningMacroName).withStyle(ChatFormatting.AQUA))
                .append(Component.literal(" has "))
                .append(Component.literal("completed").withStyle(ChatFormatting.GREEN))
                .append(Component.literal("!")), true);
            stop();
            return;
        }

        if (paused && !stepOnce) return;
        tickCount++;

        Macros.MacroAction action = activeSequence.get(currentIndex);

        if (!actionReady(action)) return;

        //DEBUG TOOLS
        if (lastLoggedIndex != currentIndex) {
            lastLoggedIndex = currentIndex;

            if (ModSettings.showDebugMessages.getValue()) {
                int stepNumber = currentIndex + 1;
                int total = activeSequence.size();

                MainCommand.sendMessage(
                    Component.literal("[Debug] ")
                        .withStyle(ChatFormatting.DARK_GRAY)
                        .append(Component.literal(runningMacroName + " ").withStyle(ChatFormatting.AQUA))
                        .append(Component.literal("[" + stepNumber + "/" + total + "] ").withStyle(ChatFormatting.YELLOW))
                        .append(Component.literal(action.kind().name()).withStyle(ChatFormatting.GREEN))
                        .append(action.slotId() != -1 ? Component.literal(" (Slot: " + action.slotId() + ")").withStyle(ChatFormatting.GRAY) : Component.empty())
                        .append(action.text() != null && !action.text().isEmpty() ? Component.literal(" \"" + action.text() + "\"").withStyle(ChatFormatting.GRAY) : Component.empty()),
                    true
                );
            }
        }

        switch (action.kind()) {
            case IF -> {
                try {
                    if (!matches((Macros.Condition) action.arguments())) currentIndex = branchTargets[currentIndex] - 1;
                } catch (IllegalArgumentException e) {
                    failExpression(e);
                    return;
                }
                advance();
            }
            case ELSE -> {
                currentIndex = branchTargets[currentIndex] - 1;
                advance();
            }
            case END_IF -> {
                int start = branchTargets[currentIndex] - 1;
                if (start >= 0) finishIteration(start);
                advance();
            }
            case BREAK -> {
                loopIndices.pop();
                currentIndex = branchTargets[branchTargets[currentIndex]] - 1;
                advance();
            }
            case CONTINUE -> {
                int start = branchTargets[currentIndex];
                currentIndex = branchTargets[start] - 1;
                finishIteration(start);
                advance();
            }
            case REPEAT -> {
                if (((Macros.Repeat) action.arguments()).count() == 0) currentIndex = branchTargets[currentIndex] - 1;
                else loopIndices.push(1);
                advance();
            }
            case WAIT_UNTIL -> {
                try {
                    if (evaluate(((Macros.ExpressionWait) action.arguments()).expression())) advance();
                    else waitTimedOut(action);
                } catch (IllegalArgumentException e) {
                    failExpression(e);
                }
            }
            case SET_NUMBER -> {
                var set = (Macros.Assignment) action.arguments();
                try {
                    Object value = values.computeIfAbsent(set.expression(), MacroExpressions::value).get(expressionContext);
                    variables.put(set.name(), value);
                    advance();
                } catch (IllegalArgumentException e) {
                    failExpression(e);
                }
            }
            case NOTIFY -> {
                try {
                    String text = messages.computeIfAbsent(action.text(), MacroExpressions::message).get(expressionContext).toString();
                    MainCommand.sendMessage(Component.literal(text), false);
                    advance();
                } catch (IllegalArgumentException e) {
                    failExpression(e);
                }
            }
            case STOP -> {
                if (action.text() != null && !action.text().isBlank()) MainCommand.sendMessage(Component.literal(action.text()), true);
                stop();
            }
            case CLICK -> {
                if (!(mc.gui.screen() instanceof AbstractContainerScreen<?> screen)) {
                    return;
                }

                    int slotId = action.slotId();
                    int maxSlots = screen.getMenu().slots.size();

                lastSyncId = screen.getMenu().containerId;

                if ((slotId < 0 && slotId != -999) || slotId >= maxSlots) {
                    if (ModSettings.showDebugMessages.getValue()) {
                        MainCommand.sendMessage(Component.literal("[DEBUG ERR] ")
                            .withStyle(ChatFormatting.RED)
                            .append(Component.literal("Invalid Slot ID " + slotId + " for menu size " + maxSlots + ". Skipping.")), true);
                    }
                    advance();
                    return;
                }

                mc.gameMode.handleContainerInput(
                    screen.getMenu().containerId,
                    action.slotId(),
                    action.button(),
                    action.type(),
                    mc.player
                );

                advance();
            }
            case PAUSE_PACKETS -> {
                String expectedTitle = action.guiTitle();

                if (expectedTitle != null && !expectedTitle.isEmpty()) {
                    if (mc.gui.screen() instanceof AbstractContainerScreen<?> screen) {
                        String currentTitle = screen.getTitle().getString();
                        if (currentTitle.toLowerCase().contains(expectedTitle.toLowerCase())) {
                            GuiPacketDelayManager.pause(expectedTitle);
                            advance();
                        }
                    } else {
                        GuiPacketDelayManager.pause(expectedTitle);
                        advance();
                    }
                } else {
                    GuiPacketDelayManager.pause();
                    advance();
                }
            }
            case RESUME_PACKETS -> {
                GuiPacketDelayManager.resume();
                advance();
            }
            case SAVE_GUI -> {
                SaveGuiManager.saveGui();
                advance();
            }
            case RESTORE_GUI -> {
                SaveGuiManager.restoreGui();
                advance();
            }
            case SEND_CHAT, SEND_COMMAND -> {
                String text = action.text();
                boolean chat = action.kind() == Macros.ActionKind.SEND_CHAT;
                if (chat && text != null) logChatStep("chat " + text);
                advance();
                if (mc.getConnection() != null && text != null) {
                    String input = chat || text.startsWith(".") ? text : "/" + text;
                    new ChatScreen("", false).handleChatInput(input, true);
                }
            }
            case WAIT_TICKS, WAIT_MS -> {
                logChatStep(MacroCode.toLine(action));
                advance();
            }
            case LOOK -> {
                mc.player.setYRot(action.yaw());
                mc.player.setXRot(action.pitch());
                advance();
            }
            case USE_ITEM -> {
                mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND);
                advance();
            }
            case ATTACK -> {
                if (mc.crosshairPickEntity instanceof Entity target) {
                    mc.gameMode.attack(mc.player, target);
                } else {
                    mc.options.keyAttack.setDown(true);
                    mc.options.keyAttack.setDown(false);
                }
                advance();
            }
            case DISCONNECT -> {
                if (mc.getConnection() != null) {
                    String reason = action.text() == null || action.text().isBlank() ? "Macro disconnect" : action.text();
                    mc.getConnection().getConnection().disconnect(Component.literal(reason));
                }
                advance();
            }
            case CONNECT -> {
                if (action.text() != null && !action.text().isBlank()) {
                    String address = action.text().trim();
                    mc.execute(() -> {
                        try {
                            ServerData info = new ServerData("Macro", address, ServerData.Type.OTHER);
                            ServerAddress parsed = ServerAddress.parseString(address);
                            ConnectScreen.startConnecting(new JoinMultiplayerScreen(new TitleScreen()), mc, parsed, info, false, null);
                        } catch (Exception ignored) {}
                    });
                }
                advance();
            }
            case CLOSE_GUI -> {
                mc.gui.setScreen(null);
                advance();
            }
            case WAIT_FOR_GUI -> {
                if (waitTimedOut(action)) return;
                if (!(mc.gui.screen() instanceof AbstractContainerScreen<?> screen)) return;
                if (screen.getMenu().containerId <= lastSyncId) return;
                String want = action.text();
                if (want != null && !want.isBlank() && !screen.getTitle().getString().toLowerCase(Locale.ROOT).contains(want.toLowerCase(Locale.ROOT))) return;
                MainCommand.sendMessage(Component.literal("Found new GUI, continuing macro."), true);
                advance();
            }
            case WAIT_FOR_GUI_CLOSE -> {
                if (!(mc.gui.screen() instanceof AbstractContainerScreen<?>)) {
                    advance();
                    return;
                }
                if (waitTimedOut(action)) return;
            }
            case WAIT_FOR_TELEPORT -> {
                int radius = action.count();
                boolean teleported = teleportSeq > teleportSeqAtAction
                    && lastTeleportDistance > 0.01
                    && (radius <= 0 || lastTeleportDistance >= radius);
                if (teleported) {
                    MainCommand.sendMessage(Component.literal("Detected teleport, continuing macro."), true);
                    advance();
                    return;
                }
                if (waitTimedOut(action)) return;
            }
        }
    }

    private static void finishIteration(int start) {
        int iteration = loopIndices.pop();
        int count = ((Macros.Repeat) activeSequence.get(start).arguments()).count();
        if (iteration < count) {
            loopIndices.push(iteration + 1);
            currentIndex = start;
        }
    }

    private static boolean matches(Macros.Condition condition) {
        boolean value = switch (condition.expression()) {
            case TRUE -> true;
            case FALSE -> false;
            case HOLDING -> condition.operand().equals(expressionContext.heldItem());
            case GUI_TITLE -> condition.operand().equalsIgnoreCase(expressionContext.guiTitle());
            case EXPRESSION -> evaluate(condition.operand());
        };
        return value != condition.negated();
    }

    private static boolean isItem(ItemStack stack, String item) {
        return !stack.isEmpty() && BuiltInRegistries.ITEM.getKey(stack.getItem()).toString().equals(item);
    }

    private static boolean evaluate(String expression) {
        return conditions.computeIfAbsent(expression, MacroExpressions::bool).get(expressionContext);
    }

    private static void failExpression(IllegalArgumentException error) {
        reportError(error.getMessage());
    }

    private static void logChatStep(String action) {
        if (!verboseChat) return;
        int step = currentIndex + 1;
        MainCommand.sendMessage(Component.literal("[" + runningMacroName + " " + step
            + "/" + activeSequence.size() + "] " + action), true);
    }

    private static boolean waitTimedOut(Macros.MacroAction action) {
        if (!action.timeout().elapsed(tickCount - lastActionTick, System.nanoTime() - lastActionNanos)) return false;

        String message = switch (action.kind()) {
            case WAIT_FOR_GUI -> action.text() == null || action.text().isBlank() ? "Timed out waiting for a GUI" : "Timed out waiting for “" + action.text() + "”";
            case WAIT_FOR_GUI_CLOSE -> "Timed out waiting for the GUI to close";
            case WAIT_FOR_TELEPORT -> "Timed out waiting for teleport";
            case WAIT_UNTIL -> "Timed out: " + ((Macros.ExpressionWait) action.arguments()).expression();
            default -> "Timed out";
        };
        reportError(message);
        return true;
    }

    private static void reportError(String message) {
        MainCommand.sendMessage(Component.literal(runningMacroName + " · " + stepLocation() + ": " + message)
            .withStyle(ChatFormatting.RED), true);
        stop();
    }

    private static void advance() {
        stepOnce = false;
        currentIndex++;
        lastActionTick = tickCount;
        lastActionNanos = System.nanoTime();
        if (paused) pausedAtNanos = lastActionNanos;
        teleportSeqAtAction = teleportSeq;
    }
}
