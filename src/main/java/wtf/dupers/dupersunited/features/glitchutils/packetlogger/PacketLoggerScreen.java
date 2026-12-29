package wtf.dupers.dupersunited.features.glitchutils.packetlogger;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.NonNull;
import wtf.dupers.dupersunited.features.screens.ui.DuScreen;
import wtf.dupers.dupersunited.features.screens.ui.Theme;
import wtf.dupers.dupersunited.MainClient;
import wtf.dupers.dupersunited.modules.glitcha.PacketLoggerModule;
import wtf.dupers.dupersunited.utils.ColorUtil;

import java.io.IOException;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static wtf.dupers.dupersunited.MainClient.mc;

public class PacketLoggerScreen extends DuScreen {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss.SSS")
        .withZone(ZoneId.systemDefault());
    private static final int ROW_H = 14;
    private final EditBox search;
    private final EditBox historySearch;
    private int directionFilter;
    private int typeView;
    private int typeScroll;
    private int entryScroll;
    private PacketLogEntry selectedPacket;
    private String exportBanner;
    private long exportBannerUntil;
    private boolean exportSucceeded;
    private List<Map.Entry<Class<?>, Boolean>> shownTypes = new ArrayList<>();
    private List<PacketLogEntry> shownEntries = new ArrayList<>();
    private List<LogRow> shownRows = new ArrayList<>();

    public PacketLoggerScreen(Screen parent) {
        super(Component.literal("Packet Logger"), parent, null);
        search = new EditBox(font, 0, 0, 180, 18, Component.literal("Search packets"));
        search.setMaxLength(128);
        search.setHint(Component.literal("Find a type"));
        search.setResponder(_ -> {
            typeScroll = 0;
            refreshLists();
        });
        historySearch = new EditBox(font, 0, 0, 180, 18, Component.literal("Search history"));
        historySearch.setMaxLength(128);
        historySearch.setHint(Component.literal("Search log"));
        historySearch.setResponder(_ -> {
            entryScroll = 0;
            refreshLists();
        });
    }

    private boolean compactLayout() {
        return width < 1100;
    }

    private int panelTop() {
        return compactLayout() ? 74 : 54;
    }

    private int leftPanelWidth() {
        return Math.max(130, Math.min(250, (width - 40) / 2));
    }

    private int rightPanelX() {
        return 12 + leftPanelWidth() + 8;
    }

    private Rect directionButton() {
        return new Rect(12 + search.getWidth() + 8, 30, 74, 18);
    }

    private Rect captureButton() {
        if (compactLayout()) {
            Rect direction = directionButton();
            return new Rect(direction.x() + direction.width() + 8, 30, 82, 18);
        }
        return new Rect(rightPanelX(), 30, 82, 18);
    }

    private Rect clearButton() {
        if (compactLayout()) return compactToolbarButton(0);
        return new Rect(rightPanelX() + 88, 30, 82, 18);
    }

    private Rect allTypesButton() {
        if (compactLayout()) return compactToolbarButton(1);
        return new Rect(rightPanelX() + 178, 30, 92, 18);
    }

    private Rect spammyButton() {
        if (compactLayout()) return compactToolbarButton(2);
        return new Rect(rightPanelX() + 276, 30, 92, 18);
    }

    private Rect viewButton() {
        if (compactLayout()) return compactToolbarButton(3);
        return new Rect(rightPanelX() + 374, 30, 118, 18);
    }

    private Rect moduleButton() {
        if (compactLayout()) return compactToolbarButton(4);
        return new Rect(rightPanelX() + 500, 30, 92, 18);
    }

    private Rect compactToolbarButton(int index) {
        int buttonWidth = Math.max(48, (width - 56) / 5);
        return new Rect(12 + index * (buttonWidth + 8), 52, buttonWidth, 18);
    }

    private Rect[] detailButtons(boolean replayable) {
        int y = height - 70 + 8;
        if (compactLayout()) {
            int right = width - 12;
            Rect replay = null;
            if (replayable) {
                replay = new Rect(right - 56, y, 56, 18);
                right -= 60;
            }
            Rect export = new Rect(right - 66, y, 66, 18);
            right -= 70;
            Rect copy = new Rect(right - 48, y, 48, 18);
            right -= 52;
            Rect inspect = new Rect(right - 54, y, 54, 18);
            return new Rect[]{inspect, copy, export, replay};
        }
        int x = rightPanelX();
        return new Rect[]{new Rect(x, y, 68, 18), new Rect(x + 74, y, 68, 18),
            new Rect(x + 148, y, 90, 18), replayable ? new Rect(x + 246, y, 76, 18) : null};
    }

