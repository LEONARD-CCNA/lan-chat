package io.github.leonardccna.lanchat.client;

import java.util.Locale;

/** Turns what someone types into a protocol line, or into a note for their own screen only. */
public final class Input {

    /** What to do with one typed line. */
    public sealed interface Action permits Send, Show, Quit {
    }

    /** Send this line to the server. */
    public record Send(String line) implements Action {
    }

    /** Show this to the person typing; nothing is sent. */
    public record Show(String text) implements Action {
    }

    /** Send this line, then stop. */
    public record Quit(String line) implements Action {
    }

    static final String HELP = String.join("\n",
            "Type a message and press Enter to say it in your current room.",
            "  /join #room        join or create a room, and talk there",
            "  /switch #room      talk in another room you've joined",
            "  /part [#room]      leave a room (the current one if you name none)",
            "  /msg name text     a private message",
            "  /who [#room]       who is in a room",
            "  /rooms             every room on the server",
            "  /nick newname      change your nickname",
            "  /quit [message]    leave");

    private Input() {
    }

    public static Action parse(String typed, ClientState state) {
        String text = typed.strip();
        if (text.isEmpty()) {
            return new Show("");
        }
        if (!text.startsWith("/") || text.startsWith("//")) {
            String message = text.startsWith("//") ? text.substring(1) : text;
            String room = state.currentRoom();
            if (room == null) {
                return new Show("You're not in a room yet. Type /join #general to join one.");
            }
            return new Send("MSG " + room + " " + message);
        }

        String[] parts = text.substring(1).split("\\s+", 2);
        String command = parts[0].toLowerCase(Locale.ROOT);
        String rest = parts.length > 1 ? parts[1].strip() : "";
        String first = rest.isEmpty() ? "" : rest.split("\\s+", 2)[0];

        return switch (command) {
            case "join", "j" -> rest.isEmpty() ? new Show("Which room? For example /join #general")
                    : new Send("JOIN " + withHash(first));
            case "part", "leave" -> {
                String room = rest.isEmpty() ? state.currentRoom() : withHash(first);
                yield room == null ? new Show("You're not in a room.") : new Send("PART " + room);
            }
            case "switch", "s" -> {
                if (rest.isEmpty()) {
                    yield new Show("You're in " + describe(state) + ".");
                }
                String room = withHash(first);
                yield state.switchTo(room) ? new Show("Now talking in " + room.toLowerCase(Locale.ROOT) + ".")
                        : new Show("You haven't joined " + room + ". Type /join " + room + " first.");
            }
            case "msg", "m", "pm" -> {
                String[] target = rest.split("\\s+", 2);
                yield target.length < 2 || target[1].isBlank() ? new Show("Use /msg name your message")
                        : new Send("PM " + target[0] + " " + target[1]);
            }
            case "who" -> {
                String room = rest.isEmpty() ? state.currentRoom() : withHash(first);
                yield room == null ? new Show("Which room? For example /who #general") : new Send("WHO " + room);
            }
            case "rooms", "list" -> new Send("ROOMS");
            case "nick" -> rest.isEmpty() ? new Show("Use /nick newname") : new Send("NICK " + first);
            case "quit", "exit", "q" -> new Quit(rest.isEmpty() ? "QUIT" : "QUIT " + rest);
            case "help", "h", "?" -> new Show(HELP);
            default -> new Show("Unknown command /" + command + ". Type /help for the list.");
        };
    }

    private static String withHash(String room) {
        return room.startsWith("#") ? room : "#" + room;
    }

    private static String describe(ClientState state) {
        var rooms = state.rooms();
        if (rooms.isEmpty()) {
            return "no rooms yet";
        }
        return String.join(", ", rooms) + ", talking in " + state.currentRoom();
    }
}
