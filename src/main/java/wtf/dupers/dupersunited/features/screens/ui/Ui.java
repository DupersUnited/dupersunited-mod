package wtf.dupers.dupersunited.features.screens.ui;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;
import wtf.dupers.dupersunited.features.proxies.ProxyScreen;
import wtf.dupers.dupersunited.features.screens.ClickGui;
import wtf.dupers.dupersunited.features.screens.hud.HudEditorScreen;
import wtf.dupers.dupersunited.features.screens.mainmenu.KeybindScreen;
import wtf.dupers.dupersunited.features.screens.macroscreen.MacroScreen;
import wtf.dupers.dupersunited.features.screens.mainmenu.SettingsScreen;
import wtf.dupers.dupersunited.features.account.AccountsScreen;

import java.util.Locale;

import static wtf.dupers.dupersunited.MainClient.mc;

public final class Ui {
    public static Component keyName(int key) {
        if (key == GLFW.GLFW_KEY_UNKNOWN) return Component.literal("unbound").withStyle(ChatFormatting.WHITE);
        int button = key < 0 ? -key - 100 : key;
        if (button >= GLFW.GLFW_MOUSE_BUTTON_1 && button <= GLFW.GLFW_MOUSE_BUTTON_LAST) {
            return Component.literal(switch (button) {
                case GLFW.GLFW_MOUSE_BUTTON_LEFT -> "MOUSE LEFT";
                case GLFW.GLFW_MOUSE_BUTTON_RIGHT -> "MOUSE RIGHT";
                case GLFW.GLFW_MOUSE_BUTTON_MIDDLE -> "MOUSE MIDDLE";
                default -> "MOUSE " + (button + 1);
            });
        }
        if (key < 0) return Component.literal("UNKNOWN");
        return Component.literal(InputConstants.Type.KEYSYM.getOrCreate(key).getDisplayName().getString().toUpperCase(Locale.ROOT));
    }

    public static void dim(GuiGraphicsExtractor g, int w, int h) {
        g.fill(0, 0, w, h, Theme.backdrop);
    }

    public static void box(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        box(g, x, y, w, h, Theme.surface, Theme.border);
    }

    public static void box(GuiGraphicsExtractor g, int x, int y, int w, int h, int bg, int border) {
        g.fill(x, y, x + w, y + h, bg);
        g.fill(x, y, x + w, y + 1, border);
        g.fill(x, y + h - 1, x + w, y + h, border);
        g.fill(x, y, x + 1, y + h, border);
        g.fill(x + w - 1, y, x + w, y + h, border);
    }

    public static void shadow(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        for (int i = 4; i >= 1; i--) {
            g.fill(x - i, y - i, x + w + i, y + h + i, (int) (255 * 0.055f * i) << 24);
        }
    }

    public static void header(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        g.fill(x, y, x + w, y + h, Theme.header);
        g.fill(x, y + h - 1, x + w, y + h, Theme.border);
    }

    public static void slider(GuiGraphicsExtractor g, int x, int y, int w, int h, float pct) {
        int fw = (int) (w * Math.clamp(pct, 0, 1));
        g.fill(x, y, x + w, y + h, Theme.border);
        if (fw > 0) g.fill(x, y, x + fw, y + h, Theme.accent);
    }

    public static final int TAB_H = 18;
    public static final int TAB_Y = 4;
    public static final int TAB_W = 70;
    public static final int TAB_GAP = 4;

    public static String[] tabNames() {
        if (mc.player == null) return new String[]{"Modules", "Accounts", "Proxies", "Keybinds", "Macros", "HUD", "Settings"};
        return new String[]{"Modules", "Proxies", "Keybinds", "Macros", "HUD", "Settings"};
    }

    private static int tabWidth(int screenWidth, int count) {
        return Math.min(TAB_W, (screenWidth - (count - 1) * TAB_GAP) / count);
    }

    public static int tabHit(int screenWidth, int mx, int my) {
        String[] tabs = tabNames();
        int tabWidth = tabWidth(screenWidth, tabs.length);
        int x = (screenWidth - tabs.length * tabWidth - (tabs.length - 1) * TAB_GAP) / 2;
        for (int i = 0; i < tabs.length; i++) {
            if (mx >= x && mx < x + tabWidth && my >= TAB_Y && my < TAB_Y + TAB_H) return i;
            x += tabWidth + TAB_GAP;
        }
        return -1;
    }

    public static void openTab(Screen parent, int i) {
        switch (tabNames()[i]) {
            case "Modules" -> {
                if (parent instanceof ClickGui cg) mc.gui.setScreen(cg);
                else mc.gui.setScreen(new ClickGui(parent));
            }
            case "Accounts" -> mc.gui.setScreen(new AccountsScreen(parent));
            case "Proxies" -> mc.gui.setScreen(new ProxyScreen(parent));
            case "Keybinds" -> mc.gui.setScreen(new KeybindScreen(parent));
            case "Macros" -> mc.gui.setScreen(new MacroScreen(parent));
            case "HUD" -> mc.gui.setScreen(new HudEditorScreen(parent));
            case "Settings" -> mc.gui.setScreen(new SettingsScreen(parent));
            default -> { }
        }
    }

    public static void drawTabs(GuiGraphicsExtractor g, Font font, int screenWidth, int mx, int my, String active) {
        String[] tabs = tabNames();
        int tabWidth = tabWidth(screenWidth, tabs.length);
        int x = (screenWidth - tabs.length * tabWidth - (tabs.length - 1) * TAB_GAP) / 2;
        for (String tab : tabs) {
            boolean isActive = tab.equals(active);
            boolean hov = mx >= x && mx < x + tabWidth && my >= TAB_Y && my < TAB_Y + TAB_H;
            g.fill(x, TAB_Y, x + tabWidth, TAB_Y + TAB_H, isActive ? Theme.header : hov ? Theme.hover : Theme.surface);
            g.fill(x, TAB_Y + TAB_H - 1, x + tabWidth, TAB_Y + TAB_H, isActive ? Theme.accent : Theme.border);
            String label = font.plainSubstrByWidth(tab, tabWidth);
            int tw = font.width(label);
            g.text(font, label, x + (tabWidth - tw) / 2, TAB_Y + (TAB_H - 7) / 2, isActive ? Theme.accent : Theme.muted, false);
            x += tabWidth + TAB_GAP;
        }
    }

    public static boolean handleTabClick(int screenWidth, Screen parent, int mx, int my, String active) {
        int i = tabHit(screenWidth, mx, my);
        if (i < 0) return false;
        if (!tabNames()[i].equals(active)) openTab(parent, i);
        return true;
    }
}
