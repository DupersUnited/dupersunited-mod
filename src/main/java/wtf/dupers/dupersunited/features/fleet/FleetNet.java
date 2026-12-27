package wtf.dupers.dupersunited.features.fleet;

import org.java_websocket.WebSocket;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import wtf.dupers.dupersunited.MainClient;
import wtf.dupers.dupersunited.features.ModSettings;
import wtf.dupers.dupersunited.features.fleet.net.FleetClient;
import wtf.dupers.dupersunited.features.fleet.net.FleetPackets;
import wtf.dupers.dupersunited.features.fleet.net.FleetServer;
import wtf.dupers.dupersunited.modules.ModuleManager;
import wtf.dupers.dupersunited.modules.glitcha.FleetModule;
import wtf.dupers.dupersunited.features.macros.Macros;
import wtf.dupers.dupersunited.features.macros.MacroManager;

import java.nio.ByteBuffer;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

import static wtf.dupers.dupersunited.MainClient.mc;

public final class FleetNet {
    public enum State {
        IDLE,
        HOSTING,
        CONNECTING,
        CONNECTED
    }

    private static volatile State state = State.IDLE;
    private static volatile FleetServer server;
    private static volatile FleetClient client;

    private static final Map<WebSocket, FleetPackets.Worker> connectionMap = new ConcurrentHashMap<>();
    private static final Map<WebSocket, Long> joinedOrder = new HashMap<>();
    private static long nextJoinOrder;
    private static volatile List<FleetPackets.Worker> roster = List.of();

    public static State state() {
        return state;
    }

    public static boolean host(int port) {
        if (state == State.HOSTING) {
            ModuleManager.moduleLog("Fleet", "you're already hosting.");
            return false;
        }
        if (state == State.CONNECTED || state == State.CONNECTING) {
            ModuleManager.moduleLog("Fleet", "disconnect from your host before hosting.");
            return false;
        }
        try {
            server = new FleetServer(port);
            connectionMap.clear();
            joinedOrder.clear();
            nextJoinOrder = 0;
            roster = List.of();
            state = State.HOSTING;
            server.start();
            return true;
        } catch (Exception e) {
            stop();
            ModuleManager.moduleLog("Fleet", "failed to host: " + e.getMessage());
            return false;
        }
    }

    public static void onHostStarted(FleetServer source, int port) {
        mc.execute(() -> {
            if (server == source) ModuleManager.moduleLog("Fleet", "hosting local clients on port " + port + ".");
        });
    }

    public static void onHostFailed(FleetServer source, String reason) {
        mc.execute(() -> {
            if (server != source) return;
            ModuleManager.moduleLog("Fleet", "failed to host: " + reason);
            stop();
        });
    }

    public static boolean connect(int port) {
        if (state == State.CONNECTING) {
            ModuleManager.moduleLog("Fleet", "already connecting. Use /du fleet disconnect to cancel.");
            return false;
        }
        if (state == State.HOSTING) {
            ModuleManager.moduleLog("Fleet", "stop hosting before joining another host.");
            return false;
        }

        if (state == State.CONNECTED) {
            ModuleManager.moduleLog("Fleet", "you're already connected to a host.");
            return false;
        }

        client = new FleetClient(port);
        state = State.CONNECTING;
        ModuleManager.moduleLog("Fleet", "connecting to local host on port " + port + "…");
        client.connect();
        return true;
    }

    public static void stop() {
        boolean wasActive = state != State.IDLE;
        state = State.IDLE;
        FleetServer oldServer = server;
        FleetClient oldClient = client;
        server = null;
        client = null;
        FleetScheduler.cancelPending();
        if (wasActive) MacroManager.stop();

        try {
            if (oldServer != null) oldServer.stop();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }

        if (oldClient != null) oldClient.close();
        connectionMap.clear();
        joinedOrder.clear();
        roster = List.of();

        mc.execute(() -> {
            if (state != State.IDLE) return;
            FleetModule module = MainClient.getModule(FleetModule.class);
            if (module != null && module.isEnabled()) module.setEnabled(false);
        });
    }

    public static void say(String message) {
        say(message, null, null);
    }

