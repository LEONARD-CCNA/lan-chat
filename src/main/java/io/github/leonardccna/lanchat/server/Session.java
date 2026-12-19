package io.github.leonardccna.lanchat.server;

import io.github.leonardccna.lanchat.protocol.Command;
import io.github.leonardccna.lanchat.protocol.ErrorCode;
import io.github.leonardccna.lanchat.protocol.LineReader;
import io.github.leonardccna.lanchat.protocol.ProtocolException;
import io.github.leonardccna.lanchat.protocol.Text;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * One connected client. It has two threads: one reads commands, the other writes whatever is in its outbox. The
 * outbox is bounded: a client that stops reading, so its outbox fills up, is disconnected instead of slowing down
 * everyone else.
 */
final class Session {
    private static final System.Logger LOG = System.getLogger(Session.class.getName());
    private static final String CLOSE = new String("close"); // Compared by identity, so no real line can match it.

    private final Socket socket;
    private final Hub hub;
    private final ServerConfig config;
    private final BlockingQueue<String> outbox;
    private final RateLimiter limiter;
    private final AtomicBoolean closed = new AtomicBoolean();
    private final String peer;
    private volatile String nick;

    Session(Socket socket, Hub hub, ServerConfig config) {
        this.socket = socket;
        this.hub = hub;
        this.config = config;
        this.outbox = new LinkedBlockingQueue<>(config.outboxSize());
        this.limiter = new RateLimiter(config.burst(), config.messagesPerSecond(), config.clock());
        this.peer = String.valueOf(socket.getRemoteSocketAddress());
    }

    String nick() {
        return nick;
    }

    void setNick(String nick) {
        this.nick = nick;
    }

    /** Queues a line for this client. Never blocks, so it is safe to call while holding the hub's lock. */
    void send(String line) {
        if (closed.get()) {
            return;
        }
        if (!outbox.offer(line)) {
            LOG.log(System.Logger.Level.WARNING, "Disconnecting {0}: not reading its messages", peer);
            close("not reading messages");
        }
    }

    void readLoop() {
        String reason = "connection closed";
        try {
            socket.setSoTimeout((int) config.idleTimeout().toMillis());
            LineReader reader = new LineReader(socket.getInputStream(), config.maxLineBytes());
            send("HELLO " + config.name().replace(' ', '_') + " lan-chat/1");
            while (true) {
                String line;
                try {
                    line = reader.readLine();
                } catch (ProtocolException e) {
                    send("ERR " + e.code() + " " + e.getMessage()); // The reader skipped the rest of that line.
                    continue;
                }
                if (line == null) {
                    break;
                }
                Command command;
                try {
                    command = handleLine(line);
                } catch (ProtocolException e) {
                    send("ERR " + e.code() + " " + e.getMessage());
                    continue;
                }
                if (command != null && command.verb() == Command.Verb.QUIT) {
                    reason = Text.clean(command.text());
                    send("BYE");
                    break;
                }
            }
        } catch (SocketTimeoutException e) {
            send("ERR " + ErrorCode.TIMEOUT + " Nothing received for " + config.idleTimeout().toSeconds()
                    + " seconds. Send PING to stay connected.");
            reason = "timed out";
        } catch (IOException e) {
            if (!closed.get()) {
                reason = "connection lost";
            }
        } finally {
            close(reason);
        }
    }

    private Command handleLine(String line) throws ProtocolException {
        if (line.isBlank()) {
            return null;
        }
        if (!limiter.tryAcquire()) {
            throw new ProtocolException(ErrorCode.SLOW_DOWN, "You're sending too fast. That line was dropped.");
        }
        Command command = Command.parse(line);
        hub.handle(this, command);
        return command;
    }

    void writeLoop() {
        try (Writer out = new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8))) {
            while (true) {
                String line = outbox.poll(1, TimeUnit.SECONDS);
                if (line == null) {
                    if (closed.get()) {
                        break;
                    }
                    continue;
                }
                if (line == CLOSE) {
                    break;
                }
                out.write(line);
                out.write('\n');
                if (outbox.isEmpty()) {
                    out.flush();
                }
            }
            out.flush();
        } catch (IOException e) {
            // The other side went away; the read loop will notice too.
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            closeSocket();
        }
    }

    /** Ends the session: tells the hub, lets the writer send what's queued, then closes the socket. */
    void close(String reason) {
        if (!closed.compareAndSet(false, true)) {
            return;
        }
        hub.leave(this, reason);
        if (!outbox.offer(CLOSE)) {
            closeSocket(); // The outbox is full, so the client isn't reading anyway.
        }
        LOG.log(System.Logger.Level.INFO, "{0} ({1}) left: {2}", nick == null ? "(no nickname)" : nick, peer,
                reason.isEmpty() ? "quit" : reason);
    }

    /** Queues a goodbye and closes, used when the server shuts down. */
    void shutdown(String message) {
        send("BYE " + message);
        close("server shutting down");
    }

    private void closeSocket() {
        try {
            socket.close();
        } catch (IOException ignored) {
            // Nothing more to do.
        }
    }
}
