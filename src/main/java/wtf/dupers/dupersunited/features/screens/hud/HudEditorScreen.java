package wtf.dupers.dupersunited.features.screens.hud;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import wtf.dupers.dupersunited.features.ConfigManager;
import wtf.dupers.dupersunited.MainClient;
import wtf.dupers.dupersunited.features.glitchutils.SaveGuiManager;
import wtf.dupers.dupersunited.features.macrogui.MacroManager;
import wtf.dupers.dupersunited.features.screens.TPSDisplay;
import wtf.dupers.dupersunited.features.screens.ui.DuScreen;
import wtf.dupers.dupersunited.modules.glitcha.TpsCounterModule;
import wtf.dupers.dupersunited.modules.render.HudModule;
import wtf.dupers.dupersunited.modules.render.WatermarkModule;

import java.util.List;

public class HudEditorScreen extends DuScreen {

    private static final int GRID = 4;
    private static final float SCALE_STEP = 0.25f;
    private static final float SCALE_MIN  = 0.5f;
    private static final float SCALE_MAX  = 4.0f;
    private static final int RESET_W = 80;
    private static final int RESET_H = 12;
    private static final int MENU_W = 100;
    private static final int MENU_ROW_H = 13;

    private HudElement dragging = null;
    private int offX, offY;
    private List<String> menu = List.of();
    private HudElement menuTarget;
    private int menuX, menuY, addX, addY;

    public HudEditorScreen(Screen parent) {
        super(Component.literal("HUD Editor"), parent, null);
    }

    private int snap(int value) {
        return Math.round((float) value / GRID) * GRID;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        graphics.fill(0, 0, width, height, 0x80000000);

        for (HudElement el : HudElement.elements()) {
            int sx = el.getScreenX(width);
            int w = el.getW();
            int h = el.getH();
            boolean hovered = el.isHovered(mouseX, mouseY, width);
            int border = hovered ? 0xFFDA70D6 : 0xFF888888;

            graphics.fill(sx, el.y, sx + w, el.y + h, 0x55000000);
            graphics.fill(sx, el.y, sx + w, el.y + 1, border);
            graphics.fill(sx, el.y + h - 1, sx + w, el.y + h, border);
            graphics.fill(sx, el.y, sx + 1, el.y + h, border);
            graphics.fill(sx + w - 1, el.y, sx + w, el.y + h, border);

            var matrices = graphics.pose();
            matrices.pushMatrix();
            matrices.translate((float) sx + 2.0f, (float) el.y + 1.0f);
            matrices.scale(el.scale, el.scale);
            graphics.text(font, getPreview(el), 0, 0, 0xFFFFFFFF, true);
            matrices.popMatrix();

            if (hovered) {
                String alignIcon = el.rightAligned ? "◀" : "▶";
                String scaleLabel = String.format("%.1fx %s", el.scale, alignIcon);
                int labelX = sx + w - font.width(scaleLabel) - 2;
                graphics.text(font, scaleLabel, labelX, el.y + 1, 0xFFCBA6F7, true);
            }
        }

        int btnX = width / 2 - RESET_W / 2;
        int btnY = height - 28;
        boolean btnHovered = mouseX >= btnX && mouseX <= btnX + RESET_W && mouseY >= btnY && mouseY <= btnY + RESET_H;
        graphics.fill(btnX, btnY, btnX + RESET_W, btnY + RESET_H, btnHovered ? 0xFFAA0000 : 0xFF880000);
        graphics.centeredText(font, Component.literal("Reset HUD").withStyle(ChatFormatting.RED), btnX + RESET_W / 2, btnY + 2, 0xFFFFFFFF);

        graphics.centeredText(font,
            Component.literal("Drag to move  |  ").withStyle(ChatFormatting.GRAY)
                .append(Component.literal("Scroll").withStyle(ChatFormatting.LIGHT_PURPLE))
                .append(Component.literal(" to resize  |  Right-click to add/remove  |  ").withStyle(ChatFormatting.GRAY))
                .append(Component.literal("ESC").withStyle(ChatFormatting.RED))
                .append(Component.literal(" to close").withStyle(ChatFormatting.GRAY)),
            width / 2, height - 14, 0xFFFFFFFF);

        super.extractRenderState(graphics, mouseX, mouseY, delta);
        for (int i = 0; i < menu.size(); i++) {
            int y = menuY + i * MENU_ROW_H;
            int color = menuRow(mouseX, mouseY) == i ? 0xFF5E3863 : 0xFF262228;
            graphics.fill(menuX, y, menuX + MENU_W, y + MENU_ROW_H, color);
            graphics.text(font, menu.get(i), menuX + 4, y + 2, 0xFFFFFFFF, true);
        }
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        if (!menu.isEmpty()) return true;
        for (HudElement el : HudElement.elements().reversed()) {
            if (el.isHovered(mouseX, mouseY, width)) {
                el.scale = Math.max(SCALE_MIN, Math.min(SCALE_MAX, el.scale + (float) verticalAmount * SCALE_STEP));
                return true;
            }
        }
        return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
    }

