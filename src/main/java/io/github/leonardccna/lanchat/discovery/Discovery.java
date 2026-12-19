package io.github.leonardccna.lanchat.discovery;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InterfaceAddress;
import java.net.NetworkInterface;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Finds chat servers on the local network, so nobody has to know the server's IP address. The client broadcasts a
 * small UDP question; every server that hears it answers with its name and TCP port.
 *
 * <pre>
 * client  -> broadcast:4041  "LANCHAT DISCOVER 1"
 * server  -> client          "LANCHAT SERVER 1 4040 office-chat"
 * </pre>
 *
 * Broadcasts don't cross routers, which is the point: it finds servers on your own network segment, like a printer
 * search does.
 */
public final class Discovery {
    public static final int DEFAULT_PORT = 4041;
    static final String QUESTION = "LANCHAT DISCOVER 1";
    static final String ANSWER = "LANCHAT SERVER 1 ";

    /** A server that answered. */
    public record Found(InetAddress address, int port, String name) {
        @Override
        public String toString() {
            return name + " at " + address.getHostAddress() + ":" + port;
        }
    }

    private Discovery() {
    }

    /** Parses a server's answer, or returns empty for anything else that arrives on the port. */
    static Optional<Found> parseAnswer(String text, InetAddress from) {
        if (!text.startsWith(ANSWER)) {
            return Optional.empty();
        }
        String[] parts = text.substring(ANSWER.length()).split(" ", 2);
        try {
            int port = Integer.parseInt(parts[0]);
            if (port < 1 || port > 65535) {
                return Optional.empty();
            }
            String name = parts.length > 1 && !parts[1].isBlank() ? parts[1].strip() : "lan-chat";
            return Optional.of(new Found(from, port, name));
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
    }

    /** Broadcast addresses of every network this computer is on, plus the all-ones address. */
    public static List<InetAddress> broadcastAddresses() throws IOException {
        Set<InetAddress> out = new LinkedHashSet<>();
        for (NetworkInterface nic : Collections.list(NetworkInterface.getNetworkInterfaces())) {
            if (!nic.isUp() || nic.isLoopback()) {
                continue;
            }
            for (InterfaceAddress address : nic.getInterfaceAddresses()) {
                if (address.getBroadcast() != null) {
                    out.add(address.getBroadcast());
                }
            }
        }
        out.add(InetAddress.getByAddress(new byte[] {(byte) 255, (byte) 255, (byte) 255, (byte) 255}));
        return new ArrayList<>(out);
    }

    /** Asks the network and collects every answer that arrives within {@code wait}. */
    public static List<Found> find(Duration wait) throws IOException {
        return find(wait, broadcastAddresses(), DEFAULT_PORT);
    }

    /** As {@link #find(Duration)}, asking the given addresses; tests ask 127.0.0.1. */
    public static List<Found> find(Duration wait, List<InetAddress> targets, int port) throws IOException {
        Map<String, Found> found = new LinkedHashMap<>();
        try (DatagramSocket socket = new DatagramSocket()) {
            socket.setBroadcast(true);
            byte[] question = QUESTION.getBytes(StandardCharsets.UTF_8);
            for (InetAddress target : targets) {
                try {
                    socket.send(new DatagramPacket(question, question.length, target, port));
                } catch (IOException e) {
                    // Some interfaces refuse broadcasts; the others may still work.
                }
            }
            long deadline = System.nanoTime() + wait.toNanos();
            byte[] buffer = new byte[512];
            while (true) {
                long left = (deadline - System.nanoTime()) / 1_000_000;
                if (left <= 0) {
                    break;
                }
                socket.setSoTimeout((int) Math.max(1, left));
                DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
                try {
                    socket.receive(packet);
                } catch (SocketTimeoutException e) {
                    break;
                }
                String text = new String(packet.getData(), 0, packet.getLength(), StandardCharsets.UTF_8);
                parseAnswer(text, packet.getAddress()).ifPresent(
                        f -> found.putIfAbsent(f.address().getHostAddress() + ":" + f.port(), f));
            }
        }
        return new ArrayList<>(found.values());
    }
}
