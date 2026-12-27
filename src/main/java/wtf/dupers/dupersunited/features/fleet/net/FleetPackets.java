package wtf.dupers.dupersunited.features.fleet.net;

import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.inventory.ContainerInput;
import wtf.dupers.dupersunited.features.macros.Macros;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class FleetPackets {
    public static final byte PROTOCOL_VERSION = 2;
    private static final int MAX_NAME = 128;
    private static final int MAX_MESSAGE = 1024;
    private static final int MAX_TEXT = 1024;
    private static final int MAX_WORKERS = 512;
    private static final int MAX_ACTIONS = 4096;
    private static final long MAX_SCHEDULE_MS = 86_400_000L;

    public interface W2HPacket {
        void write(FriendlyByteBuf buf);
    }

    public interface H2WPacket {
        void write(FriendlyByteBuf buf);
    }

    public record Worker(String name, UUID id) {
        void write(FriendlyByteBuf buf) {
            buf.writeUtf(name, MAX_NAME);
            buf.writeUUID(id);
        }

        static Worker read(FriendlyByteBuf buf) {
            return new Worker(buf.readUtf(MAX_NAME), buf.readUUID());
        }
    }

    public record HelloW2H(String name, UUID id) implements W2HPacket {
        @Override
        public void write(FriendlyByteBuf buf) {
            buf.writeUtf(name, MAX_NAME);
            buf.writeUUID(id);
        }

        static HelloW2H read(FriendlyByteBuf buf) {
            return new HelloW2H(buf.readUtf(MAX_NAME), buf.readUUID());
        }
    }

    public record SayAllW2H(String message, Long delayMs, Long staggerMs) implements W2HPacket {
        @Override
        public void write(FriendlyByteBuf buf) {
            buf.writeUtf(message, MAX_MESSAGE);
            writeOptionalSchedule(buf, delayMs, staggerMs);
        }

        static SayAllW2H read(FriendlyByteBuf buf) {
            String message = buf.readUtf(MAX_MESSAGE);
            Long[] schedule = readOptionalSchedule(buf);
            return new SayAllW2H(message, schedule[0], schedule[1]);
        }
    }

    public record MacroAllW2H(String name, List<Macros.MacroAction> actions, Long delayMs, Long staggerMs, boolean verbose) implements W2HPacket {
        @Override
        public void write(FriendlyByteBuf buf) {
            buf.writeUtf(name, MAX_NAME);
            writeActions(buf, actions);
            writeOptionalSchedule(buf, delayMs, staggerMs);
            buf.writeBoolean(verbose);
        }

        static MacroAllW2H read(FriendlyByteBuf buf) {
            String name = buf.readUtf(MAX_NAME);
            List<Macros.MacroAction> actions = readActions(buf);
            Long[] schedule = readOptionalSchedule(buf);
            return new MacroAllW2H(name, actions, schedule[0], schedule[1], buf.readBoolean());
        }
    }

    public record MacroH2W(String name, List<Macros.MacroAction> actions, long startDelayMs, boolean verbose) implements H2WPacket {
        @Override
        public void write(FriendlyByteBuf buf) {
            buf.writeUtf(name, MAX_NAME);
            writeActions(buf, actions);
            writeDelay(buf, startDelayMs);
            buf.writeBoolean(verbose);
        }

        static MacroH2W read(FriendlyByteBuf buf) {
            String name = buf.readUtf(MAX_NAME);
            List<Macros.MacroAction> actions = readActions(buf);
            long startDelay = readDelay(buf);
            return new MacroH2W(name, actions, startDelay, buf.readBoolean());
        }
    }

    public record OrderW2H(String order) implements W2HPacket {
        @Override
        public void write(FriendlyByteBuf buf) {
            buf.writeUtf(order, MAX_NAME);
        }

        static OrderW2H read(FriendlyByteBuf buf) {
            return new OrderW2H(buf.readUtf(MAX_NAME));
        }
    }

    public record OrderH2W(String order) implements H2WPacket {
        @Override
        public void write(FriendlyByteBuf buf) {
            buf.writeUtf(order, MAX_NAME);
        }

        static OrderH2W read(FriendlyByteBuf buf) {
            return new OrderH2W(buf.readUtf(MAX_NAME));
        }
    }

    public record SayH2W(String message, long delayMs) implements H2WPacket {
        @Override
        public void write(FriendlyByteBuf buf) {
            buf.writeUtf(message, MAX_MESSAGE);
            buf.writeVarInt((int) Math.min(delayMs, Integer.MAX_VALUE));
        }

        static SayH2W read(FriendlyByteBuf buf) {
            return new SayH2W(buf.readUtf(MAX_MESSAGE), buf.readVarInt());
        }
    }

    public record WorkersH2W(List<Worker> workers) implements H2WPacket {
        @Override
        public void write(FriendlyByteBuf buf) {
            buf.writeVarInt(workers.size());
            for (Worker w : workers) w.write(buf);
        }

        static WorkersH2W read(FriendlyByteBuf buf) {
            int n = readCount(buf, MAX_WORKERS, "workers");
            List<Worker> workers = new ArrayList<>(n);
            for (int i = 0; i < n; i++) workers.add(Worker.read(buf));
            return new WorkersH2W(workers);
        }
    }

    private static void writeActions(FriendlyByteBuf buf, List<Macros.MacroAction> actions) {
        if (actions.size() > MAX_ACTIONS) throw new IllegalArgumentException("too many actions");
        buf.writeVarInt(actions.size());
        for (Macros.MacroAction action : actions) {
            buf.writeUtf(action.kind().name());
            buf.writeVarInt(action.slotId());
            buf.writeBoolean(action.type() != null);
            if (action.type() != null) buf.writeUtf(action.type().name());
            buf.writeVarInt(action.button());
            buf.writeVarInt(action.count());
            buf.writeVarInt(action.delay());
            writeNullableUtf(buf, action.guiTitle(), MAX_TEXT);
            buf.writeLong(action.sinceLastMs());
            writeNullableUtf(buf, action.text(), MAX_TEXT);
            buf.writeFloat(action.yaw());
            buf.writeFloat(action.pitch());
        }
    }

    private static List<Macros.MacroAction> readActions(FriendlyByteBuf buf) {
        int n = readCount(buf, MAX_ACTIONS, "actions");
        List<Macros.MacroAction> actions = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            Macros.ActionKind kind = Macros.ActionKind.valueOf(buf.readUtf(MAX_NAME));
            int slotId = buf.readVarInt();
            ContainerInput type = buf.readBoolean() ? ContainerInput.valueOf(buf.readUtf(MAX_NAME)) : null;
            int button = buf.readVarInt();
            int count = buf.readVarInt();
            int delay = buf.readVarInt();
            String guiTitle = readNullableUtf(buf, MAX_TEXT);
            long sinceLastMs = buf.readLong();
            String text = readNullableUtf(buf, MAX_TEXT);
            float yaw = buf.readFloat();
            float pitch = buf.readFloat();
            actions.add(new Macros.MacroAction(kind, slotId, type, button, count, delay, guiTitle, sinceLastMs, text, yaw, pitch));
        }
        return actions;
    }

    private static int readCount(FriendlyByteBuf buf, int max, String label) {
        int n = buf.readVarInt();
        if (n < 0 || n > max) throw new IllegalArgumentException("invalid " + label + " count: " + n);
        return n;
    }

    private static void writeOptionalSchedule(FriendlyByteBuf buf, Long delayMs, Long staggerMs) {
        writeOptionalDelay(buf, delayMs);
        writeOptionalDelay(buf, staggerMs);
    }

    private static Long[] readOptionalSchedule(FriendlyByteBuf buf) {
        return new Long[]{readOptionalDelay(buf), readOptionalDelay(buf)};
    }

    private static void writeOptionalDelay(FriendlyByteBuf buf, Long delayMs) {
        buf.writeBoolean(delayMs != null);
        if (delayMs != null) writeDelay(buf, delayMs);
    }

    private static Long readOptionalDelay(FriendlyByteBuf buf) {
        return buf.readBoolean() ? readDelay(buf) : null;
    }

    private static void writeDelay(FriendlyByteBuf buf, long delayMs) {
        if (delayMs < 0 || delayMs > MAX_SCHEDULE_MS) throw new IllegalArgumentException("invalid schedule delay");
        buf.writeVarLong(delayMs);
    }

    private static long readDelay(FriendlyByteBuf buf) {
        long delayMs = buf.readVarLong();
        if (delayMs < 0 || delayMs > MAX_SCHEDULE_MS) throw new IllegalArgumentException("invalid schedule delay");
        return delayMs;
    }

    private static void writeNullableUtf(FriendlyByteBuf buf, String value, int max) {
        buf.writeBoolean(value != null);
        if (value != null) buf.writeUtf(value, max);
    }

    private static String readNullableUtf(FriendlyByteBuf buf, int max) {
        return buf.readBoolean() ? buf.readUtf(max) : null;
    }

    public static ByteBuffer encodeW2H(W2HPacket packet) {
        int id = switch (packet) {
            case HelloW2H ignored -> 0;
            case SayAllW2H ignored -> 1;
            case MacroAllW2H ignored -> 2;
            case OrderW2H ignored -> 3;
            default -> throw new IllegalArgumentException("unknown w2h packet: " + packet.getClass().getName());
        };
        return encode(id, packet::write);
    }

    public static ByteBuffer encodeH2W(H2WPacket packet) {
        int id = switch (packet) {
            case SayH2W ignored -> 0;
            case WorkersH2W ignored -> 1;
            case MacroH2W ignored -> 2;
            case OrderH2W ignored -> 3;
            default -> throw new IllegalArgumentException("unknown h2w packet: " + packet.getClass().getName());
        };
        return encode(id, packet::write);
    }

    private static ByteBuffer encode(int id, java.util.function.Consumer<FriendlyByteBuf> write) {
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            buf.writeByte(PROTOCOL_VERSION);
            buf.writeVarInt(id);
            write.accept(buf);
            ByteBuffer out = ByteBuffer.allocate(buf.readableBytes());
            buf.readBytes(out);
            out.flip();
            return out;
        } finally {
            buf.release();
        }
    }

    public static W2HPacket decodeW2H(ByteBuffer bytes) {
        return decode(bytes, buf -> switch (buf.readVarInt()) {
            case 0 -> HelloW2H.read(buf);
            case 1 -> SayAllW2H.read(buf);
            case 2 -> MacroAllW2H.read(buf);
            case 3 -> OrderW2H.read(buf);
            default -> throw new IllegalArgumentException("unknown w2h packet");
        });
    }

    public static H2WPacket decodeH2W(ByteBuffer bytes) {
        return decode(bytes, buf -> switch (buf.readVarInt()) {
            case 0 -> SayH2W.read(buf);
            case 1 -> WorkersH2W.read(buf);
            case 2 -> MacroH2W.read(buf);
            case 3 -> OrderH2W.read(buf);
            default -> throw new IllegalArgumentException("unknown h2w packet");
        });
    }

    private static <T> T decode(ByteBuffer bytes, java.util.function.Function<FriendlyByteBuf, T> read) {
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.wrappedBuffer(bytes));
        try {
            byte version = buf.readByte();
            if (version != PROTOCOL_VERSION) throw new IllegalArgumentException("unsupported protocol version: " + version);
            T packet = read.apply(buf);
            if (buf.isReadable()) throw new IllegalArgumentException("unexpected trailing packet data");
            return packet;
        } finally {
            buf.release();
        }
    }
}
