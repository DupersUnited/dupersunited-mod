package wtf.dupers.dupersunited.features.screens.macroscreen;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.components.MultilineTextField;
import net.minecraft.client.gui.components.Whence;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;
import wtf.dupers.dupersunited.features.macros.MacroCode;
import wtf.dupers.dupersunited.features.macros.Macros;
import wtf.dupers.dupersunited.mixin.accessor.MultiLineEditBoxAccessor;
import wtf.dupers.dupersunited.utils.ColorUtil;

import java.util.List;
import java.util.Locale;

import static wtf.dupers.dupersunited.MainClient.mc;

public class MacroEditorScreen extends Screen {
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

        nameField = new EditBox(font, x + 45, 39, w - 45, 18, Component.literal("name"));
        nameField.setMaxLength(64);
        nameField.setValue(pendingName);
        addRenderableWidget(nameField);

        editor = MultiLineEditBox.builder()
            .setX(x)
            .setY(64)
            .setShowBackground(false)
            .build(font, w, height - 156, Component.literal("actions"));
        editor.setCharacterLimit(100_000);
        editor.setValue(pendingText);
        addRenderableWidget(editor);
        setInitialFocus(editor);
        refreshHints();

        addRenderableWidget(Button.builder(Component.literal("Save"), btn -> apply())
            .bounds(width / 2 - 145, height - 28, 90, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Cancel"), btn -> mc.gui.setScreen(parent))
            .bounds(width / 2 - 45, height - 28, 90, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Delete").withStyle(ChatFormatting.RED), btn -> confirmDelete())
            .bounds(width / 2 + 55, height - 28, 90, 20).build());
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

        String name = nameField.getValue().trim();
        if (name.isEmpty()) {
            errors = List.of("Name cannot be empty.");
            return;
        }

        Macros macros = Macros.getInstance();
        if (!macros.isValidMacroName(name)) {
            errors = List.of("Macro names cannot contain path separators or control characters.");
            return;
        }
        if (!name.equals(macro.name()) && macros.getMacro(name) != null) {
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

        graphics.fill(x - 8, 8, x + w + 8, height - 8, ColorUtil.DEEP_SAPPHIRE);
        graphics.centeredText(font, Component.literal("MACRO EDITOR").withStyle(ChatFormatting.BOLD), width / 2, 14, 0xFFFFFFFF);
        graphics.centeredText(font, Component.literal("One action per line, # for comments").withStyle(ChatFormatting.GRAY), width / 2, 25, 0xFFFFFFFF);
        graphics.text(font, Component.literal("Name:"), x, 44, 0xFFAAAAAA);

        if (editor != null) {
            int left = editor.getX();
            int top = editor.getY();
            int right = left + editor.getWidth();
            int bottom = top + editor.getHeight();
            int border = editor.isFocused() ? 0xFF83BDE5 : 0xFF637F9C;
            graphics.fill(left - 1, top - 1, right + 1, bottom + 1, border);
            graphics.fill(left, top, right, bottom, 0xFF111B2A);
        }

        if (!suggestions.isEmpty()) {
            graphics.text(font, Component.literal("Tab: " + String.join("  ", suggestions)).withStyle(ChatFormatting.AQUA), x, height - 84, 0xFFFFFFFF);
        }
        if (!hint.isEmpty()) {
            graphics.text(font, Component.literal(hint).withStyle(ChatFormatting.GRAY), x, height - 72, 0xFFFFFFFF);
        }

        for (int i = 0; i < Math.min(errors.size(), 3); i++) {
            graphics.text(font, Component.literal(errors.get(i)).withStyle(ChatFormatting.RED), x, height - 58 + i * 10, 0xFFFFFFFF);
        }

        super.extractRenderState(graphics, mouseX, mouseY, delta);
    }

    @Override
    public boolean keyPressed(KeyEvent input) {
        if (input.key() == GLFW.GLFW_KEY_ESCAPE) {
            apply();
            return true;
        }
        if (input.key() == GLFW.GLFW_KEY_TAB && editor != null && editor.isFocused()) {
            complete();
            return true;
        }
        return super.keyPressed(input);
    }
}