    public static void say(String message, Long delayMs, Long staggerMs) {
        if (state == State.HOSTING) {
            FleetServer current = server;
            if (current != null) fanOutSay(current, message, delayMs, staggerMs);
        } else if (state == State.CONNECTED && client != null) {
            try {
                client.send(FleetPackets.encodeW2H(new FleetPackets.SayAllW2H(message, delayMs, staggerMs)));
            } catch (Exception e) {
                ModuleManager.moduleLog("Fleet", "failed to send: " + e.getMessage());
                scheduleChat(message, delayMs == null ? 0 : delayMs);
            }
        } else {
            scheduleChat(message, delayMs == null ? 0 : delayMs);
        }
    }

    public static void shareMacro(String name, List<Macros.MacroAction> actions) {
        shareMacro(name, actions, null, null, false);
    }

    public static void shareMacro(String name, List<Macros.MacroAction> actions, Long delayMs, Long staggerMs, boolean verbose) {
        if (state == State.HOSTING) {
            FleetServer current = server;
            if (current != null) fanOutMacro(current, name, actions, delayMs, staggerMs, verbose);
            else scheduleMacro(name, actions, delayMs == null ? 0 : delayMs, verbose);
        } else if (state == State.CONNECTED && client != null) {
            try {
                client.send(FleetPackets.encodeW2H(new FleetPackets.MacroAllW2H(name, actions, delayMs, staggerMs, verbose)));
            } catch (Exception e) {
                ModuleManager.moduleLog("Fleet", "failed to share macro: " + e.getMessage());
                scheduleMacro(name, actions, delayMs == null ? 0 : delayMs, verbose);
            }
        } else {
            scheduleMacro(name, actions, delayMs == null ? 0 : delayMs, verbose);
        }
    }

    public static void updateWorkerOrder(String order) {
        if (state == State.HOSTING && server != null) {
            try {
                server.sendAll(FleetPackets.encodeH2W(new FleetPackets.OrderH2W(order)));
            } catch (Exception e) {
                ModuleManager.moduleLog("Fleet", "failed to broadcast worker order: " + e.getMessage());
            }
        } else if (state == State.CONNECTED && client != null) {
            try {
                client.send(FleetPackets.encodeW2H(new FleetPackets.OrderW2H(order)));
            } catch (Exception e) {
                ModuleManager.moduleLog("Fleet", "failed to send worker order: " + e.getMessage());
            }
        }
    }

    private static void fanOutSay(FleetServer current, String message, Long delayOverride, Long staggerOverride) {
        FleetModule module = MainClient.getModule(FleetModule.class);
        long delayMs = delayOverride == null ? module == null ? 0 : module.getDelay() : delayOverride;
        long staggerMs = staggerOverride == null ? module == null ? 0 : module.getStagger() : staggerOverride;
        List<WebSocket> targets = orderedTargets();
        int hostIndex = targets.indexOf(null);
        if (hostIndex >= 0) scheduleChat(message, scheduledDelay(delayMs, staggerMs, hostIndex));
        for (int i = 0; i < targets.size(); i++) {
            WebSocket target = targets.get(i);
            if (target == null) continue;
            try {
                current.sendTo(target, FleetPackets.encodeH2W(
                    new FleetPackets.SayH2W(message, scheduledDelay(delayMs, staggerMs, i))));
            } catch (Exception e) {
                ModuleManager.moduleLog("Fleet", "failed to send to worker: " + e.getMessage());
            }
        }
    }

    private static void fanOutMacro(FleetServer current, String name, List<Macros.MacroAction> actions,
                                    Long delayOverride, Long staggerOverride, boolean verbose) {
        FleetModule module = MainClient.getModule(FleetModule.class);
        long delayMs = delayOverride == null ? 0 : delayOverride;
        long staggerMs = staggerOverride == null ? module == null ? 0 : module.getStagger() : staggerOverride;
        List<WebSocket> targets = orderedTargets();
        for (int i = 0; i < targets.size(); i++) {
            WebSocket target = targets.get(i);
            long startDelay = scheduledDelay(delayMs, staggerMs, i);
            if (target == null) scheduleMacro(name, actions, startDelay, verbose);
            else {
                try {
                    current.sendTo(target, FleetPackets.encodeH2W(new FleetPackets.MacroH2W(name, actions, startDelay, verbose)));
                } catch (Exception e) {
                    ModuleManager.moduleLog("Fleet", "failed to send macro to worker: " + e.getMessage());
                }
            }
        }
    }

