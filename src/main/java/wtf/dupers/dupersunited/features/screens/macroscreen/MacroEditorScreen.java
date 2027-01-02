package wtf.dupers.dupersunited.features.screens.macroscreen;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.components.MultilineTextField;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.Whence;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;
import wtf.dupers.dupersunited.features.macros.MacroCode;
import wtf.dupers.dupersunited.features.macros.Macros;
import wtf.dupers.dupersunited.features.screens.ui.DuScreen;
import wtf.dupers.dupersunited.features.screens.ui.Theme;
import wtf.dupers.dupersunited.features.screens.ui.Ui;
import wtf.dupers.dupersunited.keybinds.KeybindManager;
import wtf.dupers.dupersunited.mixin.accessor.MultiLineEditBoxAccessor;

import java.util.List;
import java.util.ArrayList;
import java.util.regex.Pattern;

import static wtf.dupers.dupersunited.MainClient.mc;

public class MacroEditorScreen extends Screen {
    public static final int CODE_LINE_HEIGHT = 12;
    public static final Component SCRIPT_LABEL = Component.literal("Macro script");
    private static final int TIPS_WIDTH = 184;
    private static final int TIPS_GAP = 16;
    private static final int GUTTER = 44;
    private static final String INDENT = "    ";
    private static final Pattern LINE_BREAK = Pattern.compile("\\R");

    private final Screen parent;
    private Macros.Macro macro;
    private String savedText;

    private String pendingName;
    private String pendingText;
    private int pendingKey;
    private boolean listeningForKey;
    private MultiLineEditBox editor;
    private Font codeFont;
    private EditBox nameField;
    private Button bindButton;
    private Button runButton;
    private Button saveButton;
    private int activeTabX;
    private int activeTabWidth;
    private String saveError = "";
    private MacroCode.Result validation;
    private List<Integer> errorOffsets = List.of();
    private List<String> suggestions = List.of();
    private int completionStart;
    private String completionInput;
    private MacroEditorSyntax.Completion cachedCompletion;
    private String braceText;
    private int braceCursor = -1;
    private int[] matchingBraces = new int[0];
    private int requestedCursor = -1;
    private String hint = "";

    public MacroEditorScreen(Screen parent, Macros.Macro macro) {
        super(Component.literal("Macro Editor"));
        this.parent = parent;
        this.macro = macro;
        this.pendingName = macro.name();
        this.pendingKey = macro.key();
        this.pendingText = Macros.sourceForEditor(macro);
        this.savedText = pendingText;
    }

