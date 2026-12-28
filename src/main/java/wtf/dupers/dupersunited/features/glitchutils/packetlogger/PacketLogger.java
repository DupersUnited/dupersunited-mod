package wtf.dupers.dupersunited.features.glitchutils.packetlogger;

import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.BundlePacket;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import wtf.dupers.dupersunited.SharedVariables;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class PacketLogger {
    private static final int MAX_ENTRIES = 4000;
    private static final ArrayDeque<PacketLogEntry> entries = new ArrayDeque<>();
    private static final Map<Class<?>, Boolean> packetTypes = new LinkedHashMap<>();
    private static boolean capturing;
    private static boolean catalogLoaded;

    private PacketLogger() {}

    public static synchronized void setCapturing(boolean value) {
        capturing = value;
    }

    public static synchronized boolean isCapturing() {
        return capturing;
    }

    public static synchronized void log(Packet<?> packet, PacketLogEntry.Direction direction) {
        if (!capturing || packet == null || direction == null) return;

        Class<?> packetClass = packet.getClass();
        boolean enabled = packetTypes.computeIfAbsent(packetClass, _ -> true);
        if (enabled) {
            String details = detailText(packet);
            entries.addLast(new PacketLogEntry(System.currentTimeMillis(), direction,
                packetClass, details, (packetClass.getSimpleName() + " " + details).toLowerCase(Locale.ROOT), packet));
            while (entries.size() > MAX_ENTRIES) entries.removeFirst();
        }

        if (packet instanceof BundlePacket<?> bundle) {
            for (Packet<?> subPacket : bundle.subPackets()) log(subPacket, direction);
        }
    }

    public static synchronized void logDisconnect() {
        if (!capturing) return;
        String details = "Connection closed";
        entries.addLast(new PacketLogEntry(System.currentTimeMillis(), PacketLogEntry.Direction.LOCAL,
            DisconnectEvent.class, details, "disconnect connection closed", null));
        while (entries.size() > MAX_ENTRIES) entries.removeFirst();
    }

    private static String detailText(Packet<?> packet) {
        String details = packet.toString();
        return details.length() > 2000 ? details.substring(0, 2000) + "…" : details;
    }

    public static synchronized List<PacketLogEntry> entries() {
        return new ArrayList<>(entries);
    }

    public static synchronized Map<Class<?>, Boolean> packetTypes() {
        loadCatalog();
        return new LinkedHashMap<>(packetTypes);
    }

    private static void loadCatalog() {
        if (catalogLoaded) return;
        for (Class<?> packetClass : PacketCatalog.packetClasses()) packetTypes.putIfAbsent(packetClass, true);
        catalogLoaded = true;
    }

    public static synchronized void setTypeEnabled(Class<?> packetClass, boolean enabled) {
        packetTypes.put(packetClass, enabled);
    }

    public static synchronized boolean setAllTypesEnabled() {
        loadCatalog();
        boolean enable = packetTypes.values().stream().noneMatch(Boolean::booleanValue);
        packetTypes.replaceAll((_, _) -> enable);
        return enable;
    }

    public static synchronized boolean allTypesEnabled() {
        loadCatalog();
        return packetTypes.values().stream().allMatch(Boolean::booleanValue);
    }

    public static synchronized void disableSpammyTypes() {
        loadCatalog();
        packetTypes.replaceAll((packetClass, enabled) -> isSpammy(packetClass) ? false : enabled);
    }

    /* Add packets here that are very spammy, so users don't havbe to fucking
    * disable every spammy packet over and over*/
    private static boolean isSpammy(Class<?> packetClass) {
        String name = packetClass.getSimpleName();
        return name.contains("MovePlayer") || name.contains("MoveVehicle") || name.contains("PlayerInput")
            || name.contains("ClientTickEnd") || name.contains("KeepAlive") || name.contains("PingPacket")
            || name.contains("PongPacket") || name.contains("Chunk") || name.contains("ContainerSetSlot")
            || name.contains("ContainerSetContent") || name.contains("MoveEntity") || name.contains("EntityPositionSync");
    }

    public static Path exportToJson() throws IOException {
        List<PacketLogEntry> snapshot;
        synchronized (PacketLogger.class) {
            snapshot = new ArrayList<>(entries);
        }
        JsonArray packets = new JsonArray();
        for (PacketLogEntry entry : snapshot) {
            JsonObject packet = new JsonObject();
            packet.addProperty("timestamp", Instant.ofEpochMilli(entry.timestamp()).toString());
            packet.addProperty("timestampMs", entry.timestamp());
            packet.addProperty("direction", entry.direction().name());
            packet.addProperty("class", entry.packetClass().getName());
            packet.addProperty("details", entry.details());
            packets.add(packet);
        }

        JsonObject export = new JsonObject();
        export.addProperty("formatVersion", 1);
        export.addProperty("exportedAt", Instant.now().toString());
        export.add("packets", packets);

        Path directory = SharedVariables.DIRECTORY.resolve("packetlogger");
        Files.createDirectories(directory);
        String fileName = "packet-log-" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS")) + ".json";
        Path file = directory.resolve(fileName);
        Files.writeString(file, new GsonBuilder().setPrettyPrinting().create().toJson(export), StandardCharsets.UTF_8);
        return file;
    }

    public static synchronized void clear() {
        entries.clear();
    }

    private static final class DisconnectEvent {}
}
