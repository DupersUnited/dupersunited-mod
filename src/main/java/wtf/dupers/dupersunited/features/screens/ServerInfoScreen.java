package wtf.dupers.dupersunited.features.screens;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.lwjgl.glfw.GLFW;
import wtf.dupers.dupersunited.features.screens.ui.DuScreen;
import wtf.dupers.dupersunited.features.screens.ui.Theme;
import wtf.dupers.dupersunited.features.screens.ui.Ui;

import java.util.List;
import java.util.Map;
import java.util.StringJoiner;
import java.util.function.Supplier;

import static wtf.dupers.dupersunited.MainClient.mc;

public final class ServerInfoScreen extends DuScreen {
    private static final float TEXT_SCALE = 0.85f;
    private static final int HEADER = 24;
    private static final int FOOTER = 30;
    private static final int PAD = 10;

    private record Field(String label, String value) {}
    private record Cell(Field field, List<FormattedCharSequence> lines) {
        int height() { return 13 + lines.size() * 11; }
    }

    private List<Field> fields;
    private Supplier<Map<String, String>> report;
    private Component motd;
    private List<FormattedCharSequence> motdLines = List.of();
    private List<Cell> cells = List.of();
    private int x, y, panelWidth, panelHeight;
    private int contentWidth, contentHeight, columns, columnWidth;
    private int scroll;
    private int ticks;

    public ServerInfoScreen() {
        super(Component.literal("Server Info"), null, null);
    }

    public void setReport(Component motd, Supplier<Map<String, String>> report) {
        this.motd = motd == null || motd.getString().isBlank() ? null : motd;
        this.report = report;
        refreshFields();
        if (mc.gui.screen() == this) rebuildWidgets();
    }

    @Override
    public void tick() {
        if (++ticks % 10 == 0 && refreshFields()) layoutContent();
    }

    private boolean refreshFields() {
        Map<String, String> rows = report == null ? null : report.get();
        if (rows == null) return false;

        List<Field> updated = rows.entrySet().stream().map(row -> {
            String value = row.getValue();
            value = value == null ? "" : ChatFormatting.stripFormatting(value).replaceAll("\\s+", " ").strip();
            return new Field(row.getKey(), value.isEmpty() ? "Unknown" : value);
        }).toList();
        if (updated.equals(fields)) return false;
        fields = updated;
        return true;
    }

    @Override
    protected void init() {
        panelWidth = Math.min(408, width - 16);
        contentWidth = (int) ((panelWidth - 2 * PAD - 6) / TEXT_SCALE);
        columns = panelWidth >= 290 ? 2 : 1;
        columnWidth = contentWidth / columns;
        motdLines = motd == null ? List.of() : font.split(motd, contentWidth - 16);
        layoutContent();
        panelHeight = Math.min(height - 16, HEADER + FOOTER + contentHeight + 2 * PAD);
        x = (width - panelWidth) / 2;
        y = (height - panelHeight) / 2;
        scroll = Math.clamp(scroll, 0, maxScroll());

        int buttonY = y + panelHeight - 24;
        addRenderableWidget(Button.builder(Component.literal("Done"), button -> onClose())
                .bounds(x + panelWidth - PAD - 54, buttonY, 54, 18).build());
        var copy = addRenderableWidget(Button.builder(Component.literal("Copy"), button -> {
            if (refreshFields()) layoutContent();
            StringJoiner markdown = new StringJoiner("\n").add("**Server Info**");
            if (motd != null) markdown.add("- **MOTD:** " + markdownValue(motd.getString()));
            fields.forEach(field -> markdown.add("- **" + field.label() + ":** " + markdownValue(field.value())));
            mc.keyboardHandler.setClipboard(markdown.toString());
            button.setMessage(Component.literal("Copied"));
        }).bounds(x + panelWidth - PAD - 114, buttonY, 54, 18).build());
        copy.active = fields != null;
    }

