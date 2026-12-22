package io.github.leonardccna.lanchat;

import io.github.leonardccna.lanchat.client.ChatClient;
import io.github.leonardccna.lanchat.discovery.Discovery;
import io.github.leonardccna.lanchat.discovery.DiscoveryResponder;
import io.github.leonardccna.lanchat.server.ChatServer;
import io.github.leonardccna.lanchat.server.ServerConfig;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;

/**
 * <pre>
 * java -jar lan-chat.jar server [--port 4040] [--name office-chat] [--max-clients 200] [--no-discovery]
 * java -jar lan-chat.jar client [host[:port]] --nick amani [--room #general]
 * java -jar lan-chat.jar find
 * </pre>
 */
public final class Main {
    private static final String USAGE = String.join("\n",
            "Usage:",
            "  java -jar lan-chat.jar server [--port 4040] [--name office-chat] [--max-clients 200] [--no-discovery]",
            "  java -jar lan-chat.jar client [host[:port]] --nick yourname [--room #general]",
            "  java -jar lan-chat.jar find          list chat servers on this network",
            "",
            "With no host, the client looks for a server on the local network.");

    private Main() {
    }

    public static void main(String[] args) throws Exception {
        PrintStream out = new PrintStream(System.out, true, StandardCharsets.UTF_8);
        if (args.length == 0) {
            out.println(USAGE);
            System.exit(2);
        }
        try {
            switch (args[0]) {
                case "server" -> server(Options.parse(args, 1), out);
                case "client" -> client(Options.parse(args, 1), out);
                case "find" -> find(out);
                case "-h", "--help", "help" -> out.println(USAGE);
                default -> {
                    out.println("Unknown command " + args[0] + ".\n\n" + USAGE);
                    System.exit(2);
                }
            }
        } catch (IllegalArgumentException e) {
            out.println(e.getMessage() + "\n\n" + USAGE);
            System.exit(2);
        }
    }

    private static void server(Options o, PrintStream out) throws IOException, InterruptedException {
        ServerConfig config = ServerConfig.defaults()
                .withPort(o.port("--port", ServerConfig.DEFAULT_PORT))
                .withName(o.value("--name", "lan-chat"))
                .withMaxClients(o.count("--max-clients", 200));
        CountDownLatch stopped = new CountDownLatch(1);
        ChatServer server = new ChatServer(config);
        server.start();
        DiscoveryResponder responder = o.flag("--no-discovery") ? null
                : new DiscoveryResponder(o.port("--discovery-port", Discovery.DEFAULT_PORT), server.port(),
                        config.name());
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            try {
                if (responder != null) {
                    responder.close();
                }
                server.close();
            } catch (IOException ignored) {
                // Exiting anyway.
            }
            stopped.countDown();
        }));
        out.println(config.name() + " is running on port " + server.port()
                + (responder == null ? "" : ", answering discovery on UDP " + responder.port())
                + ". Press Ctrl+C to stop.");
        stopped.await();
    }

    private static void client(Options o, PrintStream out) throws IOException {
        String nick = o.value("--nick", null);
        if (nick == null) {
            throw new IllegalArgumentException("Choose a nickname with --nick.");
        }
        String host;
        int port;
        if (o.positional().isEmpty()) {
            out.println("Looking for a chat server on this network...");
            List<Discovery.Found> found = Discovery.find(Duration.ofSeconds(2));
            if (found.isEmpty()) {
                out.println("No server answered. Start one with: java -jar lan-chat.jar server");
                System.exit(1);
            }
            Discovery.Found first = found.getFirst();
            out.println("Found " + first + (found.size() > 1 ? " (and " + (found.size() - 1) + " more)" : ""));
            host = first.address().getHostAddress();
            port = first.port();
        } else {
            String target = o.positional().getFirst();
            int colon = target.lastIndexOf(':');
            if (colon > 0 && target.indexOf(':') == colon) {
                host = target.substring(0, colon);
                port = parsePort(target.substring(colon + 1));
            } else {
                host = target;
                port = ServerConfig.DEFAULT_PORT;
            }
        }
        BufferedReader keyboard = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
        new ChatClient(host, port, nick, o.value("--room", "#general")).run(keyboard, out);
    }

    private static void find(PrintStream out) throws IOException {
        List<Discovery.Found> found = Discovery.find(Duration.ofSeconds(2));
        if (found.isEmpty()) {
            out.println("No chat servers answered on this network.");
        }
        found.forEach(f -> out.println(f));
    }

    static int parsePort(String text) {
        try {
            int port = Integer.parseInt(text);
            if (port >= 0 && port <= 65535) {
                return port;
            }
        } catch (NumberFormatException ignored) {
            // Fall through.
        }
        throw new IllegalArgumentException("Not a port number: " + text);
    }

    /** A small option parser: --name value pairs, --flags and plain words. */
    record Options(List<String> words, List<String> positional) {
        static Options parse(String[] args, int from) {
            List<String> words = new ArrayList<>();
            List<String> positional = new ArrayList<>();
            for (int i = from; i < args.length; i++) {
                if (args[i].startsWith("--")) {
                    words.add(args[i]);
                    if (!args[i].equals("--no-discovery")) {
                        if (i + 1 >= args.length) {
                            throw new IllegalArgumentException(args[i] + " needs a value.");
                        }
                        words.add(args[++i]);
                    }
                } else {
                    positional.add(args[i]);
                }
            }
            return new Options(words, positional);
        }

        boolean flag(String name) {
            return words.contains(name);
        }

        String value(String name, String fallback) {
            int i = words.indexOf(name);
            return i >= 0 && i + 1 < words.size() ? words.get(i + 1) : fallback;
        }

        int port(String name, int fallback) {
            String v = value(name, null);
            return v == null ? fallback : parsePort(v);
        }

        /** A whole number of at least 1. */
        int count(String name, int fallback) {
            String v = value(name, null);
            if (v == null) {
                return fallback;
            }
            try {
                int n = Integer.parseInt(v);
                if (n >= 1) {
                    return n;
                }
            } catch (NumberFormatException ignored) {
                // Fall through.
            }
            throw new IllegalArgumentException(name + " must be a whole number of at least 1, not " + v + ".");
        }
    }
}