    private int menuRow(double x, double y) {
        if (x < menuX || x >= menuX + MENU_W || y < menuY || y >= menuY + menu.size() * MENU_ROW_H) return -1;
        return (int) (y - menuY) / MENU_ROW_H;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent click, boolean bl) {
        if (!menu.isEmpty()) {
            int row = menuRow(click.x(), click.y());
            if (click.button() == 0 && row >= 0) {
                if (menuTarget != null) {
                    HudElement.elements().remove(menuTarget);
                } else {
                    HudElement.elements().add(new HudElement(menu.get(row), addX, addY));
                }
            }
            menu = List.of();
            menuTarget = null;
            if (click.button() != 1) return true;
        }
        if (super.mouseClicked(click, bl)) return true;
        if (click.button() == 1) {
            for (HudElement el : HudElement.elements().reversed()) {
                if (el.isHovered(click.x(), click.y(), width)) {
                    menuTarget = el;
                    break;
                }
            }
            menu = menuTarget == null ? HudElement.TYPES : List.of("Delete element");
            menuX = Math.max(0, Math.min((int) click.x(), width - MENU_W));
            menuY = Math.max(0, Math.min((int) click.y(), height - menu.size() * MENU_ROW_H));
            addX = Math.max(0, Math.min(snap((int) click.x()), width - HudElement.BASE_W));
            addY = Math.max(0, Math.min(snap((int) click.y()), height - 28 - HudElement.BASE_H));
            return true;
        }
        if (click.button() == 0) {
            int btnX = width / 2 - RESET_W / 2;
            int btnY = height - 28;
            if (click.x() >= btnX && click.x() <= btnX + RESET_W && click.y() >= btnY && click.y() <= btnY + RESET_H) {
                HudElement.setElements(HudElement.defaults());
                return true;
            }

            for (HudElement el : HudElement.elements().reversed()) {
                if (el.isHovered(click.x(), click.y(), width)) {
                    dragging = el;
                    int screenX = el.getScreenX(width);
                    el.rightAligned = false;
                    el.x = screenX;
                    offX = (int) click.x() - screenX;
                    offY = (int) click.y() - el.y;
                    return true;
                }
            }
        }
        return false;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent click, double dx, double dy) {
        if (dragging != null) {
            int rawX = (int) click.x() - offX;
            int rawY = (int) click.y() - offY;

            dragging.x = snap(Math.max(0, Math.min(rawX, width - dragging.getW())));
            dragging.y = snap(Math.max(0, Math.min(rawY, height - dragging.getH())));
            return true;
        }
        return super.mouseDragged(click, dx, dy);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent click) {
        if (dragging != null) {
            int centerX = dragging.x + dragging.getW() / 2;
            if (centerX > width / 2) {
                dragging.rightAligned = true;
                dragging.x = width - (dragging.x + dragging.getW());
            } else {
                dragging.rightAligned = false;
            }
            dragging = null;
        }
        return super.mouseReleased(click);
    }

    private String getPreview(HudElement el) {
        switch (el.id) {
            case "Watermark": {
                WatermarkModule wm = MainClient.MODULE_MANAGER.getModule(WatermarkModule.class);
                return (wm != null && wm.isEnabled()) ? wm.watermarkText.getValue().replace('&', '§') : ChatFormatting.GRAY + "Watermark " + ChatFormatting.DARK_GRAY + "(disabled)";
            }
            case "Macro": {
                return MacroManager.isRunning() ? ChatFormatting.LIGHT_PURPLE + "Active Macro: " + ChatFormatting.DARK_PURPLE + MacroManager.getRunningName() : ChatFormatting.LIGHT_PURPLE + "Active GUI Macro";
            }
            case "Saved GUI": {
                return (SaveGuiManager.savedScreen != null) ? ChatFormatting.LIGHT_PURPLE + "Saved: " + (SaveGuiManager.deadGui ? ChatFormatting.RED : ChatFormatting.DARK_AQUA) + SaveGuiManager.guiName : ChatFormatting.LIGHT_PURPLE + "Saved GUI";
            }
            case "TPS Counter": {
                if (!MainClient.MODULE_MANAGER.isEnabled(TpsCounterModule.class)) return ChatFormatting.GRAY + "TPS Counter " + ChatFormatting.DARK_GRAY + "(disabled)";
                if (TPSDisplay.lastPacketTime == -1) return ChatFormatting.LIGHT_PURPLE + "TPS: " + ChatFormatting.GRAY + "--";
                return String.format("%sTPS: %s%.1f", ChatFormatting.LIGHT_PURPLE, TPSDisplay.getTpsColorCode(TPSDisplay.tps), TPSDisplay.tps);
            }
            case "Ping": return HudOverlay.pingText();
            case "HUD": {
                return !MainClient.MODULE_MANAGER.isEnabled(HudModule.class) ? ChatFormatting.GRAY + "Module List " + ChatFormatting.DARK_GRAY + "(disabled)" : ChatFormatting.LIGHT_PURPLE + "Module List";
            }
            default: return el.id;
        }
    }

    @Override
    public void removed() {
        ConfigManager.save();
        super.removed();
    }
}
