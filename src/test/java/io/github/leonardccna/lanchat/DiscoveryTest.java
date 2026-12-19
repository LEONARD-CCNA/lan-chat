package io.github.leonardccna.lanchat;

import io.github.leonardccna.lanchat.discovery.Discovery;
import io.github.leonardccna.lanchat.discovery.DiscoveryResponder;
import org.junit.jupiter.api.Test;

import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DiscoveryTest {
    private static final InetAddress LOOPBACK = InetAddress.getLoopbackAddress();

    @Test
    void findsAServerAndItsPort() throws Exception {
        try (DiscoveryResponder responder = new DiscoveryResponder(0, 4040, "office chat")) {
            List<Discovery.Found> found = Discovery.find(Duration.ofMillis(800), List.of(LOOPBACK), responder.port());
            assertEquals(1, found.size());
            assertEquals(4040, found.getFirst().port());
            assertEquals("office-chat", found.getFirst().name());
            assertEquals(LOOPBACK, found.getFirst().address());
        }
    }

    @Test
    void findsNothingWhenNoServerAnswers() throws Exception {
        int unused;
        try (DatagramSocket probe = new DatagramSocket(0)) {
            unused = probe.getLocalPort();
        }
        assertTrue(Discovery.find(Duration.ofMillis(300), List.of(LOOPBACK), unused).isEmpty());
    }

    @Test
    void answersOnlyTheRightQuestion() throws Exception {
        try (DiscoveryResponder responder = new DiscoveryResponder(0, 4040, "office");
             DatagramSocket socket = new DatagramSocket()) {
            socket.setSoTimeout(400);
            byte[] junk = "HELLO?".getBytes(StandardCharsets.UTF_8);
            socket.send(new DatagramPacket(junk, junk.length, LOOPBACK, responder.port()));
            byte[] buffer = new byte[100];
            boolean answered;
            try {
                socket.receive(new DatagramPacket(buffer, buffer.length));
                answered = true;
            } catch (java.net.SocketTimeoutException e) {
                answered = false;
            }
            assertTrue(!answered, "Should ignore packets that aren't discovery questions");
        }
    }

    @Test
    void broadcastAddressesIncludeTheAllOnesAddress() throws Exception {
        assertTrue(Discovery.broadcastAddresses().contains(InetAddress.getByName("255.255.255.255")));
    }
}
