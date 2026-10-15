package be.ugent.idlab.knows.mtr.service;

import be.ugent.idlab.knows.mtr.MtrException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.java_websocket.handshake.ClientHandshake;
import org.java_websocket.server.WebSocketServer;

/**
 * A plain (ws) WebSocket server in the runner's JVM, on a free port of the loopback address. Every client that
 * connects, on any path, gets the messages of the case's feed as text frames, in order, and the connection stays open
 * until the case ends.
 */
public final class WebSocket extends ReservedService<WebSocket.Server> {
    /** The server address the mappings name: {@code ws://localhost/<path>}, the default port. */
    static final String UPSTREAM_ADDRESS = "ws://localhost/";

    private static final int START_SECONDS = 30;

    WebSocket() {
        super("websocket");
    }

    @Override
    public String unavailable() {
        return null;
    }

    @Override
    Server start() {
        Server created = new Server();
        created.setReuseAddr(true);
        created.start();
        try {
            if (!created.started.await(START_SECONDS, TimeUnit.SECONDS) || created.failure != null) {
                stop(created);
                throw new MtrException("cannot start the websocket server: " + (created.failure == null
                        ? "no answer after " + START_SECONDS + " s" : created.failure.getMessage()), created.failure);
            }
        } catch (InterruptedException e) {
            stop(created);
            Thread.currentThread().interrupt();
            throw new MtrException("interrupted while starting the websocket server", e);
        }
        return created;
    }

    @Override
    Session prepare(Server started, Path workDir) {
        String host = started.getAddress().getAddress().getHostAddress();
        String address = "ws://" + (host.contains(":") ? "[" + host + "]" : host) + ":" + started.getPort() + "/";
        return new Session() {
            @Override
            public Map<String, String> placeholders() {
                return Map.of(UPSTREAM_ADDRESS, address);
            }

            @Override
            public void feed(String topic, List<byte[]> messages) {
                started.messages = messages.stream().map(m -> new String(m, StandardCharsets.UTF_8)).toList();
            }

            @Override
            public void close() {
                started.messages = List.of();
                started.getConnections().forEach(org.java_websocket.WebSocket::close);
            }
        };
    }

    @Override
    void stop(Server started) {
        try {
            started.stop(1000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** The server: it sends the current messages to each client that connects. */
    static final class Server extends WebSocketServer {
        final CountDownLatch started = new CountDownLatch(1);
        volatile List<String> messages = List.of();
        volatile Exception failure;

        Server() {
            super(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0));
        }

        @Override
        public void onStart() {
            started.countDown();
        }

        @Override
        public void onOpen(org.java_websocket.WebSocket connection, ClientHandshake handshake) {
            messages.forEach(connection::send);
        }

        @Override
        public void onMessage(org.java_websocket.WebSocket connection, String message) {
            // the engine only listens
        }

        @Override
        public void onClose(org.java_websocket.WebSocket connection, int code, String reason, boolean remote) {
            // the next case starts with its own connections
        }

        @Override
        public void onError(org.java_websocket.WebSocket connection, Exception e) {
            if (connection == null) {
                failure = e;
                started.countDown();
            }
        }
    }
}