    private void layoutContent() {
        cells = fields == null ? List.of() : fields.stream()
                .map(field -> new Cell(field, font.split(Component.literal(field.value()), columnWidth - 12)))
                .toList();
        int logicalHeight = motdLines.isEmpty() ? 0 : motdHeight() + 8;
        for (int i = 0; i < cells.size(); i += columns) logicalHeight += rowHeight(i);
        contentHeight = fields == null ? 38 : (int) Math.ceil(logicalHeight * TEXT_SCALE);
        scroll = Math.clamp(scroll, 0, maxScroll());
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        drawStructure(g, mouseX, mouseY);
        Ui.shadow(g, x, y, panelWidth, panelHeight);
        Ui.box(g, x, y, panelWidth, panelHeight);
        Ui.header(g, x + 1, y + 1, panelWidth - 2, HEADER - 1);
        g.fill(x + PAD, y + 7, x + PAD + 2, y + 17, Theme.primary);
        g.text(font, title, x + PAD + 8, y + 8, Theme.text, false);
        g.fill(x + 1, y + panelHeight - FOOTER, x + panelWidth - 1, y + panelHeight - FOOTER + 1, Theme.line);

        if (fields == null) {
            g.text(font, "Requesting server info...", x + PAD, contentTop() + 8, Theme.soft, false);
        } else {
            g.enableScissor(x + PAD, contentTop(), x + panelWidth - PAD, contentTop() + viewportHeight());
            g.pose().pushMatrix();
            g.pose().translate(x + PAD, contentTop() - scroll).scale(TEXT_SCALE);
            drawReport(g);
            g.pose().popMatrix();
            g.disableScissor();
            if (maxScroll() > 0) {
                int thumbHeight = Math.max(8, viewportHeight() * viewportHeight() / contentHeight);
                int thumbY = contentTop() + scroll * (viewportHeight() - thumbHeight) / maxScroll();
                g.fill(x + panelWidth - 8, contentTop(), x + panelWidth - 6, contentTop() + viewportHeight(), Theme.line);
                g.fill(x + panelWidth - 8, thumbY, x + panelWidth - 6, thumbY + thumbHeight, Theme.secondary);
            }
        }
        super.extractRenderState(g, mouseX, mouseY, delta);
    }

    private void drawReport(GuiGraphicsExtractor g) {
        int rowY = 0;
        if (!motdLines.isEmpty()) {
            Ui.box(g, 0, 0, contentWidth, motdHeight(), Theme.inset, Theme.line);
            for (int i = 0; i < motdLines.size(); i++) {
                g.text(font, motdLines.get(i), 8, 7 + i * 11, Theme.text, false);
            }
            rowY = motdHeight() + 8;
        }
        for (int i = 0; i < cells.size(); i += columns) {
            int rowHeight = rowHeight(i);
            for (int column = 0; column < columns && i + column < cells.size(); column++) {
                Cell cell = cells.get(i + column);
                int left = column * columnWidth + 4;
                g.text(font, cell.field().label(), left, rowY + 2, Theme.secondary, false);
                for (int line = 0; line < cell.lines().size(); line++) {
                    g.text(font, cell.lines().get(line), left, rowY + 12 + line * 11, Theme.text, false);
                }
            }
            rowY += rowHeight;
            if (i + columns < cells.size()) g.fill(0, rowY - 1, contentWidth, rowY, Theme.line);
        }
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontal, double vertical) {
        if (maxScroll() == 0 || mouseX < x || mouseX >= x + panelWidth
                || mouseY < contentTop() || mouseY >= contentTop() + viewportHeight()) return false;
        scroll = Math.clamp(scroll - (int) Math.round(vertical * 24), 0, maxScroll());
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (maxScroll() > 0 && (event.key() == GLFW.GLFW_KEY_PAGE_UP || event.key() == GLFW.GLFW_KEY_PAGE_DOWN)) {
            int page = event.key() == GLFW.GLFW_KEY_PAGE_UP ? -viewportHeight() : viewportHeight();
            scroll = Math.clamp(scroll + page, 0, maxScroll());
            return true;
        }
        return super.keyPressed(event);
    }

    private int contentTop() { return y + HEADER + PAD; }
    private int viewportHeight() { return Math.max(1, panelHeight - HEADER - FOOTER - 2 * PAD); }
    private int maxScroll() { return Math.max(0, contentHeight - viewportHeight()); }
    private int motdHeight() { return 14 + 11 * motdLines.size(); }

    private int rowHeight(int index) {
        int height = cells.get(index).height();
        return columns == 2 && index + 1 < cells.size() ? Math.max(height, cells.get(index + 1).height()) : height;
    }

    private static String markdownValue(String value) {
        return ChatFormatting.stripFormatting(value).replaceAll("\\s+", " ").strip()
                .replaceAll("([\\\\`*_~|<>\\[\\]])", "\\\\$1").replace("@", "@\u200b");
    }
}
