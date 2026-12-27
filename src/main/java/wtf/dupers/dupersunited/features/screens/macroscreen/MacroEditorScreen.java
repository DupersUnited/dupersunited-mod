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
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;
import wtf.dupers.dupersunited.features.macros.MacroCode;
import wtf.dupers.dupersunited.features.macros.MacroManager;
import wtf.dupers.dupersunited.features.macros.Macros;
import wtf.dupers.dupersunited.features.screens.ui.Theme;
import wtf.dupers.dupersunited.features.screens.ui.Ui;
import wtf.dupers.dupersunited.mixin.accessor.MultiLineEditBoxAccessor;

import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;

import static wtf.dupers.dupersunited.MainClient.mc;

public class MacroEditorScreen extends Screen {
    public static final Component SCRIPT_LABEL = Component.literal("Macro script");

    private final Screen parent;
    private Macros.Macro macro;

    private String pendingName;
    private String pendingText;
    private MultiLineEditBox editor;
    private EditBox nameField;
    private List<String> errors = List.of();
    private List<String> suggestions = List.of();
    private String hint = "";

    public MacroEditorScreen(Screen parent, Macros.Macro macro) {
        super(Component.literal("Macro Editor"));
        this.parent = parent;
        this.macro = macro;
        this.pendingName = macro.name();
        this.pendingText = MacroCode.format(macro.actions());
        if (macro.code() != null) {
            MacroCode.Result saved = MacroCode.parse(macro.code());
            if (saved.ok() && MacroCode.format(saved.actions()).equals(pendingText)) pendingText = macro.code();
        }
    }

    @Override
    protected void init() {
        if (editor != null) {
            pendingName = nameField.getValue();
            pendingText = editor.getValue();
        }

        int w = Math.min(400, width - 20);
        int x = (width - w) / 2;

        nameField = new EditBox(font, x + 42, 35, w - 42, 18, Component.literal("Macro name")) {
            @Override
            public void insertText(String text) {
                super.insertText(Macros.normalizeName(text));
            }
        };
        nameField.setMaxLength(64);
        nameField.setValue(pendingName);
        addRenderableWidget(nameField);

        editor = MultiLineEditBox.builder()
            .setX(x)
            .setY(60)
            .setShowBackground(false)
            .build(font, w, Math.max(18, height - 146), SCRIPT_LABEL);
        editor.setCharacterLimit(100_000);
        editor.setValue(pendingText);
        addRenderableWidget(editor);
        setInitialFocus(editor);
        refreshHints();

        int buttonWidth = Math.min(72, (w - 12) / 4);
        int buttonsY = height - 34;
        int right = x + w;
        addRenderableWidget(Button.builder(Component.literal("Delete").withStyle(ChatFormatting.RED), btn -> confirmDelete())
            .bounds(x, buttonsY, buttonWidth, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Cancel"), btn -> mc.gui.setScreen(parent))
            .bounds(right - buttonWidth * 3 - 8, buttonsY, buttonWidth, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Run").withStyle(ChatFormatting.AQUA), btn -> run())
            .tooltip(Tooltip.create(Component.literal("Run this draft's chat and wait actions without saving")))
            .bounds(right - buttonWidth * 2 - 4, buttonsY, buttonWidth, 20).build());
        addRenderableWidget(new Button(right - buttonWidth, buttonsY, buttonWidth, 20, Component.literal("Save"),
            btn -> apply(), Supplier::get) {
            @Override
            protected void extractContents(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
                int fill = isHoveredOrFocused() ? 0xFFCAF3C6 : Theme.good;
                Ui.box(graphics, getX(), getY(), getWidth(), getHeight(), fill, isFocused() ? Theme.text : fill);
                graphics.centeredText(font, getMessage(), getX() + getWidth() / 2, getY() + 6, Theme.header);
            }
        });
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
        MacroCode.Result result = MacroCode.parse(code);
        if (!result.ok()) {
            errors = result.errors();
            return;
        }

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
        List<Macros.MacroAction> actions = result.actions();
        MacroCode.keepUnchangedActions(macro.actions(), actions);
        if (!macros.saveMacroEdits(macro, name, actions, code)) {
            errors = List.of("Could not save the macro. Your edits are still here.");
            return;
        }
        mc.gui.setScreen(parent);
    }

    private void run() {
        if (mc.player == null || mc.getConnection() == null) {
            errors = List.of("Join a world to run a macro.");
            return;
        }
        MacroCode.Result result = MacroCode.parse(editor.getValue());
        if (!result.ok()) {
            errors = result.errors();
            return;
        }
        if (result.actions().isEmpty()) {
            errors = List.of("Add at least one action to run the macro.");
            return;
        }

        MacroCode.keepUnchangedActions(macro.actions(), result.actions());
        Macros.Macro draft = new Macros.Macro(macro.name(), macro.key(), result.actions(), macro.description(), macro.version());
        if (!MacroManager.startVerboseChatMacro(draft)) {
            errors = List.of("Run supports chat and wait actions only.");
            return;
        }
        errors = List.of();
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
        String typed = info.before().stripLeading();
        String prefix = typed.toLowerCase(Locale.ROOT);

        if (!typed.isEmpty() && !typed.contains(" ") && !typed.contains("\t")) {
            suggestions = MacroCode.ACTION_NAMES.stream()
                .filter(name -> name.startsWith(prefix) && !name.equals(prefix))
                .limit(8)
                .toList();
        } else {
            suggestions = List.of();
        }

        String trimmed = info.line().strip();
        String action = trimmed.isEmpty() ? "" : trimmed.split("\\s+")[0].toLowerCase(Locale.ROOT);
        if (action.isEmpty()) {
            hint = "Type an action name. Tab completes it.";
        } else {
            hint = MacroCode.ACTION_HINTS.getOrDefault(action, "Unknown action. Tab completes names.");
        }
    }

    private void complete() {
        if (suggestions.isEmpty()) return;

        MultilineTextField field = field();
        if (field == null) return;

        LineInfo info = currentLine(field);
        int leading = info.before().length() - info.before().stripLeading().length();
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

        int w = Math.min(400, width - 20);
        int x = (width - w) / 2;

        Ui.dim(graphics, width, height);
        Ui.box(graphics, x - 8, 8, w + 16, height - 16);
        Ui.header(graphics, x - 7, 9, w + 14, 20);
        graphics.text(font, getTitle(), x, 15, Theme.text);
        String syntax = "# for comments";
        graphics.text(font, syntax, x + w - font.width(syntax), 15, Theme.dim, false);
        graphics.text(font, "Name", x, 40, Theme.soft, false);

        if (editor != null) {
            int left = editor.getX();
            int top = editor.getY();
            int right = left + editor.getWidth();
            int bottom = top + editor.getHeight();
            int border = editor.isFocused() ? Theme.info : Theme.border;
            Ui.box(graphics, left - 1, top - 1, right - left + 2, bottom - top + 2, Theme.inset, border);
        }

        if (errors.isEmpty()) {
            graphics.text(font, font.plainSubstrByWidth(hint, w), x, height - 70, Theme.soft, false);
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
    }

    @Override
    public boolean keyPressed(KeyEvent input) {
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
}
