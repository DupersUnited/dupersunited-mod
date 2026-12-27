package wtf.dupers.dupersunited.features.fleet.net;

import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;

import static org.junit.jupiter.api.Assertions.*;

class FleetPacketsTest {
    @Test
    void roundTripsFleetSayPacket() {
        var packet = new FleetPackets.SayAllW2H("hello", 1_000L, 250L);

        assertEquals(packet, FleetPackets.decodeW2H(FleetPackets.encodeW2H(packet)));
    }

    @Test
    void rejectsTrailingPacketData() {
        ByteBuffer encoded = FleetPackets.encodeW2H(new FleetPackets.SayAllW2H("hello", null, null));
        ByteBuffer withTrailingData = ByteBuffer.allocate(encoded.remaining() + 1);
        withTrailingData.put(encoded).put((byte) 0).flip();

        assertThrows(IllegalArgumentException.class, () -> FleetPackets.decodeW2H(withTrailingData));
    }

    @Test
    void rejectsUnsupportedProtocolVersion() {
        assertThrows(IllegalArgumentException.class,
            () -> FleetPackets.decodeW2H(ByteBuffer.wrap(new byte[]{(byte) (FleetPackets.PROTOCOL_VERSION + 1), 0})));
    }
}