    private Rect exportButton() {
        if (compactLayout()) return new Rect(width - 78, height - 70 + 8, 66, 18);
        return new Rect(rightPanelX() + 148, height - 70 + 8, 90, 18);
    }

    private static boolean contains(Rect rect, int x, int y) {
        return x >= rect.x() && x < rect.x() + rect.width() && y >= rect.y() && y < rect.y() + rect.height();
    }

    @Override
    protected void init() {
        refreshLists();
        search.setX(12);
        search.setY(30);
        search.setWidth(compactLayout() ? Math.max(90, Math.min(140, width / 4))
            : Math.max(100, Math.min(180, leftPanelWidth() - 82)));
        this.addRenderableWidget(search);
        historySearch.setX(rightPanelX() + 8);
        historySearch.setY(panelTop() + 22);
        historySearch.setWidth(Math.min(240, Math.max(70, width - rightPanelX() - 20)));
        this.addRenderableWidget(historySearch);
    }

    private void refreshLists() {
        String query = search.getValue().toLowerCase(Locale.ROOT);
        String historyQuery = historySearch.getValue().toLowerCase(Locale.ROOT);
        shownTypes = PacketLogger.packetTypes().entrySet().stream()
            .filter(e -> e.getKey().getSimpleName().toLowerCase(Locale.ROOT).contains(query))
            .filter(e -> typeView == 0 || typeView == 1 && e.getValue() || typeView == 2 && !e.getValue())
            .toList();
        shownEntries = PacketLogger.entries().stream()
            .filter(e -> directionFilter == 0 || directionFilter == 1 && e.direction() == PacketLogEntry.Direction.OUT
                || directionFilter == 2 && e.direction() == PacketLogEntry.Direction.IN)
            .filter(e -> historyQuery.isEmpty() || e.searchText().contains(historyQuery))
            .toList();
        shownRows = new ArrayList<>();
        for (PacketLogEntry entry : shownEntries) {
            if (!shownRows.isEmpty()) {
                LogRow previous = shownRows.get(shownRows.size() - 1);
                boolean sameBurst = isCoalescible(entry) && previous.entry().packetClass() == entry.packetClass()
                    && previous.entry().direction() == entry.direction()
                    && entry.timestamp() - previous.entry().timestamp() <= 500;
                if (sameBurst) {
                    shownRows.set(shownRows.size() - 1, new LogRow(entry, previous.count() + 1));
                    continue;
                }
            }
            shownRows.add(new LogRow(entry, 1));
        }
        int panelTop = panelTop();
        int panelBottom = height - 70;
        int visibleTypes = Math.max(1, (panelBottom - panelTop - 24) / ROW_H);
        int visibleEntries = Math.max(1, (panelBottom - (panelTop + 44) - 4) / ROW_H);
        typeScroll = Math.clamp(typeScroll, 0, Math.max(0, shownTypes.size() - visibleTypes));
        entryScroll = Math.clamp(entryScroll, 0, Math.max(0, shownRows.size() - visibleEntries));
    }

    private static boolean isCoalescible(PacketLogEntry entry) {
        String name = entry.packetName();
        return name.contains("ContainerSetContent") || name.contains("ContainerSetSlot");
    }

    private PacketLogEntry selectedEntry() {
        return selectedPacket != null && shownEntries.contains(selectedPacket) ? selectedPacket : null;
    }

    private void copy(PacketLogEntry entry) {
        mc.keyboardHandler.setClipboard(entry.direction() + " " + TIME.format(Instant.ofEpochMilli(entry.timestamp()))
            + " " + entry.packetName() + " " + entry.details());
    }

