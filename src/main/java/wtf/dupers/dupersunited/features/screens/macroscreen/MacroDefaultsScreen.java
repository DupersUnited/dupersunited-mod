package wtf.dupers.dupersunited.features.screens.macroscreen;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import wtf.dupers.dupersunited.features.ConfigManager;
import wtf.dupers.dupersunited.features.ModSettings;
import wtf.dupers.dupersunited.features.screens.ui.DuScreen;
import wtf.dupers.dupersunited.features.screens.ui.Theme;
import wtf.dupers.dupersunited.features.screens.ui.Ui;

final class MacroDefaultsScreen extends DuScreen {
    private static final String[] LABELS = {"Recording name", "Target GUI (* for any)", "Initial delay (ms)", "Action interval (ms)"};
    private final EditBox[] fields = new EditBox[LABELS.length];
    private String error = "";

    MacroDefaultsScreen(Screen parent) {
        super(Component.literal("Macro Defaults"), parent, null);
    }

    @Override
    protected void init() {
        int w = Math.min(300, width - 20);
        int x = (width - w) / 2;
        int y = Math.max(4, (height - 152) / 2);
        String[] values = {
            ModSettings.macroRecordName.getValue(), ModSettings.macroRecordGui.getValue(),
            ModSettings.macroFirstClickDelay.getValue().toString(), ModSettings.macroClickInterval.getValue().toString()
        };
        for (int i = 0; i < fields.length; i++) {
            String value = fields[i] == null ? values[i] : fields[i].getValue();
            fields[i] = addRenderableWidget(new EditBox(font, x + w / 2, y + 22 + i * 21, w / 2 - 8, 18, Component.literal(LABELS[i])));
            fields[i].setMaxLength(128);
            fields[i].setValue(value);
        }
        addRenderableWidget(Button.builder(Component.literal("Cancel"), btn -> onClose())
            .bounds(x + w - 124, y + 124, 56, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Save"), btn -> save())
            .bounds(x + w - 64, y + 124, 56, 20).build());
    }

    private void save() {
        try {
            float initial = Float.parseFloat(fields[2].getValue());
            float interval = Float.parseFloat(fields[3].getValue());
            if (!(initial >= 1 && initial <= 1000 && interval >= 1 && interval <= 1000)) throw new NumberFormatException();
            ModSettings.macroFirstClickDelay.setValue(initial);
            ModSettings.macroClickInterval.setValue(interval);
        } catch (NumberFormatException e) {
            error = "Delays must be between 1 and 1000 ms.";
            return;
        }
        ModSettings.macroRecordName.setValue(fields[0].getValue());
        ModSettings.macroRecordGui.setValue(fields[1].getValue());
        ConfigManager.save();
        onClose();
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        super.extractMenuBackground(graphics);
        drawStructure(graphics, mouseX, mouseY);
        int w = Math.min(300, width - 20);
        int x = (width - w) / 2;
        int y = Math.max(4, (height - 152) / 2);
        Ui.box(graphics, x, y, w, 152);
        Ui.header(graphics, x + 1, y + 1, w - 2, 18);
        graphics.text(font, getTitle(), x + 8, y + 5, Theme.text);
        for (int i = 0; i < fields.length; i++) {
            graphics.text(font, font.plainSubstrByWidth(LABELS[i], w / 2 - 12), x + 8, fields[i].getY() + 5, Theme.soft, false);
        }
        graphics.text(font, error, x + 8, y + 109, Theme.bad, false);
        super.extractRenderState(graphics, mouseX, mouseY, delta);
    }
}
