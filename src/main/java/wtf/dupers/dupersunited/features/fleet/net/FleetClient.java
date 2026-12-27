package wtf.dupers.dupersunited.features.fleet.net;

import org.java_websocket.client.WebSocketClient;
import org.java_websocket.drafts.Draft_6455;
import org.java_websocket.handshake.ServerHandshake;
import wtf.dupers.dupersunited.features.fleet.FleetNet;
import wtf.dupers.dupersunited.modules.ModuleManager;

import java.net.URI;
import java.nio.ByteBuffer;
import java.util.Collections;

public class FleetClient extends WebSocketClient {
    private static final int MAX_FRAME_SIZE = 2 * 1024 * 1024;
    private volatile boolean opened;
    private volatile boolean closing;

    public FleetClient(int port) {
        super(URI.create("ws://127.0.0.1:" + port), new Draft_6455(Collections.emptyList(), MAX_FRAME_SIZE));
    }

    @Override
    public void onOpen(ServerHandshake handshake) {
        opened = true;
        FleetNet.onConnected(this);
    }

    @Override
    public void onMessage(String message) {
    }

    @Override
    public void onMessage(ByteBuffer bytes) {
        if (bytes.hasRemaining()) FleetNet.onHostMessage(this, bytes);
    }

    @Override
    public void onClose(int code, String reason, boolean remote) {
        FleetNet.onDisconnected(this, opened);
        opened = false;
    }

    @Override
    public void close() {
        closing = true;
        super.close();
    }

    @Override
    public void close(int code, String message) {
        closing = true;
        super.close(code, message);
    }

    @Override
    public void onError(Exception e) {
        if (closing) return;
        if (!opened) ModuleManager.moduleLog("Fleet", "couldn't reach a host on that port, is it hosting?");
        else ModuleManager.moduleLog("Fleet", "connection error: " + e.getMessage());
    }
}
