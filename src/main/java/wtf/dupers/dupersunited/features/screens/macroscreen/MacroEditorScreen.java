package wtf.dupers.dupersunited.features.screens.macroscreen;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.components.MultilineTextField;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.Whence;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;
import wtf.dupers.dupersunited.features.macros.MacroCode;
import wtf.dupers.dupersunited.features.macros.MacroManager;
import wtf.dupers.dupersunited.features.macros.Macros;
import wtf.dupers.dupersunited.features.screens.ui.DuScreen;
import wtf.dupers.dupersunited.features.screens.ui.Theme;
import wtf.dupers.dupersunited.features.screens.ui.Ui;
import wtf.dupers.dupersunited.keybinds.KeybindManager;
import wtf.dupers.dupersunited.mixin.accessor.MultiLineEditBoxAccessor;

import java.util.List;
import java.util.Locale;
import java.util.ArrayList;

import static wtf.dupers.dupersunited.MainClient.mc;

public class MacroEditorScreen extends Screen {
    public static final Component SCRIPT_LABEL = Component.literal("Macro script");
    private static final int TIPS_WIDTH = 184;
    private static final int TIPS_GAP = 16;

    private final Screen parent;
    private final Macros.Macro macro;

    private String pendingName;
    private String pendingText;
    private int pendingKey;
    private boolean listeningForKey;
    private MultiLineEditBox editor;
    private EditBox nameField;
    private Button bindButton;
    private List<String> errors = List.of();
    private List<MacroCode.Diagnostic> diagnostics = List.of();
    private List<Integer> errorOffsets = List.of();
    private List<String> suggestions = List.of();
    private String hint = "";
    private String checkedText;
    private String checkMessage;

    public MacroEditorScreen(Screen parent, Macros.Macro macro) {
        super(Component.literal("Macro Editor"));
        this.parent = parent;
        this.macro = macro;
        this.pendingName = macro.name();
        this.pendingKey = macro.key();
        this.pendingText = MacroCode.restoreDraft(macro.code(), macro.actions());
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

        editor = MultiLineEditBox.builder()
            .setX(x)
            .setY(60)
            .setShowBackground(false)
            .build(font, w, Math.max(18, height - 140), SCRIPT_LABEL);
        editor.setCharacterLimit(100_000);
        editor.setValue(pendingText);
        editor.setValueListener(text -> {
            if (text.equals(checkedText)) return;
            errors = List.of();
            diagnostics = List.of();
            errorOffsets = List.of();
            checkMessage = null;
        });
        addRenderableWidget(editor);
        setInitialFocus(editor);
        refreshHints();

        int buttonGap = 4;
        int buttons = sideTips ? 5 : 6;
        int buttonWidth = Math.min(70, (w - (buttons - 1) * buttonGap) / buttons);
        int buttonsY = height - 34;
        int right = x + w;
        addRenderableWidget(Button.builder(Component.literal("Delete").withStyle(ChatFormatting.RED), btn -> confirmDelete())
            .bounds(x, buttonsY, buttonWidth, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Check"), btn -> {
            var actions = parseDraft(editor.getValue());
            if (actions != null) checkMessage = "Script is valid (" + actions.size() + " actions).";
        }).bounds(right - buttonWidth * 4 - buttonGap * 3, buttonsY, buttonWidth, 20).build());
        if (sideTips) {
            addRenderableWidget(new MacroTipsList(font, right + TIPS_GAP, 9, TIPS_WIDTH, height - 18, this::insertExample));
        } else {
            addRenderableWidget(Button.builder(Component.literal("Tips"), btn -> openTips())
                .bounds(x + buttonWidth + buttonGap, buttonsY, buttonWidth, 20).build());
        }
        addRenderableWidget(Button.builder(Component.literal("Cancel"), btn -> mc.gui.setScreen(parent))
            .bounds(right - buttonWidth * 3 - buttonGap * 2, buttonsY, buttonWidth, 20).build());
        addRenderableWidget(Button.builder(Component.literal(buttonWidth >= 52 ? "Run Draft" : "Run").withStyle(ChatFormatting.AQUA), btn -> run())
            .tooltip(Tooltip.create(Component.literal("Run Draft supports chat and wait actions. Use Check to validate any script.")))
            .bounds(right - buttonWidth * 2 - buttonGap, buttonsY, buttonWidth, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Save").withColor(Theme.good), btn -> apply())
            .bounds(right - buttonWidth, buttonsY, buttonWidth, 20).build());
    }

