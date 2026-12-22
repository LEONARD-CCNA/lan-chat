package io.github.leonardccna.lanchat;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MainTest {
    @Test
    void optionsReadValuesFlagsAndWords() {
        Main.Options o = Main.Options.parse(new String[] {"client", "192.168.1.20:5000", "--nick", "amani", "--no-discovery"}, 1);
        assertEquals("amani", o.value("--nick", null));
        assertEquals("#general", o.value("--room", "#general"));
        assertTrue(o.flag("--no-discovery"));
        assertEquals("192.168.1.20:5000", o.positional().getFirst());
    }

    @Test
    void missingValuesAndBadPortsAreExplained() {
        assertThrows(IllegalArgumentException.class, () -> Main.Options.parse(new String[] {"server", "--port"}, 1));
        assertThrows(IllegalArgumentException.class, () -> Main.parsePort("70000"));
        assertThrows(IllegalArgumentException.class, () -> Main.parsePort("abc"));
        assertEquals(4040, Main.parsePort("4040"));
    }

    @Test
    void countsArentPorts() {
        Main.Options o = Main.Options.parse(new String[] {"server", "--max-clients", "100000"}, 1);
        assertEquals(100_000, o.count("--max-clients", 200));
        assertEquals(200, o.count("--other", 200));
        Main.Options none = Main.Options.parse(new String[] {"server", "--max-clients", "0"}, 1);
        String message = assertThrows(IllegalArgumentException.class, () -> none.count("--max-clients", 200)).getMessage();
        assertTrue(message.startsWith("--max-clients must be"), message);
    }
}
