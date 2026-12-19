package io.github.leonardccna.lanchat;

import io.github.leonardccna.lanchat.client.ClientState;
import io.github.leonardccna.lanchat.client.Display;
import io.github.leonardccna.lanchat.client.Input;
import io.github.leonardccna.lanchat.client.Input.Quit;
import io.github.leonardccna.lanchat.client.Input.Send;
import io.github.leonardccna.lanchat.client.Input.Show;
import org.junit.jupiter.api.Test;

import java.time.ZoneId;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ClientTest {
    private final ClientState state = new ClientState();
    private final Display display = new Display(state, ZoneId.of("Africa/Nairobi"));

    private void signIn() {
        display.format("OK NICK amani");
        display.format("JOIN #general amani");
    }

    @Test
    void plainTypingGoesToTheCurrentRoom() {
        assertInstanceOf(Show.class, Input.parse("hello", state)); // Not in a room yet.
        signIn();
        assertEquals(new Send("MSG #general hello all"), Input.parse("  hello all ", state));
        assertEquals(new Send("MSG #general /not a command"), Input.parse("//not a command", state));
    }

    @Test
    void slashCommandsBecomeProtocolLines() {
        signIn();
        assertEquals(new Send("JOIN #sales"), Input.parse("/join sales", state));
        assertEquals(new Send("JOIN #sales"), Input.parse("/j #sales", state));
        assertEquals(new Send("PM brian see you at 2"), Input.parse("/msg brian see you at 2", state));
        assertEquals(new Send("WHO #general"), Input.parse("/who", state));
        assertEquals(new Send("PART #general"), Input.parse("/part", state));
        assertEquals(new Send("ROOMS"), Input.parse("/rooms", state));
        assertEquals(new Send("NICK kip"), Input.parse("/nick kip", state));
        assertEquals(new Quit("QUIT"), Input.parse("/quit", state));
        assertEquals(new Quit("QUIT see you"), Input.parse("/quit see you", state));
    }

    @Test
    void mistakesGetAnExplanationNotASend() {
        signIn();
        assertInstanceOf(Show.class, Input.parse("/msg brian", state));
        assertInstanceOf(Show.class, Input.parse("/join", state));
        assertInstanceOf(Show.class, Input.parse("/dance", state));
        assertTrue(((Show) Input.parse("/help", state)).text().contains("/join #room"));
    }

    @Test
    void switchingRoomsOnlyToRoomsYouAreIn() {
        signIn();
        display.format("JOIN #sales amani");
        assertEquals("#sales", state.currentRoom());
        assertEquals(new Show("Now talking in #general."), Input.parse("/switch #General", state));
        assertEquals(new Send("MSG #general hi"), Input.parse("hi", state));
        assertInstanceOf(Show.class, Input.parse("/switch #ops", state));
        assertEquals("#general", state.currentRoom());
    }

    @Test
    void leavingTheCurrentRoomFallsBackToAnother() {
        signIn();
        display.format("JOIN #sales amani");
        assertEquals("* You left #sales. Now talking in #general", display.format("PART #sales amani"));
        assertEquals("* You left #general", display.format("PART #general amani"));
        assertNull(state.currentRoom());
    }

    @Test
    void serverLinesReadNaturally() {
        signIn();
        assertEquals("Connected to office-chat.", display.format("HELLO office-chat lan-chat/1"));
        assertEquals("[#general] brian: the printer works", display.format("MSG #general brian the printer works"));
        assertEquals("* brian joined #general", display.format("JOIN #general brian"));
        assertEquals("* brian disconnected (lunch)", display.format("QUIT brian lunch"));
        assertEquals("* brian disconnected", display.format("QUIT brian"));
        assertEquals("(private from brian) hi", display.format("PM brian amani hi"));
        assertEquals("(private to brian) hey", display.format("PM amani brian hey"));
        assertEquals("In #general: amani, brian", display.format("NAMES #general amani brian"));
        assertEquals("Rooms: #general (2), #sales (1)", display.format("ROOMS #general:2 #sales:1"));
        assertEquals("! Nobody called x is connected.", display.format("ERR NO_SUCH_USER Nobody called x is connected."));
        assertNull(display.format("PONG"));
    }

    @Test
    void historyShowsLocalTime() {
        assertEquals("[#general 10:31] brian: two",
                display.format("HIST #general 2026-12-19T07:31:00Z brian two"));
    }

    @Test
    void yourOwnNicknameChangeIsTracked() {
        signIn();
        assertEquals("* You're now kip", display.format("NICK amani kip"));
        assertEquals("kip", state.nick());
        assertEquals("* brian is now bo", display.format("NICK brian bo"));
    }
}