    private static long scheduledDelay(long delayMs, long staggerMs, int index) {
        return Math.min(86_400_000L, Math.max(0, delayMs) + Math.max(0, staggerMs) * index);
    }

    private static void scheduleMacro(String name, List<Macros.MacroAction> actions, long delayMs, boolean verbose) {
        FleetScheduler.after(() -> MacroManager.startMacro(name, actions, verbose), delayMs);
    }

    private static List<WebSocket> orderedTargets() {
        List<WebSocket> targets = new ArrayList<>();
        targets.add(null);
        targets.addAll(connectionMap.keySet().stream()
            .sorted(Comparator.comparingLong(conn -> joinedOrder.getOrDefault(conn, Long.MAX_VALUE)))
            .toList());
        FleetModule module = MainClient.getModule(FleetModule.class);
        String order = module == null ? "First to join" : module.getWorkerOrder();
        if (order.equals("Last to join")) Collections.reverse(targets);
        else if (order.equals("Random")) Collections.shuffle(targets, ThreadLocalRandom.current());
        return targets;
    }

    public static List<FleetPackets.Worker> workers() {
        if (state != State.HOSTING) return roster;
        return connectionMap.entrySet().stream()
            .sorted(Comparator.comparingLong(entry -> joinedOrder.getOrDefault(entry.getKey(), Long.MAX_VALUE)))
            .map(Map.Entry::getValue)
            .toList();
    }

    private static List<FleetPackets.Worker> uniqueWorkers(Collection<FleetPackets.Worker> workers) {
        Map<UUID, FleetPackets.Worker> byId = new LinkedHashMap<>();
        for (FleetPackets.Worker worker : workers) byId.putIfAbsent(worker.id(), worker);
        return List.copyOf(byId.values());
    }

    public static String workerNames() {
        StringBuilder names = new StringBuilder();
        for (FleetPackets.Worker w : workers()) {
            if (!names.isEmpty()) names.append(", ");
            names.append(w.name());
        }
        return names.toString();
    }

    public static void onConnected(FleetClient source) {
        mc.execute(() -> {
            if (client != source || state != State.CONNECTING || !source.isOpen()) return;
            state = State.CONNECTED;
            ModuleManager.moduleLog("Fleet", "connected to local host.");
            source.send(FleetPackets.encodeW2H(new FleetPackets.HelloW2H(
                mc.getUser().getName(), mc.getUser().getProfileId())));
        });
    }

    public static void onDisconnected(FleetClient source, boolean wasConnected) {
        mc.execute(() -> {
            if (client != source) return;
            if (wasConnected) ModuleManager.moduleLog("Fleet", "lost the host.");
            stop();
        });
    }

    public static void onWorkerMessage(FleetServer source, WebSocket conn, ByteBuffer bytes) {
        if (server != source) return;
        FleetPackets.W2HPacket packet;
        try {
            packet = FleetPackets.decodeW2H(bytes);
        } catch (Exception e) {
            String reason = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            mc.execute(() -> ModuleManager.moduleLog("Fleet", "bad packet from worker: " + reason));
            conn.close(1002, "malformed packet");
            return;
        }
        mc.execute(() -> handleWorkerMessage(source, conn, packet));
    }

    private static void handleWorkerMessage(FleetServer source, WebSocket conn, FleetPackets.W2HPacket packet) {
        if (server != source || !conn.isOpen()) return;
        if (packet instanceof FleetPackets.HelloW2H(String name, UUID id)) {
            FleetPackets.Worker worker = new FleetPackets.Worker(name, id);
            if (connectionMap.containsKey(conn)) return;
            if (connectionMap.values().stream().anyMatch(w -> w.id().equals(id))) {
                ModuleManager.moduleLog("Fleet", "rejected duplicate worker: " + name);
                conn.close(1008, "duplicate worker id");
                return;
            }
            connectionMap.put(conn, worker);
            joinedOrder.put(conn, nextJoinOrder++);
            List<FleetPackets.Worker> workers = workers();
            ModuleManager.moduleLog("Fleet", statusMessage(worker, "joined", workers.size()));
            source.sendAll(FleetPackets.encodeH2W(new FleetPackets.WorkersH2W(workers)));
            FleetModule module = MainClient.getModule(FleetModule.class);
            if (module != null) source.sendTo(conn, FleetPackets.encodeH2W(new FleetPackets.OrderH2W(module.getWorkerOrder())));
        } else if (packet instanceof FleetPackets.SayAllW2H(String message, Long delayMs, Long staggerMs)) {
            if (!connectionMap.containsKey(conn)) {
                ModuleManager.moduleLog("Fleet", "ignored message from unregistered worker.");
                return;
            }
            fanOutSay(source, message, delayMs, staggerMs);
        } else if (packet instanceof FleetPackets.MacroAllW2H(String name, List<Macros.MacroAction> actions, Long delayMs, Long staggerMs, boolean verbose)) {
            if (!connectionMap.containsKey(conn)) {
                ModuleManager.moduleLog("Fleet", "ignored macro from unregistered worker.");
                return;
            }
            if (ModSettings.logFleetActions.getValue()) ModuleManager.moduleLog("Fleet", "running shared macro: " + name);
            fanOutMacro(source, name, actions, delayMs, staggerMs, verbose);
        } else if (packet instanceof FleetPackets.OrderW2H(String order)) {
            if (!connectionMap.containsKey(conn)) return;
            FleetModule module = MainClient.getModule(FleetModule.class);
            if (module != null && module.applyWorkerOrder(order)) {
                source.sendAll(FleetPackets.encodeH2W(new FleetPackets.OrderH2W(order)));
            }
        }
    }

