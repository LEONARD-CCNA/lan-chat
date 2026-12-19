package io.github.leonardccna.lanchat.server;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

/**
 * The TCP server. Each client gets a pair of virtual threads, so hundreds of idle connections cost almost nothing.
 *
 * <pre>
 * try (ChatServer server = new ChatServer(ServerConfig.defaults())) {
 *     server.start();
 *     ...
 * }
 * </pre>
 */
public final class ChatServer implements AutoCloseable {
    private static final System.Logger LOG = System.getLogger(ChatServer.class.getName());

    private final ServerConfig config;
    private final Hub hub;
    private ServerSocket listener;
    private Thread acceptor;

    public ChatServer(ServerConfig config) {
        this.config = config;
        this.hub = new Hub(config);
    }

    /** Binds the port and starts accepting connections. Returns once the server is listening. */
    public synchronized void start() throws IOException {
        if (listener != null) {
            throw new IllegalStateException("Already started");
        }
        listener = new ServerSocket();
        listener.setReuseAddress(true);
        listener.bind(new InetSocketAddress(config.port()), 50);
        acceptor = Thread.ofVirtual().name("lan-chat-accept").start(this::acceptLoop);
        LOG.log(System.Logger.Level.INFO, "{0} listening on port {1}", config.name(), String.valueOf(port()));
    }

    /** The port actually bound, which differs from the configured one when that was 0. */
    public int port() {
        return listener.getLocalPort();
    }

    public int clientCount() {
        return hub.clientCount();
    }

    private void acceptLoop() {
        while (!listener.isClosed()) {
            Socket socket;
            try {
                socket = listener.accept();
            } catch (IOException e) {
                if (!listener.isClosed()) {
                    LOG.log(System.Logger.Level.WARNING, "accept failed: {0}", e.getMessage());
                }
                continue;
            }
            Session session = new Session(socket, hub, config);
            if (!hub.admit(session)) {
                refuse(socket);
                continue;
            }
            Thread.ofVirtual().name("lan-chat-write").start(session::writeLoop);
            Thread.ofVirtual().name("lan-chat-read").start(session::readLoop);
        }
    }

    private void refuse(Socket socket) {
        try (socket; OutputStream out = socket.getOutputStream()) {
            out.write(("ERR SERVER_FULL This server has " + config.maxClients() + " people connected already.\n")
                    .getBytes(StandardCharsets.UTF_8));
        } catch (IOException ignored) {
            // They'll see the connection close.
        }
    }

    /** Stops accepting, says goodbye to everyone and closes their connections. */
    @Override
    public synchronized void close() throws IOException {
        if (listener == null || listener.isClosed()) {
            return;
        }
        listener.close();
        for (Session s : hub.allSessions()) {
            s.shutdown("The server is shutting down.");
        }
        try {
            acceptor.join(2000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