    @Override
    protected void init() {
        if (editor != null) {
            pendingName = nameField.getValue();
            pendingText = editor.getValue();
        }

        boolean sideTips = width >= 550 && height >= 210;
        int extraWidth = sideTips ? TIPS_WIDTH + TIPS_GAP : 0;
        int w = Math.min(400, width - 20 - extraWidth);
        int x = (width - w - extraWidth) / 2;

        int bindWidth = Math.min(112, w / 2);
        nameField = new EditBox(font, x + 42, 35, w - 48 - bindWidth, 18, Component.literal("Macro name")) {
            @Override
            public void insertText(String text) {
                super.insertText(Macros.normalizeName(text));
            }
        };
        nameField.setMaxLength(64);
        nameField.setValue(pendingName);
        addRenderableWidget(nameField);
        bindButton = addRenderableWidget(Button.builder(bindLabel(), btn -> {
            listeningForKey = true;
            btn.setMessage(bindLabel());
        }).bounds(x + w - bindWidth, 35, bindWidth, 18)
            .tooltip(Tooltip.create(Component.literal("Bind a chat or wait macro. Press a key or mouse button; Esc clears.")))
            .build());

        codeFont = MacroCodeFont.create(font);
        editor = MultiLineEditBox.builder()
            .setX(x + GUTTER)
            .setY(60)
            .setShowBackground(false)
            .setTextShadow(false)
            .build(codeFont, w - GUTTER, Math.max(18, height - 140), SCRIPT_LABEL);
        editor.setCharacterLimit(100_000);
        editor.setValue(pendingText);
        editor.setValueListener(this::validate);
        addRenderableWidget(editor);
        setInitialFocus(editor);
        if (requestedCursor >= 0) {
            field().seekCursor(Whence.ABSOLUTE, requestedCursor);
            requestedCursor = -1;
        }
        refreshHints();

        int buttonGap = 4;
        int buttons = sideTips ? 4 : 5;
        int buttonWidth = Math.min(70, (w - (buttons - 1) * buttonGap) / buttons);
        int buttonsY = height - 34;
        int right = x + w;
        addRenderableWidget(Button.builder(Component.literal("Delete").withStyle(ChatFormatting.RED), btn -> confirmDelete())
            .bounds(x, buttonsY, buttonWidth, 20).build());
        if (sideTips) {
            int tipsX = right + TIPS_GAP;
            var tips = addRenderableWidget(new MacroTipsList(font, tipsX, 29, TIPS_WIDTH, height - 38, this::insertExample));
            addRenderableWidget(tipsSearch(font, tipsX, 9, TIPS_WIDTH, tips));
        } else {
            addRenderableWidget(Button.builder(Component.literal("Tips"), btn -> openTips())
                .bounds(x + buttonWidth + buttonGap, buttonsY, buttonWidth, 20).build());
        }
        addRenderableWidget(Button.builder(Component.literal("Cancel"), btn -> closeEditor(parent))
            .bounds(right - buttonWidth * 3 - buttonGap * 2, buttonsY, buttonWidth, 20).build());
        runButton = addRenderableWidget(Button.builder(Component.literal("Run").withStyle(ChatFormatting.AQUA), btn -> apply(true))
            .tooltip(Tooltip.create(Component.literal("Save and run this macro in-game.")))
            .bounds(right - buttonWidth * 2 - buttonGap, buttonsY, buttonWidth, 20).build());
        runButton.active = canRun();
        saveButton = addRenderableWidget(Button.builder(Component.literal("Save").withColor(Theme.good), btn -> apply(false))
            .bounds(right - buttonWidth, buttonsY, buttonWidth, 20).build());
        validate(editor.getValue());
        initTabs(x, w);
    }

    String macroName() { return macro.name(); }

    private String tabName() {
        String name = nameField == null || nameField.getValue().isBlank() ? macro.name() : nameField.getValue();
        return name;
    }

    boolean dirty() {
        return editor != null && (!savedText.equals(editor.getValue()) || !macro.name().equals(nameField.getValue()) || macro.key() != pendingKey);
    }

    private void initTabs(int x, int w) {
        List<MacroEditorScreen> tabs = parent instanceof MacroScreen manager ? manager.openEditors() : List.of(this);
        int active = tabs.indexOf(this);
        if (active < 0) {
            tabs = List.of(this);
            active = 0;
        }
        int count = Math.min(tabs.size(), Math.max(1, w / 82));
        int first = Math.clamp(active - count + 1, 0, tabs.size() - count);
        int tabWidth = Math.min(150, w / count);
        for (int i = first; i < first + count; i++) {
            MacroEditorScreen tab = tabs.get(i);
            int tabX = x + (i - first) * tabWidth;
            if (tab == this) {
                activeTabX = tabX;
                activeTabWidth = tabWidth;
                continue;
            }
            String label = (tab.dirty() ? "• " : "") + tab.tabName();
            addRenderableWidget(Button.builder(Component.literal(font.plainSubstrByWidth(label, tabWidth - 10)), btn -> switchTo(tab))
                .bounds(tabX, 10, tabWidth - 2, 19).tooltip(Tooltip.create(Component.literal(label))).build());
        }
    }

    private void switchTo(Screen screen) {
        requestedCursor = field().cursor();
        mc.gui.setScreen(screen);
    }

    private void closeEditor(Screen next) {
        if (parent instanceof MacroScreen manager) manager.closeEditor(this);
        mc.gui.setScreen(next);
    }

