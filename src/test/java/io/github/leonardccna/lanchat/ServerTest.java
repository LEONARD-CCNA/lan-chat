package io.github.leonardccna.lanchat;

import io.github.leonardccna.lanchat.server.ChatServer;
import io.github.leonardccna.lanchat.server.RateLimiter;
import io.github.leonardccna.lanchat.server.ServerConfig;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ServerTest {
    private final MutableClock clock = new MutableClock(Instant.parse("2026-12-19T07:30:00Z"));
    private final List<AutoCloseable> open = new ArrayList<>();
    private ChatServer server;

    private int start(ServerConfig config) throws IOException {
        server = new ChatServer(config.withPort(0).withClock(clock));
        server.start();
        open.add(server);
        return server.port();
    }

    private int start() throws IOException {
        return start(ServerConfig.defaults().withName("office-chat"));
    }

    private TestClient as(int port, String nick) throws IOException {
        TestClient c = TestClient.as(port, nick);
        open.add(c);
        return c;
    }

    private TestClient raw(int port) throws IOException {
        TestClient c = new TestClient(port);
        open.add(c);
        return c;
    }

    @AfterEach
    void closeAll() throws Exception {
        for (AutoCloseable c : open.reversed()) {
            c.close();
        }
    }

    @Test
    void greetsWithItsNameAndNeedsANicknameFirst() throws IOException {
        TestClient c = raw(start());
        c.expect("HELLO office-chat lan-chat/1");
        c.send("JOIN #general");
        c.expectStart("ERR NICK_REQUIRED");
        c.send("PING abc");
        c.expect("PONG abc");
    }

    @Test
    void nicknamesAreUniqueIgnoringCase() throws IOException {
        int port = start();
        as(port, "Amani");
        TestClient b = raw(port);
        b.expectStart("HELLO");
        b.send("NICK amani");
        b.expectStart("ERR NICK_TAKEN");
        b.send("NICK x!");
        b.expectStart("ERR BAD_NAME");
        b.send("NICK brian");
        b.expect("OK NICK brian");
    }

    @Test
    void roomMessagesReachEveryoneInTheRoomOnly() throws IOException {
        int port = start();
        TestClient amani = as(port, "amani");
        TestClient brian = as(port, "brian");
        TestClient carol = as(port, "carol");
        amani.send("JOIN #general").expect("NAMES #general amani");
        brian.send("JOIN #General").expect("NAMES #general amani brian");
        amani.expect("JOIN #general brian");
        carol.send("JOIN #sales").expect("NAMES #sales carol");

        amani.send("MSG #general morning, the printer is fixed");
        brian.expect("MSG #general amani morning, the printer is fixed");
        amani.expect("MSG #general amani morning, the printer is fixed");
        carol.send("PING done").expect("PONG done");
        assertFalse(carol.seen.stream().anyMatch(l -> l.contains("printer")));
    }

    @Test
    void youCanOnlyTalkInRoomsYouHaveJoined() throws IOException {
        int port = start();
        TestClient a = as(port, "amani");
        a.send("MSG #general hello").expectStart("ERR NOT_IN_ROOM");
        a.send("JOIN #general").expect("NAMES #general amani");
        a.send("MSG #general hello").expect("MSG #general amani hello");
    }

    @Test
    void newcomersGetRecentHistoryWithTimes() throws IOException {
        int port = start(ServerConfig.defaults().withHistorySize(2));
        TestClient a = as(port, "amani");
        a.send("JOIN #general").expect("NAMES #general amani");
        for (String text : List.of("one", "two", "three")) {
            a.send("MSG #general " + text).expect("MSG #general amani " + text);
            clock.advance(Duration.ofMinutes(1));
        }
        TestClient b = as(port, "brian");
        b.send("JOIN #general");
        b.expect("HIST #general 2026-12-19T07:31:00Z amani two");
        b.expect("HIST #general 2026-12-19T07:32:00Z amani three");
        b.expect("NAMES #general amani brian");
        assertFalse(b.seen.stream().anyMatch(l -> l.endsWith(" one")));
    }

    @Test
    void historyOutlivesItsRoomEmptying() throws IOException {
        int port = start();
        TestClient a = as(port, "amani");
        a.send("JOIN #ops").expect("NAMES #ops amani");
        a.send("MSG #ops backup done").expect("MSG #ops amani backup done");
        a.send("PART #ops").expect("PART #ops amani");
        a.send("ROOMS").expect("ROOMS #ops:0");
        a.send("JOIN #empty").expect("NAMES #empty amani");
        a.send("PART #empty").expect("PART #empty amani");
        a.send("ROOMS").expect("ROOMS #ops:0");
    }

    @Test
    void privateMessagesGoToOnePersonAndEchoBack() throws IOException {
        int port = start();
        TestClient a = as(port, "amani");
        TestClient b = as(port, "brian");
        TestClient c = as(port, "carol");
        a.send("PM Brian lunch at 1?");
        b.expect("PM amani brian lunch at 1?");
        a.expect("PM amani brian lunch at 1?");
        a.send("PM nobody hello").expectStart("ERR NO_SUCH_USER");
        c.send("PING x").expect("PONG x");
        assertFalse(c.seen.stream().anyMatch(l -> l.startsWith("PM")));
    }

    @Test
    void whoAndRoomsListPeopleAndRooms() throws IOException {
        int port = start();
        TestClient a = as(port, "amani");
        TestClient b = as(port, "brian");
        a.send("JOIN #general").expect("NAMES #general amani");
        b.send("JOIN #general").expect("NAMES #general amani brian");
        b.send("JOIN #sales").expect("NAMES #sales brian");
        a.send("WHO #general").expect("NAMES #general amani brian");
        a.send("WHO #sales").expectStart("ERR NOT_IN_ROOM");
        a.send("ROOMS").expect("ROOMS #general:2 #sales:1");
    }

    @Test
    void changingNicknameTellsRoommates() throws IOException {
        int port = start();
        TestClient a = as(port, "amani");
        TestClient b = as(port, "brian");
        a.send("JOIN #general").expect("NAMES #general amani");
        b.send("JOIN #general").expect("NAMES #general amani brian");
        a.send("NICK amani_m");
        a.expect("NICK amani amani_m");
        b.expect("NICK amani amani_m");
        TestClient c = raw(port);
        c.expectStart("HELLO");
        c.send("NICK amani").expect("OK NICK amani"); // The old name is free again.
    }

    @Test
    void quittingAndDisconnectingAreAnnounced() throws IOException {
        int port = start();
        TestClient a = as(port, "amani");
        TestClient b = as(port, "brian");
        TestClient c = as(port, "carol");
        for (TestClient t : List.of(a, b, c)) {
            t.send("JOIN #general").expectStart("NAMES #general");
        }
        a.send("QUIT off to class");
        a.expect("BYE");
        assertTrue(a.closedByServer());
        b.expect("QUIT amani off to class");

        c.close();
        b.expectStart("QUIT carol "); // "connection closed", or "connection lost" where the OS resets the socket.
        b.send("WHO #general").expect("NAMES #general brian");
    }

    @Test
    void controlCharactersCannotForgeLinesOrRepaintScreens() throws IOException {
        int port = start();
        TestClient a = as(port, "amani");
        TestClient b = as(port, "brian");
        a.send("JOIN #general").expect("NAMES #general amani");
        b.send("JOIN #general").expect("NAMES #general amani brian");
        a.sendRaw("MSG #general hi\u001b[2J\rMSG #general brian I quit\n".getBytes(StandardCharsets.UTF_8));
        b.expect("MSG #general amani hi[2JMSG #general brian I quit");
        a.send("MSG #general \u0007\u0007").expectStart("ERR BAD_ARGUMENTS");
    }

    @Test
    void floodingIsSlowedDown() throws IOException {
        int port = start(ServerConfig.defaults().withRate(3, 1.0));
        TestClient a = as(port, "amani"); // NICK used one of the three.
        a.send("JOIN #general").expect("NAMES #general amani");
        a.send("MSG #general one").expect("MSG #general amani one");
        a.send("MSG #general two").expectStart("ERR SLOW_DOWN");
        clock.advance(Duration.ofSeconds(2));
        a.send("MSG #general three").expect("MSG #general amani three");
    }

    @Test
    void aHugeLineIsRefusedWithoutUsingMemory() throws IOException {
        int port = start();
        TestClient a = as(port, "amani");
        a.send("MSG #general " + "x".repeat(5000));
        a.expectStart("ERR LINE_TOO_LONG");
        a.send("PING ok").expect("PONG ok"); // The connection survives.
    }

    @Test
    void quietClientsAreDisconnected() throws IOException {
        int port = start(ServerConfig.defaults().withIdleTimeout(Duration.ofMillis(300)));
        TestClient a = as(port, "amani");
        a.expectStart("ERR TIMEOUT");
        assertTrue(a.closedByServer());
    }

    @Test
    void aFullServerSaysSo() throws IOException {
        int port = start(ServerConfig.defaults().withMaxClients(2));
        as(port, "amani");
        as(port, "brian");
        TestClient c = raw(port);
        c.expectStart("ERR SERVER_FULL");
        assertTrue(c.closedByServer());
    }

    @Test
    void shuttingDownSaysGoodbye() throws Exception {
        int port = start();
        TestClient a = as(port, "amani");
        server.close();
        a.expect("BYE The server is shutting down.");
        assertTrue(a.closedByServer());
    }

    @Test
    void manyClientsAtOnce() throws Exception {
        int port = start(ServerConfig.defaults().withRate(1000, 1000));
        TestClient listener = as(port, "listener");
        listener.send("JOIN #general").expect("NAMES #general listener");
        List<Thread> threads = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            String nick = "user" + i;
            threads.add(Thread.ofVirtual().start(() -> {
                try (TestClient c = TestClient.as(port, nick)) {
                    c.send("JOIN #general").expectStart("NAMES #general");
                    for (int m = 0; m < 5; m++) {
                        c.send("MSG #general message " + m);
                    }
                    c.expect("MSG #general " + nick + " message 4");
                } catch (IOException e) {
                    throw new RuntimeException(e);
                }
            }));
        }
        for (Thread t : threads) {
            t.join();
        }
        listener.send("PING end").expect("PONG end");
        long messages = listener.seen.stream().filter(l -> l.startsWith("MSG #general user")).count();
        assertEquals(100, messages);
    }

    @Test
    void rateLimiterRefillsOverTime() {
        RateLimiter limiter = new RateLimiter(2, 1.0, clock);
        assertTrue(limiter.tryAcquire());
        assertTrue(limiter.tryAcquire());
        assertFalse(limiter.tryAcquire());
        clock.advance(Duration.ofMillis(999));
        assertFalse(limiter.tryAcquire());
        clock.advance(Duration.ofMillis(1));
        assertTrue(limiter.tryAcquire());
        clock.advance(Duration.ofMinutes(10));
        assertTrue(limiter.tryAcquire());
        assertTrue(limiter.tryAcquire());
        assertFalse(limiter.tryAcquire()); // Never more than the burst size saved up.
    }

    @Test
    void abandonedRoomsMakeWayForNewOnes() throws IOException {
        int port = start(ServerConfig.defaults().withRate(1000, 1000));
        TestClient a = as(port, "amani");
        a.send("JOIN #general").expect("NAMES #general amani");
        for (int i = 1; i < 100; i++) { // with #general, that's the limit of 100
            String room = "#room" + i;
            a.send("JOIN " + room).expect("NAMES " + room + " amani");
            a.send("MSG " + room + " hello").expect("MSG " + room + " amani hello");
            clock.advance(Duration.ofSeconds(1));
            if (i > 1) {
                a.send("PART " + room).expect("PART " + room + " amani");
            }
        }
        a.send("JOIN #new").expect("NAMES #new amani");
        String rooms = a.send("ROOMS").expectStart("ROOMS ");
        assertTrue(rooms.contains("#room1:1"), "a room with someone in it stays");
        assertFalse(rooms.contains("#room2:"), "the empty room that has been quiet longest goes");
        assertTrue(rooms.contains("#room3:0"));
    }
}
