package io.github.leonardccna.lanchat.client;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;

/** Turns protocol lines from the server into something pleasant to read, and keeps {@link ClientState} up to date. */
public final class Display {
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm");

    private final ClientState state;
    private final ZoneId zone;

    public Display(ClientState state, ZoneId zone) {
        this.state = state;
        this.zone = zone;
    }

    /** Returns the text to print for a server line, or null to print nothing. */
    public String format(String line) {
        String[] p = line.split(" ", 2);
        String verb = p[0];
        String rest = p.length > 1 ? p[1] : "";
        String[] w = rest.split(" ", 3);

        switch (verb) {
            case "HELLO":
                return "Connected to " + w[0] + ".";
            case "OK":
                if (w.length >= 2 && w[0].equals("NICK")) {
                    state.setNick(w[1]);
                    return "You're " + w[1] + ". Type /help to see what you can do.";
                }
                return null;
            case "NICK":
                if (w.length < 2) {
                    return line;
                }
                if (state.isMe(w[0])) {
                    state.setNick(w[1]);
                    return "* You're now " + w[1];
                }
                return "* " + w[0] + " is now " + w[1];
            case "JOIN":
                if (w.length < 2) {
                    return line;
                }
                if (state.isMe(w[1])) {
                    state.joined(w[0]);
                    return "* You joined " + w[0];
                }
                return "* " + w[1] + " joined " + w[0];
            case "PART":
                if (w.length < 2) {
                    return line;
                }
                if (state.isMe(w[1])) {
                    state.left(w[0]);
                    String now = state.currentRoom();
                    return "* You left " + w[0] + (now == null ? "" : ". Now talking in " + now);
                }
                return "* " + w[1] + " left " + w[0];
            case "QUIT":
                return "* " + w[0] + " disconnected" + (rest.contains(" ") ? " (" + rest.split(" ", 2)[1] + ")" : "");
            case "MSG":
                if (w.length < 3) {
                    return line;
                }
                return "[" + w[0] + "] " + w[1] + ": " + w[2];
            case "PM":
                if (w.length < 3) {
                    return line;
                }
                return state.isMe(w[0]) ? "(private to " + w[1] + ") " + w[2] : "(private from " + w[0] + ") " + w[2];
            case "HIST": {
                String[] h = rest.split(" ", 4);
                if (h.length < 4) {
                    return line;
                }
                return "[" + h[0] + " " + time(h[1]) + "] " + h[2] + ": " + h[3];
            }
            case "NAMES": {
                String[] n = rest.split(" ", 2);
                return "In " + n[0] + ": " + (n.length > 1 ? String.join(", ", n[1].split(" ")) : "nobody");
            }
            case "ROOMS":
                return rest.isEmpty() ? "No rooms yet. Type /join #general to start one."
                        : "Rooms: " + rest.replace(":", " (").replace(" #", "), #") + ")";
            case "PONG":
                return null;
            case "BYE":
                return rest.isEmpty() ? "Goodbye." : rest;
            case "ERR":
                return "! " + (w.length >= 2 ? rest.split(" ", 2)[1] : rest);
            default:
                return line;
        }
    }

    private String time(String iso) {
        try {
            return CLOCK.format(Instant.parse(iso).atZone(zone));
        } catch (DateTimeParseException e) {
            return iso;
        }
    }
}