    @Override
    public void extractRenderState(@NonNull GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        refreshLists();
        drawStructure(g, mouseX, mouseY);
        int left = 12;
        int right = width - 12;
        int top = panelTop();
        int bottom = height - 70;
        int leftWidth = leftPanelWidth();
        int rightX = rightPanelX();
        int rightWidth = right - rightX;
        PacketLoggerModule module = MainClient.MODULE_MANAGER.getModule(PacketLoggerModule.class);

        g.centeredText(font, Component.literal("Packet Logger").withStyle(ChatFormatting.BOLD), width / 2, 8, Theme.secondary);
        drawControl(g, directionButton(), new String[]{"All traffic", "Outgoing", "Incoming"}[directionFilter],
            Theme.info, mouseX, mouseY);
        String captureLabel = module == null || !module.isEnabled() ? "Start capture"
            : PacketLogger.isCapturing() ? "Pause capture" : "Resume";
        int captureColor = module == null || !module.isEnabled() ? Theme.muted
            : PacketLogger.isCapturing() ? Theme.warn : Theme.good;
        drawControl(g, captureButton(), captureLabel, captureColor, mouseX, mouseY);
        drawControl(g, clearButton(), "Clear log", Theme.bad, mouseX, mouseY);
        boolean enablingTypes = !PacketLogger.allTypesEnabled();
        drawControl(g, allTypesButton(), enablingTypes ? "Enable all" : "Disable all",
            enablingTypes ? Theme.good : Theme.bad, mouseX, mouseY);
        drawControl(g, spammyButton(), "Mute noise", Theme.warn, mouseX, mouseY);
        drawControl(g, viewButton(), compactLayout()
            ? new String[]{"All types", "On types", "Off types"}[typeView]
            : new String[]{"All types", "Enabled types", "Disabled types"}[typeView], Theme.secondary, mouseX, mouseY);
        drawControl(g, moduleButton(), module != null && module.isEnabled() ? "Logger on" : "Logger off",
            module != null && module.isEnabled() ? Theme.good : Theme.muted, mouseX, mouseY);
        UiBox(g, left, top, leftWidth, bottom - top);
        UiBox(g, rightX, top, rightWidth, bottom - top);
        g.text(font, font.width("Packet types (click to toggle)") <= leftWidth - 16
            ? "Packet types (click to toggle)" : "Packet types", left + 8, top + 7, Theme.primary);
        String status = module == null || !module.isEnabled() ? "Off" : PacketLogger.isCapturing() ? "Live" : "Paused";
        g.text(font, status + " | " + shownEntries.size() + " matching", rightX + 8, top + 7, Theme.primary);

        int typeStart = top + 22;
        if (shownTypes.isEmpty()) g.text(font, "No matching types", left + 8, typeStart + 3, Theme.muted);
        int visibleTypes = Math.max(1, (bottom - top - 24) / ROW_H);
        for (int i = 0; i < visibleTypes && i + typeScroll < shownTypes.size(); i++) {
            Map.Entry<Class<?>, Boolean> entry = shownTypes.get(i + typeScroll);
            int y = typeStart + i * ROW_H;
            if (i % 2 == 0) g.fill(left + 2, y, left + leftWidth - 2, y + ROW_H, 0x10FFFFFF);
            g.text(font, font.plainSubstrByWidth(entry.getKey().getSimpleName(), leftWidth - 66), left + 8, y + 3,
                entry.getValue() ? Theme.text : Theme.muted);
            String state = entry.getValue() ? "ON" : "OFF";
            g.text(font, state, left + leftWidth - font.width(state) - 10, y + 3,
                entry.getValue() ? Theme.good : Theme.muted);
        }

        int entryStart = top + 44;
        if (shownRows.isEmpty()) {
            String message = "Off".equals(status) ? "Start capture to log packets."
                : "Paused".equals(status) ? "Resume capture to log packets." : "No packets match this view yet.";
            g.text(font, font.plainSubstrByWidth(message, rightWidth - 16), rightX + 8, entryStart + 3, Theme.muted);
        }
        int visibleEntries = Math.max(1, (bottom - entryStart - 4) / ROW_H);
        for (int i = 0; i < visibleEntries && i + entryScroll < shownRows.size(); i++) {
            LogRow logRow = shownRows.get(shownRows.size() - 1 - (i + entryScroll));
            PacketLogEntry entry = logRow.entry();
            int y = entryStart + i * ROW_H;
            boolean selected = entry == selectedPacket;
            if (selected) g.fill(rightX + 2, y, rightX + rightWidth - 2, y + ROW_H, Theme.selection);
            else if (i % 2 == 0) g.fill(rightX + 2, y, rightX + rightWidth - 2, y + ROW_H, 0x10FFFFFF);
            int color = switch (entry.direction()) {
                case OUT -> ColorUtil.RED;
                case IN -> ColorUtil.GREEN;
                case LOCAL -> ColorUtil.YELLOW;
            };
            String count = logRow.count() > 1 ? " ×" + logRow.count() : "";
            String row = entry.direction() + "  " + TIME.format(Instant.ofEpochMilli(entry.timestamp())) + "  " + entry.packetName() + count;
            g.text(font, font.plainSubstrByWidth(row, rightWidth - 16), rightX + 8, y + 3, color);
        }

        PacketLogEntry selected = selectedEntry();
        String details = selected == null ? "Select a packet to inspect its fields." : selected.details();
        g.fill(left, bottom + 6, right, height - 12, Theme.inset);
        g.text(font, selected == null ? "DETAILS" : selected.packetName(), left + 8, bottom + 12, Theme.secondary);
        if (selected != null) {
            Rect[] buttons = detailButtons(selected.isReplayable());
            drawControl(g, buttons[0], "Inspect", Theme.text, mouseX, mouseY);
            drawControl(g, buttons[1], "Copy", Theme.info, mouseX, mouseY);
            drawControl(g, buttons[2], "Export log", Theme.good, mouseX, mouseY);
            if (buttons[3] != null) drawControl(g, buttons[3], "REPLAY", Theme.warn, mouseX, mouseY);
        } else {
            drawControl(g, exportButton(), "Export log", Theme.good, mouseX, mouseY);
        }
        int detailY = bottom + 31;
        for (String line : details.split("\\R")) {
            if (detailY > height - 26) break;
            g.text(font, font.plainSubstrByWidth(line, right - left - 16), left + 8, detailY, Theme.soft);
            detailY += 10;
        }
        if (exportBanner != null && System.currentTimeMillis() < exportBannerUntil) {
            int bannerWidth = Math.min(width - 32, font.width(exportBanner) + 20);
            int bannerX = (width - bannerWidth) / 2;
            g.fill(bannerX, height - 26, bannerX + bannerWidth, height - 8, Theme.header);
            g.fill(bannerX, height - 26, bannerX + bannerWidth, height - 25, Theme.border);
            String label = font.plainSubstrByWidth(exportBanner, bannerWidth - 16);
            g.centeredText(font, Component.literal(label), width / 2, height - 21,
                exportSucceeded ? Theme.good : Theme.bad);
        }
        super.extractRenderState(g, mouseX, mouseY, delta);
    }

