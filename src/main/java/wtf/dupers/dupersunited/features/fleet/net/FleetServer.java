package wtf.dupers.dupersunited.features.fleet.net;

import org.java_websocket.WebSocket;
import org.java_websocket.drafts.Draft_6455;
import org.java_websocket.handshake.ClientHandshake;
import org.java_websocket.server.WebSocketServer;
import wtf.dupers.dupersunited.features.fleet.FleetNet;
import wtf.dupers.dupersunited.modules.ModuleManager;

import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.util.Collections;
import java.util.List;

public class FleetServer extends WebSocketServer {
    private static final int MAX_FRAME_SIZE = 2 * 1024 * 1024;
    private final int port;
    private volatile boolean started;

    public FleetServer(int port) {
        super(new InetSocketAddress("127.0.0.1", port), List.of(new Draft_6455(Collections.emptyList(), MAX_FRAME_SIZE)));
        this.port = port;
        setReuseAddr(true);
    }

    @Override
    public void onStart() {
        started = true;
        FleetNet.onHostStarted(this, port);
    }

    @Override
    public void onOpen(WebSocket conn, ClientHandshake handshake) {
        if (handshake.hasFieldValue("Origin")) {
            ModuleManager.moduleLog("Fleet", "rejected connection with Origin header.");
            conn.closeConnection(1008, "origin not allowed");
        }
    }

    @Override
    public void onClose(WebSocket conn, int code, String reason, boolean remote) {
        FleetNet.onWorkerLeft(this, conn);
    }

    @Override
    public void onMessage(WebSocket conn, String message) {
    }

    @Override
    public void onMessage(WebSocket conn, ByteBuffer bytes) {
        if (bytes.hasRemaining()) FleetNet.onWorkerMessage(this, conn, bytes);
    }

    @Override
    public void onError(WebSocket conn, Exception e) {
        String reason = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
        if (!started || conn == null) FleetNet.onHostFailed(this, reason);
        else ModuleManager.moduleLog("Fleet", "host error: " + reason);
    }

    public void sendTo(WebSocket conn, ByteBuffer payload) {
        conn.send(payload.duplicate());
    }

    public void sendAll(ByteBuffer payload) {
        broadcast(payload.duplicate());
    }
}
