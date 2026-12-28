package wtf.dupers.dupersunited.commands;

import com.google.common.net.InetAddresses;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.SharedConstants;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.ServerStatusPinger;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.server.network.EventLoopGroupHolder;
import wtf.dupers.dupersunited.SharedVariables;
import wtf.dupers.dupersunited.api.command.Command;
import wtf.dupers.dupersunited.features.screens.ClickGui;
import wtf.dupers.dupersunited.features.screens.ServerInfoScreen;
import wtf.dupers.dupersunited.features.screens.TPSDisplay;
import wtf.dupers.dupersunited.mixin.accessor.ClientPlayNetworkHandlerAccessor;
import wtf.dupers.dupersunited.utils.ServerUtils;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.minecraft.network.chat.Component;
import wtf.dupers.dupersunited.mixin.accessor.ChatComponentAccessor;
import wtf.dupers.dupersunited.modules.render.PanicModule;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

import static net.fabricmc.fabric.api.client.command.v2.ClientCommands.literal;
import static wtf.dupers.dupersunited.MainClient.mc;

public final class MainCommand {
    private static final Pattern BRAND_VERSION = Pattern.compile(
            "(?<![\\w.])(?:1|[2-9][0-9])\\.[0-9]+(?:\\.[0-9]+)?(?:-(?:pre|rc)[0-9]+)?(?![\\w.])");
    // Identify our messages by object identity, even when they have no visible prefix.
    private static final Component CHAT_MARKER = Component.empty();
    private static final Component FEEDBACK_PREFIX = Component.empty()
            .append(Component.literal("DupersUnited ").withStyle(ChatFormatting.BOLD, ChatFormatting.AQUA))
            .append(Component.literal("» ").withStyle(ChatFormatting.DARK_GRAY));
    private static ServerStatusPinger statusPinger;
    private static Connection statusConnection;
    private static ServerData serverStatus;
    private static NetworkLocation networkLocation;
    private static ServerInfoScreen loadingScreen;

    private record NetworkLocation(String country, String isp) {}

    private MainCommand() {}

    public static void sendMessage(String message, boolean prefix) {
        sendMessage(Component.literal(message), prefix);
    }

    public static void sendMessage(Component message, boolean prefix) {
        if (mc.player == null) return;
        addChatMessage(prefix ? Component.empty().append(FEEDBACK_PREFIX).append(message) : message);
    }

    public static void addChatMessage(Component message) {
        if (PanicModule.isActive()) return;
        mc.gui.hud.getChat().addClientSystemMessage(Component.empty().append(CHAT_MARKER).append(message));
    }

    public static void clearMessages() {
        var chat = mc.gui.hud.getChat();
        if (((ChatComponentAccessor) chat).getAllMessages().removeIf(message -> {
            var siblings = message.content().getSiblings();
            return !siblings.isEmpty() && siblings.getFirst() == CHAT_MARKER;
        })) chat.rescaleChat();
    }