    private void openTips() {
        mc.gui.setScreen(new DuScreen(Component.literal("Macro Tips"), this, null) {
            @Override
            protected void init() {
                int w = Math.min(400, width - 20);
                MacroTipsList tips = addRenderableWidget(new MacroTipsList(font, (width - w) / 2, 9, w, height - 43, example -> {
                    insertExample(example);
                    onClose();
                }));
                addRenderableWidget(Button.builder(Component.literal("Back to Editor"), btn -> onClose())
                    .bounds(width / 2 - 60, height - 29, 120, 20).build());
                setInitialFocus(tips);
            }

            @Override
            public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
                super.extractMenuBackground(graphics);
                drawStructure(graphics, mouseX, mouseY);
                super.extractRenderState(graphics, mouseX, mouseY, delta);
            }
        });
    }

    private void insertExample(String example) {
        var field = field();
        LineInfo line = currentLine(field);
        String text = field.value();
        int nextLine = line.lineStart() + line.line().length();
        String inserted = (line.line().isEmpty() ? "" : "\n") + example;
        field.setValue(text.substring(0, nextLine) + inserted + text.substring(nextLine));
        field.seekCursor(Whence.ABSOLUTE, nextLine + inserted.length());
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
                mc.gui.setScreen(parent);
            } else {
                if (confirmed) errors = List.of("Could not delete the macro.");
                mc.gui.setScreen(this);
            }
        }, Component.literal("Delete " + macro.name() + "?"), Component.literal("This cannot be undone."),
            Component.literal("Delete"), Component.literal("Cancel")));
    }

    private void apply() {
        String code = editor.getValue();
        List<Macros.MacroAction> actions = parseDraft(code);
        if (actions == null) return;

        String name = Macros.normalizeName(nameField.getValue().trim());
        if (name.isEmpty()) {
            errors = List.of("Name cannot be empty.");
            return;
        }

        Macros macros = Macros.getInstance();
        if (!macros.isValidMacroName(name)) {
            errors = List.of("Macro names cannot contain path separators or control characters.");
            return;
        }
        Macros.Macro matching = macros.getMacro(name);
        if (matching != null && !matching.name().equals(macro.name())) {
            errors = List.of("Name is already in use.");
            return;
        }
        /*
        boolean newOrChatBinding = pendingKey != macro.key() || MacroManager.isChatOnly(macro.actions());
        if (pendingKey != GLFW.GLFW_KEY_UNKNOWN && newOrChatBinding && !MacroManager.isChatOnly(actions)) {
            errors = List.of("Clear the bind before saving actions other than chat or waits.");
            return;
        }
         */
        if (!macros.saveMacroEdits(macro, name, pendingKey, actions, code)) {
            errors = List.of("Could not save the macro. Your edits are still here.");
            return;
        }
        KeybindManager.ignoreHeldRegisteredKey(pendingKey);
        mc.gui.setScreen(parent);
    }

    private void run() {
        List<Macros.MacroAction> actions = parseDraft(editor.getValue());
        if (actions == null) return;
        if (actions.isEmpty()) {
            errors = List.of("Add at least one action to run the macro.");
            return;
        }
        if (!MacroManager.isChatOnly(actions)) {
            errors = List.of("Run Draft supports chat and waits. Use Check for this script.");
            return;
        }
        if (mc.player == null || mc.getConnection() == null) {
            errors = List.of("Join a world to run a macro.");
            return;
        }

        Macros.Macro draft = new Macros.Macro(macro.name(), pendingKey, actions, macro.description(), macro.version(), editor.getValue());
        if (!MacroManager.startVerboseChatMacro(draft)) {
            errors = List.of("Run supports chat and wait actions only.");
            return;
        }
        errors = List.of();
    }

    private @Nullable List<Macros.MacroAction> parseDraft(String code) {
        checkedText = code;
        checkMessage = null;
        MacroCode.Result result = MacroCode.parse(code);
        diagnostics = result.errors();
        errorOffsets = List.of();
        if (!result.ok()) {
            var offsets = new ArrayList<Integer>();
            int line = 1;
            int offset = 0;
            for (var error : diagnostics) {
                while (line < error.line()) {
                    int end = code.indexOf('\n', offset);
                    if (end < 0) break;
                    offset = end + 1;
                    line++;
                }
                offsets.add(offset);
            }
            errorOffsets = offsets;
            errors = diagnostics.stream().map(error -> "Line " + error.line() + ": " + error.message()).toList();
            jumpToLine(diagnostics.getFirst().line());
            return null;
        }
        errors = List.of();
        return result.actions();
    }

    private void jumpToLine(int line) {
        String text = editor.getValue();
        int offset = 0;
        for (int i = 1; i < line; i++) {
            int newline = text.indexOf('\n', offset);
            if (newline < 0) break;
            offset = newline + 1;
        }
        setFocused(editor);
        field().seekCursor(Whence.ABSOLUTE, offset);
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
        String typed = info.before().stripLeading().replaceFirst("^@\\d+\\s+", "");
        String prefix = typed.toLowerCase(Locale.ROOT);

        if (!typed.isEmpty() && !typed.contains(" ") && !typed.contains("\t")) {
            suggestions = MacroCode.ACTIONS.stream().map(action -> action.keyword)
                .filter(name -> name.startsWith(prefix) && !name.equals(prefix))
                .limit(8)
                .toList();
        } else {
            suggestions = List.of();
        }

        String trimmed = info.line().strip().replaceFirst("^@\\d+\\s+", "");
        String keyword = trimmed.isEmpty() ? "" : trimmed.split("\\s+")[0].toLowerCase(Locale.ROOT);
        var action = MacroCode.action(keyword);
        if (keyword.isEmpty()) {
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
        String before = info.before().stripLeading().replaceFirst("^@\\d+\\s+", "");
        int leading = info.before().length() - before.length();
        int tokenStart = info.lineStart() + leading;
        String completion = suggestions.get(0);
        String value = field.value();

        field.setValue(value.substring(0, tokenStart) + completion + value.substring(info.cursor()));
        field.seekCursor(Whence.ABSOLUTE, tokenStart + completion.length());
        refreshHints();
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        super.extractMenuBackground(graphics);
        refreshHints();

        int w = editor.getWidth();
        int x = editor.getX();

        Ui.dim(graphics, width, height);
        Ui.box(graphics, x - 8, 8, w + 16, height - 16);
        Ui.header(graphics, x - 7, 9, w + 14, 20);
        graphics.text(font, getTitle(), x, 15, Theme.text);
        String syntax = font.plainSubstrByWidth("@ms delay  |  # comment", Math.max(0, w - font.width(getTitle()) - 8));
        graphics.text(font, syntax, x + w - font.width(syntax), 15, Theme.dim, false);
        graphics.text(font, "Name", x, 40, Theme.soft, false);

        int border = editor.isFocused() ? Theme.info : Theme.border;
        Ui.box(graphics, x - 1, editor.getY() - 1, w + 2, editor.getHeight() + 2, Theme.inset, border);

        if (errors.isEmpty()) {
            String message = checkMessage == null ? hint : checkMessage;
            graphics.text(font, font.plainSubstrByWidth(message, w), x, height - 70, checkMessage == null ? Theme.soft : Theme.good, false);
            if (!suggestions.isEmpty()) {
                String completion = "Tab: " + String.join("  ", suggestions);
                graphics.text(font, font.plainSubstrByWidth(completion, w), x, height - 59, Theme.info, false);
            }
        } else {
            for (int i = 0; i < Math.min(errors.size(), 3); i++) {
                graphics.text(font, font.plainSubstrByWidth(errors.get(i), w), x, height - 72 + i * 10, Theme.bad, false);
            }
        }

        graphics.fill(x, height - 40, x + w, height - 39, Theme.line);
        super.extractRenderState(graphics, mouseX, mouseY, delta);
        drawErrorMarkers(graphics);
    }

    private void drawErrorMarkers(GuiGraphicsExtractor graphics) {
        if (errorOffsets.isEmpty()) return;
        int y = editor.getY() + 4 - (int) editor.scrollAmount();
        int error = 0;
        for (var line : field().iterateLines()) {
            if (error == errorOffsets.size() || y >= editor.getBottom()) break;
            if (errorOffsets.get(error) <= line.endIndex()) {
                if (y >= editor.getY()) graphics.fill(editor.getX() - 5, y, editor.getX() - 3,
                    Math.min(editor.getBottom(), y + font.lineHeight - 1), Theme.bad);
                error++;
            }
            y += font.lineHeight;
        }
    }

    @Override
    public boolean keyPressed(KeyEvent input) {
        if (listeningForKey) {
            captureKey(input.key() == GLFW.GLFW_KEY_ESCAPE ? GLFW.GLFW_KEY_UNKNOWN : input.key());
            return true;
        }
        if (input.key() == GLFW.GLFW_KEY_ESCAPE) {
            apply();
            return true;
        }
        if (input.key() == GLFW.GLFW_KEY_TAB && !input.hasShiftDown() && editor != null && editor.isFocused()) {
            refreshHints();
            if (suggestions.isEmpty()) return super.keyPressed(input);
            complete();
            return true;
        }
        return super.keyPressed(input);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent click, boolean doubled) {
        if (listeningForKey) {
            captureKey(click.button());
            return true;
        }
        int row = (int) Math.floor((click.y() - (height - 72)) / 10);
        if (click.button() == 0 && row >= 0 && row < Math.min(3, diagnostics.size())
            && click.x() >= editor.getX() && click.x() < editor.getRight()) {
            jumpToLine(diagnostics.get(row).line());
            return true;
        }
        return super.mouseClicked(click, doubled);
    }
}
