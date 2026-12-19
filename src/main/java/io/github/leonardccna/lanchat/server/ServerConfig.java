package io.github.leonardccna.lanchat.server;

import java.time.Clock;
import java.time.Duration;

/** Everything the server can be tuned with. The defaults suit an office of a few dozen people. */
public record ServerConfig(
        String name,
        int port,
        int maxClients,
        int maxLineBytes,
        int historySize,
        Duration idleTimeout,
        int burst,
        double messagesPerSecond,
        int outboxSize,
        Clock clock) {

    public static final int DEFAULT_PORT = 4040;

    public static ServerConfig defaults() {
        return new ServerConfig("lan-chat", DEFAULT_PORT, 200, 1024, 50, Duration.ofMinutes(5), 8, 2.0, 256,
                Clock.systemUTC());
    }

    public ServerConfig withPort(int port) {
        return new ServerConfig(name, port, maxClients, maxLineBytes, historySize, idleTimeout, burst,
                messagesPerSecond, outboxSize, clock);
    }

    public ServerConfig withName(String name) {
        return new ServerConfig(name, port, maxClients, maxLineBytes, historySize, idleTimeout, burst,
                messagesPerSecond, outboxSize, clock);
    }

    public ServerConfig withMaxClients(int maxClients) {
        return new ServerConfig(name, port, maxClients, maxLineBytes, historySize, idleTimeout, burst,
                messagesPerSecond, outboxSize, clock);
    }

    public ServerConfig withIdleTimeout(Duration idleTimeout) {
        return new ServerConfig(name, port, maxClients, maxLineBytes, historySize, idleTimeout, burst,
                messagesPerSecond, outboxSize, clock);
    }

    public ServerConfig withRate(int burst, double messagesPerSecond) {
        return new ServerConfig(name, port, maxClients, maxLineBytes, historySize, idleTimeout, burst,
                messagesPerSecond, outboxSize, clock);
    }

    public ServerConfig withHistorySize(int historySize) {
        return new ServerConfig(name, port, maxClients, maxLineBytes, historySize, idleTimeout, burst,
                messagesPerSecond, outboxSize, clock);
    }

    public ServerConfig withClock(Clock clock) {
        return new ServerConfig(name, port, maxClients, maxLineBytes, historySize, idleTimeout, burst,
                messagesPerSecond, outboxSize, clock);
    }
}