    private void openTips() {
        mc.gui.setScreen(new DuScreen(Component.literal("Macro Tips"), this, null) {
            @Override
            protected void init() {
                int w = Math.min(400, width - 20);
                int x = (width - w) / 2;
                MacroTipsList tips = addRenderableWidget(new MacroTipsList(font, x, 29, w, height - 63, example -> {
                    insertExample(example);
                    onClose();
                }));
                EditBox search = addRenderableWidget(tipsSearch(font, x, 9, w, tips));
                addRenderableWidget(Button.builder(Component.literal("Back to Editor"), btn -> onClose())
                    .bounds(width / 2 - 60, height - 29, 120, 20).build());
                setInitialFocus(search);
            }

            @Override
            public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
                super.extractMenuBackground(graphics);
                drawStructure(graphics, mouseX, mouseY);
                super.extractRenderState(graphics, mouseX, mouseY, delta);
            }
        });
    }

    private static EditBox tipsSearch(net.minecraft.client.gui.Font font, int x, int y, int width, MacroTipsList tips) {
        Component label = Component.literal("Search macro tips");
        var search = new EditBox(font, x, y, width, 18, label);
        search.setHint(label);
        search.setMaxLength(80);
        search.setResponder(tips::filter);
        return search;
    }

    private void insertExample(String example) {
        var field = field();
        LineInfo line = currentLine(field);
        String text = field.value();
        int nextLine = line.lineStart() + line.line().length();
        String inserted = (line.line().isEmpty() ? "" : "\n") + example;
        field.setValue(text.substring(0, nextLine) + inserted + text.substring(nextLine));
        int placeholder = inserted.indexOf('"');
        if (example.startsWith("repeat ")) placeholder = inserted.indexOf("repeat ") + "repeat ".length() - 1;
        int cursor = nextLine + (placeholder >= 0 ? placeholder + 1 : inserted.length());
        field.seekCursor(Whence.ABSOLUTE, cursor);
        if (mc.gui.screen() != this) requestedCursor = cursor;
        setFocused(editor);
    }

    private Component bindLabel() {
        return listeningForKey ? Component.literal("Press a key…")
            : Component.literal("Bind: ").append(Ui.keyName(pendingKey));
    }

    private void captureKey(int key) {
        pendingKey = key;
        listeningForKey = false;
        bindButton.setMessage(bindLabel());
    }

    private void confirmDelete() {
        mc.gui.setScreen(new ConfirmScreen(confirmed -> {
            if (confirmed && Macros.getInstance().deleteMacro(macro)) {
                closeEditor(parent);
            } else {
                mc.gui.setScreen(this);
                if (confirmed) saveError = "Could not delete the macro.";
            }
        }, Component.literal("Delete " + macro.name() + "?"), Component.literal("This cannot be undone."),
            Component.literal("Delete"), Component.literal("Cancel")));
    }

    @Override
    public void tick() {
        runButton.active = canRun();
    }

    private boolean canRun() {
        return mc.level != null && mc.player != null && mc.gameMode != null && mc.getConnection() != null;
    }

    private void apply(boolean run) {
        apply(run, true);
    }

    private void apply(boolean run, boolean close) {
        if (run && !canRun()) return;
        String code = editor.getValue();
        if (!validation.ok()) {
            setFocused(editor);
            field().seekCursor(Whence.ABSOLUTE, errorOffsets.getFirst());
            return;
        }
        List<Macros.MacroAction> actions = validation.actions();
        if (run && actions.isEmpty()) {
            saveError = "Add at least one action to run the macro.";
            return;
        }

        String name = Macros.normalizeName(nameField.getValue().trim());
        if (name.isEmpty()) {
            saveError = "Name cannot be empty.";
            return;
        }

        Macros macros = Macros.getInstance();
        if (!macros.isValidMacroName(name)) {
            saveError = "Macro names cannot contain path separators or control characters.";
            return;
        }
        Macros.Macro matching = macros.getMacro(name);
        if (matching != null && !matching.name().equals(macro.name())) {
            saveError = "Name is already in use.";
            return;
        }
        if (!macros.saveMacroEdits(macro, name, pendingKey, actions, code)) {
            saveError = "Could not save. If the file changed on disk, copy your edits and reopen it after reloading.";
            return;
        }
        KeybindManager.ignoreHeldRegisteredKey(pendingKey);
        if (close) closeEditor(run ? null : parent);
        else {
            macro = macros.getMacro(name);
            savedText = code;
            saveError = "";
        }
        if (run) macros.runMacro(name);
    }

    private void validate(String code) {
        saveError = "";
        validation = MacroCode.parse(code);
        saveButton.setTooltip(validation.ok() ? null : Tooltip.create(Component.literal("Errors in macro. Resolve before saving.")));
        var offsets = new ArrayList<Integer>();
        var breaks = LINE_BREAK.matcher(code);
        int line = 1;
        int offset = 0;
        for (var error : validation.errors()) {
            while (line < error.line() && breaks.find()) {
                offset = breaks.end();
                line++;
            }
            offsets.add(offset);
        }
        errorOffsets = offsets;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private MultilineTextField field() {
        return editor == null ? null : ((MultiLineEditBoxAccessor) editor).dupersunited$getTextField();
    }

    private record LineInfo(int lineStart, int cursor, String line, String before) {}

    private LineInfo currentLine(MultilineTextField field) {
        String value = field.value();
        int cursor = field.cursor();
        int lineStart = cursor == 0 ? 0 : value.lastIndexOf('\n', cursor - 1) + 1;
        int lineEnd = value.indexOf('\n', cursor);
        if (lineEnd < 0) lineEnd = value.length();
        return new LineInfo(lineStart, cursor, value.substring(lineStart, lineEnd), value.substring(lineStart, cursor));
    }

    private void refreshHints() {
        MultilineTextField field = field();
        if (field == null) return;

        LineInfo info = currentLine(field);
        if (MacroCode.isCommentAt(info.line(), 0)) {
            suggestions = List.of();
            hint = "Comment";
            return;
        }
        if (!info.before().equals(completionInput)) {
            completionInput = info.before();
            cachedCompletion = MacroEditorSyntax.complete(completionInput);
        }
        completionStart = info.lineStart() + cachedCompletion.start();
        suggestions = cachedCompletion.values();

        String trimmed = info.line().strip();
        var action = MacroCode.actionForLine(trimmed);
        if (trimmed.isEmpty()) {
            hint = "Type an action name, pressing tab will complete it.";
        } else {
            hint = action == null ? "Unknown action! Press Tab for suggestions."
                : action.syntax.isEmpty() ? action.description : action.syntax + " - " + action.description;
        }
    }

    private void complete() {
        if (suggestions.isEmpty()) return;

        MultilineTextField field = field();
        if (field == null) return;

        LineInfo info = currentLine(field);
        int tokenStart = completionStart;
        String completion = suggestions.get(0);
        String value = field.value();
        int end = info.cursor();
        if (end > tokenStart && !Character.isWhitespace(value.charAt(end - 1))) {
            while (end < value.length() && isCompletionCharacter(value.charAt(end))) end++;
        }
        field.setValue(value.substring(0, tokenStart) + completion + value.substring(end));
        field.seekCursor(Whence.ABSOLUTE, tokenStart + completion.length());
        refreshHints();
    }

    private static boolean isCompletionCharacter(char c) {
        return Character.isLetterOrDigit(c) || c == '_' || c == '-' || c == ':' || c == '.' || c == '/';
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        super.extractMenuBackground(graphics);
        refreshHints();

        int w = editor.getWidth() + GUTTER;
        int x = editor.getX() - GUTTER;

        Ui.dim(graphics, width, height);
        Ui.box(graphics, x - 8, 8, w + 16, height - 16);
        Ui.header(graphics, x - 7, 9, w + 14, 20);
        graphics.fill(activeTabX, 10, activeTabX + activeTabWidth - 2, 29, Theme.surface);
        graphics.fill(activeTabX, 10, activeTabX + activeTabWidth - 2, 12, Theme.info);
        graphics.text(font, font.plainSubstrByWidth(tabName(), activeTabWidth - 24), activeTabX + 7, 17, Theme.text, false);
        if (dirty()) graphics.fill(activeTabX + activeTabWidth - 10, 18, activeTabX + activeTabWidth - 6, 22, Theme.info);
        graphics.text(font, "Name", x, 40, Theme.soft, false);

        int border = editor.isFocused() ? Theme.info : Theme.border;
        Ui.box(graphics, x - 1, editor.getY() - 1, w + 2, editor.getHeight() + 2, Theme.inset, border);
        graphics.fill(editor.getX() - 1, editor.getY(), editor.getX(), editor.getBottom(), Theme.edge);

        if (saveError.isEmpty()) {
            graphics.text(font, font.plainSubstrByWidth(hint, w), x, height - 70, Theme.soft, false);
            if (!suggestions.isEmpty()) {
                String completion = "Tab: " + String.join("  ", suggestions);
                graphics.text(font, font.plainSubstrByWidth(completion, w), x, height - 59, Theme.info, false);
            }
        } else {
            graphics.text(font, font.plainSubstrByWidth(saveError, w), x, height - 70, Theme.bad, false);
        }

        graphics.fill(x, height - 40, x + w, height - 39, Theme.line);
        super.extractRenderState(graphics, mouseX, mouseY, delta);
        drawScriptGutter(graphics, mouseX, mouseY);
    }

    private void drawScriptGutter(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        int y = editor.getY() + 4 - (int) editor.scrollAmount();
        int left = editor.getX() - GUTTER + 2;
        var field = field();
        String text = field.value();
        if (braceText != text || braceCursor != field.cursor()) {
            braceText = text;
            braceCursor = field.cursor();
            matchingBraces = MacroEditorSyntax.matchingBraces(text, braceCursor);
        }
        int error = 0;
        int number = 1;
        int start = 0;
        int end = text.indexOf('\n');
        for (var line : field.iterateLines()) {
            if (y >= editor.getBottom()) break;
            while (end >= 0 && end < line.beginIndex()) {
                start = end + 1;
                end = text.indexOf('\n', start);
                number++;
            }
            if (y >= editor.getY() && y + CODE_LINE_HEIGHT <= editor.getBottom()) {
                if (line.beginIndex() == start) {
                    String label = Integer.toString(number);
                    graphics.text(codeFont, label, editor.getX() - 7 - codeFont.width(label), y, Theme.dim, false);
                }
                if (line.beginIndex() == start) {
                    int column = 0;
                    for (int i = start; i < line.endIndex(); i++) {
                        char c = text.charAt(i);
                        if (c == ' ') column++;
                        else if (c == '\t') column += INDENT.length() - column % INDENT.length();
                        else break;
                        if (column % INDENT.length() == 0) {
                            int guide = editor.getX() + 4 + codeFont.width(text.substring(start, i + 1)) - 2;
                            graphics.fill(guide, y, guide + 1, y + CODE_LINE_HEIGHT, Theme.edge);
                        }
                    }
                }
                for (int brace : matchingBraces) {
                    if (brace < line.beginIndex() || brace >= line.endIndex()) continue;
                    int braceX = editor.getX() + 4 + codeFont.width(text.substring(line.beginIndex(), brace));
                    graphics.fill(braceX, y + codeFont.lineHeight - 1, braceX + codeFont.width(text.substring(brace, brace + 1)), y + codeFont.lineHeight, Theme.info);
                }
            }
            if (error < errorOffsets.size() && errorOffsets.get(error) <= line.endIndex()) {
                int top = Math.max(editor.getY(), y);
                int bottom = Math.min(editor.getBottom(), y + CODE_LINE_HEIGHT);
                if (top < bottom) {
                    graphics.fill(editor.getX() - 4, top, editor.getX() - 2, bottom, Theme.bad);
                    if (mouseX >= left && mouseX < editor.getRight() - editor.scrollbarWidth()
                        && mouseY >= top && mouseY < bottom) {
                        var problem = validation.errors().get(error);
                        var message = Component.literal("Line " + problem.line() + ": " + problem.message());
                        graphics.setTooltipForNextFrame(font.split(message, Math.min(260, width - 24)), mouseX, mouseY);
                    }
                }
                error++;
            }
            y += CODE_LINE_HEIGHT;
        }
    }

    @Override
    public boolean keyPressed(KeyEvent input) {
        if (listeningForKey) {
            captureKey(input.key() == GLFW.GLFW_KEY_ESCAPE ? GLFW.GLFW_KEY_UNKNOWN : input.key());
            return true;
        }
        if (input.key() == GLFW.GLFW_KEY_ESCAPE) {
            apply(false);
            return true;
        }
        if (input.key() == GLFW.GLFW_KEY_S && input.hasControlDown()) {
            apply(false, false);
            return true;
        }
        if (input.hasControlDown() && parent instanceof MacroScreen manager) {
            if (input.key() == GLFW.GLFW_KEY_O) {
                switchTo(manager);
                return true;
            }
            if (input.key() == GLFW.GLFW_KEY_TAB && manager.openEditors().size() > 1) {
                var tabs = manager.openEditors();
                int index = Math.floorMod(tabs.indexOf(this) + (input.hasShiftDown() ? -1 : 1), tabs.size());
                switchTo(tabs.get(index));
                return true;
            }
        }
        if (input.key() == GLFW.GLFW_KEY_F8 && !errorOffsets.isEmpty()) {
            jumpError(input.hasShiftDown());
            return true;
        }
        if ((input.key() == GLFW.GLFW_KEY_ENTER || input.key() == GLFW.GLFW_KEY_KP_ENTER) && editor.isFocused()) {
            var field = field();
            var line = currentLine(field);
            String before = line.before();
            String indent = before.substring(0, before.length() - before.stripLeading().length());
            int comment = MacroCode.commentStartAt(before, 0);
            String code = (comment < 0 ? before : before.substring(0, comment)).stripTrailing();
            boolean opensBlock = code.endsWith("{") && MacroEditorSyntax.isCode(code);
            String newline = "\n" + indent + (opensBlock ? INDENT : "");
            if (opensBlock && !field.hasSelection() && line.cursor() < field.value().length()
                && field.value().charAt(line.cursor()) == '}') {
                field.insertText(newline + "\n" + indent);
                field.seekCursor(Whence.ABSOLUTE, line.cursor() + newline.length());
            } else {
                field.insertText(newline);
            }
            return true;
        }
        if (input.key() == GLFW.GLFW_KEY_TAB && !input.hasShiftDown() && editor != null && editor.isFocused()) {
            refreshHints();
            if (!suggestions.isEmpty()) complete();
            else {
                int column = currentLine(field()).before().length();
                field().insertText(" ".repeat(INDENT.length() - column % INDENT.length()));
            }
            return true;
        }
        if (input.key() == GLFW.GLFW_KEY_BACKSPACE && editor.isFocused() && !field().hasSelection()
            && removeIndent(field())) return true;
        return super.keyPressed(input);
    }

    private void jumpError(boolean previous) {
        var field = field();
        int cursor = field.cursor();
        int index = java.util.Collections.binarySearch(errorOffsets, cursor);
        int next = index >= 0 ? index + (previous ? -1 : 1) : -index - 1 - (previous ? 1 : 0);
        setFocused(editor);
        field.seekCursor(Whence.ABSOLUTE, errorOffsets.get(Math.floorMod(next, errorOffsets.size())));
    }

    @Override
    public boolean charTyped(CharacterEvent input) {
        if (!listeningForKey && editor.isFocused()) {
            var field = field();
            var line = currentLine(field);
            int typed = input.codepoint();
            if (MacroEditorSyntax.isCode(line.before())) {
                int cursor = field.cursor();
                if (!field.hasSelection() && (typed == '}' || typed == ')' || typed == ']')
                    && cursor < field.value().length() && field.value().charAt(cursor) == typed) {
                    field.seekCursor(Whence.ABSOLUTE, cursor + 1);
                    return true;
                }
                String closer = switch (typed) {
                    case '{' -> "}";
                    case '(' -> ")";
                    case '[' -> "]";
                    default -> "";
                };
                if (!closer.isEmpty() && !field.hasSelection() && field.value().length() + 2 <= field.characterLimit()) {
                    field.insertText(input.codepointAsString() + closer);
                    field.seekCursor(Whence.ABSOLUTE, cursor + 1);
                    return true;
                }
                if (typed == '}' && !field.hasSelection()) removeIndent(field);
            }
        }
        return super.charTyped(input);
    }

    private boolean removeIndent(MultilineTextField field) {
        String before = currentLine(field).before();
        if (before.isEmpty() || !before.isBlank()) return false;
        if (before.endsWith("\t")) {
            field.deleteText(-1);
            return true;
        }
        if (before.length() % INDENT.length() == 0 && before.endsWith(INDENT)) {
            field.deleteText(-INDENT.length());
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent click, boolean doubled) {
        if (listeningForKey) {
            captureKey(click.button());
            return true;
        }
        return super.mouseClicked(click, doubled);
    }
}