    private static void UiBox(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        g.fill(x, y, x + w, y + h, Theme.surface);
        g.fill(x, y, x + w, y + 1, Theme.border);
        g.fill(x, y + h - 1, x + w, y + h, Theme.border);
        g.fill(x, y, x + 1, y + h, Theme.border);
        g.fill(x + w - 1, y, x + w, y + h, Theme.border);
    }

    private void drawControl(GuiGraphicsExtractor g, int x, int y, int w, int h, String label, int mx, int my) {
        drawControl(g, x, y, w, h, label, Theme.text, mx, my);
    }

    private void drawControl(GuiGraphicsExtractor g, int x, int y, int w, int h, String label,
                             int color, int mx, int my) {
        boolean hovered = mx >= x && mx < x + w && my >= y && my < y + h;
        g.fill(x, y, x + w, y + h, hovered ? Theme.header : Theme.surface);
        g.fill(x, y, x + w, y + 2, color);
        g.fill(x, y + h - 1, x + w, y + h, Theme.border);
        g.centeredText(font, Component.literal(font.plainSubstrByWidth(label, w - 6)), x + w / 2, y + (h - 8) / 2, color);
    }

    private void drawControl(GuiGraphicsExtractor g, Rect rect, String label, int color, int mx, int my) {
        drawControl(g, rect.x(), rect.y(), rect.width(), rect.height(), label, color, mx, my);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        int left = 12;
        int leftWidth = leftPanelWidth();
        int rightX = rightPanelX();
        int top = panelTop();
        int bottom = height - 70;
        if (mouseY < top || mouseY >= bottom)
            return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
        int amount = (int) Math.signum(verticalAmount) * 3;
        if (mouseX >= left && mouseX < left + leftWidth) typeScroll -= amount;
        else if (mouseX >= rightX && mouseX < width - 12) entryScroll -= amount;
        else return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
        refreshLists();
        return true;
    }

