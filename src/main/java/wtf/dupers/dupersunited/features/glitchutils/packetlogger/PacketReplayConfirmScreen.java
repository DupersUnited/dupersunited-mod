package wtf.dupers.dupersunited.features.glitchutils.packetlogger;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.NonNull;
import wtf.dupers.dupersunited.features.screens.ui.DuScreen;
import wtf.dupers.dupersunited.features.screens.ui.Theme;

import static wtf.dupers.dupersunited.MainClient.mc;

public class PacketReplayConfirmScreen extends DuScreen {
    private final PacketLogEntry entry;
    private EditBox countInput;
    private String error;

    public PacketReplayConfirmScreen(Screen parent, PacketLogEntry entry) {
        super(Component.literal("Replay Packet"), parent, null);
        this.entry = entry;
    }

    @Override
    protected void init() {
        int groupTop = (height - 142) / 2;
        countInput = new EditBox(font, width / 2 - 45, groupTop + 62, 90, 20, Component.literal("Packet count"));
        countInput.setMaxLength(4);
        countInput.setValue("1");
        countInput.setResponder(value -> {
            String digits = value.replaceAll("\\D", "");
            if (!digits.equals(value)) countInput.setValue(digits);
            error = null;
        });
        addRenderableWidget(countInput);
        addRenderableWidget(Button.builder(Component.literal("SEND"), _ -> sendPackets())
            .bounds(width / 2 - 105, groupTop + 96, 95, 20).build());
        addRenderableWidget(Button.builder(Component.literal("CANCEL"), _ -> onClose())
            .bounds(width / 2 + 10, groupTop + 96, 95, 20).build());
    }

    private void sendPackets() {
        int count;
        try {
            count = Integer.parseInt(countInput.getValue());
        } catch (NumberFormatException e) {
            error = "Please put in a number, 1 to 5000  .";
            return;
        }
        if (count < 1 || count > 5000) {
            error = "Enter a count from 1 to 5000.";
            return;
        }
        if (!entry.isReplayable() || mc.getConnection() == null) {
            error = "No active connection or packet cannot be replayed.";
            return;
        }
        for (int i = 0; i < count; i++) mc.getConnection().send(entry.packet());
        onClose();
    }

    @Override
    public void extractRenderState(@NonNull GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        drawStructure(g, mouseX, mouseY);
        int groupTop = (height - 142) / 2;
        g.centeredText(font, Component.literal("Replay outgoing packet?").withStyle(ChatFormatting.BOLD),
            width / 2, groupTop + 8, Theme.primary);
        g.centeredText(font, Component.literal("Send count (1–5000)"), width / 2, groupTop + 27, Theme.soft);
        g.centeredText(font, Component.literal(entry.packetName()), width / 2, groupTop + 47, Theme.text);
        if (error != null) {
            g.centeredText(font, Component.literal(error), width / 2, groupTop + 122, Theme.bad);
        }
        super.extractRenderState(g, mouseX, mouseY, delta);
    }
}