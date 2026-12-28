package wtf.dupers.dupersunited.features.glitchutils.packetlogger;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.client.gui.screens.Screen;
import org.jspecify.annotations.NonNull;
import wtf.dupers.dupersunited.features.screens.ui.DuScreen;
import wtf.dupers.dupersunited.features.screens.ui.Theme;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

import static wtf.dupers.dupersunited.MainClient.mc;

public class PacketDetailScreen extends DuScreen {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss.SSS")
        .withZone(ZoneId.systemDefault());
    private final PacketLogEntry entry;
    private List<String> lines = new ArrayList<>();
    private int scroll;

    public PacketDetailScreen(Screen parent, PacketLogEntry entry) {
        super(Component.literal("Packet Details"), parent, null);
        this.entry = entry;
    }

    @Override
    protected void init() {
        addRenderableWidget(Button.builder(Component.literal("Copy details"), _ ->
            mc.keyboardHandler.setClipboard(entry.details())).bounds(width / 2 - 110, height - 30, 100, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Done"), _ -> onClose())
            .bounds(width / 2 + 10, height - 30, 100, 20).build());
        rebuildLines();
    }

    private void rebuildLines() {
        int maxWidth = Math.max(100, width - 60);
        lines = new ArrayList<>();
        for (String paragraph : entry.details().split("\\R", -1)) {
            String remaining = paragraph;
            if (remaining.isEmpty()) {
                lines.add("");
                continue;
            }
            while (!remaining.isEmpty()) {
                String line = font.plainSubstrByWidth(remaining, maxWidth);
                if (line.isEmpty()) line = remaining.substring(0, 1);
                if (line.length() < remaining.length()) {
                    int space = line.lastIndexOf(' ');
                    if (space > 0) line = line.substring(0, space);
                }
                lines.add(line);
                remaining = remaining.substring(line.length()).stripLeading();
            }
        }
        scroll = Math.clamp(scroll, 0, Math.max(0, lines.size() - visibleLines()));
    }

    private int visibleLines() {
        return Math.max(1, (height - 112) / 12);
    }

    @Override
    public void extractRenderState(@NonNull GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        drawStructure(g, mouseX, mouseY);
        int x = 20;
        int y = 34;
        int w = width - 40;
        int h = height - 78;
        g.fill(x, y, x + w, y + h, Theme.surface);
        g.fill(x, y, x + w, y + 1, Theme.border);
        g.fill(x, y + h - 1, x + w, y + h, Theme.border);
        g.fill(x, y, x + 1, y + h, Theme.border);
        g.fill(x + w - 1, y, x + w, y + h, Theme.border);
        g.text(font, Component.literal(entry.packetName()).withStyle(ChatFormatting.BOLD), x + 10, y + 8, Theme.primary);
        g.text(font, entry.direction() + "  " + TIME.format(Instant.ofEpochMilli(entry.timestamp())),
            x + 10, y + 22, switch (entry.direction()) {
                case OUT -> Theme.bad;
                case IN -> Theme.good;
                case LOCAL -> Theme.warn;
            });
        g.enableScissor(x + 8, y + 38, x + w - 8, y + h - 8);
        for (int i = 0; i < visibleLines() && i + scroll < lines.size(); i++) {
            g.text(font, lines.get(i + scroll), x + 10, y + 40 + i * 12, Theme.text);
        }
        g.disableScissor();
        super.extractRenderState(g, mouseX, mouseY, delta);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        scroll = Math.clamp(scroll - (int) Math.signum(verticalAmount) * 3,
            0, Math.max(0, lines.size() - visibleLines()));
        return true;
    }
}
