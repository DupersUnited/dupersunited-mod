package wtf.dupers.dupersunited.utils;

import net.minecraft.client.Minecraft;
import net.minecraft.network.Connection;
//import net.minecraft.client.MinecraftClient;
//import net.minecraft.scoreboard.Scoreboard;
//import net.minecraft.scoreboard.ScoreboardObjective;
//import net.minecraft.scoreboard.ScoreboardDisplaySlot;
//import net.minecraft.scoreboard.Team;
//import net.minecraft.text.Text;

//import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;


public class ServerUtils {
    /*
   There's for sure a better place to put all of this (I was considering putting this in SharedVariables instead of ServerUtils originally though)
   just lmk
     */
    // Proxies can switch backends without opening a new connection.
    private static final Map<Connection, BackendInfo> BACKENDS = new WeakHashMap<>();

    public record BackendInfo(String version, String brand) {}

    public static synchronized BackendInfo backendInfo(Connection connection) {
        return BACKENDS.getOrDefault(connection, new BackendInfo(null, null));
    }

    public static synchronized void resetBackendInfo(Connection connection) {
        BACKENDS.remove(connection);
    }

    public static synchronized void setBackendVersion(Connection connection, String version) {
        BACKENDS.put(connection, new BackendInfo(version, backendInfo(connection).brand()));
    }

    public static synchronized void setBackendBrand(Connection connection, String brand) {
        BACKENDS.put(connection, new BackendInfo(backendInfo(connection).version(), brand));
    }

    /*public static List<String> getScoreboardLines() {
        MinecraftClient mc = MinecraftClient.getInstance();

        if (mc.world == null) return List.of();

        Scoreboard scoreboard = mc.world.getScoreboard();
        if (scoreboard == null) return List.of();

        ScoreboardObjective obj =
                scoreboard.getObjectiveForSlot(ScoreboardDisplaySlot.SIDEBAR);

        if (obj == null) return List.of();

        return scoreboard.getScoreboardEntries(obj).stream()
                .map(entry ->
                        Team.decorateName(
                                scoreboard.getScoreHolderTeam(entry.owner()),
                                Text.literal(entry.owner())
                        ).getString()
                )
                .toList();
    }
    public static String stripFormatting(String s) {
        return s.replaceAll("§.", "");
    }*/

    public static boolean isDonut() {
        Minecraft mc = Minecraft.getInstance();

        var serverInfo = mc.getCurrentServer();
        if (serverInfo == null || serverInfo.ip == null) {
            return false;
        }

        String address = serverInfo.ip.toLowerCase(Locale.ROOT).split(":", 2)[0];
        return address.equals("donutsmp.net") || address.endsWith(".donutsmp.net")
                || address.equals("donutsmp.com") || address.endsWith(".donutsmp.com");
    }

}
