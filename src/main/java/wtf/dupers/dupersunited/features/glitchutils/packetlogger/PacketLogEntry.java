package wtf.dupers.dupersunited.features.glitchutils.packetlogger;

import net.minecraft.network.protocol.Packet;

public record PacketLogEntry(long timestamp, Direction direction, Class<?> packetClass, String details,
                             String searchText, Packet<?> packet) {

    //temp fix? maybe
    public boolean isReplayable() {
        return direction == Direction.OUT && packet != null && !packetName().startsWith("Clientbound");
    }

    public enum Direction {
        OUT,
        IN,
        LOCAL
    }

    public String packetName() {
        return packetClass.getSimpleName();
    }
}
