package wtf.dupers.dupersunited.features.screens.macroscreen;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;
import wtf.dupers.dupersunited.features.ConfigManager;
import wtf.dupers.dupersunited.features.ModSettings;
import wtf.dupers.dupersunited.features.macros.MacroManager;
import wtf.dupers.dupersunited.features.macros.Macros;
import wtf.dupers.dupersunited.features.screens.ui.DuScreen;
import wtf.dupers.dupersunited.features.screens.ui.Theme;
import wtf.dupers.dupersunited.features.screens.ui.Ui;
import wtf.dupers.dupersunited.utils.ColorUtil;
import java.util.*;
import java.io.IOException;

import static wtf.dupers.dupersunited.MainClient.mc;

public class MacroScreen extends DuScreen {
    private static final int CELL = 30, PAD = 10;
    private static final int CREATE_TOP = 52, CREATE_BOTTOM = 72;

    private double scrollOffset = 0;
    private final List<MacroEditorScreen> editors = new ArrayList<>();
    private Button stopButton;
    private static final int LIST_TOP = CREATE_BOTTOM + 6;
    private static final int LIST_BOTTOM_MARGIN = 10;

    public MacroScreen(Screen parent) {
        super(Component.literal("Macro Manager"), parent, "Macros");
    }

    @Override
    protected void init() {
        int w = Math.min(300, width), x = (width - w) / 2;
        int buttonGap = 4;
        int buttonWidth = (w - PAD * 2 - buttonGap * 3) / 4;
        addRenderableWidget(Button.builder(Component.literal("New").withStyle(ChatFormatting.AQUA), btn -> {
            Macros registry = Macros.getInstance();
            String name = registry.getUniqueMacroName("new-macro");
            registry.createMacro(name);
            Macros.Macro created = registry.getMacro(name);
            if (created != null) openEditor(created);
        }).bounds(x + PAD, CREATE_TOP, buttonWidth, CREATE_BOTTOM - CREATE_TOP).build());
        addRenderableWidget(Button.builder(macroHudLabel(), btn -> {
            ModSettings.alwaysShowMacroHud.toggle();
            btn.setMessage(macroHudLabel());
            ConfigManager.save();
        }).bounds(x + PAD + buttonWidth + buttonGap, CREATE_TOP, buttonWidth, CREATE_BOTTOM - CREATE_TOP)
            .tooltip(Tooltip.create(Component.literal("Show the macro HUD even when no macro is running.")))
            .build());
        addRenderableWidget(Button.builder(Component.literal("Open Folder"), btn -> {
            try {
                Util.getPlatform().openPath(Macros.getInstance().macroFolder());
                btn.setTooltip(Tooltip.create(Component.literal("Open the macro files in your file manager.")));
            } catch (IOException e) {
                btn.setTooltip(Tooltip.create(Component.literal("Could not open the macro folder.")));
            }
        }).bounds(x + PAD + (buttonWidth + buttonGap) * 2, CREATE_TOP, buttonWidth, CREATE_BOTTOM - CREATE_TOP).build());
        addRenderableWidget(Button.builder(Component.literal("Reload"), btn -> {
            Macros.getInstance().loadMacros();
            editors.removeIf(editor -> !editor.dirty());
            scrollOffset = 0;
        }).bounds(x + w - PAD - buttonWidth, CREATE_TOP, buttonWidth, CREATE_BOTTOM - CREATE_TOP)
            .tooltip(Tooltip.create(Component.literal("Load new or edited .macro files from disk."))).build());
        stopButton = addRenderableWidget(Button.builder(Component.literal("Stop"), btn -> MacroManager.stop())
            .bounds(x + w - PAD - 36, 30, 36, 16).build());
        stopButton.visible = MacroManager.isRunning();
    }

    @Override
    public void tick() {
        stopButton.visible = MacroManager.isRunning();
    }

