package io.github.leonardccna.lanchat;

import io.github.leonardccna.lanchat.protocol.Command;
import io.github.leonardccna.lanchat.protocol.Command.Verb;
import io.github.leonardccna.lanchat.protocol.ErrorCode;
import io.github.leonardccna.lanchat.protocol.LineReader;
import io.github.leonardccna.lanchat.protocol.Names;
import io.github.leonardccna.lanchat.protocol.ProtocolException;
import io.github.leonardccna.lanchat.protocol.Text;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ProtocolTest {

    @Test
    void messagesKeepTheirSpaces() throws ProtocolException {
        Command c = Command.parse("MSG #general  hello   there, everyone ");
        assertEquals(Verb.MSG, c.verb());
        assertEquals("#general", c.target());
        assertEquals("hello   there, everyone", c.text());
    }

    @Test
    void verbsIgnoreCase() throws ProtocolException {
        assertEquals(Verb.JOIN, Command.parse("join #sales").verb());
        assertEquals(Verb.ROOMS, Command.parse("Rooms").verb());
    }

    @Test
    void privateMessagesNameTheirTarget() throws ProtocolException {
        Command c = Command.parse("PM brian are you at lunch?");
        assertEquals("brian", c.target());
        assertEquals("are you at lunch?", c.text());
    }

    @Test
    void quitAndPingTakeOptionalText() throws ProtocolException {
        assertEquals("", Command.parse("QUIT").text());
        assertEquals("off to class", Command.parse("QUIT off to class").text());
        assertEquals("", Command.parse("PING").text());
    }

    @Test
    void unknownAndEmptyCommandsAreRefused() {
        assertEquals(ErrorCode.UNKNOWN_COMMAND, assertThrows(ProtocolException.class, () -> Command.parse("SHOUT hi")).code());
        assertEquals(ErrorCode.UNKNOWN_COMMAND, assertThrows(ProtocolException.class, () -> Command.parse("   ")).code());
    }

    @ParameterizedTest
    @ValueSource(strings = {"JOIN", "MSG #general", "MSG #general   ", "PM brian", "NICK", "NICK two words", "ROOMS #x"})
    void wrongArgumentsAreRefused(String line) {
        assertEquals(ErrorCode.BAD_ARGUMENTS, assertThrows(ProtocolException.class, () -> Command.parse(line)).code());
    }

    @ParameterizedTest
    @ValueSource(strings = {"amani", "Brian_O", "kip-23", "ab"})
    void goodNicknames(String nick) throws ProtocolException {
        assertEquals(nick, Names.checkNick(nick));
    }

    @ParameterizedTest
    @ValueSource(strings = {"a", "2pac", "amani!", "this-name-is-far-too-long", "#general", "a b"})
    void badNicknames(String nick) {
        assertThrows(ProtocolException.class, () -> Names.checkNick(nick));
    }

    @Test
    void roomNamesAreLowerCasedAndChecked() throws ProtocolException {
        assertEquals("#sales", Names.checkRoom("#Sales"));
        assertThrows(ProtocolException.class, () -> Names.checkRoom("sales"));
        assertThrows(ProtocolException.class, () -> Names.checkRoom("#"));
        assertThrows(ProtocolException.class, () -> Names.checkRoom("#bad_name"));
    }

    @Test
    void textLosesControlCharactersButKeepsEmoji() {
        assertEquals("hi[2J there", Text.clean("hi\u001b[2J there")); // The escape is gone, so this is just text.
        assertEquals("a b", Text.clean("a\tb"));
        assertEquals("evil.exe", Text.clean("evil\u202e.exe"));
        String family = "\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67";
        assertEquals("habari " + family, Text.clean("habari " + family));
    }

    @Test
    void lineReaderSplitsLinesAndHandlesCrLf() throws Exception {
        LineReader r = reader("NICK amani\r\nJOIN #general\nlast", 100);
        assertEquals("NICK amani", r.readLine());
        assertEquals("JOIN #general", r.readLine());
        assertEquals("last", r.readLine());
        assertNull(r.readLine());
    }

    @Test
    void lineReaderReadsUtf8() throws Exception {
        assertEquals("MSG #general karibu ☕", reader("MSG #general karibu ☕\n", 100).readLine());
    }

    @Test
    void lineReaderRefusesLongLinesAndCarriesOn() throws Exception {
        LineReader r = reader("x".repeat(50) + "\nshort\n", 10);
        ProtocolException e = assertThrows(ProtocolException.class, r::readLine);
        assertEquals(ErrorCode.LINE_TOO_LONG, e.code());
        assertEquals("short", r.readLine());
    }

    private static LineReader reader(String text, int max) {
        return new LineReader(new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)), max);
    }
}
