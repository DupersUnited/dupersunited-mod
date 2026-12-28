package wtf.dupers.dupersunited.features.macros;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import wtf.dupers.dupersunited.commands.MainCommand;
import wtf.dupers.dupersunited.features.ModSettings;
import wtf.dupers.dupersunited.features.glitchutils.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import static wtf.dupers.dupersunited.MainClient.mc;

public class MacroManager {

    private static List<Macros.MacroAction> activeSequence = new ArrayList<>();
    private static int currentIndex = -1;
    private static List<Integer> sourceLines = List.of();
    private static String runningMacroName = "";

    private static long lastActionTick = 0;
    private static long tickCount = 0;
    private static int lastSyncId = -1;
    private static boolean waitingForFirstClick = false;
    private static boolean paused = false;
    private static boolean stepOnce = false;
    private static int lastLoggedIndex = -1;
    private static boolean verboseChat = false;
    private static boolean chatOnly = false;

    private static int teleportSeq = 0;
    private static int teleportSeqAtAction = 0;
    private static double lastTeleportDistance = 0;

    private static long firstClickDelay() {
        return ModSettings.macroFirstClickDelay.getValue().longValue();
    }

    private static long clickInterval() {
        return ModSettings.macroClickInterval.getValue().longValue();
    }

    private static long firstClickDelayTicks() {
        return msToTicks(firstClickDelay());
    }

    private static long clickIntervalTicks() {
        return msToTicks((long) clickInterval());
    }

    private static long msToTicks(long ms) {
        return Math.max(1, ms / 50 + (ms % 50 > 0 ? 1 : 0));
    }

    private static long actionDelay(Macros.MacroAction action) {
        return switch (action.kind()) {
            case WAIT_TICKS -> Math.max(msToTicks(action.sinceLastMs()), action.count());
            case WAIT_MS -> Math.max(msToTicks(action.sinceLastMs()), msToTicks(action.count()));
            default -> {
                if (action.sinceLastMs() > 0) yield msToTicks(action.sinceLastMs());
                if (!waitingForFirstClick) yield clickIntervalTicks();
                yield chatOnly && action.kind() == Macros.ActionKind.SEND_CHAT ? 0 : firstClickDelayTicks();
            }
        };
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
                case SEND_CHAT, WAIT_TICKS, WAIT_MS -> {}
                default -> { return false; }
            }
        }
        return true;
    }

    public static void startMacro(Macros.Macro macro) {
        List<Macros.MacroAction> steps = macro.actions();
        verboseChat = false;
        chatOnly = isChatOnly(steps);
        runningMacroName = macro.name();
        activeSequence = new ArrayList<>(steps);
        sourceLines = MacroCode.parse(MacroCode.restoreDraft(macro.code(), steps)).lines();
        currentIndex = 0;
        lastLoggedIndex = -1;
        waitingForFirstClick = true;
        paused = false;
        stepOnce = false;
        lastActionTick = tickCount;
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
        currentIndex = -1;
        lastLoggedIndex = -1;
        activeSequence.clear();
        runningMacroName = "";
        paused = false;
        stepOnce = false;
    }

    public static void pause() {
        if (currentIndex != -1) paused = true;
    }

    public static void resume() {
        paused = false;
        stepOnce = false;
    }

    public static void step() {
        if (currentIndex != -1) {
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
            case WAIT_MS, WAIT_TICKS -> "Waiting";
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

        if (paused && !stepOnce) return;
        tickCount++;

        if (currentIndex >= activeSequence.size()) {
            long delay = waitingForFirstClick ? firstClickDelayTicks() : clickIntervalTicks();
            if (tickCount - lastActionTick < delay) return;

            {
                MainCommand.sendMessage(Component.literal("Macro ")
                    .append(Component.literal(runningMacroName).withStyle(ChatFormatting.AQUA))
                    .append(Component.literal(" has "))
                    .append(Component.literal("completed").withStyle(ChatFormatting.GREEN))
                    .append(Component.literal("!")), true);
                stop();
            }
            return;
        }

        Macros.MacroAction action = activeSequence.get(currentIndex);

        if (tickCount - lastActionTick < actionDelay(action)) return;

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
            case SEND_CHAT -> {
                if (mc.getConnection() != null && action.text() != null) {
                    mc.getConnection().sendChat(action.text());
                    logChatStep("chat " + action.text());
                }
                advance();
            }
            case SEND_COMMAND -> {
                if (mc.getConnection() != null && action.text() != null) {
                    mc.getConnection().sendCommand(action.text());
                }
                advance();
            }
            case WAIT_TICKS, WAIT_MS -> {
                String name = action.kind() == Macros.ActionKind.WAIT_TICKS ? "wait" : "waitms";
                logChatStep(name + " " + action.count());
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

    private static void logChatStep(String action) {
        if (!verboseChat) return;
        int step = currentIndex + 1;
        MainCommand.sendMessage(Component.literal("[" + runningMacroName + " " + step
            + "/" + activeSequence.size() + "] " + action), true);
    }

    private static boolean waitTimedOut(Macros.MacroAction action) {
        if (tickCount - lastActionTick < action.waitTimeoutTicks()) return false;

        MainCommand.sendMessage(Component.literal(runningMacroName + ": timed out at " + stepLocation())
            .withStyle(ChatFormatting.RED), true);
        stop();
        return true;
    }

    private static void advance() {
        stepOnce = false;
        currentIndex++;
        waitingForFirstClick = false;
        lastActionTick = tickCount;
        teleportSeqAtAction = teleportSeq;
    }
}