    private Component macroHudLabel() {
        String label = ModSettings.alwaysShowMacroHud.getValue() ? "HUD: On" : "HUD: Auto";
        return Component.literal(label);
    }

    private void openEditor(Macros.Macro macro) {
        for (MacroEditorScreen editor : editors) {
            if (editor.macroName().equals(macro.name())) {
                mc.gui.setScreen(editor);
                return;
            }
        }
        var editor = new MacroEditorScreen(this, macro);
        editors.add(editor);
        mc.gui.setScreen(editor);
    }

    List<MacroEditorScreen> openEditors() { return editors; }
    void closeEditor(MacroEditorScreen editor) { editors.remove(editor); }

    private int getListBottom() {
        return height - LIST_BOTTOM_MARGIN;
    }

    private double getMaxScroll(int macroCount) {
        int totalHeight = macroCount * CELL;
        int visibleHeight = getListBottom() - LIST_TOP;
        return Math.max(0, totalHeight - visibleHeight);
    }

    private List<Macros.Macro> macros() {
        return Macros.getInstance().getRegisteredMacros().values().stream()
            .sorted(Comparator.comparing(Macros.Macro::name))
            .toList();
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        super.extractMenuBackground(graphics);
        drawStructure(graphics, mouseX, mouseY);
        int w = Math.min(300, width), x = (width - w) / 2;

        graphics.fill(x, 28, x + w, height - 10, ColorUtil.DEEP_SAPPHIRE);
        graphics.centeredText(font, Component.literal("MACRO MANAGER").withStyle(ChatFormatting.BOLD), x + w/2, 34, 0xFFFFFFFF);

        List<Macros.Macro> macros = macros();
        scrollOffset = Math.min(scrollOffset, getMaxScroll(macros.size()));

        graphics.enableScissor(x + PAD, LIST_TOP, x + w - PAD, getListBottom());

        for (int i = 0; i < macros.size(); i++) {
            int ry = (int) (LIST_TOP + (i * CELL) - scrollOffset);

            if (ry + CELL - 5 < LIST_TOP || ry > getListBottom()) continue;

            Macros.Macro m = macros.get(i);
            boolean hov = mouseX >= x + PAD && mouseX <= x + w - PAD && mouseY >= ry && mouseY <= ry + CELL - 5;

            graphics.fill(x + PAD, ry, x + w - PAD, ry + CELL - 5, hov ? 0x44CDD6F4 : ColorUtil.DEEP_INDIGO);
            String bind = Ui.keyName(m.key()).getString();
            int bindX = x + w - PAD - 8 - font.width(bind);
            int nameX = x + PAD + 10;
            graphics.text(font, font.plainSubstrByWidth(m.name(), Math.max(0, bindX - nameX - 8)), nameX, ry + 6, Theme.text);
            graphics.text(font, bind, bindX, ry + 6, Theme.soft);
        }

        graphics.disableScissor();
        super.extractRenderState(graphics, mouseX, mouseY, delta);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        List<Macros.Macro> macros = macros();
        double maxScroll = getMaxScroll(macros.size());
        scrollOffset = Math.max(0, Math.min(scrollOffset - verticalAmount * CELL, maxScroll));
        return true;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent click, boolean secondary) {
        int w = Math.min(300, width), x = (width - w) / 2;
        double mx = click.x(), my = click.y();

        if (super.mouseClicked(click, secondary)) return true;

        List<Macros.Macro> macros = macros();
        for (int i = 0; i < macros.size(); i++) {
            int ry = (int) (LIST_TOP + (i * CELL) - scrollOffset);
            if (ry + CELL - 5 < LIST_TOP || ry > getListBottom()) continue;

            if (mx >= x + PAD && mx <= x + w - PAD && my >= Math.max(ry, LIST_TOP) && my <= Math.min(ry + CELL - 5, getListBottom())) {
                openEditor(macros.get(i));
                return true;
            }
        }
        return false;
    }

}
