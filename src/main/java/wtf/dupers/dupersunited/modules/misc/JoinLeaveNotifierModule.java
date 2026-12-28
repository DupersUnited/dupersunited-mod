package wtf.dupers.dupersunited.modules.misc;

import net.minecraft.ChatFormatting;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import wtf.dupers.dupersunited.api.module.Category;
import wtf.dupers.dupersunited.api.module.Module;
import wtf.dupers.dupersunited.api.module.settings.BooleanSetting;
import wtf.dupers.dupersunited.api.module.settings.FloatSetting;
import wtf.dupers.dupersunited.api.module.settings.StringSetting;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

import static wtf.dupers.dupersunited.MainClient.mc;

public class JoinLeaveNotifierModule extends Module {
    private static final String DEFAULT_JOIN = "&e{player} joined the game";
    private static final String DEFAULT_LEAVE = "&e{player} left the game";
    private static final Pattern FORMATTING_CODE = Pattern.compile("&([0-9a-fk-or])", Pattern.CASE_INSENSITIVE);

    private final BooleanSetting joins = register(new BooleanSetting("Show Joins", true));
    private final BooleanSetting leaves = register(new BooleanSetting("Show Leaves", true));
    private final FloatSetting rosterDelay = register(new FloatSetting("Roster Delay (s)", 2f, 0f, 10f));
    private final StringSetting joinMessage = register(new StringSetting("Join Message", DEFAULT_JOIN, 256));
    private final StringSetting leaveMessage = register(new StringSetting("Leave Message", DEFAULT_LEAVE, 256));

    private ClientPacketListener connection;
    private Map<UUID, String> players = Map.of();
    private long rosterReadyAt;

    public JoinLeaveNotifierModule() {
        super("JoinLeaveNotifier", "Shows local chat alerts when players join or leave.", Category.misc);
    }

    @Override
    protected void onDisable() {
        connection = null;
        players = Map.of();
    }

    @Override
    public void onTick() {
        ClientPacketListener current = mc.getConnection();
        if (current == null || mc.player == null) {
            connection = null;
            players = Map.of();
            return;
        }

        UUID self = mc.player.getUUID();
        if (current.getPlayerInfo(self) == null) return;

        long now = System.nanoTime();
        boolean newConnection = current != connection;
        if (newConnection) {
            connection = current;
            // shortcut: the protocol doesn't mark the end of the initial roster; allow batches to arrive silently.
            rosterReadyAt = now + TimeUnit.MILLISECONDS.toNanos(Math.round(rosterDelay.getValue() * 1000));
        }

        Map<UUID, String> online = new HashMap<>();
        for (var entry : current.getOnlinePlayers()) {
            var profile = entry.getProfile();
            if (!profile.id().equals(self)) online.put(profile.id(), profile.name());
        }

        if (!newConnection && now - rosterReadyAt >= 0) {
            if (joins.getValue()) online.forEach((id, name) -> {
                if (!players.containsKey(id)) alert(name, joinMessage.getValue());
            });
            if (leaves.getValue()) players.forEach((id, name) -> {
                if (!online.containsKey(id)) alert(name, leaveMessage.getValue());
            });
        }
        players = online;
    }

    private void alert(String name, String template) {
        String text = template.replace("{player}", name);
        var message = Component.empty();
        var style = Style.EMPTY;
        var codes = FORMATTING_CODE.matcher(text);
        int start = 0;
        while (codes.find()) {
            message.append(Component.literal(text.substring(start, codes.start())).withStyle(style));
            var formatting = ChatFormatting.getByCode(codes.group(1).charAt(0));
            style = style.applyLegacyFormat(formatting);
            start = codes.end();
        }
        mc.gui.hud.getChat().addClientSystemMessage(message.append(Component.literal(text.substring(start)).withStyle(style)));
    }
}
