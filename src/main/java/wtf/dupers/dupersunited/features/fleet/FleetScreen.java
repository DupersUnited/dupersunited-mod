package wtf.dupers.dupersunited.features.fleet;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.NonNull;
import wtf.dupers.dupersunited.features.fleet.net.FleetPackets;
import wtf.dupers.dupersunited.features.screens.ui.DuScreen;
import wtf.dupers.dupersunited.features.screens.ui.Ui;
import wtf.dupers.dupersunited.modules.glitcha.FleetModule;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static wtf.dupers.dupersunited.features.screens.ui.Theme.*;

public class FleetScreen extends DuScreen {
    private static final int PANEL_W = 380;
    private static final int PANEL_H = 256;
    private static final int PAD = 12;

    private final FleetModule module;

    private record ActionButton(int x, int y, int w, int h, String label, int accent, boolean enabled, Runnable action) {
        boolean hovered(int mx, int my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    public FleetScreen(Screen parent, FleetModule module) {
        super(Component.literal("Fleet Control Center"), parent, null);
        this.module = module;
    }

    private int panelLeft() {
        return width / 2 - PANEL_W / 2;
    }

    private int panelTop() {
        return Math.max(16, (height - PANEL_H) / 2 - 12);
    }

    private List<ActionButton> buttons() {
        FleetNet.State state = FleetNet.state();
        boolean idle = state == FleetNet.State.IDLE;
        int left = panelLeft();
        int top = panelTop();
        int inner = PANEL_W - PAD * 2;
        int row1 = top + 196;
        int row2 = top + 224;

        List<ActionButton> buttons = new ArrayList<>();
        buttons.add(new ActionButton(left + PAD, row1, 112, 22, "Host", good, idle,
            () -> module.start("Host", module.getConfiguredPort())));
        buttons.add(new ActionButton(left + PAD + 118, row1, 112, 22, "Connect", info, idle,
            () -> module.start("Worker", module.getConfiguredPort())));
        buttons.add(new ActionButton(left + PAD + 236, row1, 120, 22, "Disconnect", bad, !idle,
            module::disconnect));
        buttons.add(new ActionButton(left + PAD, row2, 90, 22, "Refresh", secondary, true,
            this::init));
        buttons.add(new ActionButton(left + PAD + inner - 90, row2, 90, 22, "Close", secondary, true,
            this::onClose));
        return buttons;
    }

    @Override
    public void extractRenderState(@NonNull GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        drawStructure(graphics, mouseX, mouseY);

        int left = panelLeft();
        int top = panelTop();
        int inner = PANEL_W - PAD * 2;
        FleetNet.State state = FleetNet.state();
        boolean idle = state == FleetNet.State.IDLE;
        String mode = idle ? module.getConfiguredMode() : module.getActiveMode();
        int port = idle ? module.getConfiguredPort() : module.getActivePort();

        int stateColor = switch (state) {
            case IDLE -> muted;
            case HOSTING -> good;
            case CONNECTING -> warn;
            case CONNECTED -> info;
        };

        Ui.shadow(graphics, left, top, PANEL_W, PANEL_H);
        Ui.box(graphics, left, top, PANEL_W, PANEL_H);
        Ui.header(graphics, left, top, PANEL_W, 30);
        graphics.fill(left, top + 29, left + 48, top + 30, accent);
        graphics.fill(left + 3, top + 3, left + 4, top + 27, accent);
        graphics.text(font, Component.literal("Fleet Control Center"), left + 14, top + 11, secondary);
        // Status card
        int cardX = left + PAD;
        int cardY = top + 40;
        int cardW = inner;
        int cardH = 48;
        Ui.box(graphics, cardX, cardY, cardW, cardH, inset, line);
        graphics.fill(cardX, cardY, cardX + 3, cardY + cardH, stateColor);
        Ui.box(graphics, cardX + 11, cardY + 12, 9, 9, stateColor, stateColor);
        graphics.text(font, state.name(), cardX + 27, cardY + 10, stateColor);

        String modeLabel = mode.toUpperCase(Locale.ROOT);
        int modeW = font.width(modeLabel) + 12;
        int modeX = cardX + cardW - modeW - 10;
        Ui.box(graphics, modeX, cardY + 8, modeW, 13, header, border);
        graphics.text(font, modeLabel, modeX + 6, cardY + 11, secondary);

        String detail = switch (state) {
            case IDLE -> "Idle on port " + port + ". Ready to host or connect.";
            case HOSTING -> "Hosting locally on port " + port + ".";
            case CONNECTING -> "Connecting to local host on port " + port + "…";
            case CONNECTED -> "Connected to host on port " + port + ".";
        };
        graphics.text(font, detail, cardX + 27, cardY + 27, soft);

        // Workers
        List<FleetPackets.Worker> workers = FleetNet.workers();
        int listLabelY = top + 96;
        graphics.text(font, "WORKERS", left + PAD + 2, listLabelY, dim);
        String count = Integer.toString(workers.size());
        int countW = Math.max(14, font.width(count) + 10);
        int countX = left + PAD + inner - countW;
        Ui.box(graphics, countX, listLabelY - 2, countW, 13, header, border);
        graphics.text(font, count, countX + (countW - font.width(count)) / 2, listLabelY + 1, workers.isEmpty() ? muted : accent);

        int listX = left + PAD;
        int listY = top + 108;
        int listW = inner;
        int listH = 58;
        Ui.box(graphics, listX, listY, listW, listH, inset, line);
        if (workers.isEmpty()) {
            String empty = "No workers connected";
            graphics.text(font, empty, listX + (listW - font.width(empty)) / 2, listY + 24, muted);
        } else {
            int maxRows = 3;
            int shown = Math.min(workers.size(), maxRows);
            for (int i = 0; i < shown; i++) {
                int rowY = listY + 6 + i * 16;
                FleetPackets.Worker worker = workers.get(i);
                if (i > 0) graphics.fill(listX + 8, rowY - 2, listX + listW - 8, rowY - 1, line);
                graphics.fill(listX + 8, rowY + 3, listX + 10, rowY + 11, accent);
                graphics.text(font, worker.name(), listX + 16, rowY + 3, text);
            }
            if (workers.size() > maxRows) {
                String more = "+" + (workers.size() - maxRows) + " more";
                graphics.text(font, more, listX + listW - 10 - font.width(more), listY + 6 + (maxRows - 1) * 16 + 3, muted);
            }
        }

        // Hint
        String hint = "Mode & port changes apply on next enable";
        int hintY = top + 174;
        graphics.text(font, hint, left + PAD + 2, hintY, faint);

        // Buttons
        for (ActionButton button : buttons()) {
            drawButton(graphics, button, mouseX, mouseY);
        }

        super.extractRenderState(graphics, mouseX, mouseY, delta);
    }

    private void drawButton(GuiGraphicsExtractor graphics, ActionButton button, int mx, int my) {
        boolean hovered = button.enabled && button.hovered(mx, my);
        int bg = !button.enabled ? inset : hovered ? hover : header;
        int borderColor = !button.enabled ? line : hovered ? button.accent : border;
        Ui.box(graphics, button.x, button.y, button.w, button.h, bg, borderColor);
        if (button.enabled && hovered) {
            graphics.fill(button.x + 1, button.y + button.h - 2, button.x + button.w - 1, button.y + button.h - 1, button.accent);
        }
        int color = !button.enabled ? faint : hovered ? button.accent : button.label.equals("Close") ? soft : text;
        int tw = font.width(button.label);
        graphics.text(font, button.label, button.x + (button.w - tw) / 2, button.y + (button.h - 7) / 2, color);
    }

    @Override
    public boolean mouseClicked(@NonNull MouseButtonEvent click, boolean doubled) {
        if (click.button() == 0) {
            int mx = (int) click.x();
            int my = (int) click.y();
            for (ActionButton button : buttons()) {
                if (button.enabled && button.hovered(mx, my)) {
                    button.action.run();
                    return true;
                }
            }
        }
        return super.mouseClicked(click, doubled);
    }
}
