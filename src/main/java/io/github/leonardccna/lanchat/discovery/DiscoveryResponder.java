package io.github.leonardccna.lanchat.discovery;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;

/** Runs beside the server and answers discovery questions with the server's name and TCP port. */
public final class DiscoveryResponder implements AutoCloseable {
    private static final System.Logger LOG = System.getLogger(DiscoveryResponder.class.getName());

    private final DatagramSocket socket;
    private final byte[] answer;
    private final Thread thread;

    /** Binds the UDP port and starts answering. Use port 0 for any free port, as tests do. */
    public DiscoveryResponder(int udpPort, int tcpPort, String serverName) throws IOException {
        DatagramSocket bound = new DatagramSocket(null);
        bound.setReuseAddress(true);
        bound.bind(new InetSocketAddress(udpPort));
        this.socket = bound;
        this.answer = (Discovery.ANSWER + tcpPort + " " + serverName.replaceAll("\\s+", "-"))
                .getBytes(StandardCharsets.UTF_8);
        this.thread = Thread.ofVirtual().name("lan-chat-discovery").unstarted(this::loop);
        thread.start();
    }

    public int port() {
        return socket.getLocalPort();
    }

    private void loop() {
        byte[] buffer = new byte[64];
        while (!socket.isClosed()) {
            DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
            try {
                socket.receive(packet);
                String text = new String(packet.getData(), 0, packet.getLength(), StandardCharsets.UTF_8).strip();
                if (text.equals(Discovery.QUESTION)) {
                    socket.send(new DatagramPacket(answer, answer.length, packet.getSocketAddress()));
                }
            } catch (IOException e) {
                if (!socket.isClosed()) {
                    LOG.log(System.Logger.Level.WARNING, "discovery: {0}", e.getMessage());
                }
            }
        }
    }

    @Override
    public void close() {
        socket.close();
    }
}
