package wtf.dupers.dupersunited.features.screens.macroscreen;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractScrollArea;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.lwjgl.glfw.GLFW;
import wtf.dupers.dupersunited.features.macros.MacroCode;
import wtf.dupers.dupersunited.features.screens.ui.Theme;
import wtf.dupers.dupersunited.features.screens.ui.Ui;

import java.util.List;
import java.util.function.Consumer;

final class MacroTipsList extends AbstractScrollArea {
    private static final int HEADER = 20;
    private static final int PAD = 8;
    private static final int LINE = 10;

    private record Tip(List<FormattedCharSequence> syntax, List<FormattedCharSequence> description, String example) {
        int height() {
            return (syntax.size() + description.size()) * LINE + PAD;
        }
    }

    private final Font font;
    private final List<Tip> tips;
    private final Consumer<String> insertExample;

    MacroTipsList(Font font, int x, int y, int width, int height, Consumer<String> insertExample) {
        super(x, y + HEADER, width, height - HEADER, Component.literal("Macro Tips · Click to insert"), defaultSettings(24));
        this.font = font;
        this.insertExample = insertExample;
        int textWidth = width - PAD * 2 - scrollbarWidth();
        tips = MacroCode.ACTIONS.stream().map(action -> {
            String syntax = action.syntax.isEmpty() ? action.keyword : action.keyword + " " + action.syntax;
            return new Tip(font.split(Component.literal(syntax), textWidth),
                font.split(Component.literal(action.description), textWidth), action.example);
        }).toList();
    }

    @Override
    protected int contentHeight() {
        return PAD + tips.stream().mapToInt(Tip::height).sum();
    }

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        int x = getX();
        int top = getY();
        Ui.box(graphics, x, top - HEADER, width, height + HEADER, Theme.inset, isFocused() ? Theme.info : Theme.border);
        Ui.header(graphics, x + 1, top - HEADER + 1, width - 2, HEADER - 1);
        graphics.text(font, getMessage(), x + PAD, top - 14, Theme.text);

        graphics.enableScissor(x + 1, top, getRight() - scrollbarWidth(), getBottom() - 1);
        int y = top + PAD - (int) scrollAmount();
        for (Tip tip : tips) {
            if (isHovered() && mouseX < getRight() - scrollbarWidth() && mouseY >= y - 2 && mouseY < y + tip.height() - 2) {
                graphics.fill(x + 1, y - 2, getRight() - scrollbarWidth(), y + tip.height() - 2, Theme.hover);
            }
            for (var line : tip.syntax()) {
                graphics.text(font, line, x + PAD, y, Theme.info, false);
                y += LINE;
            }
            for (var line : tip.description()) {
                graphics.text(font, line, x + PAD, y, Theme.soft, false);
                y += LINE;
            }
            graphics.fill(x + PAD, y + 2, getRight() - scrollbarWidth() - PAD, y + 3, Theme.line);
            y += PAD;
        }
        graphics.disableScissor();
        extractScrollbar(graphics, mouseX, mouseY);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent click, boolean doubled) {
        if (updateScrolling(click)) return true;
        if (click.button() == 0 && isMouseOver(click.x(), click.y()) && click.x() < getRight() - scrollbarWidth()) {
            int y = getY() + PAD - (int) scrollAmount();
            for (Tip tip : tips) {
                if (click.y() >= y - 2 && click.y() < y + tip.height() - 2) {
                    insertExample.accept(tip.example());
                    return true;
                }
                y += tip.height();
            }
        }
        return super.mouseClicked(click, doubled);
    }

    @Override
    public boolean keyPressed(KeyEvent input) {
        if (!isFocused()) return false;
        switch (input.key()) {
            case GLFW.GLFW_KEY_UP -> setScrollAmount(scrollAmount() - LINE);
            case GLFW.GLFW_KEY_DOWN -> setScrollAmount(scrollAmount() + LINE);
            case GLFW.GLFW_KEY_PAGE_UP -> setScrollAmount(scrollAmount() - height);
            case GLFW.GLFW_KEY_PAGE_DOWN -> setScrollAmount(scrollAmount() + height);
            case GLFW.GLFW_KEY_HOME -> setScrollAmount(0);
            case GLFW.GLFW_KEY_END -> setScrollAmount(maxScrollAmount());
            default -> { return false; }
        }
        return true;
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        output.add(NarratedElementType.TITLE, getMessage());
        output.add(NarratedElementType.USAGE, Component.literal("Use the arrow or page keys to scroll."));
    }
}