    public static void onWorkerLeft(FleetServer source, WebSocket conn) {
        mc.execute(() -> {
            if (server != source) return;
            FleetPackets.Worker gone = connectionMap.remove(conn);
            if (gone == null) return;
            joinedOrder.remove(conn);
            List<FleetPackets.Worker> workers = workers();
            ModuleManager.moduleLog("Fleet", statusMessage(gone, "left", workers.size()));
            source.sendAll(FleetPackets.encodeH2W(new FleetPackets.WorkersH2W(workers)));
        });
    }

    public static void onHostMessage(FleetClient source, ByteBuffer bytes) {
        if (client != source) return;
        FleetPackets.H2WPacket packet;

        try {
            packet = FleetPackets.decodeH2W(bytes);
        } catch (Exception e) {
            String reason = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            mc.execute(() -> {
                if (client == source) ModuleManager.moduleLog("Fleet", "bad packet from host: " + reason);
            });
            source.close(1002, "malformed packet");
            return;
        }

        mc.execute(() -> handleHostMessage(source, packet));
    }

    private static void handleHostMessage(FleetClient source, FleetPackets.H2WPacket packet) {
        if (client != source || !source.isOpen()) return;
        if (packet instanceof FleetPackets.SayH2W(String message, long delayMs)) {
            if (ModSettings.logFleetActions.getValue()) ModuleManager.moduleLog("Fleet", "host made you say: " + message);
            scheduleChat(message, delayMs);
        } else if (packet instanceof FleetPackets.WorkersH2W(List<FleetPackets.Worker> workerList)) {
            roster = uniqueWorkers(workerList);
            ModuleManager.moduleLog("Fleet", "workers (" + roster.size() + "): " + workerNames());
        } else if (packet instanceof FleetPackets.MacroH2W(String name, List<Macros.MacroAction> actions, long startDelayMs, boolean verbose)) {
            if (ModSettings.logFleetActions.getValue()) ModuleManager.moduleLog("Fleet", "host shared macro: " + name);
            scheduleMacro(name, actions, startDelayMs, verbose);
        } else if (packet instanceof FleetPackets.OrderH2W(String order)) {
            FleetModule module = MainClient.getModule(FleetModule.class);
            if (module != null) module.applyWorkerOrder(order);
        }
    }

    private static void scheduleChat(String message, long delayMs) {
        if (mc.player == null) return;
        var connection = mc.player.connection;
        FleetScheduler.after(() -> {
            if (mc.player == null || mc.player.connection != connection) return;
            if (message.startsWith("/")) connection.sendCommand(message.substring(1));
            else connection.sendChat(message);
        }, delayMs);
    }

    private static Component statusMessage(FleetPackets.Worker worker, String status, int count) {
        return Component.empty()
            .append(Component.literal(worker.name()).withStyle(style -> style
                .withColor(ChatFormatting.AQUA)
                .withHoverEvent(new HoverEvent.ShowText(Component.literal(worker.id().toString()).withStyle(ChatFormatting.GRAY)))))
            .append(Component.literal(" " + status + " (" + count + " workers).").withStyle(ChatFormatting.WHITE));
    }
}