    @Override
    public boolean mouseClicked(@NonNull MouseButtonEvent click, boolean doubled) {
        if (super.mouseClicked(click, doubled)) return true;
        if (click.button() != 0) return false;
        int mx = (int) click.x();
        int my = (int) click.y();
        int left = 12;
        int right = width - 12;
        int top = panelTop();
        int bottom = height - 70;
        int leftWidth = leftPanelWidth();
        int rightX = rightPanelX();
        int rightWidth = width - 12 - rightX;
        if (contains(directionButton(), mx, my)) {
            directionFilter = (directionFilter + 1) % 3;
            entryScroll = 0;
            showBanner("Showing " + new String[]{"all packets.", "outgoing packets.", "incoming packets."}[directionFilter], true);
            refreshLists();
            return true;
        }
        if (contains(captureButton(), mx, my)) {
            PacketLoggerModule module = MainClient.MODULE_MANAGER.getModule(PacketLoggerModule.class);
            if (module == null) return true;
            if (!module.isEnabled()) {
                module.setEnabled(true);
                showBanner("Packet capture started.", true);
            } else {
                PacketLogger.setCapturing(!PacketLogger.isCapturing());
                showBanner(PacketLogger.isCapturing() ? "Packet capture resumed." : "Packet capture paused.", true);
            }
            return true;
        }
        if (contains(clearButton(), mx, my)) {
            PacketLogger.clear();
            selectedPacket = null;
            entryScroll = 0;
            showBanner("Cleared packet history.", true);
            refreshLists();
            return true;
        }
        if (contains(allTypesButton(), mx, my)) {
            boolean enabled = PacketLogger.setAllTypesEnabled();
            showBanner(enabled ? "Enabled all packet types." : "Disabled all packet types.", true);
            refreshLists();
            return true;
        }
        if (contains(spammyButton(), mx, my)) {
            PacketLogger.disableSpammyTypes();
            showBanner("Muted high-volume packet types.", true);
            refreshLists();
            return true;
        }
        if (contains(viewButton(), mx, my)) {
            typeView = (typeView + 1) % 3;
            typeScroll = 0;
            showBanner("Viewing: " + new String[]{"all packets.", "enabled packets.", "disabled packets."}[typeView], true);
            refreshLists();
            return true;
        }
        if (contains(moduleButton(), mx, my)) {
            PacketLoggerModule module = MainClient.MODULE_MANAGER.getModule(PacketLoggerModule.class);
            if (module != null) {
                module.setEnabled(!module.isEnabled());
                showBanner(module.isEnabled() ? "Packet logger module enabled." : "Packet logger module disabled.", true);
            }
            return true;
        }
        PacketLogEntry selected = selectedEntry();
        if (selected == null && contains(exportButton(), mx, my)) {
            exportLog();
            return true;
        }
        Rect[] detailButtons = selected == null ? null : detailButtons(selected.isReplayable());
        if (selected != null && contains(detailButtons[2], mx, my)) {
            exportLog();
            return true;
        }
        if (selected != null && contains(detailButtons[0], mx, my)) {
            mc.gui.setScreen(new PacketDetailScreen(this, selected));
            return true;
        }
        if (selected != null && contains(detailButtons[1], mx, my)) {
            copy(selected);
            showBanner("Copied packet details.", true);
            return true;
        }
        if (selected != null && detailButtons[3] != null && contains(detailButtons[3], mx, my)) {
            mc.gui.setScreen(new PacketReplayConfirmScreen(this, selected));
            return true;
        }
        int typeStart = top + 22;
        int visibleRows = Math.max(1, (bottom - top - 24) / ROW_H);
        if (mx >= left && mx < left + leftWidth && my >= typeStart && my < typeStart + visibleRows * ROW_H) {
            int index = typeScroll + (my - typeStart) / ROW_H;
            if (index < shownTypes.size()) {
                Map.Entry<Class<?>, Boolean> entry = shownTypes.get(index);
                boolean enabled = !entry.getValue();
                PacketLogger.setTypeEnabled(entry.getKey(), enabled);
                showBanner(entry.getKey().getSimpleName() + (enabled ? " enabled." : " disabled."), true);
                refreshLists();
            }
            return true;
        }
        int entryStart = top + 44;
        int visibleHistoryRows = Math.max(1, (bottom - entryStart - 4) / ROW_H);
        if (mx >= rightX && mx < rightX + rightWidth && my >= entryStart && my < entryStart + visibleHistoryRows * ROW_H) {
            int index = entryScroll + (my - entryStart) / ROW_H;
            int item = shownRows.size() - 1 - index;
            if (item >= 0 && item < shownRows.size()) {
                selectedPacket = shownRows.get(item).entry();
                refreshLists();
            }
            return true;
        }
        return false;
    }

    private void exportLog() {
        try {
            var file = PacketLogger.exportToJson();
            showBanner("Exported log to DupersUnited/packetlogger/" + file.getFileName(), true);
        } catch (IOException e) {
            showBanner("Export Failed?! Error: " + e.getMessage(), false);
        }
    }

    private void showBanner(String message, boolean success) {
        exportBanner = message;
        exportSucceeded = success;
        exportBannerUntil = System.currentTimeMillis() + 5000;
    }

    private record LogRow(PacketLogEntry entry, int count) {
    }

    private record Rect(int x, int y, int width, int height) {
    }
}