    public static void register(Map<String, Command> commands) {
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (statusConnection != null && !statusConnection.isConnected()) resetServerStatus();
            if (statusPinger != null) statusPinger.tick();
        });
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> {
            LiteralArgumentBuilder<FabricClientCommandSource> root = literal("du").executes(ctx -> {
                SharedVariables.screenToOpen = new ClickGui(mc.gui.screen());
                sendMessage("Opening ClickGUI!", true);
                return 1;
            });
            root.then(literal("serverinfo").executes(ctx -> showServerInfo()));

            commands.forEach((subcommand, command) -> {
                LiteralArgumentBuilder<FabricClientCommandSource> builder = literal(subcommand);
                command.build(builder, registryAccess);
                root.then(builder);
            });

            dispatcher.register(root);
        });
    }

    private static int showServerInfo() {
        var connection = mc.getConnection();
        if (connection == null) {
            sendMessage("No server connection.", true);
            return 0;
        }

        ServerData server = mc.getCurrentServer();
        if (server == null || server.isRealm()) {
            sendServerInfo(server, null);
        } else if (statusConnection != connection.getConnection()) {
            resetServerStatus();
            statusConnection = connection.getConnection();
            openLoadingScreen();
            requestAdvertisedVersion(server);
        } else if (statusPinger != null) {
            openLoadingScreen();
        } else {
            sendServerInfo(server, serverStatus);
        }
        return 1;
    }

    private static void openLoadingScreen() {
        loadingScreen = new ServerInfoScreen();
        SharedVariables.screenToOpen = loadingScreen;
    }

    private static void sendServerInfo(ServerData server, ServerData status) {
        Connection session = mc.getConnection().getConnection();
        var screen = loadingScreen;
        loadingScreen = null;
        if (screen == null) {
            screen = new ServerInfoScreen();
            SharedVariables.screenToOpen = screen;
        }
        screen.setReport(status == null ? null : status.motd, () -> serverInfoRows(session, server, status));
    }

    private static Map<String, String> serverInfoRows(Connection session, ServerData server, ServerData status) {
        var connection = mc.getConnection();
        if (connection == null || connection.getConnection() != session) return null;
        var backend = ServerUtils.backendInfo(session);
        String brand = backend.brand();

        String version = backend.version();
        var brandVersion = BRAND_VERSION.matcher(brand == null ? "" : brand);
        if (mc.getSingleplayerServer() != null) {
            version = SharedConstants.getCurrentVersion().name();
        } else if (version == null) {
            version = brandVersion.find() ? brandVersion.group() : "Unknown";
        }
        Map<String, String> rows = new LinkedHashMap<>();
        if (server != null) {
            rows.put("Address", server.ip);
            if (!InetAddresses.isInetAddress(ServerAddress.parseString(server.ip).getHost())
                    && session.getRemoteAddress() instanceof InetSocketAddress remote && remote.getAddress() != null) {
                rows.put("IP", InetAddresses.toAddrString(remote.getAddress()));
            }
            if (networkLocation != null && session == statusConnection) {
                rows.put("Country", networkLocation.country());
                rows.put("ISP", networkLocation.isp());
            }
            boolean hasVersion = status != null && status.version != null && status.protocol != 0;
            rows.put("Advertised version", hasVersion ? status.version.getString() : "Unknown");
            rows.put("Protocol", hasVersion ? Integer.toString(status.protocol) : "Unknown");
        }
        rows.put("Real version", version);
        rows.put("Brand", brand);
        rows.put("Software", serverSoftware(brand));

        var playerInfo = mc.player == null ? null : connection.getPlayerInfo(mc.player.getUUID());
        rows.put("Ping", playerInfo != null ? playerInfo.getLatency() + " ms"
                : status != null ? status.ping + " ms" : "Unknown");
        int listedPlayers = connection.getListedOnlinePlayers().size();
        rows.put("Players", status != null && status.players != null
                ? listedPlayers + " / " + status.players.max()
                : listedPlayers + " / ?");
        double tps = TPSDisplay.estimate(connection);
        rows.put("TPS", Double.isNaN(tps) ? "Unknown" : String.format(Locale.ROOT, "%.1f", tps));

        var level = mc.level;
        if (level != null) {
            rows.put("World", level.dimension().identifier().toString());
            rows.put("Difficulty", level.getLevelData().getDifficulty().getDisplayName().getString());
            rows.put("Hardcore", level.getLevelData().isHardcore() ? "Yes" : "No");
            if (playerInfo != null) {
                rows.put("Game mode", playerInfo.getGameMode().getLongDisplayName().getString());
            }
            rows.put("Render", ((ClientPlayNetworkHandlerAccessor) connection).dupersunited$getServerChunkRadius() + " chunks");
            rows.put("Simulation", level.getServerSimulationDistance() + " chunks");
            rows.put("Tick target", String.format(Locale.ROOT, "%.1f TPS", level.tickRateManager().tickrate()));
            long ticks = level.getOverworldClockTime();
            long minutes = Math.floorMod(ticks + 6000, 24000) * 1440 / 24000;
            rows.put("Time", String.format(Locale.ROOT, "Day %d, %02d:%02d", Math.floorDiv(ticks, 24000), minutes / 60, minutes % 60));
        }

        return rows;
    }

    private static String serverSoftware(String brand) {
        if (mc.getSingleplayerServer() != null) return "Integrated server";
        if (brand == null) return "Unknown";
        String normalized = brand.toLowerCase(Locale.ROOT);
        for (String name : new String[]{"Purpur", "Pufferfish", "Folia", "Paper", "Spigot", "Bukkit", "Waterfall",
                "Velocity", "NeoForge", "Forge", "Fabric", "Vanilla"}) {
            if (normalized.contains(name.toLowerCase(Locale.ROOT))) return name;
        }
        return normalized.contains("bungee") ? "BungeeCord" : "Unknown";
    }

    private static void resetServerStatus() {
        if (statusPinger != null) statusPinger.removeAll();
        statusPinger = null;
        statusConnection = null;
        serverStatus = null;
        networkLocation = null;
        loadingScreen = null;
    }

    private static void requestAdvertisedVersion(ServerData server) {
        var probe = new ServerData(server.name, server.ip, server.type());
        probe.version = null;
        var pinger = new ServerStatusPinger();
        statusPinger = pinger;
        var result = new CompletableFuture<ServerData>().orTimeout(5, TimeUnit.SECONDS);
        var location = lookupNetworkLocation(statusConnection);
        result.exceptionally(error -> null).thenAcceptBoth(location, (status, geo) -> mc.execute(() -> {
            pinger.removeAll();
            if (statusPinger != pinger) return;
            statusPinger = null;
            serverStatus = status;
            networkLocation = geo;
            var connection = mc.getConnection();
            if (connection != null && connection.getConnection() == statusConnection) {
                sendServerInfo(server, serverStatus);
            } else {
                loadingScreen = null;
            }
        }));
        SharedVariables.IO_EXECUTOR.execute(() -> {
            try {
                pinger.pingServer(probe, () -> {}, () -> result.complete(probe), EventLoopGroupHolder.remote(false));
            } catch (UnknownHostException | RuntimeException e) {
                result.completeExceptionally(e);
            } finally {
                if (result.isDone()) mc.execute(pinger::removeAll);
            }
        });
    }

    private static CompletableFuture<NetworkLocation> lookupNetworkLocation(Connection connection) {
        if (!(connection.getRemoteAddress() instanceof InetSocketAddress remote)
                || remote.getAddress() == null || !isPublicAddress(remote.getAddress())) {
            return CompletableFuture.completedFuture(null);
        }
        String ip = InetAddresses.toAddrString(remote.getAddress());
        var request = HttpRequest.newBuilder(URI.create("https://ipwho.is/" + ip + "?fields=success,country,connection.isp"))
                .timeout(Duration.ofSeconds(4)).build();
        return HttpClient.newHttpClient().sendAsync(request, HttpResponse.BodyHandlers.ofString())
                .thenApply(response -> {
                    if (response.statusCode() != 200) return null;
                    var data = JsonParser.parseString(response.body()).getAsJsonObject();
                    if (!data.get("success").getAsBoolean()) return null;
                    var network = data.getAsJsonObject("connection");
                    return new NetworkLocation(geoString(data, "country"), geoString(network, "isp"));
                })
                .completeOnTimeout(null, 4, TimeUnit.SECONDS)
                .exceptionally(error -> null);
    }

    private static boolean isPublicAddress(InetAddress address) {
        if (address.isAnyLocalAddress() || address.isLoopbackAddress() || address.isLinkLocalAddress()
                || address.isSiteLocalAddress() || address.isMulticastAddress()) return false;
        byte[] bytes = address.getAddress();
        int first = Byte.toUnsignedInt(bytes[0]);
        int second = Byte.toUnsignedInt(bytes[1]);
        int third = Byte.toUnsignedInt(bytes[2]);
        if (bytes.length == 16) {
            return (first & 0xe0) == 0x20 && !(first == 0x20 && second == 1 && third == 0x0d && bytes[3] == (byte) 0xb8);
        }
        return first != 0 && first < 224 && !(first == 100 && second >= 64 && second <= 127)
                && !(first == 192 && second == 0 && (third == 0 || third == 2))
                && !(first == 198 && (second == 18 || second == 19 || second == 51 && third == 100))
                && !(first == 203 && second == 0 && third == 113);
    }

    private static String geoString(JsonObject object, String key) {
        var field = object == null ? null : object.get(key);
        return field != null && field.isJsonPrimitive() && field.getAsJsonPrimitive().isString()
                ? field.getAsString() : null;
    }
}
